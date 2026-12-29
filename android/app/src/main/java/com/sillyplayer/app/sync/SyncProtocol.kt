package com.sillyplayer.app.sync

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser

/**
 * Listen Together wire protocol (v3.2) — pure Kotlin + Gson, no Android
 * types, so the JSON shapes and the sync math can be exercised on a plain
 * JVM harness without a device.
 *
 * Relay: wss://<player-origin>/sync, JSON text messages (AppConfig).
 * The same protocol is spoken by the web player (the partner guests on iPhone);
 * this file is the Android side of that fixed contract. Track IDs and
 * display metadata only — Navidrome credentials never go through the relay.
 *
 * Client → server:
 *   {"type":"create","name":<username>[,"private":true]}
 *   {"type":"join","code":"ABC123","name":<username>}
 *   {"type":"rejoin","code":...,"hostToken":...,"name":...}
 *   {"type":"state","kind":"action"|"heartbeat","action":"skipped to …",
 *    "baseSeq":N,"state":{...}}                 (any member — shared control)
 *   {"type":"ping","t0":<client ms>}
 *   {"type":"list"}                             (lobby poll)
 *   {"type":"leave"}
 *
 * Server → client:
 *   {"type":"created","code","hostToken","role":"host","members":[...]}
 *   {"type":"joined","code","role":"guest","members":[...],
 *    "state":{...}|null,"serverTime":<ms>}
 *   {"type":"members","members":[...]}
 *   {"type":"state","state":{...},"serverTime":<ms>,"seq":N,
 *    "from":{"name","role"}[,"action":"skipped to …"]}
 *   {"type":"state-ack","seq":N}                (sender's assigned seq)
 *   {"type":"pong","t0":<echoed client ms>,"serverTime":<ms>}
 *   {"type":"sessions","sessions":[...]}        (lobby reply)
 *   {"type":"ended","reason":...}
 *   {"type":"error","message":...}
 *
 * State object:
 *   {"queue":[{"id","title","artist","album","coverArt","duration"}],
 *    "index":0,"playing":true,"positionSec":42.5,
 *    "shuffle":false,"repeat":"off"|"all"|"one"}
 *
 * Shared control (v3.6): any member may send state; the relay orders
 * actions with a monotonic seq (last action wins), drops heartbeats
 * whose baseSeq is behind, and acks the sender instead of echoing —
 * applying remote state never rebroadcasts. Host/guest remains only
 * for session ownership (host leaving ends it).
 */


/**
 * v3.8 host-flap fix. The relay caps a state message at 200 queue
 * tracks (MAX_QUEUE) and 256 KB on the wire (maxPayload) and
 * terminates the socket past either. A full-library queue (2287
 * tracks, ~328 KB of JSON) therefore killed the host's socket on
 * every broadcast: reconnect -> rejoin -> rebroadcast -> terminate,
 * until the relay's rejoin rate limit kicked the host out for good
 * (web host, Dec 24; guest was stable because guests don't
 * broadcast). Android capped at 500 — still over the relay's 200.
 * Every state this build sends (and every state it accepts) is now
 * windowed to at most [MAX_SYNC_QUEUE] tracks around the current
 * index, and [SyncProtocol.encodeState] additionally shrinks the
 * window until the encoded payload fits [MAX_SYNC_PAYLOAD_BYTES],
 * so no queue — however long its titles — can flap the socket.
 */
const val MAX_SYNC_QUEUE = 200

/** Hard ceiling for one encoded state message, safely under the
 *  relay's 256 KB maxPayload. */
const val MAX_SYNC_PAYLOAD_BYTES = 240 * 1024

/** One track in a synced queue. [durationSec] mirrors Subsonic's seconds. */
data class SyncTrack(
    val id: String,
    val title: String?,
    val artist: String?,
    val album: String?,
    val coverArt: String?,
    val durationSec: Int?,
    /** v3.9 Free Radio: public live stream + station art, id
     *  "radio:<stationId>", duration 0. Guests stream the same live
     *  broadcast; there is no position to sync. */
    val radioStream: String? = null,
    val radioArt: String? = null
) {
    val isRadio: Boolean
        get() = !radioStream.isNullOrBlank() || id.startsWith("radio:")
}

/** The host's playback state, as broadcast to guests. */
data class SyncState(
    val queue: List<SyncTrack>,
    val index: Int,
    val playing: Boolean,
    val positionSec: Double,
    val shuffle: Boolean? = null,
    val repeat: String? = null // "off" | "all" | "one"
)

data class SyncMember(
    val name: String,
    val role: String // "host" | "guest"
) {
    val isHost: Boolean get() = role == "host"
}

/** One row of the session lobby (public sessions only; private sessions
 *  are code-only and never listed). */
data class LobbySession(
    val code: String,
    val host: String,
    val members: List<String>,
    val nowPlayingTitle: String?,
    val nowPlayingArtist: String?,
    val playing: Boolean,
    val private: Boolean
)

/** A decoded server → client message. Unknown types decode to [Unknown]
 *  and are ignored, so the relay can grow without breaking this build. */
sealed interface SyncMessage {
    data class Created(
        val code: String,
        val hostToken: String?,
        val members: List<SyncMember>,
        /** Relay echoes the session privacy; null on older relays. */
        val private: Boolean? = null,
        /** Present on a rejoin ack: the relay answers `rejoin` with a
         *  `created` carrying the latest state + serverTime. */
        val state: SyncState? = null,
        val serverTimeMs: Long? = null,
        val seq: Long? = null
    ) : SyncMessage

    data class Joined(
        val code: String,
        val members: List<SyncMember>,
        val state: SyncState?,
        val serverTimeMs: Long?,
        val seq: Long? = null
    ) : SyncMessage

    data class Members(val members: List<SyncMember>) : SyncMessage

    data class State(
        val state: SyncState,
        val serverTimeMs: Long?,
        val seq: Long? = null,
        val fromName: String? = null,
        val action: String? = null
    ) : SyncMessage

    data class StateAck(val seq: Long) : SyncMessage

    data class Pong(val t0Ms: Long, val serverTimeMs: Long) : SyncMessage

    data class Sessions(val sessions: List<LobbySession>) : SyncMessage

    data class Ended(val reason: String?) : SyncMessage

    data class Error(val message: String) : SyncMessage

    data class Unknown(val type: String?) : SyncMessage
}

object SyncProtocol {

    // ---------- client → server encoders ----------

    fun encodeCreate(name: String, private: Boolean): String {
        val o = JsonObject()
        o.addProperty("type", "create")
        o.addProperty("name", name)
        // Public/listed is the default; only send the flag when private,
        // so older relays that don't know it still see a plain create.
        if (private) o.addProperty("private", true)
        return o.toString()
    }

    fun encodeJoin(code: String, name: String): String {
        val o = JsonObject()
        o.addProperty("type", "join")
        o.addProperty("code", code)
        o.addProperty("name", name)
        return o.toString()
    }

    fun encodeRejoin(code: String, hostToken: String, name: String): String {
        val o = JsonObject()
        o.addProperty("type", "rejoin")
        o.addProperty("code", code)
        o.addProperty("hostToken", hostToken)
        o.addProperty("name", name)
        return o.toString()
    }

    /**
     * Window [state]'s queue to at most [maxQueue] tracks around the
     * current index (up to 50 before it, the rest after — enough
     * history for Previous, most of the window for what's coming),
     * adjusting the index to match. Pure; harness-tested. A queue
     * already within the cap is returned with only its index coerced
     * into range, so small queues are byte-identical to before.
     */
    fun windowed(state: SyncState, maxQueue: Int = MAX_SYNC_QUEUE): SyncState {
        val size = state.queue.size
        if (size == 0) return state.copy(index = 0)
        val index = state.index.coerceIn(0, size - 1)
        if (size <= maxQueue) {
            return if (index == state.index) state else state.copy(index = index)
        }
        // History share scales with the window: 50 of 200 normally,
        // but the payload-shrink path windows far below that, where
        // a fixed 50-before would push the current track out of its
        // own window (caught by the v3.8 harness).
        val before = minOf(50, maxQueue / 4)
        val start = (index - before).coerceIn(0, size - maxQueue)
        return state.copy(
            queue = state.queue.subList(start, start + maxQueue),
            index = index - start
        )
    }

    fun encodeState(
        state: SyncState,
        kind: String = "action",
        action: String? = null,
        baseSeq: Long = 0
    ): String {
        // Defense in depth (v3.8): window to the relay's queue cap,
        // then keep halving the window until the payload fits under
        // the relay's byte cap. 200 tracks of ordinary metadata are
        // ~30 KB, so the shrink loop only fires for pathological
        // titles/albums — but when it fires, the alternative is the
        // relay terminating the socket and the host flapping.
        var maxQueue = MAX_SYNC_QUEUE
        while (true) {
            val o = JsonObject()
            o.addProperty("type", "state")
            o.addProperty("kind", kind)
            action?.let { o.addProperty("action", it) }
            o.addProperty("baseSeq", baseSeq)
            o.add("state", stateToJson(windowed(state, maxQueue)))
            val text = o.toString()
            if (text.toByteArray(Charsets.UTF_8).size <= MAX_SYNC_PAYLOAD_BYTES ||
                maxQueue <= 1
            ) {
                return text
            }
            maxQueue = maxOf(1, maxQueue / 2)
        }
    }

    fun encodePing(t0Ms: Long): String {
        val o = JsonObject()
        o.addProperty("type", "ping")
        o.addProperty("t0", t0Ms)
        return o.toString()
    }

    fun encodeList(): String = """{"type":"list"}"""

    fun encodeLeave(): String = """{"type":"leave"}"""

    fun stateToJson(state: SyncState): JsonObject {
        val queue = JsonArray()
        for (t in state.queue) {
            val item = JsonObject()
            item.addProperty("id", t.id)
            t.title?.let { item.addProperty("title", it) }
            t.artist?.let { item.addProperty("artist", it) }
            t.album?.let { item.addProperty("album", it) }
            t.coverArt?.let { item.addProperty("coverArt", it) }
            t.durationSec?.let { item.addProperty("duration", it) }
            t.radioStream?.let { item.addProperty("radioStream", it) }
            t.radioArt?.let { item.addProperty("radioArt", it) }
            queue.add(item)
        }
        val o = JsonObject()
        o.add("queue", queue)
        o.addProperty("index", state.index)
        o.addProperty("playing", state.playing)
        o.addProperty("positionSec", state.positionSec)
        state.shuffle?.let { o.addProperty("shuffle", it) }
        state.repeat?.let { o.addProperty("repeat", it) }
        return o
    }

    // ---------- server → client decoder (tolerant) ----------

    /**
     * Parses one server message. Returns null only for text that is not a
     * JSON object at all; missing/extra fields never throw — a relay tweak
     * must not crash a listening session.
     */
    fun decode(text: String): SyncMessage? {
        val root = runCatching { JsonParser.parseString(text) }.getOrNull()
            ?.takeIf { it.isJsonObject }?.asJsonObject ?: return null
        return when (val type = root.str("type")) {
            "created" -> SyncMessage.Created(
                code = root.str("code") ?: "",
                hostToken = root.str("hostToken"),
                members = parseMembers(root),
                private = root.bool("private"),
                state = root.obj("state")?.let { parseState(it) },
                serverTimeMs = root.long("serverTime")
                    ?: root.obj("state")?.long("serverTime"),
                seq = root.long("seq")
            )
            "joined" -> SyncMessage.Joined(
                code = root.str("code") ?: "",
                members = parseMembers(root),
                state = root.obj("state")?.let { parseState(it) },
                // serverTime is top-level AND embedded as state.serverTime.
                serverTimeMs = root.long("serverTime")
                    ?: root.obj("state")?.long("serverTime"),
                seq = root.long("seq")
            )
            "members" -> SyncMessage.Members(parseMembers(root))
            "state" -> {
                val state = root.obj("state")?.let { parseState(it) }
                if (state == null) SyncMessage.Unknown(type)
                else SyncMessage.State(
                    state,
                    root.long("serverTime") ?: root.obj("state")?.long("serverTime"),
                    seq = root.long("seq"),
                    fromName = root.obj("from")?.str("name"),
                    action = root.str("action")
                )
            }
            "state-ack" -> root.long("seq")?.let { SyncMessage.StateAck(it) }
                ?: SyncMessage.Unknown(type)
            "pong" -> {
                val t0 = root.long("t0")
                val serverTime = root.long("serverTime")
                if (t0 == null || serverTime == null) SyncMessage.Unknown(type)
                else SyncMessage.Pong(t0, serverTime)
            }
            "sessions" -> SyncMessage.Sessions(parseSessions(root))
            "ended" -> SyncMessage.Ended(root.str("reason"))
            "error" -> SyncMessage.Error(root.str("message") ?: "The session server reported an error.")
            else -> SyncMessage.Unknown(type)
        }
    }

    fun parseState(o: JsonObject): SyncState {
        val queue = mutableListOf<SyncTrack>()
        o.arr("queue")?.forEach { el ->
            if (!el.isJsonObject) return@forEach
            val item = el.asJsonObject
            val id = item.str("id") ?: return@forEach // an id-less track cannot stream; skip it
            queue += SyncTrack(
                id = id,
                title = item.str("title"),
                artist = item.str("artist"),
                album = item.str("album"),
                coverArt = item.str("coverArt"),
                durationSec = item.int("duration"),
                radioStream = item.str("radioStream"),
                radioArt = item.str("radioArt")
            )
        }
        // Window on the way in too (v3.8): a peer on an older build
        // can still hand us a full-library queue, and holding it
        // means our next shared-control action rebroadcasts it and
        // flaps OUR socket the same way.
        return windowed(
            SyncState(
                queue = queue,
                index = o.int("index") ?: 0,
                playing = o.bool("playing") ?: false,
                positionSec = o.double("positionSec") ?: 0.0,
                shuffle = o.bool("shuffle"),
                repeat = o.str("repeat")?.takeIf { it == "off" || it == "all" || it == "one" }
            )
        )
    }

    private fun parseMembers(root: JsonObject): List<SyncMember> {
        val out = mutableListOf<SyncMember>()
        root.arr("members")?.forEach { el ->
            when {
                el.isJsonObject -> {
                    val m = el.asJsonObject
                    val name = m.str("name") ?: return@forEach
                    out += SyncMember(name, m.str("role") ?: "guest")
                }
                // Tolerate a plain-names array (the lobby shape) here too.
                el.isJsonPrimitive && el.asJsonPrimitive.isString ->
                    out += SyncMember(el.asString, "guest")
            }
        }
        return out
    }

    private fun parseSessions(root: JsonObject): List<LobbySession> {
        val out = mutableListOf<LobbySession>()
        root.arr("sessions")?.forEach { el ->
            if (!el.isJsonObject) return@forEach
            val s = el.asJsonObject
            val code = s.str("code") ?: return@forEach
            val members = mutableListOf<String>()
            s.arr("members")?.forEach { m ->
                when {
                    m.isJsonPrimitive && m.asJsonPrimitive.isString -> members += m.asString
                    m.isJsonObject -> m.asJsonObject.str("name")?.let { members += it }
                }
            }
            val now = s.obj("nowPlaying")
            out += LobbySession(
                code = code,
                host = s.str("host") ?: members.firstOrNull() ?: "Unknown host",
                members = members,
                nowPlayingTitle = now?.str("title"),
                nowPlayingArtist = now?.str("artist"),
                playing = s.bool("playing") ?: false,
                private = s.bool("private") ?: false
            )
        }
        return out
    }

    // ---------- tolerant field readers ----------

    private fun JsonObject.str(key: String): String? =
        get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString

    private fun JsonObject.long(key: String): Long? =
        runCatching { get(key)?.takeIf { it.isJsonPrimitive }?.asLong }.getOrNull()

    private fun JsonObject.int(key: String): Int? =
        runCatching { get(key)?.takeIf { it.isJsonPrimitive }?.asInt }.getOrNull()

    private fun JsonObject.double(key: String): Double? =
        runCatching { get(key)?.takeIf { it.isJsonPrimitive }?.asDouble }.getOrNull()

    private fun JsonObject.bool(key: String): Boolean? =
        runCatching {
            get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isBoolean }?.asBoolean
        }.getOrNull()

    private fun JsonObject.obj(key: String): JsonObject? =
        get(key)?.takeIf { it.isJsonObject }?.asJsonObject

    private fun JsonObject.arr(key: String): JsonArray? =
        get(key)?.takeIf { it.isJsonArray }?.asJsonArray
}

/**
 * Clock-offset + drift math (fixed by the protocol spec):
 * offset = serverTime - (t0 + t1) / 2 from ping/pong, keeping the
 * lowest-RTT sample; guest target = positionSec + elapsed server time
 * while playing; seek when more than [DRIFT_THRESHOLD_SEC] off.
 */
object SyncMath {
    const val DRIFT_THRESHOLD_SEC = 1.5

    /** One ping/pong sample: round-trip time and the clock offset it
     *  implies (server clock minus client clock, ms). */
    data class OffsetSample(val rttMs: Long, val offsetMs: Long, val atMs: Long)

    fun offsetSample(t0Ms: Long, serverTimeMs: Long, t1Ms: Long): OffsetSample =
        OffsetSample(
            rttMs = (t1Ms - t0Ms).coerceAtLeast(0),
            offsetMs = serverTimeMs - (t0Ms + t1Ms) / 2,
            atMs = t1Ms
        )

    /**
     * Keeps the lowest-RTT sample (least queuing delay = truest offset).
     * A sample older than [maxAgeMs] is replaced even by a slower one, so
     * a clock change or a network switch cannot pin a stale offset for
     * the whole session.
     */
    fun betterSample(
        current: OffsetSample?,
        candidate: OffsetSample,
        maxAgeMs: Long = 60_000L
    ): OffsetSample = when {
        current == null -> candidate
        candidate.rttMs <= current.rttMs -> candidate
        candidate.atMs - current.atMs > maxAgeMs -> candidate
        else -> current
    }

    /**
     * Where the host's playhead is *now*, in seconds into the track:
     * the broadcast position plus the server-clock time elapsed since the
     * broadcast, while playing. [serverTimeMs] is when the relay stamped
     * the state; [offsetMs] converts the guest's clock to server time.
     * Without a server stamp (or before the first pong) the raw position
     * is the best available answer.
     */
    fun targetPositionSec(
        state: SyncState,
        serverTimeMs: Long?,
        offsetMs: Long?,
        nowMs: Long
    ): Double {
        if (!state.playing || serverTimeMs == null || offsetMs == null) {
            return state.positionSec.coerceAtLeast(0.0)
        }
        val elapsedSec = ((nowMs + offsetMs) - serverTimeMs) / 1000.0
        return (state.positionSec + elapsedSec).coerceAtLeast(0.0)
    }

    /** True when the guest playhead is far enough from the target to be
     *  worth a seek (small gaps are left alone — seeking audibly stutters
     *  and the next heartbeat re-checks). */
    fun needsDriftSeek(currentSec: Double, targetSec: Double): Boolean =
        kotlin.math.abs(currentSec - targetSec) > DRIFT_THRESHOLD_SEC
}
