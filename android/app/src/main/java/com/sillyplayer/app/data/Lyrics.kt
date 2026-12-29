package com.sillyplayer.app.data

/**
 * v4.1 karaoke lyrics: pure parsing + line lookup (no Android types).
 *
 * Sources, in the order the repository tries them:
 *  1. OpenSubsonic getLyricsBySongId — structuredLyrics, possibly
 *     synced (each line carries a start time in ms).
 *  2. Classic Subsonic getLyrics (artist + title) — one plain-text
 *     blob, which may itself be LRC-formatted with [mm:ss.xx] stamps.
 *
 * Both land here as [LyricsResult]: lines with optional start times.
 * [LyricsResult.synced] is true only when at least two lines carry
 * timestamps (one stamp is not a karaoke track). Unsynced lyrics are
 * still shown big and readable; they just don't highlight or seek.
 */
data class LyricLine(
    /** Start time in ms, or null for unsynced lyrics. */
    val startMs: Long?,
    val text: String
)

data class LyricsResult(
    val lines: List<LyricLine>,
    /** Where they came from: "synced" / "plain" (for honest UI copy). */
    val source: String
) {
    val synced: Boolean get() = lines.count { it.startMs != null } >= 2
    val isEmpty: Boolean get() = lines.all { it.text.isBlank() }
}

object LyricsParser {

    private val LRC_TAG = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
    private val LRC_META = Regex("""\[(ti|ar|al|by|offset|length|re|ve):([^\]]*)]""", RegexOption.IGNORE_CASE)

    /**
     * Structured (OpenSubsonic) lines. [syncedFlag] is the server's
     * claim; start times are trusted only when the flag is set or at
     * least two lines actually carry one — some servers send start=0
     * on every unsynced line, which would pin the highlight to the
     * last line forever.
     */
    fun fromStructured(
        raw: List<Pair<Long?, String>>,
        syncedFlag: Boolean?
    ): LyricsResult? {
        val cleaned = raw.map { (start, text) -> start to text.trim() }
            .filter { it.second.isNotEmpty() }
        if (cleaned.isEmpty()) return null
        val timed = cleaned.count { (it.first ?: 0L) > 0L }
        val trustTimes = syncedFlag == true || timed >= 2
        val lines = cleaned.map { (start, text) ->
            LyricLine(if (trustTimes) start?.coerceAtLeast(0L) else null, text)
        }.sortedWith(compareBy(nullsLast()) { it.startMs })
        return LyricsResult(lines, if (lines.count { it.startMs != null } >= 2) "synced" else "plain")
    }

    /** Classic plain-text lyrics; LRC stamps inside are honoured. */
    fun fromPlainText(text: String?): LyricsResult? {
        if (text.isNullOrBlank()) return null
        parseLrc(text)?.let { return it }
        val lines = mutableListOf<LyricLine>()
        var lastBlank = true // swallow leading blanks
        for (rawLine in text.lines()) {
            val line = rawLine.trim()
            if (line.isEmpty()) {
                if (!lastBlank) lines += LyricLine(null, "")
                lastBlank = true
            } else {
                lines += LyricLine(null, line)
                lastBlank = false
            }
        }
        while (lines.lastOrNull()?.text?.isEmpty() == true) lines.removeAt(lines.lastIndex)
        if (lines.none { it.text.isNotBlank() }) return null
        return LyricsResult(lines, "plain")
    }

    /**
     * LRC: "[01:23.45]line", several stamps may share one line (a
     * repeated chorus), [offset:+250] shifts everything. Returns
     * null when fewer than two stamped lines exist, so plain text
     * with a stray bracket falls through to the plain path.
     */
    fun parseLrc(text: String): LyricsResult? {
        var offsetMs = 0L
        val out = mutableListOf<LyricLine>()
        for (rawLine in text.lines()) {
            LRC_META.findAll(rawLine).forEach { m ->
                if (m.groupValues[1].equals("offset", ignoreCase = true)) {
                    offsetMs = m.groupValues[2].trim().toLongOrNull() ?: 0L
                }
            }
            val stamps = LRC_TAG.findAll(rawLine).toList()
            if (stamps.isEmpty()) continue
            val lyric = rawLine.replace(LRC_TAG, "").replace(LRC_META, "").trim()
            if (lyric.isEmpty()) continue
            for (stamp in stamps) {
                val min = stamp.groupValues[1].toLongOrNull() ?: continue
                val sec = stamp.groupValues[2].toLongOrNull() ?: continue
                val fracRaw = stamp.groupValues[3]
                val fracMs = when (fracRaw.length) {
                    0 -> 0L
                    1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                    2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                    else -> fracRaw.take(3).toLongOrNull() ?: 0L
                }
                out += LyricLine((min * 60_000L + sec * 1000L + fracMs + offsetMs).coerceAtLeast(0L), lyric)
            }
        }
        if (out.size < 2) return null
        val lines = out.sortedBy { it.startMs ?: 0L }
            .distinctBy { (it.startMs ?: -1L) to it.text }
        return LyricsResult(lines, "synced")
    }

    /**
     * Index of the line being sung at [positionMs]: the last line
     * whose start is <= position, or -1 before the first line (intro).
     * Binary search; untimed lines never match.
     */
    fun currentIndex(lines: List<LyricLine>, positionMs: Long): Int {
        var lo = 0
        var hi = lines.size - 1
        var found = -1
        while (lo <= hi) {
            val mid = (lo + hi) / 2
            val start = lines[mid].startMs
            if (start == null || start > positionMs) {
                hi = mid - 1
            } else {
                found = mid
                lo = mid + 1
            }
        }
        return found
    }

    /** How far through the current line we are, 0..1 (for the glow). */
    fun lineProgress(lines: List<LyricLine>, index: Int, positionMs: Long): Float {
        if (index < 0 || index >= lines.size) return 0f
        val start = lines[index].startMs ?: return 0f
        val next = lines.getOrNull(index + 1)?.startMs ?: (start + 4_000L)
        if (next <= start) return 1f
        return ((positionMs - start).toFloat() / (next - start).toFloat()).coerceIn(0f, 1f)
    }
}
