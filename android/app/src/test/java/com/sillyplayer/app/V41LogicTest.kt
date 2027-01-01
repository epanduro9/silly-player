package com.sillyplayer.app

import com.google.gson.JsonParser
import com.sillyplayer.app.data.DuetAction
import com.sillyplayer.app.data.DuetActions
import com.sillyplayer.app.data.DuetFormat
import com.sillyplayer.app.data.DuetParse
import com.sillyplayer.app.data.LyricLine
import com.sillyplayer.app.data.LyricsParser
import com.sillyplayer.app.data.SmartRadioMatcher
import com.sillyplayer.app.data.SmartSeed
import com.sillyplayer.app.data.Song
import com.sillyplayer.app.playback.CoverArt
import com.sillyplayer.app.playback.PlaybackRecovery
import com.sillyplayer.app.playback.SleepTimerMath
import com.sillyplayer.app.playback.SleepTimerMode
import com.sillyplayer.app.playback.SleepTimerState
import com.sillyplayer.app.playback.VolumeMath
import com.sillyplayer.app.sync.DuetActionInference
import com.sillyplayer.app.sync.SyncState
import com.sillyplayer.app.sync.SyncTrack
import com.sillyplayer.app.widget.WidgetPaging
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

private fun song(
    id: String,
    artist: String? = "Artist $id",
    artistId: String? = "a-$id",
    genre: String? = null,
    bpm: Int? = null,
    duration: Int? = 210,
    starred: Boolean = false,
    playCount: Int? = null
) = Song(
    id = id, title = "Song $id", album = "Album", albumId = "al",
    artist = artist, artistId = artistId, duration = duration,
    track = null, discNumber = null, bitRate = null, suffix = "flac",
    size = null, contentType = null, coverArt = null, genre = genre,
    year = null, starred = if (starred) "2026-01-01" else null,
    musicBrainzId = null, path = null, bpm = bpm, playCount = playCount
)

class SleepTimerTest {
    @Test fun fadeWindowCapsAt30sAndShrinksForShortTimers() {
        assertEquals(30_000L, SleepTimerMath.fadeWindowFor(15 * 60_000L))
        assertEquals(10_000L, SleepTimerMath.fadeWindowFor(10_000L))
        assertEquals(1_000L, SleepTimerMath.fadeWindowFor(0L))
    }

    @Test fun fadeFactorEndpointsAndMidpoint() {
        assertEquals(1f, SleepTimerMath.fadeFactor(30_000, 30_000), 0.0001f)
        assertEquals(1f, SleepTimerMath.fadeFactor(60_000, 30_000), 0.0001f)
        assertEquals(0f, SleepTimerMath.fadeFactor(0, 30_000), 0.0001f)
        assertEquals(0f, SleepTimerMath.fadeFactor(-5, 30_000), 0.0001f)
        // Smoothstep midpoint is exactly half.
        assertEquals(0.5f, SleepTimerMath.fadeFactor(15_000, 30_000), 0.0001f)
        // Monotonic decreasing as deadline approaches.
        var prev = 1f
        for (remaining in 30_000L downTo 0L step 3_000L) {
            val f = SleepTimerMath.fadeFactor(remaining, 30_000)
            assertTrue(f <= prev + 0.0001f)
            prev = f
        }
    }

    @Test fun remainingAndFormatting() {
        assertEquals(5_000L, SleepTimerMath.remainingMs(10_000, 5_000))
        assertEquals(0L, SleepTimerMath.remainingMs(5_000, 10_000))
        assertEquals("0:07", SleepTimerMath.formatRemaining(6_500))
        assertEquals("12:34", SleepTimerMath.formatRemaining(12 * 60_000L + 34_000L))
        assertEquals("1:02:03", SleepTimerMath.formatRemaining(3_723_000L))
        assertEquals(listOf(5, 10, 15, 30, 45, 60), SleepTimerMath.MINUTE_OPTIONS)
    }

    @Test fun dimAlphaStates() {
        assertEquals(0f, SleepTimerMath.dimAlpha(SleepTimerState()), 0.0001f)
        val running = SleepTimerState(
            mode = SleepTimerMode.MINUTES, remainingMs = 300_000, dimEnabled = false
        )
        assertEquals(0f, SleepTimerMath.dimAlpha(running), 0.0001f)
        assertEquals(
            0.30f,
            SleepTimerMath.dimAlpha(running.copy(dimEnabled = true)),
            0.0001f
        )
        assertEquals(
            0.72f,
            SleepTimerMath.dimAlpha(
                running.copy(dimEnabled = true, remainingMs = 0)
            ),
            0.0001f
        )
        assertEquals("Off", SleepTimerMath.statusLabel(SleepTimerState()))
        assertTrue(
            SleepTimerMath.statusLabel(running).startsWith("Sleep in ")
        )
    }

    @Test fun fadeComposesAndRestoresExactLevel() {
        val base = VolumeMath.effective(0.8f, false, 0.5f)
        assertEquals(0.4f, base, 0.0001f)
        // Fading multiplies; it never rewrites user volume/ReplayGain.
        assertEquals(
            0.2f,
            VolumeMath.effective(0.8f, false, 0.5f, sleepFadeFactor = 0.5f),
            0.0001f
        )
        assertEquals(
            0f,
            VolumeMath.effective(0.8f, false, 0.5f, sleepFadeFactor = 0f),
            0.0001f
        )
        // Cancel/fire returns the factor to 1: exact prior level.
        assertEquals(
            base,
            VolumeMath.effective(0.8f, false, 0.5f, sleepFadeFactor = 1f),
            0.0001f
        )
        assertEquals(
            base,
            VolumeMath.effective(0.8f, false, 0.5f, sleepFadeFactor = Float.NaN),
            0.0001f
        )
        assertEquals(
            0f,
            VolumeMath.effective(0.8f, true, 0.5f, sleepFadeFactor = 0.5f),
            0.0001f
        )
    }
}

class LyricsTest {
    @Test fun structuredSynced() {
        val r = LyricsParser.fromStructured(
            listOf(5_000L to "second", 0L to "first", 9_000L to "third"),
            syncedFlag = true
        )!!
        assertTrue(r.synced)
        assertEquals(listOf("first", "second", "third"), r.lines.map { it.text })
    }

    @Test fun structuredZeroStartsAreNotTrusted() {
        val r = LyricsParser.fromStructured(
            listOf(0L to "one", 0L to "two", 0L to "three"),
            syncedFlag = false
        )!!
        assertFalse(r.synced)
        assertTrue(r.lines.all { it.startMs == null })
    }

    @Test fun plainTextKeepsStanzas() {
        val r = LyricsParser.fromPlainText("\nline one\nline two\n\nline three\n")!!
        assertFalse(r.synced)
        assertEquals(
            listOf("line one", "line two", "", "line three"),
            r.lines.map { it.text }
        )
        assertNull(LyricsParser.fromPlainText("  \n "))
        assertNull(LyricsParser.fromPlainText(null))
    }

    @Test fun lrcMultipleStampsFractionAndOffset() {
        val r = LyricsParser.parseLrc(
            """
            [ti:Song]
            [offset:+250]
            [00:01.5]intro line
            [00:05.25][00:20.00]chorus
            [01:02.345]last
            """.trimIndent()
        )!!
        assertTrue(r.synced)
        assertEquals(4, r.lines.size)
        assertEquals(1_750L, r.lines[0].startMs)
        assertEquals(5_500L, r.lines[1].startMs)
        assertEquals(20_250L, r.lines[2].startMs)
        assertEquals("chorus", r.lines[2].text)
        assertEquals(62_595L, r.lines[3].startMs)
        // Fewer than two stamps is not LRC.
        assertNull(LyricsParser.parseLrc("[00:01.00]only one"))
    }

    @Test fun currentIndexAndProgress() {
        val lines = listOf(
            LyricLine(1_000, "a"), LyricLine(5_000, "b"), LyricLine(9_000, "c")
        )
        assertEquals(-1, LyricsParser.currentIndex(lines, 0))
        assertEquals(-1, LyricsParser.currentIndex(lines, 999))
        assertEquals(0, LyricsParser.currentIndex(lines, 1_000))
        assertEquals(0, LyricsParser.currentIndex(lines, 4_999))
        assertEquals(1, LyricsParser.currentIndex(lines, 5_000))
        assertEquals(2, LyricsParser.currentIndex(lines, 999_000))
        assertEquals(0.5f, LyricsParser.lineProgress(lines, 0, 3_000), 0.0001f)
        assertEquals(0f, LyricsParser.lineProgress(lines, -1, 3_000), 0.0001f)
    }
}

class SmartRadioTest {
    @Test fun genreBpmArtistScoring() {
        val seed = SmartSeed.fromSong(
            song("seed", artist = "A", artistId = "a1", genre = "Dream Pop", bpm = 100)
        )
        val sameAll = song("x", artist = "A", artistId = "a1", genre = "Dream Pop", bpm = 102)
        val genreOnly = song("y", artist = "B", artistId = "a2", genre = "Dream Pop", bpm = 180)
        val unrelated = song("z", artist = "C", artistId = "a3", genre = "Metal", bpm = 180)
        assertTrue(
            SmartRadioMatcher.score(seed, sameAll) >
                SmartRadioMatcher.score(seed, genreOnly)
        )
        assertTrue(
            SmartRadioMatcher.score(seed, genreOnly) >
                SmartRadioMatcher.score(seed, unrelated)
        )
        // Half/double time is the same pulse.
        assertEquals(0, SmartRadioMatcher.bpmDistance(70, 140))
        assertEquals(0, SmartRadioMatcher.bpmDistance(140, 70))
        assertEquals(
            setOf("indie", "rock", "dream", "pop"),
            SmartRadioMatcher.genreTokens("Indie Rock / Dream Pop")
        )
    }

    @Test fun thumbsSteer() {
        val seed = SmartSeed.fromSong(song("seed", genre = "Pop"))
        val liked = song("liked", genre = "Pop")
        val disliked = song("nope", genre = "Pop")
        val plain = song("plain", genre = "Pop")
        val thumbs = mapOf("liked" to 1, "nope" to -1)
        assertTrue(
            SmartRadioMatcher.score(seed, liked, thumbs) >
                SmartRadioMatcher.score(seed, plain, thumbs)
        )
        assertTrue(
            SmartRadioMatcher.score(seed, disliked, thumbs) <
                SmartRadioMatcher.score(seed, plain, thumbs)
        )
    }

    @Test fun pickAvoidsRepeatsSeedAndThumbsDown() {
        val library = (1..40).map {
            song("s$it", artist = "Artist ${it % 8}", artistId = "a${it % 8}", genre = "Pop")
        } + song("seed", genre = "Pop") + song("nope", genre = "Pop")
        val seed = SmartSeed.fromSong(song("seed", genre = "Pop"))
        val picked = SmartRadioMatcher.pick(
            seed, library = library, count = 15,
            excludeIds = setOf("s1", "s2"),
            thumbs = mapOf("nope" to -1),
            random = Random(42)
        )
        assertEquals(15, picked.size)
        assertEquals(15, picked.map { it.id }.toSet().size)
        assertTrue(picked.none { it.id in setOf("seed", "nope", "s1", "s2") })
    }

    @Test fun pickSmallLibraryStillFills() {
        val library = (1..5).map { song("s$it", genre = "Pop") }
        val seed = SmartSeed.fromSong(song("s1", genre = "Pop"))
        val picked = SmartRadioMatcher.pick(
            seed, library = library, count = 4,
            excludeIds = setOf("s2", "s3", "s4", "s5"),
            random = Random(1)
        )
        // Recycled tier: station still fills from the tiny library.
        assertEquals(4, picked.size)
        assertTrue(picked.none { it.id == "s1" })
    }

    @Test fun pickArtistSpacing() {
        val library = (1..12).map {
            song("same$it", artist = "Same", artistId = "same", genre = "Pop")
        } + (1..12).map {
            song("other$it", artist = "Other $it", artistId = "o$it", genre = "Pop")
        }
        val seed = SmartSeed.fromSong(
            song("seed", artist = "Same", artistId = "same", genre = "Pop")
        )
        val picked = SmartRadioMatcher.pick(
            seed, library = library, count = 10, random = Random(7)
        )
        for (i in 2 until picked.size) {
            val threeSame = picked[i].artistId == picked[i - 1].artistId &&
                picked[i].artistId == picked[i - 2].artistId
            assertFalse("three in a row at $i", threeSame)
        }
    }
}

class DuetTest {
    private val fixture = """
        {
          "enabled": true,
          "username": "alice",
          "pairs": [
            {"users":["alice","bob"],"other":"bob","secondsTogether":45000,
             "sessions":12,"lastTogetherAt":"2026-12-28T20:00:00Z",
             "topTracks":[{"id":"t1","title":"Song One","artist":"A","seconds":3600,"plays":9}],
             "actions":{"alice":{"queue":3,"playNext":2,"skip":1,"pick":4,"play":2,"pause":1,"seek":0},
                        "bob":{"queue":1,"playNext":0,"skip":5,"pick":2,"play":3,"pause":2,"seek":1}}},
            {"users":["alice","sam"],"other":"sam","secondsTogether":600,
             "sessions":1,"lastTogetherAt":null,"topTracks":[],"actions":{}}
          ],
          "groups": [
            {"users":["alice","bob","sam"],"secondsTogether":7200,"sessions":2,
             "lastTogetherAt":"2026-12-27T20:00:00Z","topTracks":[],
             "actions":{"alice":{"queue":1,"play_next":1,"skip":0,"pick":0,"play":0,"pause":0,"seek":0}}}
          ],
          "totals": {"secondsTogether": 52800, "sessions": 15}
        }
    """.trimIndent()

    @Test fun parsesContractFixture() {
        val stats = DuetParse.stats(
            JsonParser.parseString(fixture).asJsonObject
        )
        assertTrue(stats.enabled)
        assertEquals("alice", stats.username)
        assertEquals(2, stats.pairs.size)
        // Sorted by time together, biggest first.
        assertEquals("bob", stats.pairs[0].other)
        assertEquals(45_000L, stats.pairs[0].secondsTogether)
        assertEquals(12, stats.pairs[0].sessions)
        assertEquals("Song One", stats.pairs[0].topTracks[0].displayTitle)
        assertEquals(5, stats.pairs[0].actions["alice"]!!.queues)
        assertEquals(5, stats.pairs[0].actions["bob"]!!.skip)
        assertEquals(1, stats.groups.size)
        // play_next tolerated in stats actions.
        assertEquals(1, stats.groups[0].actions["alice"]!!.playNext)
        assertEquals(52_800L, stats.totals.secondsTogether)
        assertEquals(15, stats.totals.sessions)
        assertFalse(stats.isEmpty)
    }

    @Test fun parseToleratesMissingFields() {
        val stats = DuetParse.stats(
            JsonParser.parseString("{}").asJsonObject
        )
        assertTrue(stats.enabled)
        assertTrue(stats.isEmpty)
        assertEquals(0L, stats.totals.secondsTogether)
        val disabled = DuetParse.stats(
            JsonParser.parseString("""{"enabled":false}""").asJsonObject
        )
        assertFalse(disabled.enabled)
        assertEquals(
            false,
            DuetParse.enabled(
                JsonParser.parseString("""{"enabled":false}""").asJsonObject
            )
        )
        assertEquals(
            30L,
            DuetParse.creditedSeconds(
                JsonParser.parseString(
                    """{"ok":true,"enabled":true,"creditedSeconds":30}"""
                ).asJsonObject
            )
        )
    }

    @Test fun formattingAndWhoDoesWhat() {
        assertEquals("under a minute together", DuetFormat.together(30))
        assertEquals("45 min together", DuetFormat.together(45 * 60))
        assertEquals("12.5 hrs together", DuetFormat.together(45_000))
        assertEquals("1 session", DuetFormat.sessions(1))
        assertEquals("3 sessions", DuetFormat.sessions(3))
        val lines = DuetFormat.whoDoesWhat(
            mapOf(
                "alice" to DuetActions(queue = 3, playNext = 2, skip = 1),
                "bob" to DuetActions(queue = 1, skip = 5)
            )
        )
        assertTrue(lines.any { it == "alice queues most (5)" })
        assertTrue(lines.any { it == "bob skips most (5)" })
        val tied = DuetFormat.whoDoesWhat(
            mapOf(
                "a" to DuetActions(skip = 2),
                "b" to DuetActions(skip = 2)
            )
        )
        assertTrue(tied.any { it.startsWith("Tied for skips") })
        assertTrue(DuetFormat.whoDoesWhat(emptyMap()).isEmpty())
    }

    private fun track(id: String) =
        SyncTrack(id, "T$id", "Artist", "Album", null, 200)

    private fun state(
        ids: List<String>, index: Int, playing: Boolean, pos: Double
    ) = SyncState(ids.map(::track), index, playing, pos)

    @Test fun actionInference() {
        val base = state(listOf("a", "b", "c"), 0, true, 10.0)
        assertNull(DuetActionInference.infer(null, base, 0))
        // Queue at the end vs play-next right after current.
        assertEquals(
            DuetAction.QUEUE,
            DuetActionInference.infer(
                base, state(listOf("a", "b", "c", "d"), 0, true, 10.0), 0
            )!!.first
        )
        assertEquals(
            DuetAction.PLAY_NEXT,
            DuetActionInference.infer(
                base, state(listOf("a", "d", "b", "c"), 0, true, 10.0), 0
            )!!.first
        )
        // Skip to an already-queued track; pick a brand-new one.
        assertEquals(
            DuetAction.SKIP,
            DuetActionInference.infer(
                base, state(listOf("a", "b", "c"), 2, true, 0.0), 0
            )!!.first
        )
        assertEquals(
            DuetAction.PICK,
            DuetActionInference.infer(
                base, state(listOf("z"), 0, true, 0.0), 0
            )!!.first
        )
        // Play/pause.
        assertEquals(
            DuetAction.PAUSE,
            DuetActionInference.infer(
                base, state(listOf("a", "b", "c"), 0, false, 10.0), 0
            )!!.first
        )
        assertEquals(
            DuetAction.PLAY,
            DuetActionInference.infer(
                state(listOf("a", "b", "c"), 0, false, 10.0), base, 0
            )!!.first
        )
        // Normal advance is not a seek; a jump is.
        assertNull(
            DuetActionInference.infer(
                base, state(listOf("a", "b", "c"), 0, true, 40.0), 30_000
            )
        )
        assertEquals(
            DuetAction.SEEK,
            DuetActionInference.infer(
                base, state(listOf("a", "b", "c"), 0, true, 90.0), 1_000
            )!!.first
        )
        // Window shift: current was already in the previous queue.
        val windowPrev = state((1..200).map { "t$it" }, 199, true, 0.0)
        val windowNext = state((2..201).map { "t$it" }, 199, true, 0.0)
        assertEquals(
            DuetAction.SKIP,
            DuetActionInference.infer(windowPrev, windowNext, 0)!!.first
        )
    }
}

class WidgetPagingTest {
    @Test fun perPageByWidth() {
        assertEquals(5, WidgetPaging.perPageForWidthDp(500))
        assertEquals(5, WidgetPaging.perPageForWidthDp(430))
        assertEquals(4, WidgetPaging.perPageForWidthDp(340))
        assertEquals(3, WidgetPaging.perPageForWidthDp(250))
        assertEquals(2, WidgetPaging.perPageForWidthDp(180))
    }

    @Test fun pagingWrapsAndClamps() {
        assertEquals(2, WidgetPaging.pageCount(perPage = 5))
        assertEquals(3, WidgetPaging.pageCount(perPage = 4))
        assertEquals(5, WidgetPaging.pageCount(perPage = 2))
        assertEquals(0, WidgetPaging.nextPage(1, perPage = 5))
        assertEquals(1, WidgetPaging.prevPage(0, perPage = 5))
        assertEquals(1, WidgetPaging.clampPage(7, perPage = 5))
        assertEquals(0, WidgetPaging.clampPage(-2, perPage = 5))
    }

    @Test fun pageItemsAndLabel() {
        assertEquals(
            listOf(0, 1, 2, 3, 4), WidgetPaging.pageItems(0, perPage = 5)
        )
        assertEquals(
            listOf(5, 6, 7, 8), WidgetPaging.pageItems(1, perPage = 5)
        )
        assertEquals(listOf(8), WidgetPaging.pageItems(2, perPage = 4))
        assertEquals("1 / 2", WidgetPaging.pageLabel(0, perPage = 5))
        assertEquals("2 / 2", WidgetPaging.pageLabel(1, perPage = 5))
        // Every tile reachable exactly once across pages.
        val all = (0 until WidgetPaging.pageCount(perPage = 4))
            .flatMap { WidgetPaging.pageItems(it, perPage = 4) }
        assertEquals((0..8).toList(), all)
    }
}

class RepeatQueueLogicTest {
    // Jan 1, 2027: "sometimes a song repeats a lot" — repeat-one left
    // on carried into every newly picked queue and looped its first
    // song; manual Next under repeat-one restarted the same track.
    @Test fun repeatOneDoesNotCarryIntoNewQueue() {
        assertEquals(
            PlaybackRecovery.REPEAT_OFF,
            PlaybackRecovery.repeatForNewQueue(PlaybackRecovery.REPEAT_ONE)
        )
        assertEquals(
            PlaybackRecovery.REPEAT_ALL,
            PlaybackRecovery.repeatForNewQueue(PlaybackRecovery.REPEAT_ALL)
        )
        assertEquals(
            PlaybackRecovery.REPEAT_OFF,
            PlaybackRecovery.repeatForNewQueue(PlaybackRecovery.REPEAT_OFF)
        )
    }

    @Test fun errorRetryNeverReplaysTrackTail() {
        // Mid-track: resume where it died.
        assertEquals(42_000L, PlaybackRecovery.errorResumeMs(42_000, 200_000))
        // Last 1.5 s: advance instead of retrying the tail.
        assertEquals(-1L, PlaybackRecovery.errorResumeMs(199_000, 200_000))
        assertEquals(-1L, PlaybackRecovery.errorResumeMs(200_000, 200_000))
        assertEquals(-1L, PlaybackRecovery.errorResumeMs(205_000, 200_000))
        // Unknown duration (transcode): resume as before.
        assertEquals(42_000L, PlaybackRecovery.errorResumeMs(42_000, 0))
        assertEquals(0L, PlaybackRecovery.errorResumeMs(-5, 200_000))
    }

    @Test fun placeholderLabelMathIsStable() {
        assertEquals(CoverArt.hueFor("GUTS"), CoverArt.hueFor("GUTS"))
        assertTrue(CoverArt.hueFor("GUTS") in 0..359)
        assertEquals("G", CoverArt.initialFor("GUTS"))
        assertEquals("A", CoverArt.initialFor("  AM"))
        assertEquals("♪", CoverArt.initialFor("!!!"))
        assertEquals("♪", CoverArt.initialFor(""))
    }
}
