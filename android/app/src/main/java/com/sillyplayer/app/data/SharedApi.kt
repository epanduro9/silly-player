package com.sillyplayer.app.data

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * v3.9 HTTP client for the shared backend (shared playlists, custom
 * covers, playlist order, Free Radio). Blocking calls — Repository
 * wraps them on Dispatchers.IO and maps failures to SHRD-019 /
 * RADIO-020. The transport is injectable so a JVM harness can drive
 * the real client against a mock and assert method/path/headers/body.
 *
 * Auth mirrors Subsonic: the token is md5(password + salt); the
 * password itself never leaves the phone. One stable salt per
 * credential set keeps cover-art URLs stable for Coil's cache.
 */

data class SharedHttpResponse(val status: Int, val body: String?)

interface SharedTransport {
    fun execute(
        method: String,
        url: String,
        headers: Map<String, String>,
        body: ByteArray?,
        contentType: String?,
        readTimeoutSec: Long = 30
    ): SharedHttpResponse
}

class OkHttpSharedTransport : SharedTransport {
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    override fun execute(
        method: String,
        url: String,
        headers: Map<String, String>,
        body: ByteArray?,
        contentType: String?,
        readTimeoutSec: Long
    ): SharedHttpResponse {
        // Soulseek search waits up to ~30 s server-side; it asks for a
        // longer read window than the default 30 s.
        val http = if (readTimeoutSec == 30L) client else client.newBuilder()
            .readTimeout(readTimeoutSec, TimeUnit.SECONDS).build()
        val builder = Request.Builder().url(url)
        headers.forEach { (k, v) -> builder.header(k, v) }
        val requestBody = body?.toRequestBody(
            (contentType ?: "application/octet-stream").toMediaType()
        )
        when (method) {
            "GET" -> builder.get()
            "DELETE" -> if (requestBody != null) builder.delete(requestBody) else builder.delete()
            "POST" -> builder.post(requestBody ?: ByteArray(0).toRequestBody(null))
            "PUT" -> builder.put(requestBody ?: ByteArray(0).toRequestBody(null))
            "PATCH" -> builder.patch(requestBody ?: ByteArray(0).toRequestBody(null))
            else -> builder.method(method, requestBody)
        }
        http.newCall(builder.build()).execute().use { resp ->
            return SharedHttpResponse(resp.code, resp.body?.string())
        }
    }
}

class SharedApiClient(
    private val username: () -> String,
    private val password: () -> String,
    private val transport: SharedTransport = OkHttpSharedTransport(),
    private val baseProvider: () -> String,
    private val originProvider: () -> String
) {
    @Volatile private var cachedKey: String? = null
    @Volatile private var cachedSalt: String? = null

    private fun salt(): String {
        val key = md5(username() + "\u0000" + password())
        val existing = cachedSalt
        if (existing != null && cachedKey == key) return existing
        val fresh = UUID.randomUUID().toString().replace("-", "").take(12)
        cachedSalt = fresh
        cachedKey = key
        return fresh
    }

    private fun authHeaders(): Map<String, String> {
        val s = salt()
        return mapOf(
            "X-Navidrome-User" to username(),
            "X-Navidrome-Token" to md5(password() + s),
            "X-Navidrome-Salt" to s
        )
    }

    /** Relative coverUrl -> absolute URL Coil/Auto can load, with the
     *  u/t/s query auth the backend accepts for image loads. */
    fun resolveCoverUrl(relative: String?): String? {
        if (relative.isNullOrBlank()) return null
        val origin = originProvider().trimEnd('/')
        val abs = if (relative.startsWith("http://") || relative.startsWith("https://")) {
            // Auth rides in the query string: never send it to a
            // server-supplied absolute URL on another origin.
            val u = runCatching { java.net.URI(relative) }.getOrNull() ?: return null
            val o = runCatching { java.net.URI(origin) }.getOrNull() ?: return null
            if (u.scheme != o.scheme || u.host != o.host || u.port != o.port) return null
            relative
        } else {
            origin + if (relative.startsWith("/")) relative else "/$relative"
        }
        val s = salt()
        val sep = if (abs.contains('?')) '&' else '?'
        return abs + sep +
            "u=" + URLEncoder.encode(username(), "UTF-8") +
            "&t=" + md5(password() + s) +
            "&s=" + s
    }

    private fun call(
        method: String,
        path: String,
        jsonBody: JsonObject? = null,
        binaryBody: ByteArray? = null,
        binaryContentType: String? = null
    ): JsonObject {
        val body = binaryBody ?: jsonBody?.toString()?.toByteArray(Charsets.UTF_8)
        val contentType = binaryContentType
            ?: if (jsonBody != null) "application/json" else null
        val resp = transport.execute(method, baseProvider() + path, authHeaders(), body, contentType)
        if (resp.status !in 200..299) throw SharedParse.errorFrom(resp.status, resp.body)
        val parsed = resp.body?.takeIf { it.isNotBlank() }?.let {
            runCatching { JsonParser.parseString(it) }.getOrNull()
        }
        return parsed?.takeIf { it.isJsonObject }?.asJsonObject ?: JsonObject()
    }

    private fun enc(segment: String): String =
        URLEncoder.encode(segment, "UTF-8").replace("+", "%20")

    // ---------- radio ----------

    fun radio(): List<RadioStation> = SharedParse.radioStations(call("GET", "/radio"))

    // ---------- order / favorites ----------

    fun getOrder(): PlaylistOrder = SharedParse.order(call("GET", "/order"))

    fun putOrder(order: PlaylistOrder): PlaylistOrder {
        val body = JsonObject().apply {
            add("order", JsonArray().apply { order.order.forEach { add(it) } })
            add("favorites", JsonArray().apply { order.favorites.forEach { add(it) } })
        }
        return SharedParse.order(call("PUT", "/order", body))
    }

    // ---------- shared playlists ----------

    fun sharedPlaylists(): List<SharedPlaylistSummary> =
        SharedParse.summaries(call("GET", "/shared-playlists"))

    fun createSharedPlaylist(name: String, songs: List<Song> = emptyList()): SharedPlaylist {
        val body = JsonObject().apply {
            addProperty("name", name)
            if (songs.isNotEmpty()) add("songs", SharedParse.songsBody(songs).getAsJsonArray("songs"))
        }
        return SharedParse.playlist(call("POST", "/shared-playlists", body))
            ?: throw SharedApiException("invalid", "The server did not return the new shared playlist.")
    }

    fun sharedPlaylist(id: String): SharedPlaylist =
        SharedParse.playlist(call("GET", "/shared-playlists/${enc(id)}"))
            ?: throw SharedApiException("not_found", "That shared playlist could not be found.", 404)

    fun renameSharedPlaylist(id: String, name: String): SharedPlaylist {
        val body = JsonObject().apply { addProperty("name", name) }
        return SharedParse.playlist(call("PATCH", "/shared-playlists/${enc(id)}", body))
            ?: throw SharedApiException("invalid", "Rename did not return the playlist.")
    }

    fun deleteSharedPlaylist(id: String) {
        call("DELETE", "/shared-playlists/${enc(id)}")
    }

    /** Returns (playlist, added, skipped) — duplicates are skipped by
     *  the server and the first adder keeps who-added credit. */
    fun addSongsToShared(id: String, songs: List<Song>): Triple<SharedPlaylist, Int, Int> {
        val root = call("POST", "/shared-playlists/${enc(id)}/songs", SharedParse.songsBody(songs))
        val playlist = SharedParse.playlist(root)
            ?: throw SharedApiException("invalid", "Adding songs did not return the playlist.")
        val added = runCatching { root.get("added")?.asInt }.getOrNull() ?: 0
        val skipped = runCatching { root.get("skipped")?.asInt }.getOrNull() ?: 0
        return Triple(playlist, added, skipped)
    }

    fun removeSongFromShared(id: String, entryId: String): SharedPlaylist =
        SharedParse.playlist(call("DELETE", "/shared-playlists/${enc(id)}/songs/${enc(entryId)}"))
            ?: throw SharedApiException("invalid", "Removing the song did not return the playlist.")

    fun reorderShared(id: String, entryIds: List<String>): SharedPlaylist {
        val body = JsonObject().apply {
            add("entryIds", JsonArray().apply { entryIds.forEach { add(it) } })
        }
        return SharedParse.playlist(call("PUT", "/shared-playlists/${enc(id)}/order", body))
            ?: throw SharedApiException("invalid", "Reordering did not return the playlist.")
    }

    fun uploadSharedCover(id: String, bytes: ByteArray, contentType: String): SharedPlaylist =
        SharedParse.playlist(
            call("PUT", "/shared-playlists/${enc(id)}/cover", binaryBody = bytes, binaryContentType = contentType)
        ) ?: throw SharedApiException("invalid", "Cover upload did not return the playlist.")

    fun deleteSharedCover(id: String): SharedPlaylist =
        SharedParse.playlist(call("DELETE", "/shared-playlists/${enc(id)}/cover"))
            ?: throw SharedApiException("invalid", "Removing the cover did not return the playlist.")

    // ---------- custom covers for ordinary playlists ----------

    fun playlistCovers(): Map<String, PlaylistCover> =
        SharedParse.covers(call("GET", "/playlist-covers"))

    fun uploadPlaylistCover(playlistId: String, bytes: ByteArray, contentType: String): PlaylistCover {
        val root = call(
            "PUT", "/playlist-covers/${enc(playlistId)}",
            binaryBody = bytes, binaryContentType = contentType
        )
        return PlaylistCover(
            playlistId = playlistId,
            version = runCatching { root.get("version")?.asLong }.getOrNull(),
            coverUrl = runCatching { root.get("coverUrl")?.asString }.getOrNull()
        )
    }

    fun deletePlaylistCover(playlistId: String) {
        call("DELETE", "/playlist-covers/${enc(playlistId)}")
    }

    // ---------- v4.1 Duet Stats ----------
    // Contract (relay implements the server side): stats/settings for
    // the UI, heartbeat (~30 s in a session of 2+) and own-action
    // reports for accrual. Track snapshots are id/title/artist only —
    // never stream URLs or credentials.

    fun duetStats(): DuetStats = DuetParse.stats(call("GET", "/duet/stats"))

    /** PUT opt-in/out; returns the server's stored value. */
    fun duetSetEnabled(enabled: Boolean): Boolean {
        val body = JsonObject().apply { addProperty("enabled", enabled) }
        return DuetParse.enabled(call("PUT", "/duet/settings", body)) ?: enabled
    }

    private fun trackJson(song: Song?): com.google.gson.JsonElement {
        if (song == null || song.id.isNullOrBlank() || song.isRadio) {
            return com.google.gson.JsonNull.INSTANCE
        }
        return JsonObject().apply {
            addProperty("id", song.id)
            song.title?.let { addProperty("title", it) }
            song.artist?.let { addProperty("artist", it) }
        }
    }

    private fun membersJson(members: List<String>): JsonArray =
        JsonArray().apply { members.distinct().forEach { add(it) } }

    /** Returns (enabled, creditedSeconds) from the heartbeat reply. */
    fun duetHeartbeat(
        sessionCode: String,
        members: List<String>,
        playing: Boolean,
        track: Song?
    ): Pair<Boolean?, Long> {
        val body = JsonObject().apply {
            addProperty("sessionCode", sessionCode)
            add("members", membersJson(members))
            addProperty("playing", playing)
            add("track", trackJson(track))
        }
        val root = call("POST", "/duet/heartbeat", body)
        return DuetParse.enabled(root) to DuetParse.creditedSeconds(root)
    }

    /** Report one of MY OWN actions; returns the server's enabled flag. */
    fun duetAction(
        sessionCode: String,
        members: List<String>,
        action: String,
        track: Song?
    ): Boolean? {
        val body = JsonObject().apply {
            addProperty("sessionCode", sessionCode)
            add("members", membersJson(members))
            addProperty("action", action)
            val t = trackJson(track)
            if (!t.isJsonNull) add("track", t)
        }
        return DuetParse.enabled(call("POST", "/duet/action", body))
    }

    // ---------- v4.4 Add music downloader ----------
    // Relay /shared/v1/download/* (Soulseek + YouTube fallback), same
    // Navidrome-token auth as shared/duet. Failures keep their DL-xxx
    // code (DownloadParse.errorFrom); a missing route on an old/public
    // relay reads as "not configured" (DL-001), never a crash.

    private fun dlCall(
        method: String,
        path: String,
        jsonBody: JsonObject?,
        fallbackCode: String,
        readTimeoutSec: Long = 30
    ): JsonObject {
        val body = jsonBody?.toString()?.toByteArray(Charsets.UTF_8)
        val resp = transport.execute(
            method, baseProvider() + path, authHeaders(), body,
            if (jsonBody != null) "application/json" else null,
            readTimeoutSec
        )
        if (resp.status !in 200..299) {
            throw DownloadParse.errorFrom(resp.status, resp.body, fallbackCode)
        }
        val parsed = resp.body?.takeIf { it.isNotBlank() }?.let {
            runCatching { JsonParser.parseString(it) }.getOrNull()
        }
        return when {
            parsed == null -> JsonObject()
            parsed.isJsonObject -> parsed.asJsonObject
            parsed.isJsonArray -> JsonObject().apply { add("results", parsed.asJsonArray) }
            else -> JsonObject()
        }
    }

    /** GET /download/status — enabled / YouTube availability. */
    fun downloadStatus(): DownloadStatus =
        DownloadParse.status(dlCall("GET", "/download/status", null, "DL-001"))

    /** Search by song/artist text, or resolve a pasted
     *  YouTube/Spotify/Apple link. Sends {query} or {link}. */
    fun downloadSearch(input: String): DownloadSearchResult {
        val trimmed = input.trim()
        val body = JsonObject().apply {
            if (DownloadFormat.isLink(trimmed)) addProperty("link", trimmed)
            else addProperty("query", trimmed)
        }
        return DownloadParse.searchResult(
            dlCall("POST", "/download/search", body, "DL-003", readTimeoutSec = 75), trimmed
        )
    }

    /**
     * Start downloading one picked result (contract: {resultId,
     * allowLowQuality, allowDuplicate, addToSharedPlaylistId,
     * title/artist/album tag overrides}). DL-004/DL-010 come back as
     * confirmKind on the exception; the UI asks and resends.
     */
    fun downloadStart(
        candidate: DownloadCandidate,
        sharedPlaylistId: String? = null,
        allowLowQuality: Boolean = false,
        allowDuplicate: Boolean = false
    ): DownloadJob? {
        val body = JsonObject().apply {
            addProperty("resultId", candidate.id)
            addProperty("allowLowQuality", allowLowQuality)
            addProperty("allowDuplicate", allowDuplicate)
            sharedPlaylistId?.let { addProperty("addToSharedPlaylistId", it) }
            addProperty("title", candidate.title)
            candidate.artist?.let { addProperty("artist", it) }
            candidate.album?.let { addProperty("album", it) }
        }
        return DownloadParse.singleJob(
            dlCall("POST", "/download/start", body, "DL-007")
        )
    }

    /** YouTube fallback (contract: {source:"youtube", query|link,
     *  addToSharedPlaylistId, title/artist/album}). A Spotify/Apple
     *  link works too — the relay extracts metadata, then searches
     *  YouTube for that track. */
    fun downloadStartYoutube(
        query: String,
        title: String? = null,
        artist: String? = null,
        album: String? = null,
        sharedPlaylistId: String? = null,
        allowDuplicate: Boolean = false
    ): DownloadJob? {
        val body = JsonObject().apply {
            addProperty("source", "youtube")
            if (DownloadFormat.isLink(query)) addProperty("link", query)
            else addProperty("query", query)
            addProperty("allowDuplicate", allowDuplicate)
            sharedPlaylistId?.let { addProperty("addToSharedPlaylistId", it) }
            title?.let { addProperty("title", it) }
            artist?.let { addProperty("artist", it) }
            album?.let { addProperty("album", it) }
        }
        return DownloadParse.singleJob(
            dlCall("POST", "/download/start", body, "DL-006")
        )
    }

    fun downloadJobs(): List<DownloadJob> =
        DownloadParse.jobs(dlCall("GET", "/download/jobs", null, "DL-003"))

    fun downloadCancel(jobId: String) {
        val body = JsonObject().apply { addProperty("jobId", jobId) }
        dlCall("POST", "/download/cancel", body, "DL-011")
    }
}
