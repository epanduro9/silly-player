package com.sillyplayer.app.data

import kotlin.math.abs
import kotlin.math.min
import kotlin.random.Random

/**
 * v4.1 Smart Radio matching: pure scoring over the owner's own library
 * (no Android types, harness-tested). Same honest-signals philosophy
 * as Moods — genre, BPM when tagged, artist, starred, play count,
 * duration — plus the owner's thumbs up/down steering, persisted in
 * SettingsStore and fed in here as a songId -> +1/-1 map.
 *
 * A "seed" is what the station is built around: one song, one artist,
 * or nothing (Home tile: a favourites-leaning mix). Refills re-seed
 * from the track that just played so the station drifts naturally,
 * while the original seed stays as an anchor at half weight so it
 * never wanders into a different station entirely.
 */
data class SmartSeed(
    val songId: String? = null,
    val artistId: String? = null,
    val artistName: String? = null,
    val genre: String? = null,
    val bpm: Int? = null,
    val durationSec: Int? = null,
    /** True when started from an artist page/menu (same artist is the point). */
    val fromArtist: Boolean = false,
    val label: String = "Smart Radio"
) {
    companion object {
        fun fromSong(song: Song): SmartSeed = SmartSeed(
            songId = song.id,
            artistId = song.artistId,
            artistName = song.artist,
            genre = song.genre,
            bpm = song.bpm,
            durationSec = song.duration,
            label = "Smart Radio · ${song.displayTitle}"
        )

        fun fromArtist(artistId: String?, artistName: String?, sample: Song? = null): SmartSeed =
            SmartSeed(
                artistId = artistId,
                artistName = artistName ?: sample?.artist,
                genre = sample?.genre,
                bpm = sample?.bpm,
                fromArtist = true,
                label = "Smart Radio · ${artistName ?: sample?.displayArtist ?: "artist"}"
            )
    }
}

object SmartRadioMatcher {

    /** Genre tokens: "Indie Rock / Dream Pop" -> {indie, rock, dream, pop}. */
    fun genreTokens(genre: String?): Set<String> =
        genre?.lowercase()
            ?.split(Regex("[^a-z0-9]+"))
            ?.filter { it.length >= 3 }
            ?.toSet()
            ?: emptySet()

    private fun sameArtist(seed: SmartSeed, song: Song): Boolean {
        if (!seed.artistId.isNullOrBlank() && song.artistId == seed.artistId) return true
        val a = seed.artistName?.trim()
        val b = song.artist?.trim()
        return !a.isNullOrEmpty() && !b.isNullOrEmpty() && a.equals(b, ignoreCase = true)
    }

    /** BPM distance allowing half/double time (70 vs 140 is the same pulse). */
    fun bpmDistance(a: Int, b: Int): Int {
        if (a <= 0 || b <= 0) return Int.MAX_VALUE
        return minOf(abs(a - b), abs(a * 2 - b), abs(a - b * 2))
    }

    /**
     * Score one candidate against one seed. [thumbs] is the persisted
     * steering map; [libraryById] resolves thumbed songs so their
     * artist/genre can steer too (liking three dream-pop tracks should
     * pull more dream pop even if those exact songs are excluded).
     */
    fun score(
        seed: SmartSeed,
        song: Song,
        thumbs: Map<String, Int> = emptyMap(),
        libraryById: Map<String, Song> = emptyMap()
    ): Int {
        var s = 0

        // Artist affinity.
        if (sameArtist(seed, song)) s += if (seed.fromArtist) 60 else 42

        // Genre: exact tag match is the strongest library signal we have.
        val seedGenre = seed.genre?.trim()?.lowercase()
        val songGenre = song.genre?.trim()?.lowercase()
        if (!seedGenre.isNullOrEmpty() && !songGenre.isNullOrEmpty()) {
            if (seedGenre == songGenre) {
                s += 34
            } else {
                val overlap = genreTokens(seedGenre) intersect genreTokens(songGenre)
                s += min(24, overlap.size * 9)
            }
        }

        // Tempo, when both sides carry BPM tags.
        val seedBpm = seed.bpm
        val songBpm = song.bpm
        if (seedBpm != null && songBpm != null && seedBpm > 0 && songBpm > 0) {
            s += when (val d = bpmDistance(seedBpm, songBpm)) {
                in 0..5 -> 20
                in 6..10 -> 14
                in 11..20 -> 7
                in 21..40 -> 0
                else -> -10
            }
        }

        // Familiarity nudges: starred and often-played tracks anchor a
        // station; they must never outweigh genre/artist on their own.
        if (song.isStarred) s += 9
        val plays = song.playCount ?: 0
        if (plays > 0) s += min(8, 1 + plays / 3)

        // Duration shape: interludes and 15-minute epics break a station
        // built from ordinary songs (unless the seed is one itself).
        val dur = song.duration ?: 0
        val seedDur = seed.durationSec ?: 0
        if (dur in 1..59) s -= 8
        if (dur > 600 && seedDur in 1..600) s -= 5
        if (seedDur > 0 && dur > 0) {
            val diff = abs(dur - seedDur)
            if (diff <= 30) s += 5 else if (diff <= 75) s += 3
        }

        // Thumbs steering.
        when (thumbs[song.id]) {
            1 -> s += 30
            -1 -> s -= 90
        }
        if (thumbs.isNotEmpty() && libraryById.isNotEmpty()) {
            var artistAffinity = 0
            var genreAffinity = 0
            val songTokens = genreTokens(song.genre)
            for ((id, vote) in thumbs) {
                if (id == song.id) continue
                val thumbed = libraryById[id] ?: continue
                val sameA = (!song.artistId.isNullOrBlank() && thumbed.artistId == song.artistId) ||
                    (!song.artist.isNullOrBlank() &&
                        thumbed.artist.equals(song.artist, ignoreCase = true))
                if (sameA) artistAffinity += vote * 6
                if (songTokens.isNotEmpty() &&
                    (genreTokens(thumbed.genre) intersect songTokens).isNotEmpty()
                ) genreAffinity += vote * 4
            }
            s += artistAffinity.coerceIn(-18, 18)
            s += genreAffinity.coerceIn(-14, 14)
        }
        return s
    }

    /**
     * Pick [count] tracks for the station.
     *
     * Repeat avoidance is tiered so a small library still gets a
     * station: first everything except [excludeIds] (seed, already
     * queued/played this station, thumbs-down), then — only if that
     * pool is too small — allow played tracks back (never the seed
     * or a thumbs-down), then anything. Artist spacing keeps one
     * artist from playing three in a row (relaxed for artist radio).
     * Deterministic given [random].
     */
    fun pick(
        seed: SmartSeed,
        anchor: SmartSeed? = null,
        library: List<Song>,
        count: Int,
        excludeIds: Set<String> = emptySet(),
        thumbs: Map<String, Int> = emptyMap(),
        random: Random = Random.Default
    ): List<Song> {
        if (count <= 0 || library.isEmpty()) return emptyList()
        val byId = library.mapNotNull { s -> s.id?.let { it to s } }.toMap()
        val distinct = library.distinctBy { it.id }.filter { !it.isRadio && !it.id.isNullOrBlank() }
        val thumbsDown = thumbs.filterValues { it < 0 }.keys

        fun ranked(pool: List<Song>): List<Song> = pool
            .map { song ->
                val base = score(seed, song, thumbs, byId)
                val anchorScore = anchor?.let { score(it, song, thumbs, byId) / 2 } ?: 0
                // Jitter so repeat stations/refills differ; small enough
                // that a strong match still beats a weak one.
                song to (base + anchorScore + random.nextInt(0, 19))
            }
            .sortedByDescending { it.second }
            .map { it.first }

        val fresh = distinct.filter {
            it.id !in excludeIds && it.id != seed.songId && it.id !in thumbsDown
        }
        val pool = when {
            fresh.size >= min(count, 8) -> fresh
            else -> {
                val recycled = distinct.filter { it.id != seed.songId && it.id !in thumbsDown }
                if (recycled.size >= min(count, 8)) recycled else distinct
            }
        }

        val ordered = ranked(pool)
        val out = mutableListOf<Song>()
        val deferred = mutableListOf<Song>()
        fun artistKey(song: Song): String =
            (song.artistId ?: song.artist?.lowercase() ?: "").trim()
        for (song in ordered) {
            if (out.size >= count) break
            val key = artistKey(song)
            val lastTwoSame = !seed.fromArtist && key.isNotEmpty() && out.size >= 2 &&
                artistKey(out[out.size - 1]) == key && artistKey(out[out.size - 2]) == key
            // Cap one artist at ~40% of a song-seeded batch.
            val artistCap = if (seed.fromArtist) count else maxOf(3, (count * 2) / 5)
            val artistCount = out.count { artistKey(it) == key && key.isNotEmpty() }
            if (lastTwoSame || (key.isNotEmpty() && artistCount >= artistCap)) {
                deferred += song
            } else {
                out += song
            }
        }
        for (song in deferred) {
            if (out.size >= count) break
            out += song
        }
        return out.take(count)
    }
}
