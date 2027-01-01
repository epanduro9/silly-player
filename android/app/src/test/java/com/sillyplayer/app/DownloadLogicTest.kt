package com.sillyplayer.app

import com.google.gson.JsonParser
import com.sillyplayer.app.data.DownloadFormat
import com.sillyplayer.app.data.DownloadParse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** v4.4 Add music: tolerant relay parsing, FLAC-first grouping,
 *  DL-xxx error mapping, link detection. */
class DownloadLogicTest {

    private fun obj(json: String) =
        JsonParser.parseString(json).asJsonObject

    @Test fun searchResultsFlacFirstWithMeta() {
        val r = DownloadParse.searchResult(obj("""
            {"results":[
              {"resultId":"a","titleGuess":"Song","artistGuess":"Artist","filename":"Song.mp3","format":"mp3","bitrateKbps":320,"durationSec":200,"sizeBytes":8000000,"username":"peer1","score":80,"qualityOk":true},
              {"resultId":"b","titleGuess":"Song","artistGuess":"Artist","filename":"Song.flac","format":"flac","lossless":true,"bitrateKbps":900,"durationSec":201,"sizeBytes":31000000,"username":"peer2","score":87,"qualityOk":true}
            ]}
        """), "Artist Song")
        val flat = r.candidates
        assertEquals(2, flat.size)
        assertEquals("b", flat.first().id) // FLAC first
        assertEquals(900, flat.first().bitRateKbps)
        assertTrue(DownloadFormat.candidateMeta(flat.first()).contains("FLAC"))
        assertTrue(DownloadFormat.candidateMeta(flat.first()).contains("31 MB") ||
            DownloadFormat.candidateMeta(flat.first()).contains("30 MB"))
    }

    @Test fun likelyGroupingByScoreAndResolved() {
        val r = DownloadParse.searchResult(obj("""
            {"searchId":"s_1","query":"The Band Blue Song",
             "metadata":{"source":"spotify","title":"Blue Song","artist":"The Band","album":"Blue","durationSec":200,"coverUrl":"https://example.com/c.jpg"},
             "alreadyInLibrary":false,"youtubeAvailable":true,"qualityFloorKbps":192,
             "results":[
               {"resultId":"1","titleGuess":"Blue Song","artistGuess":"The Band","format":"flac","score":95},
               {"resultId":"2","titleGuess":"Blue Song (live)","artistGuess":"Someone Else","format":"mp3","score":30},
               {"resultId":"3","titleGuess":"Other","artistGuess":"The Band","format":"flac","score":20}
             ]}
        """), "https://open.spotify.com/track/x")
        assertEquals("Blue Song", r.resolvedTitle)
        assertEquals("s_1", r.searchId)
        assertEquals(192, r.qualityFloorKbps)
        assertEquals("Likely match", r.groups.first().label)
        assertTrue(r.groups.first().likely)
        assertEquals(listOf("1"), r.groups.first().candidates.map { it.id })
        assertEquals("Other results", r.groups.last().label)
    }

    @Test fun serverGroupsAndInLibraryBadge() {
        val r = DownloadParse.searchResult(obj("""
            {"groups":[
              {"key":"k1","titleGuess":"Song","artistGuess":"Artist","bestResultId":"x","alreadyInLibrary":true,"results":[
                {"resultId":"x","filename":"Artist - Song.flac","titleGuess":"Song","artistGuess":"Artist","format":"flac","sizeBytes":20000000,"durationSec":180,"alreadyInLibrary":true,"score":90}
              ]},
              {"key":"k2","titleGuess":"Song","artistGuess":"Other","bestResultId":"y","alreadyInLibrary":false,"results":[
                {"resultId":"y","titleGuess":"Song","artistGuess":"Other","format":"mp3","bitrateKbps":128,"qualityOk":false,"belowQualityFloor":true,"score":40}
              ]}
            ]}
        """), "Song")
        assertEquals(2, r.groups.size)
        assertEquals("Artist — Song", r.groups.first().label)
        assertTrue(r.groups.first().likely)
        val first = r.groups.first().candidates.first()
        assertEquals("Song", first.title)
        assertEquals("flac", first.format)
        assertTrue(first.inLibrary)
        assertTrue(r.groups.last().candidates.first().belowQualityFloor)
    }

    @Test fun jobsProgressAliasesAndAddedBy() {
        val jobs = DownloadParse.jobs(obj("""
            {"jobs":[
              {"id":"j1","title":"Song","artist":"Artist","status":"downloading",
               "progress":{"percent":42.5,"bytesTransferred":10000000,"totalBytes":25000000,"speedBps":2000000},
               "addedBy":"alice","source":"soulseek","peerUsername":"peer1",
               "addToSharedPlaylistId":"sp_1","playlistAdd":"pending","warnings":[]},
              {"id":"j2","title":"Bad","status":"failed",
               "error":{"code":"DL-007","name":"download_failed","message":"Peer went offline."},"addedBy":"bob"},
              {"id":"j3","title":"Done","status":"completed","librarySongId":"s9",
               "warnings":[{"code":"DL-015","name":"scan_or_playlist_pending","message":"Scan pending."}],
               "playlistAdd":"added"}
            ]}
        """))
        assertEquals(3, jobs.size)
        assertTrue(jobs[0].isActive)
        assertEquals(0.425f, jobs[0].progress!!, 0.001f)
        assertEquals("alice", jobs[0].addedBy)
        assertEquals("peer1", jobs[0].peer)
        assertEquals("pending", jobs[0].playlistAdd)
        assertTrue(jobs[1].isFailed)
        assertEquals("DL-007", jobs[1].errorCode)
        assertEquals("Peer went offline.", jobs[1].errorMessage)
        assertTrue(jobs[2].isDone)
        assertEquals("In library", jobs[2].statusLabel)
        assertEquals(1, jobs[2].warnings.size)
        assertTrue(jobs[2].warnings.first().startsWith("DL-015"))
    }

    @Test fun errorMappingPreservesDlAndNotConfigured() {
        // Old relay without download routes: bare 404, no DL code.
        val nc = DownloadParse.errorFrom(404, "<html>not found</html>", "DL-003")
        assertTrue(nc.notConfigured)
        assertEquals("DL-001", nc.dlCode)

        val explicit = DownloadParse.errorFrom(
            503, """{"error":{"code":"DL-001","name":"download_disabled","message":"Downloader is not configured on this server."}}""",
            "DL-003"
        )
        assertTrue(explicit.notConfigured)
        assertEquals("DL-001", explicit.dlCode)

        // DL-005 is a 404 too, but carries its code: NOT not-configured.
        val expired = DownloadParse.errorFrom(
            404, """{"error":{"code":"DL-005","name":"result_expired","message":"Search again."}}""",
            "DL-007"
        )
        assertFalse(expired.notConfigured)
        assertEquals("DL-005", expired.dlCode)

        val lowQ = DownloadParse.errorFrom(
            422, """{"error":{"code":"DL-004","name":"quality_below_floor","message":"128 kbps is below the floor."}}""",
            "DL-007"
        )
        assertEquals("DL-004", lowQ.dlCode)
        assertEquals("lowQuality", lowQ.confirmKind)

        val dup = DownloadParse.errorFrom(
            409, """{"error":{"code":"DL-010","name":"already_in_library","message":"Already have it."}}""",
            "DL-007"
        )
        assertEquals("DL-010", dup.dlCode)
        assertEquals("duplicate", dup.confirmKind)

        val plain = DownloadParse.errorFrom(500, null, "DL-007")
        assertEquals("DL-007", plain.dlCode)
        assertFalse(plain.notConfigured)
    }

    @Test fun statusParsing() {
        val st = DownloadParse.status(obj("""
            {"enabled":true,"soulseek":{"configured":true,"connected":true},
             "youtube":{"enabled":false,"version":null},"qualityFloorKbps":192}
        """))
        assertTrue(st.enabled)
        assertTrue(st.soulseekConfigured)
        assertEquals(true, st.soulseekConnected)
        assertFalse(st.youtubeEnabled)
        assertEquals(192, st.qualityFloorKbps)
    }

    @Test fun linkDetection() {
        assertTrue(DownloadFormat.isLink("https://www.youtube.com/watch?v=x"))
        assertTrue(DownloadFormat.isLink("https://open.spotify.com/track/x"))
        assertTrue(DownloadFormat.isLink("music.apple.com/us/song/x"))
        assertFalse(DownloadFormat.isLink("artist song name"))
        assertEquals("Spotify", DownloadFormat.linkKind("https://open.spotify.com/track/x"))
        assertEquals("YouTube", DownloadFormat.linkKind("https://youtu.be/x"))
        assertEquals("Apple Music", DownloadFormat.linkKind("https://music.apple.com/us/song/x"))
    }

    @Test fun formatting() {
        assertEquals("3:42", DownloadFormat.duration(222))
        assertEquals("1:02:03", DownloadFormat.duration(3723))
        assertEquals(null, DownloadFormat.duration(0))
        assertEquals("31 MB", DownloadFormat.size(31L * 1024 * 1024))
        assertEquals(null, DownloadFormat.size(null))
    }
}
