package com.sillyplayer.app.sync

import android.util.Log
import com.sillyplayer.app.data.AppError
import com.sillyplayer.app.data.ErrorLog
import com.sillyplayer.app.data.Song
import com.sillyplayer.app.playback.PlayerManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit

enum class SyncRole { NONE, HOST, GUEST }

/**
 * Everything the Listen Together UI renders. One flow for the lobby and
 * the in-session panel/banner so they can never disagree.
 */
data class ListenTogetherState(
    val role: SyncRole = SyncRole.NONE,
    val code: String? = null,
    val isPrivate: Boolean = false,
    val members: List<SyncMember> = emptyList(),
    /** Create/join handshake in flight (button spinner). */
    val connecting: Boolean = false,
    /** In a session but the socket dropped; auto-reconnect is running. */
    val reconnecting: Boolean = false,
    val lobby: List<LobbySession> = emptyList(),
    val lobbyLoading: Boolean = false,
    val lobbyError: AppError? = null,
    /** Host name while guest (for "Listening with …"), from members. */
    val hostName: String? = null,
    /** Guest joined a session whose host has nothing queued yet. */
    val waitingForHost: Boolean = false
) {
    val inSession: Boolean get() = role != SyncRole.NONE
}

/**
 * Listen Together session engine (v3.2): one OkHttp WebSocket to the
 * relay, host broadcast + guest sync, lobby polling, auto-reconnect.
 *
 * Roles: the owner hosts from Android while the partner guests from the iPhone web
 * player, but both roles work here — join from the lobby list (tap a
 * live session, land synced mid-track) or by code (private sessions).
 *
 * Threading: socket callbacks arrive on OkHttp threads; all state and
 * player work hops to Main. PlayerManager is only touched on Main.
 */
/**
 * v4.1 Duet Stats reporting hooks, supplied by the app from the
 * repository (keeps this manager free of HTTP/auth concerns).
 * Heartbeat/action are quiet background reports; [enabledCache] is
 * the last known opt-in state (false = opted out, send nothing).
 */
class DuetHooks(
    val heartbeat: suspend (
        sessionCode: String, members: List<String>,
        playing: Boolean, track: Song?
    ) -> Boolean?,
    val action: suspend (
        sessionCode: String, members: List<String>,
        action: String, track: Song?
    ) -> Boolean?,
    val enabledCache: () -> Boolean?
)

class ListenTogetherManager(
    private val playerManager: PlayerManager,
    private val username: () -> String,
    private val relayUrl: () -> String,
    private val duet: DuetHooks? = null
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val _state = MutableStateFlow(ListenTogetherState())
    val state: StateFlow<ListenTogetherState> = _state.asStateFlow()

    /** Plain-language toast (joined, host left, reconnected…). */
    var onMessage: ((String) -> Unit)? = null

    /** Diagnosable error dialog (SYNC-011/012/013/014). */
    var onError: ((AppError) -> Unit)? = null

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        // Relay-level ping frames keep NAT/proxy mappings alive while a
        // session sits paused; the app-level ping/pong below is for the
        // clock offset, a different job.
        .pingInterval(30, TimeUnit.SECONDS)
        .build()

    private var socket: WebSocket? = null
    private var socketOpen = false

    /** What to do when the socket opens (create/join/rejoin/list). */
    private var pendingOnOpen: (() -> Unit)? = null

    /** True while the lobby screen is open: poll {"type":"list"} ~5 s. */
    private var lobbyOpen = false
    private var lobbyJob: Job? = null

    // Session identity kept across reconnects.
    private var hostToken: String? = null
    private var sessionCode: String? = null
    private var wantPrivate = false
    private var reconnectAttempt = 0
    private var reconnectJob: Job? = null
    /** v3.8: backoff resets only after the connection proves stable
     *  (see armStableReset) — resetting on socket-open meant a
     *  flapping host retried at 1 s forever and tripped the relay's
     *  rejoin rate limit, which kicked it out of its own session. */
    private var stableJob: Job? = null
    /** Consecutive rejoin refusals; a transient relay error (rate
     *  limit, restart) must not end the session on the first one. */
    private var rejoinRefusals = 0
    /** Last in-session relay-error toast, for throttling repeats. */
    private var lastErrorToastMs = 0L
    /** Set when WE close the socket (leave / lobby exit) so the close
     *  callback does not treat it as a drop and reconnect. */
    private var intentionalClose = false
    /** A create/join/rejoin handshake is awaiting its reply; a server
     *  "error" in that window fails the handshake (SYNC-012/013). */
    private var handshake: Handshake? = null
    private var handshakeJob: Job? = null

    private enum class Handshake { CREATE, JOIN, REJOIN }

    // Host broadcast.
    private var heartbeatJob: Job? = null
    private var broadcastJob: Job? = null
    private var lastBroadcastKey: String? = null

    // Shared-control sync (both roles).
    private var pingJob: Job? = null
    private var driftJob: Job? = null
    private var bestOffset: SyncMath.OffsetSample? = null
    private var lastGuestState: SyncState? = null
    private var lastGuestServerTimeMs: Long? = null
    /** Relay seq of the latest state we sent (acked) or applied.
     *  Incoming state at or below it is stale and ignored. */
    private var lastSeq: Long = 0
    /** True when the latest action was ours; drift correction only
     *  anchors to the other listener's state. */
    private var lastActorWasMe: Boolean = false
    private var lastSentSnapshot: SyncState? = null
    private var lastSentSnapshotAtMs: Long = 0L

    // v4.1 Duet Stats heartbeat (~30 s in a session of 2+, plus on
    // join / member change / track change).
    private var duetJob: Job? = null
    private var lastDuetTrackId: String? = null
    private var lastDuetHeartbeatMs: Long = 0L

    companion object {
        private const val TAG = "NavidromePlayer"
        private const val LOBBY_POLL_MS = 5_000L
        private const val HEARTBEAT_MS = 5_000L
        private const val PING_MS = 10_000L
        private const val DRIFT_CHECK_MS = 2_000L
        private const val BROADCAST_DEBOUNCE_MS = 300L
        private const val HANDSHAKE_TIMEOUT_MS = 10_000L
        /** Socket must stay up in-session this long before the
         *  reconnect backoff resets to 1 s. */
        private const val STABLE_RESET_MS = 10_000L
        /** Rejoin refusals tolerated (with growing backoff) before
         *  the session is declared ended (SYNC-013). */
        private const val MAX_REJOIN_REFUSALS = 3
        private const val ERROR_TOAST_THROTTLE_MS = 30_000L
        private const val DUET_HEARTBEAT_MS = 30_000L
    }

    init {
        // Shared control: any local playback change (phone, car,
        // notification) broadcasts while in a session, host or guest.
        // Applying remote state suppresses these events in
        // PlayerManager, so there is no echo loop.
        playerManager.onPlaybackChanged = {
            if (_state.value.inSession) scheduleBroadcast()
        }
        // v4.1 sleep timer is local-only: leave the session before
        // the timer pause so it never broadcasts to the partner
        // (their playback keeps going; hosting ends the session but
        // not their music). Quiet — the sleep toast explains.
        playerManager.onBeforeSleepPause = {
            if (_state.value.inSession) leaveSession(quiet = true)
        }
    }

    // ---------- public API (call from Main) ----------

    /** Lobby screen appeared: open the socket (if idle) and poll the
     *  public session list. In a session the screen shows the session
     *  panel instead, so no polling is needed. */
    fun openLobby() {
        lobbyOpen = true
        if (_state.value.inSession || _state.value.connecting) return
        _state.update { it.copy(lobbyLoading = true, lobbyError = null) }
        ensureSocket { sendList() }
        startLobbyPolling()
    }

    /** Lobby screen gone: stop polling; close the socket unless a
     *  session (or handshake) is using it. */
    fun closeLobby() {
        lobbyOpen = false
        lobbyJob?.cancel()
        lobbyJob = null
        if (!_state.value.inSession && !_state.value.connecting) closeSocket()
    }

    fun startSession(private: Boolean) {
        if (_state.value.inSession || _state.value.connecting) return
        wantPrivate = private
        handshake = Handshake.CREATE
        armHandshakeTimeout()
        _state.update { it.copy(connecting = true, lobbyError = null) }
        ensureSocket {
            send(SyncProtocol.encodeCreate(username(), private))
        }
    }

    /** Join by tapping a lobby row or typing a code — same wire message. */
    fun joinSession(code: String) {
        val clean = code.trim().uppercase()
        if (clean.isEmpty() || _state.value.inSession || _state.value.connecting) return
        sessionCode = clean
        handshake = Handshake.JOIN
        armHandshakeTimeout()
        _state.update { it.copy(connecting = true, lobbyError = null) }
        ensureSocket {
            send(SyncProtocol.encodeJoin(clean, username()))
        }
    }

    /** Leave (host: ends the session for everyone; guest: just leaves).
     *  Playback keeps going locally either way — leaving restores normal
     *  control, it does not stop the music. */
    fun leaveSession(quiet: Boolean = false) {
        if (!_state.value.inSession && !_state.value.connecting) return
        val wasHost = _state.value.role == SyncRole.HOST
        if (socketOpen) send(SyncProtocol.encodeLeave())
        endSessionLocally()
        closeSocket()
        if (!quiet) {
            onMessage?.invoke(
                if (wasHost) "Listen Together session ended."
                else "You left the session — playback is yours again."
            )
        }
    }

    // ---------- socket lifecycle ----------

    /**
     * A create/join/rejoin must never spin forever if the socket
     * connects but the reply never lands (or the connect itself
     * hangs): 10 s budget, then SYNC-011 for create/join (back to the
     * lobby, which keeps polling) or a socket drop for rejoin so the
     * reconnect backoff retries. (Web had the same silent-hang class;
     * its root cause was a pending action never sent on an
     * already-open lobby socket — ensureSocket below already invokes
     * onOpen immediately when open, so Android only needed the timeout.)
     */
    private fun armHandshakeTimeout() {
        handshakeJob?.cancel()
        handshakeJob = scope.launch {
            delay(HANDSHAKE_TIMEOUT_MS)
            when (handshake) {
                Handshake.CREATE, Handshake.JOIN -> {
                    handshake = null
                    _state.update {
                        it.copy(connecting = false, lobbyLoading = lobbyOpen)
                    }
                    reportError(
                        "SYNC-011",
                        "Could not reach the Listen Together server. Check your connection and try again.",
                        "handshake timed out after ${HANDSHAKE_TIMEOUT_MS / 1000}s"
                    )
                    closeSocket()
                    if (lobbyOpen) startLobbyPolling()
                }
                Handshake.REJOIN -> socket?.cancel() // onFailure -> backoff
                null -> Unit
            }
        }
    }

    private fun cancelHandshakeTimeout() {
        handshakeJob?.cancel()
        handshakeJob = null
    }

    private fun ensureSocket(onOpen: () -> Unit) {
        if (socket != null && socketOpen) {
            onOpen()
            return
        }
        pendingOnOpen = onOpen
        if (socket != null) return // connecting; onOpen fires from onOpen callback
        intentionalClose = false
        val request = Request.Builder().url(relayUrl()).build()
        socket = http.newWebSocket(request, listener)
    }

    private fun closeSocket() {
        intentionalClose = true
        reconnectJob?.cancel()
        reconnectJob = null
        stableJob?.cancel()
        stableJob = null
        socket?.close(1000, "bye")
        socket = null
        socketOpen = false
        pendingOnOpen = null
    }

    private fun send(text: String): Boolean {
        val ws = socket
        if (ws == null || !socketOpen) return false
        return ws.send(text)
    }

    private val listener = object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            scope.launch {
                socketOpen = true
                // NOT resetting reconnectAttempt here (v3.8): a socket
                // that opens and dies seconds later (oversized state,
                // relay restart) would retry at the 1 s floor forever
                // and trip the rejoin rate limit. The reset is armed
                // on a successful create/join/rejoin and fires only
                // after STABLE_RESET_MS still connected.
                val pending = pendingOnOpen
                pendingOnOpen = null
                pending?.invoke()
            }
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            val message = SyncProtocol.decode(text)
            scope.launch {
                if (message == null) {
                    Log.w(TAG, "SYNC-014 undecodable relay message ignored")
                    return@launch
                }
                handle(message)
            }
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(1000, null)
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            scope.launch { onSocketGone("closed $code") }
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            scope.launch { onSocketGone(t.javaClass.simpleName) }
        }
    }

    /**
     * Socket dropped. In a session: auto-reconnect with backoff and
     * rejoin (host token for the host, plain join for a guest), then
     * resync. In the lobby: surface SYNC-011 and stop the spinner.
     * Mid-handshake: SYNC-011, back to idle.
     */
    private fun onSocketGone(detail: String) {
        cancelHandshakeTimeout()
        stableJob?.cancel()
        stableJob = null
        socket = null
        socketOpen = false
        pendingOnOpen = null
        if (intentionalClose) {
            intentionalClose = false
            return
        }
        val st = _state.value
        when {
            st.inSession -> {
                Log.w(TAG, "SYNC-011 relay socket dropped ($detail); reconnecting")
                _state.update { it.copy(reconnecting = true) }
                scheduleReconnect()
            }
            st.connecting -> {
                handshake = null
                _state.update { it.copy(connecting = false) }
                reportError(
                    "SYNC-011",
                    "Could not reach the Listen Together server. Check your connection and try again.",
                    detail
                )
            }
            lobbyOpen -> {
                _state.update {
                    it.copy(
                        lobbyLoading = false,
                        lobbyError = AppError(
                            "SYNC-011",
                            "Could not load live sessions — the Listen Together server is unreachable.",
                            detail
                        )
                    )
                }
                // Keep polling: the next tick reopens the socket, so the
                // lobby heals itself when the relay/network returns.
            }
        }
    }

    /**
     * A create/join/rejoin just succeeded. If the socket is still up
     * and we're still in the session [STABLE_RESET_MS] later, the
     * connection has proved itself: reset the reconnect backoff (and
     * the rejoin-refusal count) so a LATER drop retries fast again.
     * A flap inside the window keeps the grown backoff.
     */
    private fun armStableReset() {
        stableJob?.cancel()
        stableJob = scope.launch {
            delay(STABLE_RESET_MS)
            if (socketOpen && _state.value.inSession) {
                reconnectAttempt = 0
                rejoinRefusals = 0
            }
        }
    }

    private fun scheduleReconnect() {
        reconnectJob?.cancel()
        val backoffMs = minOf(1_000L shl minOf(reconnectAttempt, 4), 15_000L)
        reconnectAttempt++
        reconnectJob = scope.launch {
            delay(backoffMs)
            if (!_state.value.inSession) return@launch
            handshake = Handshake.REJOIN
            armHandshakeTimeout()
            ensureSocket {
                val code = sessionCode ?: return@ensureSocket
                val token = hostToken
                if (_state.value.role == SyncRole.HOST && token != null) {
                    send(SyncProtocol.encodeRejoin(code, token, username()))
                } else {
                    send(SyncProtocol.encodeJoin(code, username()))
                }
            }
        }
    }

    // ---------- server messages (Main) ----------

    private fun handle(message: SyncMessage) {
        when (message) {
            is SyncMessage.Created -> {
                // Also the rejoin ack: the relay answers `rejoin` with a
                // `created` (same code/token/members + latest state).
                val wasRejoin = handshake == Handshake.REJOIN
                handshake = null
                cancelHandshakeTimeout()
                sessionCode = message.code
                hostToken = message.hostToken ?: hostToken
                _state.update {
                    it.copy(
                        role = SyncRole.HOST,
                        code = message.code,
                        isPrivate = message.private ?: wantPrivate,
                        members = message.members,
                        connecting = false,
                        reconnecting = false,
                        hostName = username(),
                        waitingForHost = false
                    )
                }
                lobbyJob?.cancel()
                armStableReset()
                startHostJobs()
                startSyncJobs()
                startDuetJobs()
                message.seq?.let { lastSeq = maxOf(lastSeq, it) }
                // Rejoin: if a guest changed the music while we were
                // away, their state is newer than our local queue.
                val remote = message.state
                if (wasRejoin && remote != null && remote.queue.isNotEmpty()) {
                    applyGuestState(remote, message.serverTimeMs)
                } else {
                    // Publish the current queue/position immediately so
                    // the lobby shows what's playing and early guests
                    // land synced.
                    broadcastNow()
                }
                onMessage?.invoke(
                    when {
                        wasRejoin -> "Reconnected — hosting again, guests resynced."
                        message.private ?: wantPrivate ->
                            "Private session started — share code ${message.code}."
                        else -> "Session started — you're live in the lobby. Code ${message.code}."
                    }
                )
            }

            is SyncMessage.Joined -> {
                val wasReconnect = handshake == Handshake.REJOIN
                handshake = null
                cancelHandshakeTimeout()
                sessionCode = message.code
                val host = message.members.firstOrNull { it.isHost }?.name
                _state.update {
                    it.copy(
                        role = SyncRole.GUEST,
                        code = message.code,
                        members = message.members,
                        connecting = false,
                        reconnecting = false,
                        hostName = host
                    )
                }
                lobbyJob?.cancel()
                armStableReset()
                playerManager.setGuestLock(true)
                startSyncJobs()
                startDuetJobs()
                message.seq?.let { lastSeq = maxOf(lastSeq, it) }
                val state = message.state
                if (state != null) {
                    applyGuestState(state, message.serverTimeMs)
                } else {
                    _state.update { it.copy(waitingForHost = true) }
                }
                onMessage?.invoke(
                    when {
                        wasReconnect -> "Reconnected — back in sync."
                        host != null -> "Listening with $host — you both control playback."
                        else -> "Joined the session — you both control playback."
                    }
                )
            }

            is SyncMessage.Members -> {
                _state.update {
                    it.copy(
                        members = message.members,
                        hostName = message.members.firstOrNull { m -> m.isHost }?.name
                            ?: it.hostName
                    )
                }
                // Someone joined/left: heartbeat now so Duet Stats
                // credits the right pair/group from this moment.
                sendDuetHeartbeat()
            }

            is SyncMessage.State -> {
                // Shared control: whoever didn't act applies. Seq
                // ordering drops stale states (last action wins).
                if (!_state.value.inSession) return
                val seq = message.seq
                if (seq != null) {
                    if (seq <= lastSeq) return
                    lastSeq = seq
                }
                lastActorWasMe = false
                applyGuestState(message.state, message.serverTimeMs)
                val action = message.action
                val from = message.fromName
                if (!action.isNullOrBlank() && !from.isNullOrBlank() &&
                    from != username()
                ) {
                    onMessage?.invoke("♡ $from $action")
                }
            }

            is SyncMessage.StateAck -> {
                if (message.seq > lastSeq) lastSeq = message.seq
            }

            is SyncMessage.Pong -> {
                val sample = SyncMath.offsetSample(
                    t0Ms = message.t0Ms,
                    serverTimeMs = message.serverTimeMs,
                    t1Ms = System.currentTimeMillis()
                )
                bestOffset = SyncMath.betterSample(bestOffset, sample)
            }

            is SyncMessage.Sessions -> {
                _state.update {
                    it.copy(
                        lobby = message.sessions.filter { s -> !s.private },
                        lobbyLoading = false,
                        lobbyError = null
                    )
                }
            }

            is SyncMessage.Ended -> {
                if (!_state.value.inSession) return
                val wasGuest = _state.value.role == SyncRole.GUEST
                endSessionLocally()
                closeSocket()
                if (wasGuest) {
                    onMessage?.invoke(
                        "The host ended the session — you're listening on your own now."
                    )
                }
            }

            is SyncMessage.Error -> handleServerError(message.message)

            is SyncMessage.Unknown -> {
                Log.d(TAG, "Listen Together: ignoring unknown relay message '${message.type}'")
            }
        }
    }

    private fun handleServerError(message: String) {
        when (handshake) {
            Handshake.CREATE, Handshake.JOIN -> {
                handshake = null
                cancelHandshakeTimeout()
                _state.update { it.copy(connecting = false) }
                reportError(
                    "SYNC-012",
                    "Could not join that session. $message",
                    "relay error during handshake"
                )
                // Stay in the lobby (socket is fine); the list keeps polling.
                if (lobbyOpen) startLobbyPolling()
            }
            Handshake.REJOIN -> {
                handshake = null
                cancelHandshakeTimeout()
                rejoinRefusals++
                if (rejoinRefusals <= MAX_REJOIN_REFUSALS && _state.value.inSession) {
                    // v3.8: a refused rejoin is not proof the session
                    // ended — the relay also refuses for rate limiting
                    // and while restarting, and ending the session on
                    // the first refusal is how a flapping host got
                    // kicked out for good (Dec 24). Drop the socket
                    // and let the (now un-reset, growing) reconnect
                    // backoff try again; only repeated refusals mean
                    // the session is really gone.
                    Log.w(
                        TAG,
                        "SYNC-013 rejoin refused ($rejoinRefusals/$MAX_REJOIN_REFUSALS): " +
                            "$message; retrying with backoff"
                    )
                    _state.update { it.copy(reconnecting = true) }
                    val ws = socket
                    if (ws != null) {
                        ws.cancel() // onFailure -> onSocketGone -> scheduleReconnect
                    } else {
                        scheduleReconnect()
                    }
                } else {
                    // The session is gone (host left while we were
                    // dropped, or it expired). End locally and hand
                    // control back.
                    val refusals = rejoinRefusals
                    endSessionLocally()
                    closeSocket()
                    reportError(
                        "SYNC-013",
                        "That Listen Together session has ended. $message",
                        "rejoin refused by relay $refusals times"
                    )
                }
            }
            null -> {
                // Transient in-session relay error (a rejected state,
                // a rate-limit notice): log it, toast at most once
                // per throttle window, and stay in the session — the
                // next heartbeat/action usually lands fine.
                Log.w(TAG, "SYNC-014 relay error: $message")
                val now = System.currentTimeMillis()
                if (_state.value.inSession &&
                    now - lastErrorToastMs >= ERROR_TOAST_THROTTLE_MS
                ) {
                    lastErrorToastMs = now
                    onMessage?.invoke("Listen Together: $message")
                }
            }
        }
    }

    private fun reportError(code: String, message: String, detail: String?) {
        val error = AppError(code, message, detail)
        ErrorLog.log(error)
        onError?.invoke(error)
    }

    /** Clears session identity and restores local control. Playback is
     *  left running — the queue on screen becomes the user's own. */
    private fun endSessionLocally() {
        heartbeatJob?.cancel(); heartbeatJob = null
        duetJob?.cancel(); duetJob = null
        lastDuetTrackId = null
        broadcastJob?.cancel(); broadcastJob = null
        pingJob?.cancel(); pingJob = null
        driftJob?.cancel(); driftJob = null
        reconnectJob?.cancel(); reconnectJob = null
        stableJob?.cancel(); stableJob = null
        reconnectAttempt = 0
        rejoinRefusals = 0
        handshake = null
        cancelHandshakeTimeout()
        hostToken = null
        sessionCode = null
        lastBroadcastKey = null
        lastGuestState = null
        lastGuestServerTimeMs = null
        bestOffset = null
        lastSeq = 0
        lastActorWasMe = false
        lastSentSnapshot = null
        playerManager.setGuestLock(false)
        _state.update {
            it.copy(
                role = SyncRole.NONE,
                code = null,
                isPrivate = false,
                members = emptyList(),
                connecting = false,
                reconnecting = false,
                hostName = null,
                waitingForHost = false
            )
        }
    }

    // ---------- lobby ----------

    private fun sendList() {
        send(SyncProtocol.encodeList())
    }

    private fun startLobbyPolling() {
        lobbyJob?.cancel()
        lobbyJob = scope.launch {
            while (lobbyOpen && !_state.value.inSession && !_state.value.connecting) {
                delay(LOBBY_POLL_MS)
                if (!lobbyOpen || _state.value.inSession || _state.value.connecting) break
                // Reopen if the socket died under us; otherwise re-list.
                ensureSocket { sendList() }
            }
        }
    }

    // ---------- host ----------

    private fun startHostJobs() {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch {
            while (_state.value.role == SyncRole.HOST) {
                delay(HEARTBEAT_MS)
                if (_state.value.role == SyncRole.HOST && socketOpen) {
                    broadcastNow(kind = "heartbeat")
                }
            }
        }
    }

    private fun scheduleBroadcast() {
        broadcastJob?.cancel()
        broadcastJob = scope.launch {
            delay(BROADCAST_DEBOUNCE_MS)
            if (_state.value.inSession && socketOpen) broadcastNow()
        }
    }

    /** Plain-words label for what just changed, diffed against the
     *  last snapshot we sent ("skipped to …", "paused", "queued …").
     *  Null when nothing label-worthy changed (heartbeats, drift). */
    private fun inferAction(prev: SyncState?, next: SyncState): String? {
        if (prev == null) return null
        val prevIds = prev.queue.map { it.id }
        val nextIds = next.queue.map { it.id }
        if (nextIds.size > prevIds.size) {
            val added = next.queue.firstOrNull { it.id !in prevIds }
                ?: next.queue.lastOrNull()
            val title = added?.title
            if (title != null) {
                val insertAt = next.queue.indexOfFirst { it.id == added.id }
                return if (insertAt == next.index + 1) "queued “$title” next"
                else "added “$title” to the queue"
            }
        }
        if (nextIds != prevIds && next.queue.getOrNull(next.index) != null) {
            return "started “${next.queue[next.index].title ?: "a song"}”"
        }
        if (next.index != prev.index) {
            val title = next.queue.getOrNull(next.index)?.title
            return if (title != null) "skipped to “$title”" else "skipped"
        }
        if (next.playing != prev.playing) {
            return if (next.playing) "pressed play" else "paused"
        }
        if (next.shuffle != prev.shuffle && next.shuffle != null) {
            return if (next.shuffle) "turned shuffle on" else "turned shuffle off"
        }
        if (next.repeat != prev.repeat && next.repeat != null) {
            return "set repeat to ${next.repeat}"
        }
        return null
    }

    private fun broadcastNow(kind: String = "action") {
        val snapshot = playerManager.snapshotForSync()
        // Dedupe identical states (listener storms: transition + timeline
        // + discontinuity for one skip). Position is excluded from the
        // key at heartbeat cadence only when nothing else changed and
        // playback is paused — a playing heartbeat always sends so guest
        // drift correction gets a fresh anchor.
        val key = buildString {
            append(snapshot.index).append('|').append(snapshot.playing).append('|')
            snapshot.queue.forEach { append(it.id).append(',') }
            if (!snapshot.playing) append('|').append(snapshot.positionSec.toLong())
        }
        if (key == lastBroadcastKey && !snapshot.playing && kind == "heartbeat") return
        lastBroadcastKey = key
        val action = if (kind == "heartbeat") null
            else inferAction(lastSentSnapshot, snapshot)
        // v4.1 Duet Stats: report MY OWN action (never a partner's —
        // remote application suppresses broadcasts, so this diff is
        // always a local change), and heartbeat on track change.
        if (kind != "heartbeat") {
            val elapsed = System.currentTimeMillis() - lastSentSnapshotAtMs
            DuetActionInference.infer(lastSentSnapshot, snapshot, elapsed)
                ?.let { (wireAction, track) -> sendDuetAction(wireAction, track) }
        }
        lastSentSnapshot = snapshot
        lastSentSnapshotAtMs = System.currentTimeMillis()
        val currentTrackId = snapshot.queue.getOrNull(snapshot.index)?.id
        if (currentTrackId != lastDuetTrackId) {
            lastDuetTrackId = currentTrackId
            sendDuetHeartbeat()
        }
        lastActorWasMe = true
        // encodeState windows to the relay's 200-track / byte caps
        // (v3.8), so this send can no longer get the socket killed
        // for an oversized queue. A false return means the socket is
        // closing under us; onClosed/onFailure drives reconnect.
        if (!send(SyncProtocol.encodeState(snapshot, kind, action, lastSeq))) {
            Log.w(TAG, "SYNC-014 state send failed (socket closing); reconnect will resync")
            lastBroadcastKey = null // force a resend after rejoin
        }
    }

    // ---------- guest ----------

    private fun startSyncJobs() {
        pingJob?.cancel()
        pingJob = scope.launch {
            while (_state.value.inSession) {
                if (socketOpen) send(SyncProtocol.encodePing(System.currentTimeMillis()))
                delay(PING_MS)
            }
        }
        driftJob?.cancel()
        driftJob = scope.launch {
            while (_state.value.inSession) {
                delay(DRIFT_CHECK_MS)
                checkDrift()
            }
        }
    }

    /**
     * Applies a host state: rebuilds the queue as local Songs (streamed
     * with this phone's own Navidrome login — the relay only ever saw
     * track IDs), extrapolates the target position by server-clock
     * elapsed time, and hands it to the player. Joining mid-session
     * lands on the host's current track at their current position.
     */
    private fun applyGuestState(state: SyncState, serverTimeMs: Long?) {
        lastGuestState = state
        lastGuestServerTimeMs = serverTimeMs
        _state.update { it.copy(waitingForHost = state.queue.isEmpty()) }
        val targetSec = SyncMath.targetPositionSec(
            state = state,
            serverTimeMs = serverTimeMs,
            offsetMs = bestOffset?.offsetMs,
            nowMs = System.currentTimeMillis()
        )
        val songs = state.queue.map { track ->
            Song(
                id = track.id,
                title = track.title,
                album = track.album,
                albumId = null,
                artist = track.artist,
                artistId = null,
                duration = track.durationSec,
                track = null,
                discNumber = null,
                bitRate = null,
                suffix = null,
                size = null,
                contentType = null,
                coverArt = track.coverArt,
                genre = null,
                year = null,
                starred = null,
                musicBrainzId = null,
                path = null,
                // v3.9 Free Radio: stream the same live broadcast.
                radioStream = track.radioStream,
                radioArt = track.radioArt
            )
        }
        // Radio has no position to sync — join at the live edge.
        val currentIsRadio = state.queue.getOrNull(state.index)?.isRadio == true
        playerManager.applyRemoteQueue(
            songs = songs,
            index = state.index,
            positionMs = if (currentIsRadio) 0L else (targetSec * 1000).toLong(),
            playing = state.playing,
            shuffle = state.shuffle,
            repeat = state.repeat,
            // Host applying a guest's action advances/loops locally;
            // a guest's player stays shuffle/repeat-off and follows.
            localAdvancement = _state.value.role == SyncRole.HOST
        )
        // v4.1: track changed under us — heartbeat so Duet Stats
        // attributes the new track from now, not the next 30 s tick.
        val trackId = state.queue.getOrNull(state.index)?.id
        if (trackId != lastDuetTrackId) {
            lastDuetTrackId = trackId
            sendDuetHeartbeat()
        }
    }

    // ---------- v4.1 Duet Stats reporting ----------

    private fun startDuetJobs() {
        duetJob?.cancel()
        sendDuetHeartbeat()
        duetJob = scope.launch {
            while (_state.value.inSession) {
                delay(DUET_HEARTBEAT_MS)
                if (_state.value.inSession) sendDuetHeartbeat()
            }
        }
    }

    private fun duetReady(): Triple<String, List<String>, Song?>? {
        val hooks = duet ?: return null
        if (hooks.enabledCache() == false) return null // opted out: send nothing
        val st = _state.value
        val code = st.code ?: return null
        val members = st.members.map { it.name }.distinct()
        if (members.size < 2) return null
        val current = playerManager.state.value.currentSong
        val track = current?.takeIf { !it.isRadio && !it.id.isNullOrBlank() }
        return Triple(code, members, track)
    }

    private fun sendDuetHeartbeat() {
        val hooks = duet ?: return
        val (code, members, track) = duetReady() ?: return
        val now = System.currentTimeMillis()
        // Join/track/member bursts collapse into one report; the
        // 30 s loop is the steady cadence.
        if (now - lastDuetHeartbeatMs < 2_000L) return
        lastDuetHeartbeatMs = now
        val playing = playerManager.state.value.isPlaying
        scope.launch {
            runCatching { hooks.heartbeat(code, members, playing, track) }
        }
    }

    private fun sendDuetAction(wireAction: String, track: SyncTrack?) {
        val hooks = duet ?: return
        val (code, members, _) = duetReady() ?: return
        val song = track?.takeIf { !it.isRadio }?.let {
            Song(
                id = it.id, title = it.title, album = it.album, albumId = null,
                artist = it.artist, artistId = null, duration = it.durationSec,
                track = null, discNumber = null, bitRate = null, suffix = null,
                size = null, contentType = null, coverArt = it.coverArt,
                genre = null, year = null, starred = null,
                musicBrainzId = null, path = null
            )
        }
        scope.launch {
            runCatching { hooks.action(code, members, wireAction, song) }
        }
    }

    /**
     * Between host heartbeats, extrapolate the target from the last
     * state and correct local drift (buffering stall, slow start) once
     * it passes the 1.5 s threshold. Skips while the player is still
     * buffering — seeking mid-buffer makes stalls worse; the next
     * heartbeat/state re-anchors anyway.
     */
    private fun checkDrift() {
        if (lastActorWasMe) return // anchor is the other listener's state
        val state = lastGuestState ?: return
        if (!state.playing || state.queue.isEmpty()) return
        // v3.9: live radio never drift-seeks — both sides are at the
        // live edge of the same broadcast.
        if (state.queue.getOrNull(state.index)?.isRadio == true) return
        if (!playerManager.isPlayerReady()) return
        if (playerManager.currentQueueIndex() != state.index) return
        val targetSec = SyncMath.targetPositionSec(
            state = state,
            serverTimeMs = lastGuestServerTimeMs,
            offsetMs = bestOffset?.offsetMs,
            nowMs = System.currentTimeMillis()
        )
        // Don't seek past the end of the track; the host's advance (or
        // our own transition) is imminent.
        val durationSec = state.queue.getOrNull(state.index)?.durationSec
        if (durationSec != null && targetSec > durationSec - 1) return
        if (SyncMath.needsDriftSeek(playerManager.currentPositionSec(), targetSec)) {
            Log.d(
                TAG,
                "Listen Together drift ${playerManager.currentPositionSec()}s vs target ${targetSec}s; seeking"
            )
            playerManager.remoteSeekTo((targetSec * 1000).toLong())
        }
    }
}
