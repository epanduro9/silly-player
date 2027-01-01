package com.sillyplayer.app.data

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject

/**
 * v4.4 "Add music" downloader models + tolerant parsing for the relay's
 * /shared/v1/download/ API (Soulseek search/pick + YouTube fallback).
 *
 * The parser deliberately accepts alias field names and envelope shapes
 * (results/candidates/items, groups, likely/other, job/progress aliases)
 * so a contract refinement on the relay side does not blank the UI.
 * Pure JVM (no Android types) so unit tests can drive it directly.
 *
 * Error codes are the relay's DL-001..DL-018 family (DOWNLOAD_API.md),
 * always shown verbatim: DL-001 not configured, DL-004 below quality
 * floor (confirm + resend allowLowQuality), DL-010 already in library
 * (confirm + resend allowDuplicate), DL-005 result expired, etc.
 */

data class DownloadCandidate(
    val id: String,
    val title: String,
    val artist: String?,
    val album: String?,
    val format: String?,
    val bitRateKbps: Int?,
    val durationSec: Int?,
    val sizeBytes: Long?,
    val source: String?,
    val peer: String?,
    val inLibrary: Boolean,
    val librarySongId: String?,
    val matchScore: Double?,
    val groupLabel: String?,
    val addedBy: String? = null,
    val lossless: Boolean = false,
    val belowQualityFloor: Boolean = false,
    val qualityOk: Boolean? = null
) {
    val isFlac: Boolean get() = format?.equals("flac", ignoreCase = true) == true
    val displayTitle: String get() = title.ifBlank { "Unknown title" }
    val displayArtist: String get() = artist?.takeIf { it.isNotBlank() } ?: "Unknown artist"
}

data class DownloadGroup(
    val label: String,
    val likely: Boolean,
    val candidates: List<DownloadCandidate>
)

data class DownloadSearchResult(
    val query: String,
    val resolvedTitle: String?,
    val resolvedArtist: String?,
    val resolvedAlbum: String?,
    val inLibrary: Boolean,
    val groups: List<DownloadGroup>,
    /** Server says a YouTube fallback is available for this search. */
    val youtubeAvailable: Boolean,
    val searchId: String? = null,
    val coverUrl: String? = null,
    val qualityFloorKbps: Int? = null,
    /** Titles already in the library matching this song. */
    val libraryMatches: List<String> = emptyList()
) {
    val candidates: List<DownloadCandidate> get() = groups.flatMap { it.candidates }
}

data class DownloadJob(
    val id: String,
    val title: String,
    val artist: String?,
    val album: String?,
    val status: String,
    /** 0f..1f when known. */
    val progress: Float?,
    val downloadedBytes: Long?,
    val totalBytes: Long?,
    val speedBytesPerSec: Long?,
    val etaSec: Long?,
    val source: String?,
    val addedBy: String?,
    val sharedPlaylistName: String?,
    val errorCode: String?,
    val errorMessage: String?,
    val librarySongId: String?,
    val warnings: List<String> = emptyList(),
    val playlistAdd: String? = null,
    val peer: String? = null
) {
    val isActive: Boolean get() = status in ACTIVE_STATUSES
    val isFailed: Boolean get() = status in FAILED_STATUSES
    val isDone: Boolean get() = status in DONE_STATUSES
    val statusLabel: String get() = when (status) {
        "queued", "pending", "waiting" -> "Waiting"
        "searching" -> "Searching"
        "downloading", "running", "active", "transferring" -> "Downloading"
        "importing", "processing", "tagging", "filing" -> "Adding to library"
        "scanning" -> "Scanning library"
        "done", "complete", "completed", "finished", "imported" -> "In library"
        "failed", "error" -> "Failed"
        "cancelled", "canceled" -> "Cancelled"
        else -> status.replaceFirstChar { it.uppercase() }.ifBlank { "Working" }
    }
    companion object {
        val ACTIVE_STATUSES = setOf(
            "queued", "pending", "waiting", "searching", "downloading",
            "running", "active", "transferring", "importing",
            "processing", "tagging", "filing", "scanning"
        )
        val FAILED_STATUSES = setOf("failed", "error")
        val DONE_STATUSES = setOf(
            "done", "complete", "completed", "finished", "imported"
        )
    }
}

/** A downloader failure carrying the DL-xxx code to show plainly. */
class DownloadException(
    val dlCode: String,
    message: String,
    val notConfigured: Boolean = false,
    /** "lowQuality" (DL-004) or "duplicate" (DL-010): ask, then resend. */
    val confirmKind: String? = null
) : Exception(message)

/** GET /download/status: feature + YouTube availability. */
data class DownloadStatus(
    val enabled: Boolean,
    val soulseekConfigured: Boolean,
    val soulseekConnected: Boolean?,
    val youtubeEnabled: Boolean,
    val qualityFloorKbps: Int?
)

object DownloadFormat {
    fun size(bytes: Long?): String? {
        if (bytes == null || bytes <= 0) return null
        val mb = bytes / (1024.0 * 1024.0)
        return when {
            mb >= 1024 -> String.format(java.util.Locale.US, "%.1f GB", mb / 1024)
            mb >= 10 -> String.format(java.util.Locale.US, "%.0f MB", mb)
            mb >= 1 -> String.format(java.util.Locale.US, "%.1f MB", mb)
            else -> String.format(java.util.Locale.US, "%.0f KB", bytes / 1024.0)
        }
    }

    fun duration(sec: Int?): String? {
        if (sec == null || sec <= 0) return null
        val h = sec / 3600; val m = (sec % 3600) / 60; val s = sec % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }

    fun speed(bytesPerSec: Long?): String? =
        size(bytesPerSec)?.let { "$it/s" }

    /** One calm meta line: FLAC · 1411 kbps · 3:42 · 31 MB · Soulseek */
    fun candidateMeta(c: DownloadCandidate): String = listOfNotNull(
        c.format?.uppercase(),
        c.bitRateKbps?.takeIf { it > 0 }?.let { "$it kbps" },
        duration(c.durationSec),
        size(c.sizeBytes),
        c.source?.replaceFirstChar { it.uppercase() },
        c.peer?.takeIf { it.isNotBlank() }?.let { "from $it" }
    ).joinToString(" · ")

    fun isLink(text: String): Boolean {
        val t = text.trim().lowercase()
        return t.startsWith("http://") || t.startsWith("https://") ||
            t.startsWith("www.") ||
            "youtube.com/" in t || "youtu.be/" in t ||
            "open.spotify.com/" in t || "music.apple.com/" in t
    }

    fun linkKind(text: String): String? {
        val t = text.trim().lowercase()
        return when {
            "youtube.com" in t || "youtu.be" in t -> "YouTube"
            "spotify.com" in t -> "Spotify"
            "music.apple.com" in t || "itunes.apple.com" in t -> "Apple Music"
            isLink(t) -> "link"
            else -> null
        }
    }
}

object DownloadParse {

    // ---- tolerant JSON accessors (aliases, numbers as strings) ----

    private fun JsonObject.str(vararg keys: String): String? {
        for (k in keys) {
            val v = get(k) ?: continue
            if (v.isJsonPrimitive) {
                val s = runCatching { v.asString }.getOrNull()
                if (!s.isNullOrBlank()) return s
            }
        }
        return null
    }

    private fun JsonObject.num(vararg keys: String): Double? {
        for (k in keys) {
            val v = get(k) ?: continue
            if (v.isJsonPrimitive) {
                val d = runCatching { v.asDouble }.getOrNull()
                if (d != null && d.isFinite()) return d
            }
        }
        return null
    }

    private fun JsonObject.bool(vararg keys: String): Boolean? {
        for (k in keys) {
            val v = get(k) ?: continue
            if (v.isJsonPrimitive) {
                val p = v.asJsonPrimitive
                if (p.isBoolean) return p.asBoolean
                if (p.isString) when (p.asString.lowercase()) {
                    "true", "yes", "1" -> return true
                    "false", "no", "0" -> return false
                }
            }
            if (v.isJsonObject) return true // e.g. inLibrary: {songId: …}
        }
        return null
    }

    private fun JsonObject.arr(vararg keys: String): JsonArray? {
        for (k in keys) {
            val v = get(k) ?: continue
            if (v.isJsonArray) return v.asJsonArray
        }
        return null
    }

    private fun JsonObject.obj(vararg keys: String): JsonObject? {
        for (k in keys) {
            val v = get(k) ?: continue
            if (v.isJsonObject) return v.asJsonObject
        }
        return null
    }

    private fun JsonArray.objects(): List<JsonObject> =
        mapNotNull { if (it.isJsonObject) it.asJsonObject else null }

    // ---- candidates ----

    fun candidate(o: JsonObject, groupLabel: String? = null): DownloadCandidate? {
        val rawName = o.str("filename", "fileName", "name", "path")
        val title = o.str("title", "titleGuess", "track", "trackTitle")
            ?: rawName?.substringAfterLast('/')?.substringAfterLast('\\')
                ?.substringBeforeLast('.')?.takeIf { it.isNotBlank() }
            ?: return null
        val format = o.str("format", "suffix", "codec", "extension", "ext")
            ?.lowercase()?.removePrefix(".")
            ?: rawName?.substringAfterLast('.', "")?.lowercase()
                ?.takeIf { it.length in 2..5 }
        // bitrate may arrive as bps (1411000) or kbps (1411)
        var bitRate = o.num("bitRateKbps", "bitrateKbps", "kbps", "bitRate", "bitrate")
        if (bitRate != null && bitRate > 10000) bitRate /= 1000.0
        var duration = o.num(
            "durationSec", "durationSeconds", "lengthSec", "duration", "length"
        )
        // durations may arrive as ms
        if (duration != null && duration > 36000) duration /= 1000.0
        val inLibObj = o.obj("inLibrary", "libraryMatch", "existing")
        return DownloadCandidate(
            id = o.str("id", "resultId", "candidateId", "token", "key")
                ?: rawName ?: title,
            title = title,
            artist = o.str("artist", "artistGuess", "artistName", "performer"),
            album = o.str("album", "albumName", "release"),
            format = format,
            bitRateKbps = bitRate?.toInt()?.takeIf { it > 0 },
            durationSec = duration?.toInt()?.takeIf { it > 0 },
            sizeBytes = o.num("sizeBytes", "size", "bytes", "fileSize")?.toLong()
                ?.takeIf { it > 0 },
            source = o.str("source", "provider", "service"),
            peer = o.str("peer", "peerUsername", "username", "user", "uploader", "host"),
            inLibrary = o.bool(
                "inLibrary", "alreadyInLibrary", "exists", "duplicate",
                "alreadyHave", "in_library"
            ) ?: false,
            librarySongId = o.str("librarySongId", "songId", "existingSongId")
                ?: inLibObj?.str("id", "songId"),
            matchScore = o.num("matchScore", "confidence", "score", "similarity"),
            groupLabel = o.str("group", "groupLabel") ?: groupLabel,
            addedBy = o.str("addedBy", "requestedBy"),
            lossless = o.bool("lossless") ?: (format != null && format in setOf("flac","alac","wav","aiff","aif","ape","wv")),
            belowQualityFloor = o.bool("belowQualityFloor") ?: false,
            qualityOk = o.bool("qualityOk")
        )
    }

    /** FLAC first, then other lossless, then bitrate, then size. */
    fun sortCandidates(list: List<DownloadCandidate>): List<DownloadCandidate> {
        fun rank(c: DownloadCandidate): Int = when (c.format?.lowercase()) {
            "flac" -> 0
            "alac", "wav", "aiff", "aif", "ape", "wv" -> 1
            "opus", "ogg" -> 2
            "mp3", "aac", "m4a" -> 3
            else -> 4
        }
        return list.sortedWith(
            compareBy<DownloadCandidate> { rank(it) }
                .thenByDescending { it.bitRateKbps ?: 0 }
                .thenByDescending { it.matchScore ?: 0.0 }
                .thenByDescending { it.sizeBytes ?: 0L }
        )
    }

    private fun normKey(s: String?): String =
        (s ?: "").lowercase().replace(Regex("[^a-z0-9]+"), " ").trim()

    /**
     * Group candidates: server groups win; otherwise likely matches
     * (high score, or sharing the top candidate's artist+title) first,
     * the rest under "Other results". Within a group FLAC sorts first.
     */
    fun groupCandidates(
        all: List<DownloadCandidate>,
        resolvedTitle: String? = null,
        resolvedArtist: String? = null
    ): List<DownloadGroup> {
        if (all.isEmpty()) return emptyList()
        val labelled = all.filter { !it.groupLabel.isNullOrBlank() }
        if (labelled.size == all.size) {
            return all.groupBy { it.groupLabel!! }.entries.mapIndexed { i, (label, cs) ->
                DownloadGroup(
                    label = label,
                    likely = i == 0 || label.contains("likely", true) ||
                        label.contains("best", true),
                    candidates = sortCandidates(cs)
                )
            }
        }
        val wantTitle = normKey(resolvedTitle)
        val wantArtist = normKey(resolvedArtist)
        fun isLikely(c: DownloadCandidate): Boolean {
            val score = c.matchScore
            if (score != null) return if (score > 1.0) score >= 70 else score >= 0.7
            if (wantTitle.isNotBlank()) {
                val t = normKey(c.title)
                val a = normKey(c.artist)
                val titleHit = t.contains(wantTitle) || wantTitle.contains(t)
                val artistHit = wantArtist.isBlank() ||
                    a.contains(wantArtist) || wantArtist.contains(a) ||
                    normKey(c.title).contains(wantArtist)
                return titleHit && artistHit
            }
            return false
        }
        val likely = all.filter(::isLikely)
        // No signal at all: the top FLAC-first handful is the likely set.
        val (likelySet, rest) = when {
            likely.isNotEmpty() -> likely to all.filterNot { it in likely }
            else -> sortCandidates(all).take(5).let { top ->
                top to all.filterNot { it in top }
            }
        }
        val out = mutableListOf<DownloadGroup>()
        if (likelySet.isNotEmpty()) {
            out += DownloadGroup("Likely match", true, sortCandidates(likelySet))
        }
        if (rest.isNotEmpty()) {
            out += DownloadGroup("Other results", false, sortCandidates(rest))
        }
        return out
    }

    fun searchResult(root: JsonObject, query: String): DownloadSearchResult {
        val resolved = root.obj("metadata", "resolved", "track", "match", "identified", "song")
        val resolvedTitle = resolved?.str("title", "name") ?: root.str("resolvedTitle")
        val resolvedArtist = resolved?.str("artist", "artistName") ?: root.str("resolvedArtist")
        val resolvedAlbum = resolved?.str("album", "albumName") ?: root.str("resolvedAlbum")
        val inLibrary = root.bool("alreadyInLibrary", "inLibrary") ?:
            resolved?.bool("alreadyInLibrary", "inLibrary") ?: false

        val groups = mutableListOf<DownloadGroup>()
        val serverGroups = root.arr("groups")
        if (serverGroups != null) {
            serverGroups.objects().forEachIndexed { i, g ->
                val guessLabel = listOfNotNull(
                    g.str("artistGuess"), g.str("titleGuess")
                ).joinToString(" — ").takeIf { it.isNotBlank() }
                val label = g.str("label", "title", "name") ?: guessLabel
                    ?: if (i == 0) "Likely match" else "Other results"
                val cs = (g.arr("results", "candidates", "items", "tracks")
                    ?.objects().orEmpty())
                    .mapNotNull { candidate(it, label) }
                if (cs.isNotEmpty()) {
                    groups += DownloadGroup(
                        label,
                        g.bool("likely", "isLikely") ?: (i == 0),
                        sortCandidates(cs)
                    )
                }
            }
        }
        if (groups.isEmpty()) {
            val likelyArr = root.arr("likely", "likelyMatches", "best", "bestMatches")
            val otherArr = root.arr("other", "others", "otherResults")
            val flat = root.arr("results", "candidates", "items", "tracks", "data")
            when {
                likelyArr != null || otherArr != null -> {
                    val likely = likelyArr?.objects().orEmpty()
                        .mapNotNull { candidate(it, "Likely match") }
                    val other = otherArr?.objects().orEmpty()
                        .mapNotNull { candidate(it, "Other results") }
                    if (likely.isNotEmpty()) {
                        groups += DownloadGroup("Likely match", true, sortCandidates(likely))
                    }
                    if (other.isNotEmpty()) {
                        groups += DownloadGroup("Other results", false, sortCandidates(other))
                    }
                }
                flat != null -> {
                    val all = flat.objects().mapNotNull { candidate(it) }
                    groups += groupCandidates(all, resolvedTitle, resolvedArtist)
                }
                root.arr("youtube", "youtubeResults") != null -> {
                    val all = root.arr("youtube", "youtubeResults")!!.objects()
                        .mapNotNull { candidate(it, "YouTube") }
                    if (all.isNotEmpty()) {
                        groups += DownloadGroup("YouTube", false, sortCandidates(all))
                    }
                }
            }
        }
        // A resolved track with an in-library flag marks matching rows too.
        val finalGroups = if (inLibrary) {
            groups.map { g ->
                g.copy(candidates = g.candidates.map { c ->
                    if (normKey(c.title) == normKey(resolvedTitle) ||
                        (resolvedTitle != null && normKey(c.title).contains(normKey(resolvedTitle)))
                    ) c.copy(inLibrary = true) else c
                })
            }
        } else groups
        return DownloadSearchResult(
            query = query,
            resolvedTitle = resolvedTitle,
            resolvedArtist = resolvedArtist,
            resolvedAlbum = resolvedAlbum,
            inLibrary = inLibrary,
            groups = finalGroups,
            youtubeAvailable = root.bool("youtubeAvailable", "youtubeFallback") ?: true,
            searchId = root.str("searchId"),
            coverUrl = resolved?.str("coverUrl"),
            qualityFloorKbps = root.num("qualityFloorKbps")?.toInt(),
            libraryMatches = root.arr("libraryMatches")?.objects().orEmpty().mapNotNull { m ->
                listOfNotNull(m.str("artist"), m.str("title"))
                    .joinToString(" — ").takeIf { it.isNotBlank() }
            }
        )
    }

    // ---- jobs ----

    fun job(o: JsonObject): DownloadJob? {
        val id = o.str("id", "jobId", "job_id") ?: return null
        val track = o.obj("track", "song", "candidate", "result")
        val errObj = o.obj("error")
        val progObj = o.obj("progress")
        var progress = progObj?.num("percent", "percentage")
            ?: o.num("percent", "percentage", "progressPercent")
            ?: o.num("progress")?.takeIf { progObj == null }
        if (progress != null && progress > 1.0) progress /= 100.0
        val downloaded = (progObj?.num("bytesTransferred", "downloadedBytes")
            ?: o.num("downloadedBytes", "bytesDownloaded", "downloaded", "transferredBytes")
            )?.toLong()
        val total = (progObj?.num("totalBytes")
            ?: o.num("totalBytes", "sizeBytes", "size", "bytesTotal", "total")
            )?.toLong()?.takeIf { it > 0 }
        if (progress == null && downloaded != null && total != null && total > 0) {
            progress = downloaded.toDouble() / total
        }
        val status = (o.str("status", "state", "phase") ?: "queued")
            .lowercase().replace(' ', '_')
        return DownloadJob(
            id = id,
            title = o.str("title", "name", "query")
                ?: track?.str("title", "name") ?: "Download",
            artist = o.str("artist", "artistName") ?: track?.str("artist", "artistName"),
            album = o.str("album", "albumName") ?: track?.str("album", "albumName"),
            status = status,
            progress = progress?.toFloat()?.coerceIn(0f, 1f),
            downloadedBytes = downloaded,
            totalBytes = total,
            speedBytesPerSec = (progObj?.num("speedBps", "speedBytesPerSec")
                ?: o.num("speedBytesPerSec", "speedBps", "speed", "rate", "bytesPerSec"))
                ?.toLong()?.takeIf { it > 0 },
            etaSec = o.num("etaSec", "etaSeconds", "eta")?.toLong()?.takeIf { it > 0 },
            source = o.str("source", "provider") ?: track?.str("source", "provider"),
            addedBy = o.str("addedBy", "requestedBy", "username", "user", "createdBy"),
            sharedPlaylistName = o.str("sharedPlaylistName", "playlistName")
                ?: o.obj("sharedPlaylist")?.str("name"),
            errorCode = o.str("errorCode", "code")?.takeIf { it.startsWith("DL-") }
                ?: errObj?.str("code")?.takeIf { it.startsWith("DL-") },
            errorMessage = errObj?.str("message") ?: o.str("errorMessage", "message")
                ?.takeIf { status in DownloadJob.FAILED_STATUSES },
            librarySongId = o.str("librarySongId", "songId", "importedSongId"),
            warnings = o.arr("warnings")?.objects().orEmpty().mapNotNull { w ->
                val code = w.str("code"); val msg = w.str("message")
                when {
                    code != null && msg != null -> "$code — $msg"
                    else -> msg ?: code
                }
            },
            playlistAdd = o.str("playlistAdd"),
            peer = o.str("peerUsername", "peer", "username")
        )
    }

    fun jobs(root: JsonObject): List<DownloadJob> {
        val arr = root.arr("jobs", "items", "downloads", "data")
            ?: root.obj("job")?.let { JsonArray().apply { add(it) } }
            ?: return emptyList()
        return arr.objects().mapNotNull { job(it) }
    }

    fun singleJob(root: JsonObject): DownloadJob? =
        root.obj("job")?.let { job(it) } ?: job(root)

    fun status(root: JsonObject): DownloadStatus = DownloadStatus(
        enabled = root.bool("enabled") ?: false,
        soulseekConfigured = root.obj("soulseek")?.bool("configured") ?: false,
        soulseekConnected = root.obj("soulseek")?.bool("connected"),
        youtubeEnabled = root.obj("youtube")?.bool("enabled") ?: false,
        qualityFloorKbps = root.num("qualityFloorKbps")?.toInt()
    )

    // ---- errors ----

    /**
     * Map an HTTP failure to a DownloadException. A server DL-xxx code
     * is preserved verbatim (DL-001 not configured, DL-004 confirm low
     * quality, DL-010 confirm duplicate, DL-005 expired, …). A bare
     * 404/501 with NO DL code means an old/public relay without the
     * download routes at all — that also reads as DL-001 calm state.
     */
    fun errorFrom(status: Int, body: String?, fallbackCode: String): DownloadException {
        val parsed = body?.let {
            runCatching { com.google.gson.JsonParser.parseString(it) }.getOrNull()
                ?.takeIf { e: JsonElement -> e.isJsonObject }?.asJsonObject
        }
        val errObj = parsed?.obj("error")
        val serverCode = errObj?.str("code") ?: parsed?.str("code")
        val serverMessage = errObj?.str("message") ?: parsed?.str("message")
        val serverName = errObj?.str("name") ?: parsed?.str("name")
        val notConfigured = serverCode == "DL-001" ||
            serverName == "download_disabled" ||
            ((status == 404 || status == 501) && serverCode == null)
        if (notConfigured) {
            return DownloadException(
                "DL-001",
                serverMessage ?: "The downloader is not configured on this server.",
                notConfigured = true
            )
        }
        if (serverCode != null && serverCode.startsWith("DL-")) {
            return DownloadException(
                serverCode,
                serverMessage ?: "The download could not be completed.",
                confirmKind = when (serverCode) {
                    "DL-004" -> "lowQuality"
                    "DL-010" -> "duplicate"
                    else -> null
                }
            )
        }
        val message = when {
            status == 401 || status == 403 ->
                "The server rejected the login. Check your Navidrome login in Settings."
            serverMessage != null -> serverMessage
            status in 500..599 -> "The server had a problem (HTTP $status). Try again in a bit."
            else -> "The download request failed (HTTP $status)."
        }
        return DownloadException(fallbackCode, message)
    }
}
