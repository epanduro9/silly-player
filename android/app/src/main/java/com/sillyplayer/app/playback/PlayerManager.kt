package com.sillyplayer.app.playback

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiManager
import android.os.Build
import android.net.Uri
import android.os.PowerManager
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Timeline
import androidx.media3.common.Tracks
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.sillyplayer.app.data.ApiResult
import com.sillyplayer.app.data.AppError
import com.sillyplayer.app.data.ErrorLog
import com.sillyplayer.app.data.NavidromeRepository
import com.sillyplayer.app.data.isOnline
import com.sillyplayer.app.data.Song
import com.sillyplayer.app.sync.SyncMath
import com.sillyplayer.app.sync.SyncProtocol
import com.sillyplayer.app.sync.SyncState
import com.sillyplayer.app.sync.SyncTrack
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
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

data class PlaybackUiState(
    val currentSong: Song? = null,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val queue: List<Song> = emptyList(),
    val queueIndex: Int = -1,
    val shuffle: Boolean = false,
    val repeat: Int = Player.REPEAT_MODE_OFF,
    val playbackError: AppError? = null,
    /** v3.8: in-app volume slider level 0..1 + mute. One flow for the
     *  full player, mini player and car layout so they never disagree.
     *  Local to this phone — never broadcast to Listen Together. */
    val volume: Float = 1f,
    val muted: Boolean = false,
    /** v3.9: custom/shared playlist cover for the whole queue, shown
     *  in the mini player and full player while that playlist plays.
     *  Null = per-song artwork as before. */
    val queueArtUrl: String? = null,
    /** v4.1 sleep timer (countdown/fade/dim), local to this phone. */
    val sleepTimer: SleepTimerState = SleepTimerState(),
    /** v4.1: who built the current queue ("smart-radio" or null).
     *  Smart Radio refills only while its tag is still on the queue;
     *  any other playQueue / Auto takeover / remote queue clears it. */
    val queueSource: String? = null
) {
    val currentIsRadio: Boolean get() = currentSong?.isRadio == true
}

class PlayerManager(
    private val context: Context,
    private val repo: NavidromeRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var positionJob: Job? = null
    /** True while the activity is started. Position polling only runs then:
     *  v2.2 polled every 500 ms whenever playing, backgrounded or not, and
     *  every tick recomposed whatever collected the state. Nothing on
     *  screen needs the position while the app is in the background. */
    @Volatile private var uiVisible = false
    /** IO-error auto-retry bookkeeping: which item, and how many tries
     *  it has used. A transient failure (proxy 502, DNS hiccup) retries
     *  with backoff; a real failure surfaces PLAY-004 instead of looping.
     *  v3.4: the ladder and the skip/give-up decision live in
     *  [PlaybackRecovery] (pure, harness-tested). */
    private var ioRetryMediaId: String? = null
    private var ioRetryCount = 0

    /** IO failures since the last STATE_READY, across track skips.
     *  Bounds the v3.4 skip-to-next recovery so a dead network still
     *  surfaces PLAY-004 instead of churning the whole queue. */
    private var consecutiveIoFailures = 0

    /** Pending delayed retry, so a network-available callback (or a
     *  user pause) can cut the backoff short. */
    private var ioRetryJob: Job? = null
    private var pendingRetryMediaId: String? = null
    private var pendingRetryResumePosMs = 0L

    /** Held only while an IO recovery is in flight. ExoPlayer's
     *  WAKE_MODE_NETWORK locks are tied to active playback; the moment
     *  an error idles the player they release, and a screen-off phone
     *  can sleep the CPU/radio through the backoff and fail DNS again
     *  on the retry — exactly the Dec 17 background PLAY-004s. */
    private var recoveryWakeLock: PowerManager.WakeLock? = null
    private var recoveryWifiLock: WifiManager.WifiLock? = null

    private var networkCallbackRegistered = false

    /** Per-track retry budget only (a track change earns a fresh one). */
    private fun resetIoRetries() {
        ioRetryMediaId = null
        ioRetryCount = 0
    }

    /** Full recovery reset: success (STATE_READY), a manual play, or a
     *  brand-new queue. Also drops any pending retry and the locks. */
    private fun resetRecovery() {
        resetIoRetries()
        consecutiveIoFailures = 0
        ioRetryJob?.cancel()
        ioRetryJob = null
        pendingRetryMediaId = null
        releaseRecoveryLocks()
    }

    private fun acquireRecoveryLocks() {
        if (recoveryWakeLock?.isHeld == true) return
        runCatching {
            val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
            recoveryWakeLock = pm.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK, "NavidromePlayer:ioRecovery"
            ).apply { setReferenceCounted(false); acquire(180_000L) }
        }
        runCatching {
            val wm = context.applicationContext
                .getSystemService(Context.WIFI_SERVICE) as WifiManager
            @Suppress("DEPRECATION")
            recoveryWifiLock = wm.createWifiLock(
                WifiManager.WIFI_MODE_FULL, "NavidromePlayer:ioRecovery"
            ).apply { setReferenceCounted(false); acquire() }
        }
    }

    private fun releaseRecoveryLocks() {
        runCatching { if (recoveryWakeLock?.isHeld == true) recoveryWakeLock?.release() }
        runCatching { if (recoveryWifiLock?.isHeld == true) recoveryWifiLock?.release() }
        recoveryWakeLock = null
        recoveryWifiLock = null
    }

    /**
     * v3.4: the duration the UI should show. Transcoded streams
     * (metered-data MP3, ALAC→FLAC) report C.TIME_UNSET from ExoPlayer;
     * coercing that to 0 froze the car player's seek bar and TVA ball
     * at the start with a 0:00 duration while the timer advanced
     * (Dec 17 head-unit photos). Fall back to the server metadata.
     */
    private fun currentDurationMs(): Long {
        val song = _state.value.currentSong
            ?: _state.value.queue.getOrNull(player.currentMediaItemIndex)
        // v3.9 live radio: no duration, no seek bar math — the UI
        // shows LIVE + elapsed instead.
        if (song?.isRadio == true) return 0L
        return PlaybackRecovery.effectiveDurationMs(player.duration, song?.durationMs ?: 0L)
    }

    private fun currentIsRadio(): Boolean =
        _state.value.currentSong?.isRadio == true ||
            _state.value.queue.getOrNull(player.currentMediaItemIndex)?.isRadio == true

    /**
     * Next distinct track index, respecting shuffle order but ignoring
     * repeat-one. ExoPlayer's seekToNextMediaItem()/hasNextMediaItem()
     * under REPEAT_MODE_ONE point at the CURRENT track, so a manual
     * Next tap (or the error-recovery skip) restarted the same song —
     * with repeat-one left on, there was no way to skip out of it.
     * [wrap] allows wrapping past the queue end (manual Next with any
     * repeat on; error skip only with repeat-all). -1 = nowhere to go.
     */
    private fun distinctNextIndex(wrap: Boolean = false): Int {
        if (!playerCreated || player.mediaItemCount < 2) return -1
        val timeline = player.currentTimeline
        if (timeline.isEmpty) return -1
        val next = timeline.getNextWindowIndex(
            player.currentMediaItemIndex,
            if (wrap) Player.REPEAT_MODE_ALL else Player.REPEAT_MODE_OFF,
            player.shuffleModeEnabled
        )
        return if (next == C.INDEX_UNSET ||
            next == player.currentMediaItemIndex
        ) -1 else next
    }

    private fun distinctPreviousIndex(wrap: Boolean = false): Int {
        if (!playerCreated || player.mediaItemCount < 2) return -1
        val timeline = player.currentTimeline
        if (timeline.isEmpty) return -1
        val prev = timeline.getPreviousWindowIndex(
            player.currentMediaItemIndex,
            if (wrap) Player.REPEAT_MODE_ALL else Player.REPEAT_MODE_OFF,
            player.shuffleModeEnabled
        )
        return if (prev == C.INDEX_UNSET ||
            prev == player.currentMediaItemIndex
        ) -1 else prev
    }

    /** New queue picked (phone or car): repeat-one does not carry over. */
    fun clearRepeatOneForNewQueue() {
        if (!playerCreated) return
        val next = PlaybackRecovery.repeatForNewQueue(player.repeatMode)
        if (next != player.repeatMode) {
            player.repeatMode = next
            _state.update { it.copy(repeat = next) }
        }
    }

    /**
     * v3.4: when connectivity returns mid-backoff, retry immediately
     * instead of sleeping out the ladder. Registered once, lazily, on
     * first playback; the callback only acts while a retry is pending.
     */
    private fun ensureNetworkCallback() {
        if (networkCallbackRegistered) return
        networkCallbackRegistered = true
        runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE)
                as ConnectivityManager
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm.registerNetworkCallback(request, object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    // Callbacks arrive on a binder thread; player work
                    // belongs on Main.
                    scope.launch {
                        val mediaId = pendingRetryMediaId ?: return@launch
                        if (player.currentMediaItem?.mediaId != mediaId) return@launch
                        if (player.playbackState != Player.STATE_IDLE) return@launch
                        Log.w(TAG, "PLAY-004 network back — retrying now instead of after backoff")
                        ioRetryJob?.cancel()
                        ioRetryJob = null
                        pendingRetryMediaId = null
                        player.prepare()
                        if (pendingRetryResumePosMs > 3000 && !currentIsRadio()) {
                            player.seekTo(pendingRetryResumePosMs)
                        }
                        player.play()
                    }
                }
            })
        }.onFailure { Log.w(TAG, "Network callback unavailable: ${it.message}") }
    }

    /**
     * v3.4 background keep-warm: while playback intent is on, probe the
     * server once a minute. Streaming already keeps the radio busy, but
     * a fully buffered track (90 s buffer, or a download playing while
     * the next track is a stream) lets DNS/TCP/TLS go cold screen-off,
     * and the transition then dies on a GaiException. One tiny request
     * a minute keeps the path warm. Stops the moment intent goes off.
     */
    private var keepWarmJob: Job? = null

    private fun updateKeepWarm() {
        val want = player.playWhenReady &&
            player.playbackState != Player.STATE_ENDED &&
            player.mediaItemCount > 0
        if (!want) {
            keepWarmJob?.cancel()
            keepWarmJob = null
            return
        }
        if (keepWarmJob?.isActive == true) return
        keepWarmJob = scope.launch {
            while (true) {
                delay(60_000L)
                if (!player.playWhenReady) break
                repo.pingQuiet()
            }
        }
    }

    /** Every Song the app has built a MediaItem for, by id. When Android
     *  Auto (or any external controller) starts playback through the
     *  session, the player's timeline changes without playQueue() ever
     *  running — this registry lets the phone UI rebuild its queue state
     *  from the timeline instead of showing a stale queue / wrong song.
     *  v2.5 never synced, so car-initiated playback was invisible (or
     *  wrong) on the phone and never scrobbled. */
    private val knownSongs = ConcurrentHashMap<String, Song>()

    /** v2.7: songs already retried with a transcoded stream this session,
     *  so an undecodable track can never loop. The persisted set in
     *  SettingsStore makes the fix permanent across restarts. */
    private val transcodeRetried = ConcurrentHashMap.newKeySet<String>()

    /**
     * v3.2 Listen Together guest lock: while true, every local transport
     * entry point (phone UI, mini player, queue taps, Play next, Moods,
     * Surprise me — they all funnel through this class) is a no-op and
     * [onGuestBlocked] fires so the UI can explain why. The host's state
     * drives playback through [applyRemoteQueue] instead. Android Auto /
     * notification transport is rejected in MusicService, which reads
     * [isGuestLocked]. Host mode never sets this — the host keeps full
     * control and changes are broadcast via [onPlaybackChanged].
     */
    @Volatile var isGuestLocked: Boolean = false
        private set

    /** Fired when a local control is tapped while guest-locked. */
    var onGuestBlocked: (() -> Unit)? = null

    /** Fired on play/pause/seek/skip/queue changes. The Listen Together
     *  host uses it to broadcast state; null (the normal case) = no cost. */
    var onPlaybackChanged: (() -> Unit)? = null

    /** v4.1: fired when the sleep timer pauses playback (toast). */
    var onSleepTimerFinished: ((String) -> Unit)? = null

    /**
     * v4.1: run just before the sleep timer pauses. Listen Together
     * registers here to leave the session first, so the timer pause
     * is local-only and never broadcasts to the partner.
     */
    var onBeforeSleepPause: (() -> Unit)? = null

    /** v4.1: track / play-state / sleep changes for home-screen widgets. */
    var onWidgetStateChanged: (() -> Unit)? = null

    /** v4.1 sleep fade multiplier (1 = no fade). Composes with the
     *  slider + ReplayGain in applyEffectiveVolume; never persisted. */
    @Volatile private var sleepFadeFactor: Float = 1f
    private var sleepJob: Job? = null
    private var lastSleepWidgetMinute: Long = -1L

    private var savedShuffle: Boolean? = null
    private var savedRepeat: Int? = null

    /**
     * v3.8 user volume. [replayGainFactor] is the current track's
     * ReplayGain multiplier (1.0 = setting off / no tags); the slider
     * level + mute live in [PlaybackUiState] and SettingsStore. The
     * player only ever sees VolumeMath.effective(...) — the product —
     * so track changes (which recompute the factor) never stomp the
     * user's level, and slider drags never stomp ReplayGain.
     */
    @Volatile private var replayGainFactor: Float = 1f

    /** True once the lazy ExoPlayer exists, so volume changes made
     *  before first playback don't create the player just to set a
     *  number on it (the lazy block applies the stored level). */
    @Volatile private var playerCreated = false

    /** Slider drag (full player / mini / car). Dragging unmutes —
     *  reaching for the slider while muted means "I want sound". */
    fun setUserVolume(volume: Float) {
        val v = VolumeMath.clampUserVolume(volume)
        repo.settings.userVolume = v
        repo.settings.volumeMuted = false
        _state.update { it.copy(volume = v, muted = false) }
        applyEffectiveVolume()
    }

    fun toggleMute() {
        val muted = !_state.value.muted
        repo.settings.volumeMuted = muted
        _state.update { it.copy(muted = muted) }
        applyEffectiveVolume()
    }

    private fun applyEffectiveVolume() {
        if (!playerCreated) return
        val st = _state.value
        player.volume = VolumeMath.effective(
            st.volume, st.muted, replayGainFactor, sleepFadeFactor
        )
    }

    // ---------- v4.1 sleep timer ----------

    /** Current sleep timer state (also in PlaybackUiState). */
    val sleepTimer: SleepTimerState get() = _state.value.sleepTimer

    private fun setSleepState(timer: SleepTimerState) {
        _state.update { it.copy(sleepTimer = timer) }
    }

    /** Start (or replace) a minutes sleep timer. Works for radio too. */
    fun setSleepTimerMinutes(minutes: Int) {
        val mins = minutes.coerceIn(1, 24 * 60)
        val now = System.currentTimeMillis()
        val remaining = mins * 60_000L
        setSleepState(
            SleepTimerState(
                mode = SleepTimerMode.MINUTES,
                deadlineMs = now + remaining,
                remainingMs = remaining,
                fadeWindowMs = SleepTimerMath.fadeWindowFor(remaining),
                dimEnabled = repo.settings.sleepDimEnabled,
                minutes = mins
            )
        )
        sleepFadeFactor = 1f
        applyEffectiveVolume()
        startSleepJob()
        scheduleSleepAlarm(now + remaining)
        onWidgetStateChanged?.invoke()
    }

    /**
     * Sleep at the end of the current track. False when there is no
     * track end to wait for (nothing playing, live radio, unknown
     * duration) so the UI can explain instead of arming a dud.
     */
    fun setSleepEndOfTrack(): Boolean {
        val song = _state.value.currentSong ?: return false
        if (song.isRadio) return false
        val duration = currentDurationMs()
        if (duration <= 0L) return false
        val position = if (playerCreated) {
            player.currentPosition.coerceAtLeast(0)
        } else {
            _state.value.positionMs
        }
        val remaining = (duration - position).coerceAtLeast(1_000L)
        val now = System.currentTimeMillis()
        setSleepState(
            SleepTimerState(
                mode = SleepTimerMode.END_OF_TRACK,
                deadlineMs = now + remaining,
                remainingMs = remaining,
                fadeWindowMs = SleepTimerMath.fadeWindowFor(remaining),
                trackId = song.id,
                dimEnabled = repo.settings.sleepDimEnabled
            )
        )
        sleepFadeFactor = 1f
        applyEffectiveVolume()
        startSleepJob()
        scheduleSleepAlarm(now + remaining)
        onWidgetStateChanged?.invoke()
        return true
    }

    /** Cancel the timer and restore the exact prior volume at once. */
    fun cancelSleepTimer() {
        if (!sleepTimer.active) return
        sleepJob?.cancel()
        sleepJob = null
        cancelSleepAlarm()
        sleepFadeFactor = 1f
        setSleepState(SleepTimerState(dimEnabled = repo.settings.sleepDimEnabled))
        applyEffectiveVolume()
        onWidgetStateChanged?.invoke()
    }

    /** Persisted dimming preference; applies to a running timer too. */
    fun setSleepDimEnabled(enabled: Boolean) {
        repo.settings.sleepDimEnabled = enabled
        setSleepState(sleepTimer.copy(dimEnabled = enabled))
    }

    /**
     * Deadline loop. Runs on Main in the app scope; while music plays
     * the foreground service + ExoPlayer wake mode keep the process
     * (and this loop) alive screen-off, and an AlarmManager backup
     * (SleepTimerReceiver) covers doze delays. 200 ms ticks only
     * touch state when the displayed second changes or the fade is
     * actually moving.
     */
    private fun startSleepJob() {
        sleepJob?.cancel()
        lastSleepWidgetMinute = -1L
        sleepJob = scope.launch {
            while (sleepTimer.active) {
                delay(200L)
                if (!sleepTimer.active) break
                tickSleepTimer()
            }
        }
    }

    private fun tickSleepTimer() {
        val timer = sleepTimer
        if (!timer.active) return
        val remaining: Long = when (timer.mode) {
            SleepTimerMode.MINUTES ->
                SleepTimerMath.remainingMs(timer.deadlineMs, System.currentTimeMillis())
            SleepTimerMode.END_OF_TRACK -> {
                val song = _state.value.currentSong
                when {
                    song == null -> timer.remainingMs
                    song.isRadio -> {
                        // Switched to live radio: no track end exists.
                        cancelSleepTimer()
                        onSleepTimerFinished?.invoke(
                            "Sleep timer cancelled — live radio has no track end."
                        )
                        return
                    }
                    song.id != timer.trackId -> {
                        // Manual skip/pick before the armed track ended:
                        // re-arm on the new track instead of pausing a
                        // song the owner just chose. (A natural track
                        // end fires in onMediaItemTransition, AUTO.)
                        val duration = currentDurationMs()
                        if (duration <= 0L) {
                            timer.remainingMs
                        } else {
                            val position = if (playerCreated) {
                                player.currentPosition.coerceAtLeast(0)
                            } else {
                                _state.value.positionMs
                            }
                            val left = (duration - position).coerceAtLeast(0L)
                            setSleepState(
                                timer.copy(
                                    trackId = song.id,
                                    remainingMs = left,
                                    deadlineMs = System.currentTimeMillis() + left,
                                    fadeWindowMs = SleepTimerMath.fadeWindowFor(left)
                                )
                            )
                            scheduleSleepAlarm(System.currentTimeMillis() + left)
                            left
                        }
                    }
                    else -> {
                        val duration = currentDurationMs()
                        if (duration <= 0L) {
                            timer.remainingMs
                        } else {
                            val position = if (playerCreated) {
                                player.currentPosition.coerceAtLeast(0)
                            } else {
                                _state.value.positionMs
                            }
                            (duration - position).coerceAtLeast(0L)
                        }
                    }
                }
            }
            SleepTimerMode.OFF -> return
        }
        if (remaining <= 0L) {
            fireSleepTimer()
            return
        }
        val fade = SleepTimerMath.fadeFactor(remaining, timer.fadeWindowMs)
        if (kotlin.math.abs(fade - sleepFadeFactor) > 0.002f) {
            sleepFadeFactor = fade
            applyEffectiveVolume()
        }
        if (remaining / 1000L != timer.remainingMs / 1000L) {
            setSleepState(sleepTimer.copy(remainingMs = remaining))
        }
        val minute = remaining / 60_000L
        if (minute != lastSleepWidgetMinute) {
            lastSleepWidgetMinute = minute
            onWidgetStateChanged?.invoke()
        }
    }

    /**
     * The timer reached zero: leave Listen Together first (registered
     * hook, so the pause never broadcasts), pause locally, restore
     * the exact prior volume, clear. Radio pauses the same way —
     * local only, the station keeps broadcasting for everyone else.
     */
    private fun fireSleepTimer() {
        if (!sleepTimer.active) return
        sleepJob?.cancel()
        sleepJob = null
        cancelSleepAlarm()
        val wasPlaying = playerCreated && (player.isPlaying || player.playWhenReady)
        // Local-only: the hook leaves any Listen Together session
        // before the pause, so the partner is never paused.
        runCatching { onBeforeSleepPause?.invoke() }
        if (playerCreated && player.playWhenReady) {
            player.pause()
        }
        sleepFadeFactor = 1f
        setSleepState(SleepTimerState(dimEnabled = repo.settings.sleepDimEnabled))
        applyEffectiveVolume()
        onWidgetStateChanged?.invoke()
        onSleepTimerFinished?.invoke(
            if (wasPlaying) {
                "Sleep timer: paused playback on this device only."
            } else {
                "Sleep timer finished."
            }
        )
    }

    /** AlarmManager backup entry (SleepTimerReceiver). */
    fun onSleepAlarm() {
        if (!sleepTimer.active) return
        // Recompute from the deadline / track position; fire only if
        // truly due (an end-of-track estimate can land early after a
        // seek back — the loop then remains the authority).
        tickSleepTimer()
    }

    private fun sleepAlarmPendingIntent(): android.app.PendingIntent {
        val intent = Intent(context, SleepTimerReceiver::class.java).apply {
            action = SleepTimerReceiver.ACTION_SLEEP_TIMER
            setPackage(context.packageName)
        }
        return android.app.PendingIntent.getBroadcast(
            context, SLEEP_ALARM_REQUEST, intent,
            android.app.PendingIntent.FLAG_IMMUTABLE or
                android.app.PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    private fun scheduleSleepAlarm(deadlineMs: Long) {
        runCatching {
            val am = context.getSystemService(Context.ALARM_SERVICE)
                as android.app.AlarmManager
            // Inexact-but-while-idle: no exact-alarm permission needed,
            // and the in-process loop is the primary clock anyway.
            am.setAndAllowWhileIdle(
                android.app.AlarmManager.RTC_WAKEUP, deadlineMs,
                sleepAlarmPendingIntent()
            )
        }
    }

    private fun cancelSleepAlarm() {
        runCatching {
            val am = context.getSystemService(Context.ALARM_SERVICE)
                as android.app.AlarmManager
            am.cancel(sleepAlarmPendingIntent())
        }
    }

    private fun blockedByGuestLock(): Boolean {
        // v3.6 shared control: guests drive playback too (skip, pause,
        // seek, queue, Play next); changes broadcast to the session.
        // isGuestLocked now only marks "in a guest session" for
        // shuffle/repeat save-restore. Nothing is blocked.
        return false
    }

    /** While applying remote session state, player listener events must
     *  not rebroadcast as local actions (feedback loop). */
    @Volatile private var suppressSyncEventsUntilMs: Long = 0

    private fun firePlaybackChanged() {
        if (System.currentTimeMillis() < suppressSyncEventsUntilMs) return
        // v3.8: this called ITSELF instead of the callback — infinite
        // recursion (StackOverflowError) on the first playback event
        // outside the suppress window, and the Listen Together
        // action broadcast never fired at all (only the 5 s host
        // heartbeat carried state). Found auditing the host path for
        // the Dec 24 flap; fixed to invoke the callback.
        onPlaybackChanged?.invoke()
    }

    /**
     * Locks/unlocks local transport for a guest session. Locking forces
     * shuffle + repeat off (the host owns advancement — a local repeat-one
     * would fight the synced queue); unlocking restores what the owner had.
     */
    fun setGuestLock(locked: Boolean) {
        if (locked == isGuestLocked) return
        isGuestLocked = locked
        if (locked) {
            savedShuffle = player.shuffleModeEnabled
            savedRepeat = player.repeatMode
            player.shuffleModeEnabled = false
            player.repeatMode = Player.REPEAT_MODE_OFF
            _state.update { it.copy(shuffle = false, repeat = Player.REPEAT_MODE_OFF) }
        } else {
            savedShuffle?.let { player.shuffleModeEnabled = it }
            savedRepeat?.let { player.repeatMode = it }
            _state.update {
                it.copy(
                    shuffle = player.shuffleModeEnabled,
                    repeat = player.repeatMode
                )
            }
            savedShuffle = null
            savedRepeat = null
        }
    }

    fun registerSongs(songs: Collection<Song>) {
        if (knownSongs.size > 4000) knownSongs.clear()
        for (song in songs) song.id?.let { knownSongs[it] = song }
    }

    /** Pending ListenBrainz submission for the current track (v2.6:
     *  submit after half the track / 4 minutes, not on track start). */
    private var scrobbleJob: Job? = null

    companion object {
        private const val TAG = "NavidromePlayer"
        private const val SLEEP_ALARM_REQUEST = 4101

        /** Turns a PlaybackException into a diagnosable detail line:
         *  Media3 error code name + numeric code, the HTTP status when the
         *  cause chain carries one, and the deepest cause type. Never
         *  includes a URL or any credential: cause messages can embed the
         *  request URI (with the u/t/s token params), so they are sanitized.
         *  Example: "ERROR_CODE_IO_NETWORK_CONNECTION_FAILED (2004) · HTTP 502 · cause: InvalidResponseCodeException". */
        fun detailFor(error: PlaybackException): String {
            var httpCode: Int? = null
            var deepest: Throwable? = null
            var cause: Throwable? = error.cause
            while (cause != null) {
                deepest = cause
                if (cause is HttpDataSource.InvalidResponseCodeException) {
                    httpCode = cause.responseCode
                }
                cause = cause.cause
            }
            val parts = mutableListOf<String>()
            parts += "${error.errorCodeName ?: "UNKNOWN"} (${error.errorCode})"
            if (httpCode != null) parts += "HTTP $httpCode"
            if (deepest != null) parts += "cause: ${deepest.javaClass.simpleName}"
            val msg = sanitizeUri(error.message ?: "")
            if (msg.isNotBlank() && msg != "Source error") parts += msg
            return parts.joinToString(" · ")
        }

        /** Strips query strings (and any u/t/s token values) from a string
         *  so a URL can never leak credentials into a log or error detail. */
        fun sanitizeUri(text: String): String {
            var out = text
            out = out.replace(Regex("""([?&])(u|t|s|c|v|f)=[^&\s]*"""), "\$1\$2=…")
            out = out.replace(Regex("""https?://[^\s]*\?[^\s]*"""), "[url]")
            return out
        }
    }

    private val cache: SimpleCache by lazy {
        val cacheDir = File(context.cacheDir, "media")
        val maxBytes = repo.settings.offlineCacheMb.toLong() * 1024L * 1024L
        SimpleCache(cacheDir, LeastRecentlyUsedCacheEvictor(maxBytes))
    }

    val player: ExoPlayer by lazy {
        val dataSourceFactory = DefaultDataSource.Factory(context)
        val cacheSourceFactory = CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(dataSourceFactory)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        // v3.9 Free Radio: live station streams must never go through
        // the media cache — cached bytes of a live broadcast are stale
        // the moment they land, and resume must join the live edge,
        // not replay an old cached window. Anything http(s) that is
        // not our Navidrome server bypasses the cache entirely.
        val routingFactory = androidx.media3.datasource.DataSource.Factory {
            RoutingDataSource(
                cacheFactory = cacheSourceFactory,
                directFactory = dataSourceFactory,
                serverHost = { repo.serverHost() }
            )
        }
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(routingFactory))
            // v3.0 remote/car buffering: start sooner (1.5 s of audio is
            // enough on a compressed mobile stream) and keep a deeper
            // buffer (up to 90 s) so cell dead zones and home-upload
            // hiccups ride out instead of rebuffering. At MP3 256 the
            // deep buffer is ~3 MB; lossless on Wi-Fi is local and fast.
            .setLoadControl(
                DefaultLoadControl.Builder()
                    .setBufferDurationsMs(
                        /* minBufferMs = */ 45_000,
                        /* maxBufferMs = */ 90_000,
                        /* bufferForPlaybackMs = */ 1_500,
                        /* bufferForPlaybackAfterRebufferMs = */ 4_000
                    )
                    .build()
            )
            // Audio focus: duck/pause for calls and other apps' audio, and
            // resume after. v2.2 never enabled focus handling, so music
            // played straight over phone calls and other apps.
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true
            )
            // Pause when headphones/Bluetooth disconnect instead of
            // blasting out of the phone speaker.
            .setHandleAudioBecomingNoisy(true)
            // Keep the CPU/network awake while streaming in the background.
            // Without a wake mode the CPU can sleep mid-stream when the
            // screen is off, stalling playback and inviting the system to
            // reap the process ("app keeps closing when I leave it").
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
            .apply {
                playerCreated = true
                // v3.8: start at the stored slider level (ReplayGain
                // factor joins on the first track transition).
                volume = VolumeMath.effective(
                    repo.settings.userVolume, repo.settings.volumeMuted, replayGainFactor
                )
                addListener(object : Player.Listener {
                    override fun onIsPlayingChanged(isPlaying: Boolean) {
                        _state.update { it.copy(isPlaying = isPlaying) }
                        if (isPlaying && uiVisible) startPositionPolling() else stopPositionPolling()
                        updateKeepWarm()
                        firePlaybackChanged()
                        onWidgetStateChanged?.invoke()
                    }

                    override fun onPositionDiscontinuity(
                        oldPosition: Player.PositionInfo,
                        newPosition: Player.PositionInfo,
                        reason: Int
                    ) {
                        // Host seek / skip: guests need the new position
                        // now, not at the next 5 s heartbeat.
                        firePlaybackChanged()
                    }

                    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                        // Listen Together guest: the host owns advancement.
                        // With session shuffle or repeat-one, this phone's
                        // natural next track is NOT the host's (shuffle
                        // order is the host's; repeat-one loops there) —
                        // pause and let the host's broadcast (debounced
                        // ~300 ms) land us on the right track instead of
                        // playing the wrong song until the heartbeat.
                        // Suppress sync events so this pause never
                        // broadcasts as a guest action.
                        if (isGuestLocked &&
                            reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO &&
                            (_state.value.shuffle ||
                                _state.value.repeat == Player.REPEAT_MODE_ONE)
                        ) {
                            suppressSyncEventsUntilMs =
                                System.currentTimeMillis() + 1500
                            pause()
                        }
                        // v4.1 sleep "end of track": a natural (AUTO)
                        // advance away from the armed track is the
                        // deadline — pause the next track before it
                        // really starts. Manual skips re-arm instead
                        // (tickSleepTimer), so choosing a song never
                        // gets paused out from under the owner.
                        val sleep = sleepTimer
                        if (sleep.mode == SleepTimerMode.END_OF_TRACK &&
                            reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO &&
                            mediaItem?.mediaId?.removePrefix("song:") != sleep.trackId
                        ) {
                            fireSleepTimer()
                        }
                        // A real track change earns a fresh retry budget;
                        // a same-item seek (the retry's own resume) must
                        // not reset it or a dead network would loop.
                        if (mediaItem?.mediaId != ioRetryMediaId) resetIoRetries()
                        // Auto / external controllers set media items
                        // directly on the player; rebuild queue state from
                        // the timeline so the phone shows what the car is
                        // actually playing.
                        syncQueueFromPlayer()
                        val idx = if (mediaItem == null) -1 else currentMediaItemIndex
                        val song = _state.value.queue.getOrNull(idx) ?: return
                        _state.update {
                            it.copy(
                                currentSong = song, queueIndex = idx,
                                // v3.4: metadata duration until/unless the
                                // stream reports its own (transcodes don't).
                                durationMs = PlaybackRecovery.effectiveDurationMs(
                                    duration, song.durationMs
                                ),
                                positionMs = currentPosition.coerceAtLeast(0)
                            )
                        }
                        if (!song.isRadio) song.id?.let { repo.settings.pushRecent(it) }
                        applyReplayGain(song)
                        scheduleScrobble(song)
                        firePlaybackChanged()
                        onWidgetStateChanged?.invoke()
                    }

                    override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                        syncQueueFromPlayer()
                        if (_state.value.queue.isNotEmpty()) {
                            _state.update { it.copy(queueIndex = currentMediaItemIndex) }
                        }
                        firePlaybackChanged()
                    }

                    override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                        _state.update { it.copy(shuffle = shuffleModeEnabled) }
                        firePlaybackChanged()
                    }

                    override fun onRepeatModeChanged(repeatMode: Int) {
                        _state.update { it.copy(repeat = repeatMode) }
                        firePlaybackChanged()
                    }

                    override fun onPlaybackStateChanged(state: Int) {
                        if (state == Player.STATE_READY) {
                            // Success ends any IO recovery: fresh budgets,
                            // locks released, pending retry dropped.
                            resetRecovery()
                            _state.update { it.copy(durationMs = currentDurationMs()) }
                        }
                        updateKeepWarm()
                    }

                    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                        // v2.9: play requested while the player sits in
                        // STATE_IDLE after an error (notification / car
                        // play button) — re-prepare fresh or play() is a
                        // no-op and the player looks stuck.
                        if (playWhenReady) recoverIfIdle() else {
                            // Paused (any surface) during IO recovery:
                            // the retry must not resurrect playback the
                            // user just stopped, and the locks go back.
                            ioRetryJob?.cancel()
                            ioRetryJob = null
                            pendingRetryMediaId = null
                            releaseRecoveryLocks()
                        }
                        updateKeepWarm()
                        firePlaybackChanged()
                    }

                    override fun onTracksChanged(tracks: Tracks) {
                        // v2.7 silent-playback guard: an unsupported codec
                        // (ALAC in .m4a, APE, WMA...) leaves the audio
                        // track unselected and ExoPlayer "plays" the
                        // timeline in silence — position advancing, no
                        // error, no sound (the owner's Voyager album). Detect
                        // audio-present-but-nothing-selected and recover
                        // with a server transcode instead.
                        val audioGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
                        if (audioGroups.isEmpty() || audioGroups.any { it.isSelected }) return
                        val st = player.playbackState
                        if (st == Player.STATE_IDLE || st == Player.STATE_ENDED) return
                        handleUndecodable()
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        val mediaId = currentMediaItem?.mediaId
                        val uri = currentMediaItem?.localConfiguration?.uri?.toString()
                        // The v2 stable stream URL means the media cache key is
                        // stable too. If the cached bytes for this song are bad
                        // (e.g. Navidrome answered HTTP 200 with a Subsonic
                        // JSON error body, which CacheDataSource happily
                        // stores as "audio"), every retry would replay the
                        // same poisoned bytes. Evict the entry so the next
                        // attempt fetches fresh from the server.
                        if (uri != null) {
                            runCatching { cache.removeResource(uri) }
                            Log.w(TAG, "PLAY-004 evicted cache for ${sanitizeUri(uri)}")
                        }
                        // Automatic recovery for network (IO) errors: the
                        // proxy has produced transient 502s (Library got one
                        // ~07:26 on Nov 30, playback got PLAY-004 at 07:32),
                        // and on Dec 14 a phone-side DNS hiccup
                        // (ERROR_CODE_IO_NETWORK_CONNECTION_FAILED, cause
                        // GaiException) outlasted the single 1.5 s retry —
                        // server and DNS were fine throughout. v2.9's
                        // two retries (1.5 s, 4 s) still weren't enough
                        // screen-off: Dec 17 the queue stopped after a song
                        // twice (20:15, 22:10, same GaiException) because
                        // the next track's cold DNS lookup failed in the
                        // background and the ladder gave up in ~6 s.
                        // v3.4 (PlaybackRecovery): ~72 s backoff ladder with
                        // wake/wifi locks held, immediate retry when
                        // connectivity returns, then skip to the next track
                        // and keep trying there, bounded by a
                        // consecutive-failure cap. Only then PLAY-004.
                        // Parsing errors are NOT retried — retrying the same
                        // bytes would just fail again.
                        val isIoError = error.errorCode in 2000..2999
                        if (isIoError && mediaId != null) {
                            if (ioRetryMediaId != mediaId) {
                                ioRetryMediaId = mediaId
                                ioRetryCount = 0
                            }
                            consecutiveIoFailures++
                            // Distinct next track, ignoring repeat-one:
                            // hasNextMediaItem()/seekToNextMediaItem()
                            // under REPEAT_MODE_ONE point at THIS track,
                            // so the old skip replayed the failing song.
                            val distinctNext = distinctNextIndex()
                            val action = PlaybackRecovery.ioErrorAction(
                                retriesUsed = ioRetryCount,
                                consecutiveFailures = consecutiveIoFailures,
                                hasNextTrack = distinctNext >= 0,
                                playIntent = playWhenReady
                            )
                            when (action) {
                                is PlaybackRecovery.Action.Retry -> {
                                    // Error in the last seconds: retrying
                                    // would replay the tail repeatedly.
                                    // Advance instead (or give up at the
                                    // queue end).
                                    val resumePos = PlaybackRecovery.errorResumeMs(
                                        currentPosition, currentDurationMs()
                                    )
                                    if (resumePos < 0) {
                                        if (distinctNext >= 0 && playWhenReady) {
                                            Log.w(
                                                TAG,
                                                "PLAY-004 IO error at track end, " +
                                                    "advancing instead of retrying tail"
                                            )
                                            resetIoRetries()
                                            seekTo(distinctNext, 0)
                                            prepare()
                                            play()
                                            return
                                        }
                                        // fall through to PLAY-004 below
                                    } else {
                                    ioRetryCount++
                                    Log.w(
                                        TAG,
                                        "PLAY-004 IO error, retry $ioRetryCount/" +
                                            "${PlaybackRecovery.IO_RETRY_BACKOFF_MS.size} " +
                                            "in ${action.delayMs}ms: ${detailFor(error)}"
                                    )
                                    acquireRecoveryLocks()
                                    ensureNetworkCallback()
                                    pendingRetryMediaId = mediaId
                                    pendingRetryResumePosMs = resumePos
                                    ioRetryJob?.cancel()
                                    ioRetryJob = scope.launch {
                                        delay(action.delayMs)
                                        pendingRetryMediaId = null
                                        if (currentMediaItem?.mediaId == mediaId &&
                                            playbackState == Player.STATE_IDLE &&
                                            playWhenReady
                                        ) {
                                            // Fresh prepare = new DNS lookup
                                            // and connection; resume where
                                            // it died instead of restarting.
                                            prepare()
                                            // Radio rejoins the live edge.
                                            if (resumePos > 3000 && !currentIsRadio()) seekTo(resumePos)
                                            play()
                                        }
                                    }
                                    return
                                    }
                                }
                                PlaybackRecovery.Action.SkipToNext -> {
                                    // Ladder exhausted on this track but the
                                    // queue can still move: log it for
                                    // Diagnostics, advance, and let the
                                    // next track's ladder run. Music keeps
                                    // playing through a longer outage
                                    // instead of dying at a transition.
                                    Log.w(
                                        TAG,
                                        "PLAY-004 IO ladder exhausted, skipping to " +
                                            "next track: ${detailFor(error)}"
                                    )
                                    ErrorLog.log(
                                        AppError(
                                            "PLAY-004",
                                            "A song could not be played after network " +
                                                "retries, so playback skipped to the next song.",
                                            detailFor(error)
                                        )
                                    )
                                    acquireRecoveryLocks()
                                    ensureNetworkCallback()
                                    resetIoRetries()
                                    if (distinctNext >= 0) seekTo(distinctNext, 0)
                                    prepare()
                                    play()
                                    return
                                }
                                PlaybackRecovery.Action.GiveUp -> {
                                    releaseRecoveryLocks()
                                    // fall through to PLAY-004 below
                                }
                            }
                        }
                        // v2.7: decoding failures (unsupported codec that
                        // got selected anyway) retry once with a server
                        // transcode before bothering the owner with an error.
                        if (error.errorCode in 4000..4999 && handleUndecodable()) return
                        val appError = AppError(
                            "PLAY-004",
                            "Playback failed — the song could not be played. Check your connection or try another song.",
                            detailFor(error)
                        )
                        ErrorLog.log(appError)
                        _state.update { it.copy(playbackError = appError, isPlaying = false) }
                    }
                })
            }
    }

    private val _state = MutableStateFlow(
        PlaybackUiState(
            volume = repo.settings.userVolume,
            muted = repo.settings.volumeMuted,
            sleepTimer = SleepTimerState(dimEnabled = repo.settings.sleepDimEnabled)
        )
    )
    val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    /**
     * Starts MusicService so a MediaSession exists (and is active) while the
     * phone is playing. Android Auto discovers the car UI from the active
     * media session; v2 never started the service, so playing on the phone
     * created no session at all and the car showed nothing.
     *
     * v2.5: this call is safe to make on every play action. It used to be
     * the crash: startForegroundService() obliges the service to call
     * startForeground() within ~5 s, MediaSessionService.onStartCommand
     * never does, and Media3's notification manager only re-promotes when
     * a listened player event drives its async chain there — a play action
     * producing no such event (tap queued song while playing, resume, cold
     * start) got the process killed (CRASH-010, Dec 14, every play).
     * MusicService.onStartCommand now promotes synchronously under Media3's
     * own notification id, so every start request is satisfied by
     * construction. If the start itself is refused (background-start
     * restrictions, e.g. moreLikeThis finishing while backgrounded), no
     * obligation is created; the failure is logged, never fatal — phone
     * playback must never break because the service could not start.
     */
    private fun ensureServiceRunning() {
        try {
            val intent = Intent(context, MusicService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Could not start MusicService: ${e.message}")
        }
    }

    fun cacheSizeBytes(): Long = runCatching { cache.cacheSpace }.getOrDefault(0L)

    /**
     * If the player's timeline no longer matches the UI queue (Android Auto
     * or another controller set the items), rebuild the queue from the
     * timeline. Songs resolve through [knownSongs]; anything unknown is
     * reconstructed from the MediaItem metadata so the UI still shows the
     * right title/artist. No-op when phone playback set the queue.
     */
    private fun syncQueueFromPlayer() {
        val timeline = player.currentTimeline
        if (timeline.isEmpty) return
        val window = Timeline.Window()
        val ids = (0 until timeline.windowCount).map {
            timeline.getWindow(it, window).mediaItem.mediaId.removePrefix("song:")
        }
        if (ids == _state.value.queue.map { it.id }) return
        // v4.1: an external controller (Android Auto) replacing the
        // queue wholesale ends Smart Radio's ownership. Appends /
        // inserts (refill, Play next) keep most ids and keep the tag.
        val oldIds = _state.value.queue.map { it.id }
        val overlap = ids.count { it in oldIds }
        val replaced = oldIds.isNotEmpty() && ids.isNotEmpty() &&
            overlap < minOf(oldIds.size, ids.size) / 2 &&
            ids.getOrNull(player.currentMediaItemIndex) !in oldIds
        if (replaced && _state.value.queueSource != null) {
            _state.update { it.copy(queueSource = null) }
        }
        val songs = ids.mapIndexed { i, id ->
            knownSongs[id] ?: songFromMetadata(timeline.getWindow(i, window).mediaItem, id)
        }
        _state.update { it.copy(queue = songs) }
    }

    private fun songFromMetadata(item: MediaItem, id: String): Song {
        val md = item.mediaMetadata
        return Song(
            id = id,
            title = md.title?.toString(),
            album = md.albumTitle?.toString(),
            albumId = null,
            artist = md.artist?.toString(),
            artistId = null,
            duration = md.durationMs?.let { (it / 1000).toInt() },
            track = md.trackNumber,
            discNumber = md.discNumber,
            bitRate = null,
            suffix = null,
            size = null,
            contentType = null,
            coverArt = null,
            genre = md.genre?.toString(),
            year = md.releaseYear,
            starred = null,
            musicBrainzId = null,
            path = null
        )
    }

    /**
     * ListenBrainz timing (v2.6): submit once the track has actually been
     * played for half its length or 4 minutes, whichever comes first (the
     * standard scrobble rule), with listened_at = track start. v2.5
     * submitted on track start, so skipping through songs scrobbled every
     * one. Tracks under 30 s never scrobble. The job is cancelled and
     * rescheduled on every transition.
     */
    private fun scheduleScrobble(song: Song) {
        scrobbleJob?.cancel()
        if (!repo.settings.listenBrainzEnabled || repo.settings.listenBrainzToken.isBlank()) return
        val durationMs = song.durationMs
        if (durationMs < 30_000L) return
        val thresholdMs = minOf(durationMs / 2, 240_000L)
        val startedAtSec = System.currentTimeMillis() / 1000 - player.currentPosition.coerceAtLeast(0) / 1000
        val deadlineMs = System.currentTimeMillis() + durationMs * 2 + 600_000L
        scrobbleJob = scope.launch {
            while (true) {
                if (_state.value.currentSong?.id != song.id) return@launch
                val remaining = thresholdMs - player.currentPosition
                if (remaining <= 0) {
                    repo.submitListen(song, startedAtSec)
                    return@launch
                }
                if (System.currentTimeMillis() > deadlineMs) return@launch
                delay(minOf(remaining, 5_000L))
            }
        }
    }

    /**
     * v2.7: the current track cannot be decoded by this phone (ALAC and
     * friends). Remember that permanently, then swap the current item
     * for a transcoded stream (format=flac) at the same position.
     * Downloaded files cannot be transcoded offline, so those surface
     * PLAY-004 with re-download guidance instead of silent "playing".
     * Returns false when there is nothing sensible to retry.
     */
    private fun handleUndecodable(): Boolean {
        if (currentIsRadio()) return false // live stream: no transcode path
        val item = player.currentMediaItem ?: return false
        val songId = item.mediaId.removePrefix("song:")
        val song = knownSongs[songId] ?: return false
        val uri = item.localConfiguration?.uri
        if (uri == null || uri.scheme == "file" || uri.scheme == "content") {
            val err = AppError(
                "PLAY-004",
                "This downloaded song is in a format the phone can't play. Remove the download and download it again.",
                "undecodable downloaded file, suffix=${song.suffix}"
            )
            ErrorLog.log(err)
            player.pause()
            _state.update { it.copy(playbackError = err, isPlaying = false) }
            return true
        }
        if (!transcodeRetried.add(songId)) return false
        repo.settings.markTranscode(songId)
        runCatching { cache.removeResource(uri.toString()) }
        val index = player.currentMediaItemIndex
        val pos = player.currentPosition.coerceAtLeast(0)
        Log.w(TAG, "PLAY-004 undecodable stream for $songId (${song.suffix}), retrying transcoded")
        player.replaceMediaItem(index, mediaItemFor(song))
        player.seekTo(index, pos)
        player.prepare()
        player.play()
        return true
    }

    private fun mediaItemFor(song: Song): MediaItem {
        registerSongs(listOf(song))
        if (song.isRadio) {
            // v3.9 Free Radio live item: public stream URL, station
            // art, no duration. LiveConfiguration keeps playback at
            // the live edge (slight speed-up allowed to catch up).
            return MediaItem.Builder()
                .setUri(song.radioStream)
                .setMediaId("song:${song.id}")
                .setLiveConfiguration(
                    MediaItem.LiveConfiguration.Builder()
                        .setMaxPlaybackSpeed(1.02f)
                        .build()
                )
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(song.displayTitle)
                        .setArtist(song.displayArtist)
                        .setAlbumTitle("Free Radio • LIVE")
                    .setArtwork(song.radioArt, song.displayTitle)
                        .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                        .setGenre(song.genre)
                        .setIsBrowsable(false)
                        .setIsPlayable(true)
                        .build()
                )
                .build()
        }
        // Remote artwork URL only: this metadata is read by other
        // processes (notification shade, Android Auto), which cannot open
        // the app-private downloaded-art file or a custom-art content://
        // Uri — handing Auto one of those rendered a blank grey square
        // for songs whose art was fine on the phone. No remote art =
        // generated placeholder bytes (setArtwork), or the downloaded
        // art bytes themselves when we have them on disk.
        val art = repo.remoteArtworkUrlFor(song, 500)
        val downloadedArtBytes = if (art == null) {
            DownloadedFiles.artFile(context, song.id)
                ?.takeIf { it.isFile && it.length() in 1..512_000L }
                ?.let { runCatching { it.readBytes() }.getOrNull() }
        } else null
        // Log the stream request WITHOUT credentials: host + path + song id
        // only. The real URL carries u/t/s query params (Subsonic token
        // auth) and must never appear in a log or an error detail.
        Log.d(TAG, "stream ${song.id} via ${repo.serverHost() ?: "?"} /rest/stream")
        // Downloaded file wins: offline playback works and the stream URL
        // (with its auth params) is never needed for a downloaded song.
        val uri = DownloadedFiles.downloadedAudioUri(context, song) ?: repo.streamUrl(song)
        return MediaItem.Builder()
            .setUri(uri)
            .setMediaId("song:${song.id}")
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(song.displayTitle)
                    .setArtist(song.displayArtist)
                    .setAlbumTitle(song.displayAlbum)
                    .apply {
                        if (downloadedArtBytes != null) {
                            setArtworkData(
                                downloadedArtBytes,
                                MediaMetadata.PICTURE_TYPE_FRONT_COVER
                            )
                        } else {
                            setArtwork(art, song.album ?: song.displayTitle)
                        }
                    }
                    .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                    .setDurationMs(song.durationMs.takeIf { it > 0 })
                    .setTrackNumber(song.track)
                    .setDiscNumber(song.discNumber)
                    .setReleaseYear(song.year)
                    .setGenre(song.genre)
                    .setIsBrowsable(false)
                    .setIsPlayable(true)
                    .build()
            )
            .build()
    }

    fun playQueue(
        songs: List<Song>,
        startIndex: Int = 0,
        queueArtUrl: String? = null,
        /** v4.1: queue owner tag (Smart Radio); null = ordinary queue. */
        sourceTag: String? = null,
        /** Keep the current tag (tapping Up next inside the same queue). */
        keepSource: Boolean = false
    ) {
        if (blockedByGuestLock()) return
        if (songs.isEmpty()) return
        // Offline: only downloaded songs can play. Filter the queue to them
        // instead of starting a stream that can never load; if nothing is
        // downloaded, show a clear error instead of a spinner that spins
        // forever.
        val effective = if (!isOnline(context)) {
            songs.filter { DownloadedFiles.downloadedAudioUri(context, it) != null }
        } else {
            songs
        }
        if (effective.isEmpty()) {
            val err = AppError(
                if (songs.any { it.isRadio }) "RADIO-020" else "NET-003",
                if (songs.any { it.isRadio }) {
                    "You're offline — Free Radio needs a connection to stream live."
                } else {
                    "You're offline and none of these songs are downloaded. Download them first from a song row, album, or playlist."
                }
            )
            ErrorLog.log(err)
            _state.update { it.copy(playbackError = err) }
            return
        }
        val picked = songs.getOrNull(startIndex)
        val safeIndex = if (picked != null) {
            effective.indexOfFirst { it.id == picked.id }.coerceAtLeast(0)
        } else {
            startIndex.coerceIn(0, effective.size - 1)
        }
        registerSongs(effective)
        resetRecovery()
        ensureNetworkCallback()
        // Repeat-one never carries into a newly picked queue (it looped
        // the first song of every album/station until toggled off).
        // keepSource = tapping Up Next inside the same queue: keep it.
        if (!keepSource) clearRepeatOneForNewQueue()
        player.setMediaItems(effective.map { mediaItemFor(it) }, safeIndex, 0)
        player.prepare()
        ensureServiceRunning()
        player.play()
        updateKeepWarm()
        _state.update {
            it.copy(
                queue = effective, queueIndex = safeIndex,
                currentSong = effective[safeIndex],
                positionMs = 0L,
                // Metadata duration up front: transcoded streams never
                // report one (v3.4 car-player freeze).
                durationMs = effective[safeIndex].durationMs,
                queueArtUrl = queueArtUrl,
                queueSource = if (keepSource) it.queueSource else sourceTag
            )
        }
        onWidgetStateChanged?.invoke()
        if (!effective[safeIndex].isRadio) {
            effective[safeIndex].id?.let { repo.settings.pushRecent(it) }
        }
        applyReplayGain(effective[safeIndex])
        // No submitListen here: onMediaItemTransition scrobbles the track.
        // v2.2 submitted from both places, double-counting every play.
    }

    fun playSong(song: Song) {
        if (blockedByGuestLock()) return
        val q = _state.value.queue
        val idx = q.indexOfFirst { it.id == song.id }
        // Only seek inside the existing timeline when it really is the UI
        // queue; after Auto set its own items the indexes do not line up.
        val timelineMatches = !player.currentTimeline.isEmpty &&
            player.currentTimeline.windowCount == q.size
        if (idx >= 0 && timelineMatches) {
            player.seekTo(idx, 0)
            ensureServiceRunning()
            // After an error the player is IDLE and seek+play alone
            // would stay stuck (v2.9); re-prepare fresh.
            recoverIfIdle()
            player.play()
        } else {
            // Drop any existing copy: prepending a song that is already
            // later in the queue made it play twice in one queue pass.
            playQueue(listOf(song) + q.filter { it.id != song.id }, 0)
        }
    }

    fun addToQueue(song: Song) = addToQueue(listOf(song))

    /**
     * v3.1: append to the end of the live queue. Inserts into the
     * player's timeline (not a rebuild), so the playing track keeps
     * buffering and Android Auto sees the same queue. mediaItemFor
     * applies the current streaming-quality policy to inserted tracks.
     * Nothing playing yet: starts the queue with these songs.
     */
    fun addToQueue(songs: List<Song>) {
        if (blockedByGuestLock()) return
        if (songs.isEmpty()) return
        val q = _state.value.queue
        if (q.isEmpty() || player.currentTimeline.isEmpty) {
            playQueue(songs, 0)
            return
        }
        registerSongs(songs)
        player.addMediaItems(songs.map { mediaItemFor(it) })
        // Read the queue back fresh: the timeline listener may have
        // already rebuilt it including the appended songs, and
        // appending to the captured list would duplicate them.
        _state.update { st ->
            val timelineIds = (0 until player.mediaItemCount).map {
                player.getMediaItemAt(it).mediaId.removePrefix("song:")
            }
            if (st.queue.map { it.id } == timelineIds) st
            else st.copy(queue = st.queue + songs)
        }
    }

    fun playNext(song: Song) = playNext(listOf(song))

    /**
     * v3.1: insert right after the currently playing track. Same live
     * timeline insert as [addToQueue]. Nothing playing yet: starts the
     * queue with these songs. (With shuffle on, ExoPlayer places
     * inserted items in its shuffle order, so "next" is best-effort.)
     */
    fun playNext(songs: List<Song>) {
        if (blockedByGuestLock()) return
        if (songs.isEmpty()) return
        val q = _state.value.queue
        if (q.isEmpty() || player.currentTimeline.isEmpty) {
            playQueue(songs, 0)
            return
        }
        val insertAt = (player.currentMediaItemIndex + 1).coerceIn(0, q.size)
        registerSongs(songs)
        player.addMediaItems(insertAt, songs.map { mediaItemFor(it) })
        _state.update { st ->
            val timelineIds = (0 until player.mediaItemCount).map {
                player.getMediaItemAt(it).mediaId.removePrefix("song:")
            }
            if (st.queue.map { it.id } == timelineIds) st
            else st.copy(
                queue = st.queue.toMutableList().apply {
                    addAll(insertAt.coerceIn(0, size), songs)
                }
            )
        }
    }

    // ---------- v3.2 Listen Together ----------

    /**
     * The current state for broadcast (host heartbeat or either
     * member's shared-control action): queue metadata + index +
     * play/pause intent + live ExoPlayer position. Track IDs/metadata
     * only — never stream URLs or credentials. The queue is windowed
     * to the relay's 200-track cap around the current track
     * ([SyncProtocol.windowed], v3.8 —
     * the old 500 cap still exceeded the relay and flapped the host
     * socket on a full-library queue); guests hold that window, which
     * is everything they need to stay in sync. Main thread only
     * (reads the player).
     */
    fun snapshotForSync(): SyncState {
        val queue = _state.value.queue
        val index = player.currentMediaItemIndex.coerceAtLeast(0)
        // Keep each track's original position: dropping an id-less
        // song must not shift the index onto the wrong track (the old
        // mapNotNull + index-start did exactly that).
        val tracks = ArrayList<SyncTrack>(queue.size)
        var currentTrackPos = 0
        queue.forEachIndexed { i, song ->
            val id = song.id ?: return@forEachIndexed
            if (i == index) currentTrackPos = tracks.size
            tracks += SyncTrack(
                id = id,
                title = song.title,
                artist = song.artist,
                album = song.album,
                coverArt = song.coverArt,
                durationSec = song.duration,
                radioStream = song.radioStream,
                radioArt = song.radioArt
            )
        }
        val windowed = SyncProtocol.windowed(
            SyncState(queue = tracks, index = currentTrackPos, playing = false, positionSec = 0.0)
        )
        return SyncState(
            queue = windowed.queue,
            index = windowed.index,
            // Intent, not isPlaying: during a buffering stall the host is
            // still "playing" and guests should keep playing too.
            playing = player.playWhenReady && player.playbackState != Player.STATE_ENDED,
            // Radio: no position to sync (live edge on both sides).
            positionSec = if (queue.getOrNull(index)?.isRadio == true) 0.0
                else player.currentPosition.coerceAtLeast(0) / 1000.0,
            // Session values from state, not the local player: a guest's
            // player runs shuffle/repeat OFF locally (host owns
            // advancement) while state carries the session's modes.
            shuffle = _state.value.shuffle,
            repeat = when (_state.value.repeat) {
                Player.REPEAT_MODE_ALL -> "all"
                Player.REPEAT_MODE_ONE -> "one"
                else -> "off"
            }
        )
    }

    fun currentPositionSec(): Double = player.currentPosition.coerceAtLeast(0) / 1000.0

    fun currentQueueIndex(): Int = player.currentMediaItemIndex

    fun isPlayerReady(): Boolean = player.playbackState == Player.STATE_READY

    /**
     * Guest side: drive ExoPlayer from the host's state. [songs] is the
     * host queue rebuilt as local Songs (streamed with this phone's own
     * login), [positionMs] the already-extrapolated target position.
     * Same queue = cheap path (index seek / drift seek / play-pause);
     * a different queue rebuilds the timeline at the target. Bypasses
     * the guest lock by design — this IS the host's control arriving.
     * Main thread only.
     */
    fun applyRemoteQueue(
        songs: List<Song>, index: Int, positionMs: Long, playing: Boolean,
        shuffle: Boolean? = null, repeat: String? = null,
        /** True when THIS device is the host applying a guest's action:
         *  its player really advances/loops. A guest's player must run
         *  shuffle/repeat OFF locally — applying the host's modes made
         *  the guest advance in its own shuffle order (or wrap its
         *  windowed queue at a different point) and then get yanked
         *  back by the heartbeat. Session modes live in state for the
         *  UI and for snapshotForSync. */
        localAdvancement: Boolean = true
    ) {
        suppressSyncEventsUntilMs = System.currentTimeMillis() + 1500
        val sessionShuffle = shuffle ?: _state.value.shuffle
        val sessionRepeat = when (repeat) {
            "all" -> Player.REPEAT_MODE_ALL
            "one" -> Player.REPEAT_MODE_ONE
            "off" -> Player.REPEAT_MODE_OFF
            else -> _state.value.repeat
        }
        if (localAdvancement) {
            player.shuffleModeEnabled = sessionShuffle
            player.repeatMode = sessionRepeat
        } else {
            player.shuffleModeEnabled = false
            player.repeatMode = Player.REPEAT_MODE_OFF
        }
        _state.update {
            it.copy(shuffle = sessionShuffle, repeat = sessionRepeat)
        }
        if (songs.isEmpty()) {
            // Host has nothing queued: hold still until they play
            // something instead of wandering off on our own queue.
            if (player.playWhenReady) player.pause()
            return
        }
        val safeIndex = index.coerceIn(0, songs.size - 1)
        val targetMs = positionMs.coerceAtLeast(0)
        val sameQueue = !player.currentTimeline.isEmpty &&
            player.currentTimeline.windowCount == songs.size &&
            _state.value.queue.map { it.id } == songs.map { it.id }
        val targetIsRadio = songs[safeIndex].isRadio
        if (sameQueue) {
            when {
                player.playbackState == Player.STATE_ENDED && playing -> {
                    player.seekTo(safeIndex, if (targetIsRadio) 0 else targetMs)
                    player.prepare()
                }
                safeIndex != player.currentMediaItemIndex ->
                    player.seekTo(safeIndex, if (targetIsRadio) 0 else targetMs)
                // Radio never drift-seeks; resume joins the live edge.
                !targetIsRadio &&
                    SyncMath.needsDriftSeek(currentPositionSec(), targetMs / 1000.0) ->
                    player.seekTo(targetMs)
            }
            if (playing && !player.playWhenReady) {
                ensureServiceRunning()
                recoverIfIdle()
                if (targetIsRadio) player.seekToDefaultPosition()
                player.play()
            } else if (!playing && player.playWhenReady) {
                player.pause()
            }
            _state.update {
                it.copy(
                    queueIndex = safeIndex,
                    currentSong = songs[safeIndex],
                    positionMs = targetMs,
                    durationMs = PlaybackRecovery.effectiveDurationMs(
                        player.duration, songs[safeIndex].durationMs
                    ),
                    queueSource = null
                )
            }
            return
        }
        registerSongs(songs)
        resetRecovery()
        ensureNetworkCallback()
        player.setMediaItems(
            songs.map { mediaItemFor(it) }, safeIndex,
            if (songs[safeIndex].isRadio) 0 else targetMs
        )
        player.prepare()
        if (playing) {
            ensureServiceRunning()
            player.play()
        }
        updateKeepWarm()
        _state.update {
            it.copy(
                queue = songs,
                queueIndex = safeIndex,
                currentSong = songs[safeIndex],
                positionMs = if (songs[safeIndex].isRadio) 0 else targetMs,
                durationMs = songs[safeIndex].durationMs,
                queueArtUrl = null,
                queueSource = null
            )
        }
        if (!songs[safeIndex].isRadio) {
            songs[safeIndex].id?.let { repo.settings.pushRecent(it) }
        }
        applyReplayGain(songs[safeIndex])
    }

    /** Guest drift watchdog seek (host state unchanged, local playhead
     *  wandered — e.g. a buffering stall). Bypasses the guest lock. */
    fun remoteSeekTo(positionMs: Long) {
        if (currentIsRadio()) return
        suppressSyncEventsUntilMs = System.currentTimeMillis() + 1500
        player.seekTo(positionMs.coerceAtLeast(0))
    }

    /** v4.1: drop the queue owner tag (Smart Radio exit). Playback
     *  itself is untouched — the queue just stops refilling. */
    /** v4.1: tag the current queue (Android Auto Smart Radio adoption,
     *  where Media3 sets the timeline directly, bypassing playQueue). */
    fun setQueueSource(tag: String?) {
        _state.update { it.copy(queueSource = tag) }
    }

    /**
     * Drop already-played tracks far behind the current one (Smart
     * Radio's endless queue otherwise grows without bound and its
     * played-set excludes the whole library forever). Keeps
     * [keepBehind] tracks for Previous. Main thread only.
     */
    fun pruneQueueBefore(keepBehind: Int = 40) {
        if (!playerCreated) return
        val index = player.currentMediaItemIndex
        val prune = index - keepBehind
        if (prune <= 0) return
        player.removeMediaItems(0, prune)
        _state.update { st ->
            st.copy(
                queue = st.queue.drop(prune),
                queueIndex = (st.queueIndex - prune).coerceAtLeast(0)
            )
        }
    }

    fun clearQueueSource() {
        if (_state.value.queueSource != null) {
            _state.update { it.copy(queueSource = null) }
        }
    }

    fun clearPlaybackError() {
        _state.update { it.copy(playbackError = null) }
    }

    /**
     * v2.9: after a playback error ExoPlayer sits in STATE_IDLE, where
     * play() alone is a no-op — the player looked stuck and the owner had to
     * reopen the app after a transient DNS failure (PLAY-004, Dec 14;
     * server logs showed the song streaming fine minutes later).
     * Re-preparing forces a fresh DNS lookup/connection, so tapping Play
     * always recovers in place. Returns true if it re-prepared.
     */
    fun recoverIfIdle(): Boolean {
        if (player.playbackState != Player.STATE_IDLE || player.mediaItemCount == 0) return false
        // Manual play = fresh start: full recovery budget restored.
        resetRecovery()
        _state.update { it.copy(playbackError = null) }
        val resumePos = player.currentPosition
        player.prepare()
        // Manual play after an error at the very end restarts the track
        // instead of seeking into the tail and ending instantly.
        val dur = currentDurationMs()
        if (resumePos > 3000 && !currentIsRadio() &&
            !(dur > 0 && resumePos >= dur - PlaybackRecovery.END_GUARD_MS)
        ) player.seekTo(resumePos)
        Log.w(TAG, "Recovered idle player with fresh prepare (resume ${resumePos}ms)")
        return true
    }

    /** v3.9: notification/car/headset resume of live radio must join
     *  the live edge, not replay the paused buffer. Called from
     *  MusicService.onPlayerCommandRequest before the default play. */
    fun prepareRadioResume() {
        if (currentIsRadio() && !player.isPlaying && player.mediaItemCount > 0) {
            runCatching { player.seekToDefaultPosition() }
        }
    }

    fun togglePlayPause() {
        if (blockedByGuestLock()) return
        if (player.isPlaying) player.pause() else {
            ensureServiceRunning()
            recoverIfIdle()
            // Radio resume rejoins the live edge instead of playing
            // back whatever buffered while paused.
            if (player.playbackState == Player.STATE_ENDED || currentIsRadio()) {
                player.seekToDefaultPosition()
            }
            player.play()
        }
    }

    fun next() {
        if (blockedByGuestLock()) return
        // Distinct next, ignoring repeat-one (see distinctNextIndex):
        // Next must always escape a looping song. Wraps when any repeat
        // mode is on; at the end with repeat off it stays put.
        val target = distinctNextIndex(wrap = player.repeatMode != Player.REPEAT_MODE_OFF)
        if (target >= 0) {
            player.seekTo(target, 0)
            if (recoverIfIdle()) player.play()
        }
    }

    fun previous() {
        if (blockedByGuestLock()) return
        if (!currentIsRadio() && player.currentPosition > 3000) {
            seekTo(0)
            return
        }
        val target = distinctPreviousIndex(wrap = player.repeatMode != Player.REPEAT_MODE_OFF)
        if (target >= 0) {
            player.seekTo(target, 0)
            if (recoverIfIdle()) player.play()
        } else if (!currentIsRadio()) seekTo(0)
    }

    fun seekTo(ms: Long) {
        if (blockedByGuestLock()) return
        if (currentIsRadio()) return // live radio has no seek
        player.seekTo(ms)
        _state.update { it.copy(positionMs = ms.coerceAtLeast(0)) }
    }

    /** v4.1 Smart Radio: a station plays in order, no repeat. */
    fun setShuffleRepeat(shuffle: Boolean, repeatOff: Boolean) {
        player.shuffleModeEnabled = shuffle
        if (repeatOff) player.repeatMode = Player.REPEAT_MODE_OFF
        _state.update {
            it.copy(
                shuffle = shuffle,
                repeat = if (repeatOff) Player.REPEAT_MODE_OFF else it.repeat
            )
        }
    }

    fun toggleShuffle() {
        if (blockedByGuestLock()) return
        val on = !_state.value.shuffle
        if (isGuestLocked) {
            // Shared control: change the session value and broadcast;
            // the local player stays shuffle-off (host advances).
            _state.update { it.copy(shuffle = on) }
            firePlaybackChanged()
            return
        }
        player.shuffleModeEnabled = on
        _state.update { it.copy(shuffle = on) }
    }

    fun cycleRepeat() {
        if (blockedByGuestLock()) return
        val next = when (_state.value.repeat) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        if (isGuestLocked) {
            _state.update { it.copy(repeat = next) }
            firePlaybackChanged()
            return
        }
        player.repeatMode = next
        _state.update { it.copy(repeat = next) }
    }

    /** Star/unstar the current song; returns the new starred state. */
    fun toggleStar(song: Song, onDone: (Boolean) -> Unit = {}) {
        if (song.isRadio) return
        val id = song.id ?: return
        scope.launch(Dispatchers.IO) {
            val result = if (song.isStarred) repo.unstar(id) else repo.star(id)
            if (result is ApiResult.Ok) {
                val starred = !song.isStarred
                _state.update { st ->
                    val updated = song.copy(starred = if (starred) "1" else null)
                    st.copy(
                        queue = st.queue.map { if (it.id == id) updated else it },
                        currentSong = if (st.currentSong?.id == id) updated else st.currentSong
                    )
                }
                onDone(starred)
            }
        }
    }

    /** "More like this": same artist's songs first, then same genre, shuffled.
     *  The pick logic lives in the repository (concurrent + capped album
     *  fetches); v2.2 walked every album of the artist sequentially here. */
    fun moreLikeThis(song: Song, onQueueReady: ((List<Song>) -> Unit)? = null) {
        if (blockedByGuestLock() || song.isRadio) return
        scope.launch(Dispatchers.IO) {
            val picks = repo.moreLikeThisPicks(song)
            val queue = (listOf(song) + picks).distinctBy { it.id }
            withContext(Dispatchers.Main) {
                playQueue(queue, 0)
                onQueueReady?.invoke(queue)
            }
        }
    }

    /**
     * ReplayGain volume balancing. Navidrome exposes OpenSubsonic
     * replayGain tags on songs whose files carry them; when the setting is
     * on and tags exist, scale the player volume by the album gain (track
     * gain as fallback), never boosting above 1.0 or past the peak. No
     * tags or setting off = full volume, exactly as before.
     */
    fun applyReplayGain(song: Song? = _state.value.currentSong) {
        val rg = song?.replayGain
        // v3.8: set the FACTOR, not player.volume directly — the
        // effective volume is user slider x this factor (VolumeMath),
        // so a track change or a Settings toggle can no longer reset
        // the owner's slider level to full. Setting off / no tags = 1.0,
        // exactly the pre-v3.8 behaviour at a 100% slider.
        replayGainFactor = if (!repo.settings.replayGain || rg == null) {
            1f
        } else {
            VolumeMath.replayGainFactor(
                gainDb = rg.albumGain ?: rg.trackGain,
                peak = rg.albumPeak ?: rg.trackPeak
            )
        }
        applyEffectiveVolume()
    }

    /** Called from the activity lifecycle: position polling (and the
     *  recompositions it causes) only runs while the UI is visible. */
    fun setUiVisible(visible: Boolean) {
        uiVisible = visible
        if (visible) {
            _state.update {
                it.copy(
                    positionMs = player.currentPosition.coerceAtLeast(0),
                    durationMs = currentDurationMs(),
                    isPlaying = player.isPlaying
                )
            }
            if (player.isPlaying) startPositionPolling()
        } else {
            stopPositionPolling()
        }
    }

    private fun startPositionPolling() {
        positionJob?.cancel()
        positionJob = scope.launch {
            while (true) {
                _state.update {
                    it.copy(
                        positionMs = player.currentPosition.coerceAtLeast(0),
                        durationMs = currentDurationMs(),
                        isPlaying = player.isPlaying
                    )
                }
                delay(500)
            }
        }
    }

    private fun stopPositionPolling() {
        positionJob?.cancel()
        positionJob = null
        _state.update {
            it.copy(
                positionMs = player.currentPosition.coerceAtLeast(0),
                durationMs = currentDurationMs()
            )
        }
    }
}


/**
 * v3.9: routes player data sources — Navidrome streams and local
 * files through the media cache (as before), external http(s)
 * streams (Free Radio stations) direct, uncached, so a live
 * broadcast can never replay stale cached bytes.
 */
private class RoutingDataSource(
    private val cacheFactory: androidx.media3.datasource.DataSource.Factory,
    private val directFactory: androidx.media3.datasource.DataSource.Factory,
    private val serverHost: () -> String?
) : androidx.media3.datasource.DataSource {
    private var delegate: androidx.media3.datasource.DataSource? = null
    private val listeners =
        mutableListOf<androidx.media3.datasource.TransferListener>()

    override fun addTransferListener(
        transferListener: androidx.media3.datasource.TransferListener
    ) {
        listeners += transferListener
        delegate?.addTransferListener(transferListener)
    }

    override fun open(dataSpec: androidx.media3.datasource.DataSpec): Long {
        val uri = dataSpec.uri
        val external = (uri.scheme == "http" || uri.scheme == "https") &&
            uri.host != null && uri.host != serverHost()
        val chosen = (if (external) directFactory else cacheFactory).createDataSource()
        listeners.forEach { chosen.addTransferListener(it) }
        delegate = chosen
        return chosen.open(dataSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        delegate?.read(buffer, offset, length)
            ?: androidx.media3.common.C.RESULT_END_OF_INPUT

    override fun getUri(): android.net.Uri? = delegate?.uri

    override fun getResponseHeaders(): Map<String, List<String>> =
        delegate?.responseHeaders ?: emptyMap()

    override fun close() {
        delegate?.close()
        delegate = null
    }
}
