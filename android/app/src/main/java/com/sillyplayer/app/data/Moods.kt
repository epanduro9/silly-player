package com.sillyplayer.app.data

import kotlin.random.Random

/**
 * v3.0 Moods (the owner's ask, Dec 14): big mood buttons in Android Auto —
 * tap one, get a queue that fits. Also on the phone Home screen.
 *
 * Honest matching, no fake precision: the server exposes genre for most
 * tracks, BPM only when the files carry tempo tags (OpenSubsonic), plus
 * duration / starred / play count. Scoring is therefore:
 *  - genre keywords (the main signal),
 *  - BPM band when present (bonus/penalty, never required),
 *  - small nudges from duration, starred, and play count.
 * If a library has no BPM tags at all, moods still work off genre —
 * they are "more of this flavour", not a measured audio analysis.
 */
enum class Mood(
    val id: String,
    val title: String,
    val subtitle: String,
    /** Tile gradient (ARGB longs so this file stays Android-free/testable). */
    val colorA: Long,
    val colorB: Long
) {
    ENERGETIC("energetic", "Energetic", "Fast and loud", 0xFFFF512F, 0xFFDD2476),
    CALM("calm", "Calm", "Slow down", 0xFF43CEA2, 0xFF185A9D),
    HAPPY("happy", "Happy", "Feel-good picks", 0xFFF7971E, 0xFFFFD200),
    MELANCHOLY("melancholy", "Melancholy", "Beautifully sad", 0xFF355C7D, 0xFF6C5B7B),
    FOCUS("focus", "Focus", "Lock in", 0xFF11998E, 0xFF38EF7D),
    WORKOUT("workout", "Workout", "Push harder", 0xFF232526, 0xFFFF416C),
    NIGHT_DRIVE("night_drive", "Night Drive", "Cruise mode", 0xFF0F2027, 0xFF8E2DE2),
    PARTY("party", "Party", "Turn it up", 0xFF8E2DE2, 0xFFFF6A00);

    companion object {
        fun byId(id: String): Mood? = entries.firstOrNull { it.id == id }
    }
}

object MoodMatcher {

    /** Genre keyword -> weight per mood. Matched as substrings of the
     *  lowercased genre tag, so "Indie Rock" hits "rock" and "indie". */
    private val GENRE_WEIGHTS: Map<Mood, List<Pair<String, Int>>> = mapOf(
        Mood.ENERGETIC to listOf(
            "punk" to 4, "metal" to 4, "hardcore" to 4, "rock" to 3,
            "dance" to 3, "edm" to 3, "electronic" to 2, "hip-hop" to 2,
            "hip hop" to 2, "rap" to 2, "drum and bass" to 4, "dnb" to 4,
            "house" to 2, "techno" to 3, "pop" to 1
        ),
        Mood.WORKOUT to listOf(
            "metal" to 4, "phonk" to 4, "hip-hop" to 3, "hip hop" to 3,
            "rap" to 3, "dance" to 3, "edm" to 3, "rock" to 3,
            "punk" to 3, "drum and bass" to 4, "trap" to 3, "techno" to 2
        ),
        Mood.PARTY to listOf(
            "dance" to 4, "pop" to 3, "hip-hop" to 3, "hip hop" to 3,
            "rap" to 2, "latin" to 3, "reggaeton" to 4, "funk" to 3,
            "disco" to 3, "house" to 3, "edm" to 3, "r&b" to 1, "soul" to 1
        ),
        Mood.HAPPY to listOf(
            "pop" to 3, "funk" to 3, "soul" to 2, "disco" to 3,
            "ska" to 3, "indie" to 1, "latin" to 2, "reggae" to 2,
            "dance" to 2, "j-pop" to 2, "k-pop" to 2
        ),
        Mood.CALM to listOf(
            "ambient" to 4, "lo-fi" to 4, "lofi" to 4, "jazz" to 3,
            "acoustic" to 3, "folk" to 2, "classical" to 3, "piano" to 3,
            "chill" to 4, "downtempo" to 4, "bossa" to 3, "singer" to 1,
            "dream" to 2, "new age" to 3
        ),
        Mood.FOCUS to listOf(
            "ambient" to 4, "lo-fi" to 4, "lofi" to 4, "classical" to 3,
            "jazz" to 3, "instrumental" to 4, "piano" to 3,
            "post-rock" to 3, "downtempo" to 3, "chill" to 2,
            "soundtrack" to 2, "score" to 2
        ),
        Mood.MELANCHOLY to listOf(
            "sad" to 4, "slowcore" to 4, "dream pop" to 3, "shoegaze" to 3,
            "indie" to 2, "folk" to 2, "acoustic" to 2, "emo" to 3,
            "singer" to 2, "alternative" to 1, "ambient" to 1
        ),
        Mood.NIGHT_DRIVE to listOf(
            "synthwave" to 5, "retrowave" to 5, "chillwave" to 4,
            "vaporwave" to 4, "darkwave" to 4, "synth" to 3,
            "electronic" to 2, "indie" to 1, "dream" to 2, "lo-fi" to 1,
            "lofi" to 1, "wave" to 2
        )
    )

    /** Preferred BPM band per mood (inclusive), when tempo tags exist. */
    private val BPM_BANDS: Map<Mood, IntRange> = mapOf(
        Mood.ENERGETIC to 120..200,
        Mood.WORKOUT to 125..200,
        Mood.PARTY to 105..145,
        Mood.HAPPY to 95..135,
        Mood.CALM to 40..95,
        Mood.FOCUS to 40..110,
        Mood.MELANCHOLY to 40..105,
        Mood.NIGHT_DRIVE to 85..130
    )

    fun score(mood: Mood, song: Song): Int {
        var s = 0
        val genre = song.genre?.lowercase().orEmpty()
        if (genre.isNotEmpty()) {
            for ((keyword, weight) in GENRE_WEIGHTS[mood].orEmpty()) {
                if (keyword in genre) s += weight
            }
        }
        val bpm = song.bpm
        if (bpm != null && bpm > 0) {
            val band = BPM_BANDS[mood]
            if (band != null) {
                s += when {
                    bpm in band -> 3
                    bpm < band.first - 25 || bpm > band.last + 25 -> -3
                    else -> -1
                }
            }
        }
        // Small nudges only — these must never outweigh genre/tempo.
        val duration = song.duration ?: 0
        when (mood) {
            Mood.CALM, Mood.FOCUS, Mood.MELANCHOLY ->
                if (duration >= 300) s += 1
            Mood.ENERGETIC, Mood.WORKOUT, Mood.PARTY ->
                if (duration in 60..240) s += 1
            else -> {}
        }
        if (song.isStarred) s += 1
        if ((song.playCount ?: 0) >= 5) s += 1
        return s
    }

    /**
     * A shuffled [count]-track queue for [mood]: best matches first by
     * score with randomness mixed in (so repeat taps differ), then —
     * only if the library has too few real matches — the least-bad
     * remainder, so the queue is never tiny. Deterministic given
     * [random], which is what the tests drive.
     */
    fun pickQueue(
        mood: Mood,
        songs: List<Song>,
        count: Int = 40,
        random: Random = Random.Default
    ): List<Song> {
        if (songs.isEmpty() || count <= 0) return emptyList()
        val scored = songs
            .distinctBy { it.id }
            .map { it to score(mood, it) }
        val matches = scored.filter { it.second > 0 }
        val pool = if (matches.size >= minOf(count, 10)) matches else scored
        return pool
            .map { (song, s) -> song to (s * 10 + random.nextInt(0, 25)) }
            .sortedByDescending { it.second }
            .take(count)
            .map { it.first }
            .shuffled(random)
    }
}
