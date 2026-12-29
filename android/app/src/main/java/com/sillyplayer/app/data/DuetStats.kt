package com.sillyplayer.app.data

import com.google.gson.JsonArray
import com.google.gson.JsonObject

/**
 * v4.1 Duet Stats: pure models + parsing for the shared-backend
 * contract (relay implements the server side):
 *
 *   GET  /shared/v1/duet/stats
 *     {enabled, username,
 *      pairs:[{users:[a,b], other, secondsTogether, sessions,
 *              lastTogetherAt,
 *              topTracks:[{id,title,artist,seconds,plays}],
 *              actions:{<username>:{queue,playNext,skip,pick,play,pause,seek}}}],
 *      groups:[{users,secondsTogether,sessions,lastTogetherAt,topTracks,actions}],
 *      totals:{secondsTogether,sessions}}
 *   PUT  /shared/v1/duet/settings {enabled} -> {enabled}
 *   POST /shared/v1/duet/heartbeat {sessionCode,members,playing,track|null}
 *     -> {ok,enabled,creditedSeconds}
 *   POST /shared/v1/duet/action {sessionCode,members,action,track?}
 *     -> {ok,enabled}   action: queue|play_next|skip|pick|play|pause|seek
 *
 * Parsing is tolerant (missing fields never throw) like SharedModels.
 * No Android types: the harness drives this with contract fixtures.
 */

/** One person's steering counts inside a pair/group. */
data class DuetActions(
    val queue: Int = 0,
    val playNext: Int = 0,
    val skip: Int = 0,
    val pick: Int = 0,
    val play: Int = 0,
    val pause: Int = 0,
    val seek: Int = 0
) {
    val total: Int get() = queue + playNext + skip + pick + play + pause + seek
    /** Queue + play-next combined: "who queues the music". */
    val queues: Int get() = queue + playNext
}

data class DuetTopTrack(
    val id: String?,
    val title: String?,
    val artist: String?,
    val seconds: Long,
    val plays: Int
) {
    val displayTitle: String get() = title?.takeIf { it.isNotBlank() } ?: "Unknown title"
    val displayArtist: String get() = artist?.takeIf { it.isNotBlank() } ?: "Unknown artist"
}

data class DuetPair(
    val users: List<String>,
    /** The other person (not the signed-in user), when the server says. */
    val other: String?,
    val secondsTogether: Long,
    val sessions: Int,
    val lastTogetherAt: String?,
    val topTracks: List<DuetTopTrack>,
    val actions: Map<String, DuetActions>
)

data class DuetGroup(
    val users: List<String>,
    val secondsTogether: Long,
    val sessions: Int,
    val lastTogetherAt: String?,
    val topTracks: List<DuetTopTrack>,
    val actions: Map<String, DuetActions>
)

data class DuetTotals(val secondsTogether: Long = 0L, val sessions: Int = 0)

data class DuetStats(
    val enabled: Boolean = true,
    val username: String? = null,
    val pairs: List<DuetPair> = emptyList(),
    val groups: List<DuetGroup> = emptyList(),
    val totals: DuetTotals = DuetTotals()
) {
    val isEmpty: Boolean get() = pairs.isEmpty() && groups.isEmpty()
}

/** Wire names for POST /duet/action. */
object DuetAction {
    const val QUEUE = "queue"
    const val PLAY_NEXT = "play_next"
    const val SKIP = "skip"
    const val PICK = "pick"
    const val PLAY = "play"
    const val PAUSE = "pause"
    const val SEEK = "seek"
    val ALL = setOf(QUEUE, PLAY_NEXT, SKIP, PICK, PLAY, PAUSE, SEEK)
}

object DuetParse {

    private fun JsonObject.str(key: String): String? =
        get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString

    private fun JsonObject.long(key: String): Long? =
        runCatching { get(key)?.takeIf { it.isJsonPrimitive }?.asLong }.getOrNull()

    private fun JsonObject.int(key: String): Int? =
        runCatching { get(key)?.takeIf { it.isJsonPrimitive }?.asInt }.getOrNull()

    private fun JsonObject.bool(key: String): Boolean? =
        runCatching { get(key)?.takeIf { it.isJsonPrimitive }?.asBoolean }.getOrNull()

    private fun JsonObject.arr(key: String): JsonArray? =
        get(key)?.takeIf { it.isJsonArray }?.asJsonArray

    private fun JsonObject.obj(key: String): JsonObject? =
        get(key)?.takeIf { it.isJsonObject }?.asJsonObject

    private fun strings(arr: JsonArray?): List<String> =
        arr?.mapNotNull {
            it.takeIf { e -> e.isJsonPrimitive && e.asJsonPrimitive.isString }?.asString
        } ?: emptyList()

    fun topTracks(arr: JsonArray?): List<DuetTopTrack> =
        arr?.mapNotNull { el ->
            if (!el.isJsonObject) return@mapNotNull null
            val o = el.asJsonObject
            DuetTopTrack(
                id = o.str("id"),
                title = o.str("title"),
                artist = o.str("artist"),
                seconds = (o.long("seconds") ?: 0L).coerceAtLeast(0L),
                plays = (o.int("plays") ?: 0).coerceAtLeast(0)
            )
        } ?: emptyList()

    fun actions(obj: JsonObject?): Map<String, DuetActions> {
        if (obj == null) return emptyMap()
        val out = LinkedHashMap<String, DuetActions>()
        for ((user, el) in obj.entrySet()) {
            if (!el.isJsonObject) continue
            val o = el.asJsonObject
            out[user] = DuetActions(
                queue = (o.int("queue") ?: 0).coerceAtLeast(0),
                // Contract key is playNext; tolerate play_next too.
                playNext = (o.int("playNext") ?: o.int("play_next") ?: 0).coerceAtLeast(0),
                skip = (o.int("skip") ?: 0).coerceAtLeast(0),
                pick = (o.int("pick") ?: 0).coerceAtLeast(0),
                play = (o.int("play") ?: 0).coerceAtLeast(0),
                pause = (o.int("pause") ?: 0).coerceAtLeast(0),
                seek = (o.int("seek") ?: 0).coerceAtLeast(0)
            )
        }
        return out
    }

    fun stats(root: JsonObject): DuetStats {
        val pairs = root.arr("pairs")?.mapNotNull { el ->
            if (!el.isJsonObject) return@mapNotNull null
            val o = el.asJsonObject
            DuetPair(
                users = strings(o.arr("users")),
                other = o.str("other"),
                secondsTogether = (o.long("secondsTogether") ?: 0L).coerceAtLeast(0L),
                sessions = (o.int("sessions") ?: 0).coerceAtLeast(0),
                lastTogetherAt = o.str("lastTogetherAt"),
                topTracks = topTracks(o.arr("topTracks")),
                actions = actions(o.obj("actions"))
            )
        } ?: emptyList()
        val groups = root.arr("groups")?.mapNotNull { el ->
            if (!el.isJsonObject) return@mapNotNull null
            val o = el.asJsonObject
            DuetGroup(
                users = strings(o.arr("users")),
                secondsTogether = (o.long("secondsTogether") ?: 0L).coerceAtLeast(0L),
                sessions = (o.int("sessions") ?: 0).coerceAtLeast(0),
                lastTogetherAt = o.str("lastTogetherAt"),
                topTracks = topTracks(o.arr("topTracks")),
                actions = actions(o.obj("actions"))
            )
        } ?: emptyList()
        val totalsObj = root.obj("totals")
        return DuetStats(
            enabled = root.bool("enabled") ?: true,
            username = root.str("username"),
            pairs = pairs.sortedByDescending { it.secondsTogether },
            groups = groups.sortedByDescending { it.secondsTogether },
            totals = DuetTotals(
                secondsTogether = (totalsObj?.long("secondsTogether") ?: 0L).coerceAtLeast(0L),
                sessions = (totalsObj?.int("sessions") ?: 0).coerceAtLeast(0)
            )
        )
    }

    /** {enabled} from PUT settings / heartbeat / action replies. */
    fun enabled(root: JsonObject): Boolean? = root.bool("enabled")

    fun creditedSeconds(root: JsonObject): Long =
        (root.long("creditedSeconds") ?: 0L).coerceAtLeast(0L)
}

/** Plain-words formatting for the Duet UI (pure, harness-tested). */
object DuetFormat {

    /** "12.5 hrs together" / "45 min together" / "under a minute". */
    fun together(seconds: Long): String = when {
        seconds < 60 -> "under a minute together"
        seconds < 3600 -> "${seconds / 60} min together"
        else -> {
            val hrs = seconds / 3600.0
            val text = if (hrs >= 100) "%.0f".format(hrs) else "%.1f".format(hrs)
            "$text hrs together"
        }
    }

    /** Compact duration for a top track: "3.2 hrs" / "18 min". */
    fun duration(seconds: Long): String = when {
        seconds < 60 -> "${seconds}s"
        seconds < 3600 -> "${seconds / 60} min"
        else -> "%.1f hrs".format(seconds / 3600.0)
    }

    fun sessions(count: Int): String =
        if (count == 1) "1 session" else "$count sessions"

    /**
     * "Edwin queues most (12) · Jelly skips most (5)" style summary.
     * Ties and all-zero maps produce no claim for that verb.
     */
    fun whoDoesWhat(actions: Map<String, DuetActions>): List<String> {
        if (actions.isEmpty()) return emptyList()
        val lines = mutableListOf<String>()
        fun leader(label: String, pick: (DuetActions) -> Int) {
            val ranked = actions.entries
                .map { it.key to pick(it.value) }
                .filter { it.second > 0 }
                .sortedByDescending { it.second }
            if (ranked.isEmpty()) return
            val top = ranked.first()
            val tied = ranked.count { it.second == top.second } > 1
            lines += if (tied) {
                "Tied for $label (${top.second} each)"
            } else {
                "${top.first} $label most (${top.second})"
            }
        }
        leader("queues") { it.queues }
        leader("skips") { it.skip }
        leader("picks songs") { it.pick }
        leader("presses play") { it.play }
        leader("pauses") { it.pause }
        return lines
    }
}
