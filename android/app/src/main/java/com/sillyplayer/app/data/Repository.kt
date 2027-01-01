package com.sillyplayer.app.data

import android.content.Context
import com.google.gson.Gson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder

sealed class ApiResult<out T> {
    data class Ok<T>(val value: T) : ApiResult<T>()
    data class Err(
        val message: String,
        val code: String = "GEN-000",
        /** v4.4: downloader not configured on this server (calm state). */
        val notConfigured: Boolean = false,
        /** v4.4: "lowQuality" (DL-004) / "duplicate" (DL-010) confirm. */
        val downloadConfirm: String? = null
    ) : ApiResult<Nothing>()
}


/** Source formats that must be transcoded by the server before this
 *  phone can play them. See NavidromeRepository.needsTranscode. */
private val UNSUPPORTED_SUFFIXES = setOf(
    "alac", "m4a", "ape", "wma", "dsf", "dff", "aiff", "aif",
    "shn", "tta", "wv", "mpc", "tak", "mka"
)

/**
 * v3.0: which stream parameters to ask Navidrome for. Pure function so
 * the decision table can be exercised without a device.
 *
 * Compressed = MP3 256 kbps. Opus would sound slightly better per bit,
 * but MP3 transcoding is Navidrome's core/default profile while Opus
 * depends on the server's ffmpeg build — and a failed transcode in the
 * car is worse than a theoretical quality difference. Files already
 * compressed at/below 256 kbps stream raw (transcoding them would only
 * lose quality for no bandwidth win).
 */
object StreamPolicy {
    const val COMPRESSED_BITRATE = 256
    private val ALREADY_COMPRESSED = setOf("mp3", "ogg", "opus", "aac")

    fun streamParams(
        quality: StreamQuality,
        metered: Boolean,
        suffix: String?,
        bitRate: Int?,
        undecodable: Boolean
    ): Map<String, String> {
        val compressed = when (quality) {
            StreamQuality.AUTO -> metered
            StreamQuality.ALWAYS_LOSSLESS -> false
            StreamQuality.ALWAYS_COMPRESSED -> true
        }
        if (!compressed) {
            // Lossless path: raw, except formats the phone cannot decode
            // (ALAC etc.) which the server converts to FLAC.
            return if (undecodable) mapOf("format" to "flac") else emptyMap()
        }
        val sfx = suffix?.lowercase()
        if (!undecodable && sfx in ALREADY_COMPRESSED && bitRate != null && bitRate <= COMPRESSED_BITRATE) {
            return emptyMap()
        }
        // Also covers undecodable formats: on mobile data ALAC goes
        // straight to MP3 256 instead of a lossless FLAC stream.
        return mapOf("format" to "mp3", "maxBitRate" to COMPRESSED_BITRATE.toString())
    }
}

class NavidromeRepository(
    private val context: Context,
    val creds: CredentialStore,
    val settings: SettingsStore
) {
    private val gson = Gson()
    private val http = OkHttpClient()

    /** v3.9 shared backend client (shared playlists / covers / order /
     *  Free Radio). Auth reuses the Navidrome login via md5 token. */
    val shared = SharedApiClient(
        { creds.username }, { creds.password },
        baseProvider = { AppConfig.sharedApiBase(creds.serverUrl) },
        originProvider = { AppConfig.playerOrigin(creds.serverUrl) }
    )

    /** Custom playlist covers by Navidrome playlist id, refreshed with
     *  the shared data and read synchronously by list/detail/Auto art
     *  resolution. Values are resolved absolute URLs (auth included). */
    @Volatile
    var playlistCoverUrls: Map<String, String> = emptyMap()
        private set

    @Volatile
    private var api: SubsonicApi? = null

    fun api(): SubsonicApi {
        var a = api
        if (a == null) {
            a = buildSubsonicApi(creds.serverUrl, { creds.username }, { creds.password })
            api = a
        }
        return a
    }

    fun rebuildApi() {
        api = buildSubsonicApi(creds.serverUrl, { creds.username }, { creds.password })
    }

    private fun <T> ok(value: T): ApiResult<T> = ApiResult.Ok(value)

    private fun err(e: Exception, code: String = "SRV-001"): ApiResult.Err {
        // Cancellation is not a failure. v2.2 caught CancellationException
        // in every repository method and mapped it to SRV-001 with the raw
        // message "The coroutine scope left the composition" — the owner saw
        // that as a server error whenever a screen's load was cancelled by
        // a tab switch. Rethrow it here as a backstop so no catch site can
        // ever report it again.
        if (e is CancellationException) throw e
        val mapped = mapError(context, e, code)
        ErrorLog.log(mapped)
        return ApiResult.Err(mapped.message, mapped.code)
    }

    /** Returns the mapped AppError when the Subsonic response is not ok, else null. */
    private fun checkStatus(r: SubsonicResponse, areaCode: String? = null): AppError? {
        val resp = r.response ?: return AppError("SRV-001", "Empty response from server").also { ErrorLog.log(it) }
        if (resp.status != "ok") {
            val mapped = mapSubsonicError(resp.error?.code, resp.error?.message)
            val final = if (mapped.code == "SRV-008" && areaCode != null) AppError(areaCode, mapped.message) else mapped
            ErrorLog.log(final)
            return final
        }
        return null
    }

    fun serverHost(): String? = runCatching {
        android.net.Uri.parse(creds.serverUrl).host
    }.getOrNull()

    suspend fun ping(): ApiResult<Boolean> = withContext(Dispatchers.IO) {
        try {
            val r = api().ping()
            val e = checkStatus(r)
            if (e != null) ApiResult.Err(e.message, e.code) else ok(true)
        } catch (e: CancellationException) { throw e } catch (e: Exception) { err(e) }
    }

    /**
     * v3.4: silent reachability probe for the background keep-warm loop.
     * Unlike [ping] it never logs — a failed warm-up during a network
     * hiccup is expected background noise, not a Diagnostics entry.
     * The request itself is the point: it keeps DNS + TCP + TLS to the
     * server warm so the next track transition doesn't start with a
     * cold, screen-off DNS lookup (the Dec 17 PLAY-004 GaiExceptions).
     */
    suspend fun pingQuiet(): Boolean = withContext(Dispatchers.IO) {
        try {
            api().ping().response?.status == "ok"
        } catch (e: CancellationException) { throw e } catch (e: Exception) { false }
    }

    suspend fun getArtists(): ApiResult<List<Artist>> = withContext(Dispatchers.IO) {
        try {
            val r = api().getArtists()
            val e = checkStatus(r)
            if (e != null) ApiResult.Err(e.message, e.code)
            // Subsonic groups artists under letter indexes
            // (artists.index[].artist[]); flatten, dedupe by id (a repeated
            // id would crash the lazy list on duplicate keys), sort by name.
            else ok(
                r.response?.artists?.index.orEmpty()
                    .flatMap { it.artist.orEmpty() }
                    .distinctBy { it.id ?: "name:${it.name}" }
                    .sortedBy { it.name?.lowercase() ?: "" }
            )
        } catch (e: CancellationException) { throw e } catch (e: Exception) { err(e) }
    }

    suspend fun getArtist(id: String): ApiResult<ArtistDetail> = withContext(Dispatchers.IO) {
        try {
            val r = api().getArtist(id)
            val e = checkStatus(r)
            val a = r.response?.artist
            if (e != null) ApiResult.Err(e.message, e.code) else if (a == null) ApiResult.Err("Artist not found") else ok(a)
        } catch (e: CancellationException) { throw e } catch (e: Exception) { err(e) }
    }

    /** type: alphabeticalByName | alphabeticalByArtist | frequent | recent | byGenre ... */
    suspend fun getAlbums(type: String, size: Int = 100, offset: Int = 0, genre: String? = null): ApiResult<List<Album>> =
        withContext(Dispatchers.IO) {
            try {
                val r = api().getAlbumList2(type, size, offset, genre)
                val e = checkStatus(r)
                if (e != null) ApiResult.Err(e.message, e.code) else ok(r.response?.albumList2?.album.orEmpty())
            } catch (e: CancellationException) { throw e } catch (e: Exception) { err(e) }
        }

    suspend fun getAllAlbums(): List<Album> =
        when (val r = getAllAlbumsResult()) {
            is ApiResult.Ok -> r.value
            is ApiResult.Err -> emptyList()
        }

    /** All albums, paged. The first page is checked as an ApiResult so a
     *  server failure surfaces with its code instead of an empty list. */
    suspend fun getAllAlbumsResult(): ApiResult<List<Album>> {
        val out = mutableListOf<Album>()
        var offset = 0
        while (offset < 10000) {
            when (val r = getAlbums("alphabeticalByName", 100, offset)) {
                is ApiResult.Ok -> {
                    if (r.value.isEmpty()) break
                    out += r.value
                    offset += r.value.size
                    if (r.value.size < 100) break
                }
                is ApiResult.Err -> return if (out.isEmpty()) r else ApiResult.Ok(out)
            }
        }
        return ApiResult.Ok(out)
    }

    suspend fun getAlbum(id: String): ApiResult<Album> = withContext(Dispatchers.IO) {
        try {
            val r = api().getAlbum(id)
            val e = checkStatus(r)
            val a = r.response?.album
            if (e != null) ApiResult.Err(e.message, e.code) else if (a == null) ApiResult.Err("Album not found") else ok(a)
        } catch (e: CancellationException) { throw e } catch (e: Exception) { err(e) }
    }

    /** Album with its songs — getAlbum returns songs inside `song` list on the album object in Navidrome. */
    suspend fun getAlbumSongs(id: String): ApiResult<List<Song>> = withContext(Dispatchers.IO) {
        try {
            val r = api().getAlbum(id)
            val e = checkStatus(r)
            if (e != null) ApiResult.Err(e.message, e.code)
            else ok(r.response?.album?.song.orEmpty())
        } catch (e: CancellationException) { throw e } catch (e: Exception) { err(e) }
    }

    suspend fun getSong(id: String): ApiResult<Song> = withContext(Dispatchers.IO) {
        try {
            val r = api().getSong(id)
            val e = checkStatus(r)
            val s = r.response?.song
            if (e != null) ApiResult.Err(e.message, e.code) else if (s == null) ApiResult.Err("Song not found") else ok(s)
        } catch (e: CancellationException) { throw e } catch (e: Exception) { err(e) }
    }

    suspend fun getPlaylists(): ApiResult<List<Playlist>> = withContext(Dispatchers.IO) {
        try {
            val r = api().getPlaylists()
            val e = checkStatus(r, "PLST-005")
            if (e != null) ApiResult.Err(e.message, e.code) else ok(r.response?.playlists?.playlist.orEmpty())
        } catch (e: CancellationException) { throw e } catch (e: Exception) { err(e, "PLST-005") }
    }

    suspend fun getPlaylist(id: String): ApiResult<Playlist> = withContext(Dispatchers.IO) {
        try {
            val r = api().getPlaylist(id)
            val e = checkStatus(r, "PLST-005")
            val p = r.response?.playlist
            if (e != null) ApiResult.Err(e.message, e.code) else if (p == null) ApiResult.Err("Playlist not found") else ok(p)
        } catch (e: CancellationException) { throw e } catch (e: Exception) { err(e, "PLST-005") }
    }

    suspend fun createPlaylist(name: String): ApiResult<Playlist> = withContext(Dispatchers.IO) {
        try {
            val r = api().createPlaylist(name)
            val e = checkStatus(r, "PLST-005")
            val p = r.response?.playlist
            if (e != null) ApiResult.Err(e.message, e.code) else if (p == null) ApiResult.Err("Could not create playlist") else ok(p)
        } catch (e: CancellationException) { throw e } catch (e: Exception) { err(e, "PLST-005") }
    }

    suspend fun updatePlaylistName(playlistId: String, name: String): ApiResult<Boolean> = withContext(Dispatchers.IO) {
        try {
            val r = api().updatePlaylist(playlistId, name = name)
            val e = checkStatus(r, "PLST-005")
            if (e != null) ApiResult.Err(e.message, e.code) else ok(true)
        } catch (e: CancellationException) { throw e } catch (e: Exception) { err(e, "PLST-005") }
    }

    suspend fun addSongToPlaylist(playlistId: String, songId: String): ApiResult<Boolean> = withContext(Dispatchers.IO) {
        try {
            val r = api().updatePlaylist(playlistId, songIdToAdd = songId)
            val e = checkStatus(r, "PLST-005")
            if (e != null) ApiResult.Err(e.message, e.code) else ok(true)
        } catch (e: CancellationException) { throw e } catch (e: Exception) { err(e, "PLST-005") }
    }

    /** v3.9: add a whole album/artist to a playlist in one call
     *  (repeated songIdToAdd). Radio songs have no library id and are
     *  filtered out. */
    suspend fun addSongsToPlaylist(playlistId: String, songs: List<Song>): ApiResult<Boolean> =
        withContext(Dispatchers.IO) {
            try {
                val ids = songs.mapNotNull { it.id }.filter { !RadioModel.isRadioId(it) }
                if (ids.isEmpty()) return@withContext ok(true)
                val r = api().updatePlaylistAddMany(playlistId, ids)
                val e = checkStatus(r, "PLST-005")
                if (e != null) ApiResult.Err(e.message, e.code) else ok(true)
            } catch (e: CancellationException) { throw e } catch (e: Exception) { err(e, "PLST-005") }
        }

    /** v3.9: create a playlist already containing [songs] (whole
     *  album/artist into a new playlist). */
    suspend fun createPlaylistWithSongs(name: String, songs: List<Song>): ApiResult<Playlist> =
        withContext(Dispatchers.IO) {
            try {
                val ids = songs.mapNotNull { it.id }.filter { !RadioModel.isRadioId(it) }
                val r = if (ids.isEmpty()) api().createPlaylist(name)
                    else api().createPlaylistWithSongs(name, ids)
                val e = checkStatus(r, "PLST-005")
                val pl = r.response?.playlist
                if (e != null) ApiResult.Err(e.message, e.code)
                else if (pl == null) ApiResult.Err("Could not create playlist") else ok(pl)
            } catch (e: CancellationException) { throw e } catch (e: Exception) { err(e, "PLST-005") }
        }

    suspend fun removeSongFromPlaylist(playlistId: String, index: Int): ApiResult<Boolean> = withContext(Dispatchers.IO) {
        try {
            val r = api().updatePlaylist(playlistId, songIndexToRemove = index)
            val e = checkStatus(r, "PLST-005")
            if (e != null) ApiResult.Err(e.message, e.code) else ok(true)
        } catch (e: CancellationException) { throw e } catch (e: Exception) { err(e, "PLST-005") }
    }

    suspend fun deletePlaylist(id: String): ApiResult<Boolean> = withContext(Dispatchers.IO) {
        try {
            val r = api().deletePlaylist(id)
            val e = checkStatus(r, "PLST-005")
            if (e != null) ApiResult.Err(e.message, e.code) else ok(true)
        } catch (e: CancellationException) { throw e } catch (e: Exception) { err(e, "PLST-005") }
    }

    suspend fun getStarredSongs(): ApiResult<List<Song>> = withContext(Dispatchers.IO) {
        try {
            val r = api().getStarred()
            val e = checkStatus(r)
            if (e != null) ApiResult.Err(e.message, e.code) else ok(r.response?.starred?.song.orEmpty())
        } catch (e: CancellationException) { throw e } catch (e: Exception) { err(e) }
    }

    suspend fun star(id: String): ApiResult<Boolean> = withContext(Dispatchers.IO) {
        try {
            val r = api().star(id)
            val e = checkStatus(r)
            if (e != null) ApiResult.Err(e.message, e.code) else ok(true)
        } catch (e: CancellationException) { throw e } catch (e: Exception) { err(e) }
    }

    suspend fun unstar(id: String): ApiResult<Boolean> = withContext(Dispatchers.IO) {
        try {
            val r = api().unstar(id)
            val e = checkStatus(r)
            if (e != null) ApiResult.Err(e.message, e.code) else ok(true)
        } catch (e: CancellationException) { throw e } catch (e: Exception) { err(e) }
    }

    suspend fun getRandomSongs(size: Int = 50, genre: String? = null): ApiResult<List<Song>> = withContext(Dispatchers.IO) {
        try {
            val r = api().getRandomSongs(size, genre)
            val e = checkStatus(r)
            if (e != null) ApiResult.Err(e.message, e.code) else ok(r.response?.randomSongs?.song.orEmpty())
        } catch (e: CancellationException) { throw e } catch (e: Exception) { err(e) }
    }

    suspend fun search(
        query: String,
        songCount: Int = 25,
        albumCount: Int = 10,
        artistCount: Int = 10
    ): ApiResult<Triple<List<Artist>, List<Album>, List<Song>>> = withContext(Dispatchers.IO) {
        try {
            val r = api().search3(query, songCount, albumCount, artistCount)
            val e = checkStatus(r)
            val sr = r.response?.searchResult3
            if (e != null) ApiResult.Err(e.message, e.code)
            else ok(Triple(sr?.artist.orEmpty(), sr?.album.orEmpty(), sr?.song.orEmpty()))
        } catch (e: CancellationException) { throw e } catch (e: Exception) { err(e) }
    }

    /** Recently played songs, fetched concurrently (v2.2 fetched up to 30
     *  songs one network call at a time on every Home refresh). Order is
     *  preserved; songs dropped from the library are skipped. Capped at
     *  [limit] (v3.0): Home shows a row, not 30 — 30 concurrent calls on
     *  mobile data was a connection storm for a dozen visible cards. */
    suspend fun getRecentSongs(limit: Int = 12): List<Song> = coroutineScope {
        settings.recentSongIds.take(limit).map { id ->
            async {
                when (val r = getSong(id)) {
                    is ApiResult.Ok -> r.value
                    is ApiResult.Err -> null
                }
            }
        }.awaitAll().filterNotNull()
    }

    /**
     * "More like this" picks for a song: same artist's songs first, then
     * same genre, then random. Album fetches are concurrent and capped —
     * v2.2 walked EVERY album of the artist sequentially (79 calls for
     * Masayoshi Takanaka) on every Discovery visit, which is a big part of
     * why the phone lagged. Six albums is plenty of picks.
     */
    suspend fun moreLikeThisPicks(song: Song, maxAlbums: Int = 6): List<Song> {
        val picks = mutableListOf<Song>()
        val artistId = song.artistId
        if (!artistId.isNullOrBlank()) {
            when (val r = getArtist(artistId)) {
                is ApiResult.Ok -> {
                    val albumIds = r.value.album.orEmpty()
                        .mapNotNull { it.id }
                        .shuffled()
                        .take(maxAlbums)
                    val perAlbum = coroutineScope {
                        albumIds.map { id ->
                            async {
                                when (val ar = getAlbumSongs(id)) {
                                    is ApiResult.Ok -> ar.value.filter { it.id != song.id }
                                    is ApiResult.Err -> emptyList()
                                }
                            }
                        }.awaitAll()
                    }
                    perAlbum.forEach { picks += it }
                }
                is ApiResult.Err -> {}
            }
        }
        if (picks.size < 10 && !song.genre.isNullOrBlank()) {
            when (val r = getRandomSongs(30, song.genre)) {
                is ApiResult.Ok -> picks += r.value.filter { it.id != song.id }
                is ApiResult.Err -> {}
            }
        }
        if (picks.isEmpty()) {
            when (val r = getRandomSongs(25)) {
                is ApiResult.Ok -> picks += r.value.filter { it.id != song.id }
                is ApiResult.Err -> {}
            }
        }
        return picks.distinctBy { it.id }.shuffled()
    }

    /**
     * v3.9: every song by one artist (Artist Shuffle / add whole
     * artist to a playlist). Served from the cached whole-library
     * list when possible — one search3 total instead of walking up to
     * 79 album fetches (Takanaka) — with a bounded album walk as the
     * fallback when the library list cannot load.
     */
    suspend fun artistSongs(artistId: String, artistName: String? = null): List<Song> {
        allSongsCached()?.let { all ->
            val mine = all.filter {
                it.artistId == artistId ||
                    (artistName != null && it.artist.equals(artistName, ignoreCase = true))
            }
            if (mine.isNotEmpty()) return mine
        }
        val albums = when (val r = getArtist(artistId)) {
            is ApiResult.Ok -> r.value.album.orEmpty().mapNotNull { it.id }
            is ApiResult.Err -> return emptyList()
        }
        val gate = kotlinx.coroutines.sync.Semaphore(8)
        val perAlbum = coroutineScope {
            albums.map { id ->
                async {
                    gate.withPermit {
                        when (val r = getAlbumSongs(id)) {
                            is ApiResult.Ok -> r.value
                            is ApiResult.Err -> emptyList()
                        }
                    }
                }
            }.awaitAll()
        }
        return perAlbum.flatten().distinctBy { it.id }
    }

    // ---------- Whole-library cache + Moods (v3.0) ----------

    @Volatile private var allSongsCache: Pair<Long, List<Song>>? = null
    private val allSongsMutex = kotlinx.coroutines.sync.Mutex()

    /**
     * Every song in the library via ONE search3 call (empty query),
     * cached 5 minutes and shared by Library > Songs, Android Auto's
     * Songs node, and Moods. Before v3.0 the phone Songs list walked
     * every album with unbounded concurrency (hundreds of simultaneous
     * calls — on mobile data that storm is what timed out as SRV-001),
     * while Auto already used search3. Returns null when the server
     * gives nothing for an empty query, so callers can fall back.
     */
    suspend fun allSongsCached(force: Boolean = false): List<Song>? {
        val now = System.currentTimeMillis()
        allSongsCache?.let { (at, songs) ->
            if (!force && now - at < 5 * 60 * 1000L) return songs
        }
        return allSongsMutex.withLock {
            val cached = allSongsCache
            if (!force && cached != null &&
                System.currentTimeMillis() - cached.first < 5 * 60 * 1000L
            ) {
                return@withLock cached.second
            }
            when (val r = search("", songCount = 10000, albumCount = 0, artistCount = 0)) {
                is ApiResult.Ok -> {
                    val songs = r.value.third.distinctBy { it.id }
                    if (songs.isEmpty()) null
                    else {
                        allSongsCache = System.currentTimeMillis() to songs
                        songs
                    }
                }
                is ApiResult.Err -> null
            }
        }
    }

    /**
     * A shuffled queue matching [mood] (see Moods.kt for the honest
     * heuristics). Built from the cached whole-library list — one
     * search3 call at most, never a per-album walk — so tapping a mood
     * in the car on mobile data is fast. Falls back to random songs
     * filtered the same way if the library list cannot load.
     */
    suspend fun moodQueue(mood: Mood, count: Int = 40): List<Song> {
        val library = allSongsCached()
        if (!library.isNullOrEmpty()) {
            return MoodMatcher.pickQueue(mood, library, count)
        }
        return when (val r = getRandomSongs(100)) {
            is ApiResult.Ok -> MoodMatcher.pickQueue(mood, r.value, count)
            is ApiResult.Err -> emptyList()
        }
    }

    // ---------- URLs ----------

    /** Formats Android/ExoPlayer cannot decode without the FFmpeg
     *  extension. "m4a" is here because ALAC hides in .m4a containers
     *  (the owner's Voyager album): the suffix alone cannot tell ALAC from
     *  AAC, and raw ALAC plays as silence — the timeline advances, no
     *  error, no sound. Transcoding m4a to FLAC is lossless for ALAC
     *  and a lossless wrap for AAC, so nothing audible is lost either
     *  way. Everything else (FLAC/MP3/OGG/Opus/WAV) stays raw. */
    fun needsTranscode(song: Song): Boolean {
        if (song.isRadio) return false // live station stream, played as-is
        val suffix = song.suffix?.lowercase()
        if (suffix != null && suffix in UNSUPPORTED_SUFFIXES) return true
        val id = song.id
        return id != null && id in settings.transcodeSongIds
    }

    fun streamUrl(song: Song): String {
        // v3.9 Free Radio: the public live stream URL, no Navidrome
        // auth, no transcode policy.
        song.radioStream?.let { return it }
        val extra = StreamPolicy.streamParams(
            quality = settings.streamQuality,
            metered = isMetered(context),
            suffix = song.suffix,
            bitRate = song.bitRate,
            undecodable = needsTranscode(song)
        )
        return authedUrl(creds.serverUrl, creds.username, creds.password, "stream", mapOf("id" to (song.id ?: "")) + extra, settings.authSaltFor(creds.username))
    }

    /** Downloads always fetch original quality (transcoding only formats
     *  the phone cannot decode, to FLAC) — the v3.0 mobile-data streaming
     *  compression must not shrink the offline library. */
    fun downloadUrl(song: Song): String {
        val extra = if (needsTranscode(song)) mapOf("format" to "flac") else emptyMap()
        return authedUrl(creds.serverUrl, creds.username, creds.password, "stream", mapOf("id" to (song.id ?: "")) + extra, settings.authSaltFor(creds.username))
    }

    fun coverArtUrl(coverArtId: String?, size: Int = 500): String? {
        if (coverArtId.isNullOrBlank()) return null
        return authedUrl(creds.serverUrl, creds.username, creds.password, "getCoverArt", mapOf("id" to coverArtId, "size" to size.toString()), settings.authSaltFor(creds.username))
    }

    /** Resolves artwork for a song/album: downloaded file first (works
     *  offline and survives style switches), then custom override, then
     *  server cover art. [size] is the pixel size asked of the server —
     *  list thumbnails ask for 200, cards 400, the player 800, so small
     *  rows never download full-size art. Downloaded/custom art ignores
     *  the size (it is already a local file). */
    fun artworkUrlFor(song: Song, size: Int = 500): String? {
        // v3.9 Free Radio station art.
        if (song.isRadio) return song.radioArt
        // Downloaded cover art wins: it is a file:// URI, loads instantly
        // from disk, and keeps working with no network.
        com.sillyplayer.app.playback.DownloadedFiles.downloadedArtUri(context, song)?.let { return it }
        val albumId = song.albumId
        if (albumId != null) {
            settings.customArtwork[albumId]?.let { return it }
        }
        // Fallback chain: the song's own cover id, then the album id,
        // then the artist id (Navidrome's getCoverArt resolves all
        // three). A track with no embedded art in an album that has
        // some — or an artist with an image — still shows a picture
        // instead of a blank square.
        return coverArtUrl(song.coverArt, size)
            ?: coverArtUrl(song.albumId, size)
            ?: coverArtUrl(song.artistId, size)
    }

    /**
     * Artwork URL another process can actually open (Android Auto,
     * notification shade): http(s) only. Downloaded-art file:// URIs
     * and picked-image content:// URIs are app-private — handing one to
     * Auto is exactly how a song with perfectly good art rendered as a
     * blank grey square in the car. Null means "no remote art"; the
     * caller supplies generated placeholder bytes instead.
     */
    fun remoteArtworkUrlFor(song: Song, size: Int = 500): String? {
        if (song.isRadio) return song.radioArt?.takeIf { it.startsWith("http") }
        song.albumId?.let { albumId ->
            settings.customArtwork[albumId]
                ?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
                ?.let { return it }
        }
        return coverArtUrl(song.coverArt, size)
            ?: coverArtUrl(song.albumId, size)
            ?: coverArtUrl(song.artistId, size)
    }

    fun artworkUrlForAlbum(album: Album, size: Int = 500): String? {
        album.id?.let { settings.customArtwork[it]?.let { u -> return u } }
        return coverArtUrl(album.coverArt, size)
            ?: coverArtUrl(album.id, size)
            ?: coverArtUrl(album.artistId, size)
    }

    /** Remote-only album art for Android Auto (see remoteArtworkUrlFor). */
    fun remoteArtworkUrlForAlbum(album: Album, size: Int = 400): String? {
        album.id?.let { id ->
            settings.customArtwork[id]
                ?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
                ?.let { return it }
        }
        return coverArtUrl(album.coverArt, size)
            ?: coverArtUrl(album.id, size)
            ?: coverArtUrl(album.artistId, size)
    }

    /** Artwork for an ordinary playlist: the user's custom cover
     *  (v3.9, uploaded via the shared backend) wins over the server's
     *  coverArt, everywhere playlists render. */
    fun artworkUrlForPlaylist(pl: Playlist, size: Int = 400): String? =
        pl.id?.let { playlistCoverUrls[it] } ?: coverArtUrl(pl.coverArt, size)

    fun customCoverUrl(playlistId: String?): String? =
        playlistId?.let { playlistCoverUrls[it] }

    // ---------- v3.9 shared backend (playlists/covers/order/radio) ----------
    // Blocking client calls wrapped on IO; failures map to SHRD-019
    // (radio: RADIO-020) with the server's plain message preserved.

    private fun sharedErr(e: Exception, code: String = "SHRD-019"): ApiResult.Err {
        if (e is CancellationException) throw e
        val mapped = when (e) {
            is SharedApiException -> AppError(
                code,
                when (e.serverCode) {
                    "unauthorized" -> "The shared-playlists server rejected the login. Check your Navidrome login in Settings."
                    "not_found" -> e.message ?: "That could not be found."
                    "too_large" -> "That image is too large to upload as a cover."
                    "invalid" -> e.message ?: "The server refused that request."
                    else -> e.message ?: "The shared server could not do that."
                },
                "server code: ${e.serverCode}" + if (e.httpStatus > 0) " (HTTP ${e.httpStatus})" else ""
            )
            else -> mapError(context, e, code).copy(code = code)
        }
        ErrorLog.log(mapped)
        return ApiResult.Err(mapped.message, mapped.code)
    }

    private suspend fun <T> sharedCall(
        code: String = "SHRD-019",
        block: () -> T
    ): ApiResult<T> = withContext(Dispatchers.IO) {
        try {
            ok(block())
        } catch (e: CancellationException) { throw e } catch (e: Exception) { sharedErr(e, code) }
    }

    suspend fun radioStations(): ApiResult<List<RadioStation>> =
        sharedCall("RADIO-020") { shared.radio() }

    suspend fun playlistOrder(): ApiResult<PlaylistOrder> =
        sharedCall { shared.getOrder() }

    suspend fun savePlaylistOrder(order: PlaylistOrder): ApiResult<PlaylistOrder> =
        sharedCall { shared.putOrder(order) }

    suspend fun sharedPlaylists(): ApiResult<List<SharedPlaylistSummary>> =
        sharedCall { shared.sharedPlaylists() }

    suspend fun sharedPlaylist(id: String): ApiResult<SharedPlaylist> =
        sharedCall { shared.sharedPlaylist(id) }

    suspend fun createSharedPlaylist(
        name: String,
        songs: List<Song> = emptyList()
    ): ApiResult<SharedPlaylist> = sharedCall { shared.createSharedPlaylist(name, songs) }

    suspend fun renameSharedPlaylist(id: String, name: String): ApiResult<SharedPlaylist> =
        sharedCall { shared.renameSharedPlaylist(id, name) }

    suspend fun deleteSharedPlaylist(id: String): ApiResult<Boolean> =
        sharedCall { shared.deleteSharedPlaylist(id); true }

    suspend fun addSongsToShared(
        id: String,
        songs: List<Song>
    ): ApiResult<Triple<SharedPlaylist, Int, Int>> =
        sharedCall { shared.addSongsToShared(id, songs) }

    suspend fun removeSongFromShared(id: String, entryId: String): ApiResult<SharedPlaylist> =
        sharedCall { shared.removeSongFromShared(id, entryId) }

    suspend fun reorderShared(id: String, entryIds: List<String>): ApiResult<SharedPlaylist> =
        sharedCall { shared.reorderShared(id, entryIds) }

    suspend fun uploadSharedCover(
        id: String,
        bytes: ByteArray,
        contentType: String
    ): ApiResult<SharedPlaylist> = sharedCall { shared.uploadSharedCover(id, bytes, contentType) }

    suspend fun deleteSharedCover(id: String): ApiResult<SharedPlaylist> =
        sharedCall { shared.deleteSharedCover(id) }

    /** Refresh the custom-cover map used by artwork resolution.
     *  Returns the resolved id -> URL map. */
    suspend fun refreshPlaylistCovers(): ApiResult<Map<String, String>> =
        sharedCall {
            val covers = shared.playlistCovers()
            val resolved = covers.mapNotNull { (id, cover) ->
                shared.resolveCoverUrl(cover.coverUrl)?.let { id to it }
            }.toMap()
            playlistCoverUrls = resolved
            resolved
        }

    suspend fun uploadPlaylistCover(
        playlistId: String,
        bytes: ByteArray,
        contentType: String
    ): ApiResult<String?> = sharedCall {
        val cover = shared.uploadPlaylistCover(playlistId, bytes, contentType)
        val url = shared.resolveCoverUrl(cover.coverUrl)
        if (url != null) playlistCoverUrls = playlistCoverUrls + (playlistId to url)
        url
    }

    suspend fun deletePlaylistCover(playlistId: String): ApiResult<Boolean> =
        sharedCall {
            shared.deletePlaylistCover(playlistId)
            playlistCoverUrls = playlistCoverUrls - playlistId
            true
        }

    /** Resolved cover URL for a shared playlist summary/full. */
    fun sharedCoverUrl(coverUrl: String?): String? = shared.resolveCoverUrl(coverUrl)

    // ---------- v4.1 karaoke lyrics ----------
    // Structured (OpenSubsonic) first, classic artist/title second.
    // "No lyrics on the server" is a normal Ok(null), not an error;
    // only a transport failure surfaces LYR-021 so the UI can offer
    // Retry instead of claiming the song has no lyrics.

    suspend fun getLyrics(song: Song): ApiResult<LyricsResult?> =
        withContext(Dispatchers.IO) {
            if (song.isRadio) return@withContext ok(null)
            var transportFailed = false
            val id = song.id
            if (!id.isNullOrBlank()) {
                try {
                    val r = api().getLyricsBySongId(id)
                    if (checkStatusQuiet(r)) {
                        val candidates = r.response?.lyricsList?.structuredLyrics.orEmpty()
                        // Synced first, then any with lines.
                        val ordered = candidates.sortedByDescending { it.synced == true }
                        for (candidate in ordered) {
                            val parsed = LyricsParser.fromStructured(
                                candidate.line.orEmpty().map { it.start to (it.value ?: "") },
                                candidate.synced
                            )
                            if (parsed != null && !parsed.isEmpty) return@withContext ok(parsed)
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    transportFailed = true
                }
            }
            val artist = song.artist?.takeIf { it.isNotBlank() }
            val title = song.title?.takeIf { it.isNotBlank() }
            if (artist != null && title != null) {
                try {
                    val r = api().getLyrics(artist, title)
                    if (checkStatusQuiet(r)) {
                        val parsed = LyricsParser.fromPlainText(r.response?.lyrics?.value)
                        if (parsed != null && !parsed.isEmpty) return@withContext ok(parsed)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    transportFailed = true
                }
            }
            if (transportFailed) {
                val mapped = AppError(
                    "LYR-021",
                    "Lyrics could not load — check the connection and try again."
                )
                ErrorLog.log(mapped)
                ApiResult.Err(mapped.message, mapped.code)
            } else {
                ok(null)
            }
        }

    /** Status check without logging: a missing-lyrics error response
     *  from the server is expected, not a Diagnostics entry. */
    private fun checkStatusQuiet(r: SubsonicResponse): Boolean =
        r.response?.status == "ok"

    // ---------- v4.1 Duet Stats ----------
    // Stats/settings surface DUET-022; heartbeat/action are quiet
    // background reports — a failed one is retried by the next
    // heartbeat and must never toast or fill Diagnostics.

    suspend fun duetStats(): ApiResult<DuetStats> = sharedCall("DUET-022") {
        shared.duetStats().also { settings.duetEnabledCache = it.enabled }
    }

    suspend fun duetSetEnabled(enabled: Boolean): ApiResult<Boolean> =
        sharedCall("DUET-022") {
            shared.duetSetEnabled(enabled).also { settings.duetEnabledCache = it }
        }

    /** Quiet heartbeat; returns the server's enabled flag when known. */
    suspend fun duetHeartbeatQuiet(
        sessionCode: String,
        members: List<String>,
        playing: Boolean,
        track: Song?
    ): Boolean? = withContext(Dispatchers.IO) {
        try {
            val (enabled, _) = shared.duetHeartbeat(sessionCode, members, playing, track)
            if (enabled != null) settings.duetEnabledCache = enabled
            enabled
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    /** Quiet own-action report; returns the server's enabled flag. */
    suspend fun duetActionQuiet(
        sessionCode: String,
        members: List<String>,
        action: String,
        track: Song?
    ): Boolean? = withContext(Dispatchers.IO) {
        try {
            val enabled = shared.duetAction(sessionCode, members, action, track)
            if (enabled != null) settings.duetEnabledCache = enabled
            enabled
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    // ---------- v4.4 Recently Added (Home) ----------
    // Newest albums first (getAlbumList2 type=newest, falling back to
    // type=recent), plus their songs newest-first for tap-to-play rows.
    // Song order uses the server `created` stamp when present, else
    // newest-album order. Bounded: 12 albums, songs from the first 6.

    suspend fun recentlyAdded(): Pair<List<Album>, List<Song>> {
        var albums = when (val r = getAlbums("newest", 12)) {
            is ApiResult.Ok -> r.value
            is ApiResult.Err -> emptyList()
        }
        if (albums.isEmpty()) {
            albums = when (val r = getAlbums("recent", 12)) {
                is ApiResult.Ok -> r.value
                is ApiResult.Err -> emptyList()
            }
        }
        if (albums.isEmpty()) return emptyList<Album>() to emptyList()
        val perAlbum = coroutineScope {
            albums.take(6).map { album ->
                async {
                    val id = album.id ?: return@async emptyList<Song>()
                    when (val r = getAlbumSongs(id)) {
                        is ApiResult.Ok -> r.value
                        is ApiResult.Err -> emptyList()
                    }
                }
            }.awaitAll()
        }
        val songs = perAlbum.flatten().distinctBy { it.id }
        val ordered = if (songs.any { !it.created.isNullOrBlank() }) {
            songs.sortedByDescending { it.created ?: "" }
        } else songs
        return albums to ordered.take(12)
    }

    // ---------- v4.4 Add music downloader ----------
    // Relay /shared/v1/download/*; DL-xxx codes pass through plainly.
    // "Not configured" (old/public relay without the downloader) is a
    // calm state, not an error dialog — see DownloadException.

    private fun downloadErr(e: Exception, fallbackCode: String): ApiResult.Err {
        if (e is CancellationException) throw e
        val mapped = when (e) {
            is DownloadException -> AppError(e.dlCode, e.message ?: "Download failed.")
            else -> mapError(context, e, fallbackCode).copy(code = fallbackCode)
        }
        // Not-configured is expected on self-hosts; don't fill Diagnostics.
        if ((e as? DownloadException)?.notConfigured != true) ErrorLog.log(mapped)
        return ApiResult.Err(
            mapped.message, mapped.code,
            notConfigured = (e as? DownloadException)?.notConfigured == true,
            downloadConfirm = (e as? DownloadException)?.confirmKind
        )
    }

    private suspend fun <T> downloadCall(
        fallbackCode: String,
        block: () -> T
    ): ApiResult<T> = withContext(Dispatchers.IO) {
        try {
            ok(block())
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { downloadErr(e, fallbackCode) }
    }

    suspend fun downloadStatus(): ApiResult<DownloadStatus> =
        downloadCall("DL-001") { shared.downloadStatus() }

    suspend fun downloadSearch(input: String): ApiResult<DownloadSearchResult> =
        downloadCall("DL-003") { shared.downloadSearch(input) }

    suspend fun downloadStart(
        candidate: DownloadCandidate,
        sharedPlaylistId: String? = null,
        allowLowQuality: Boolean = false,
        allowDuplicate: Boolean = false
    ): ApiResult<DownloadJob?> = downloadCall("DL-007") {
        shared.downloadStart(candidate, sharedPlaylistId, allowLowQuality, allowDuplicate)
    }

    suspend fun downloadStartYoutube(
        query: String,
        title: String? = null,
        artist: String? = null,
        album: String? = null,
        sharedPlaylistId: String? = null,
        allowDuplicate: Boolean = false
    ): ApiResult<DownloadJob?> = downloadCall("DL-006") {
        shared.downloadStartYoutube(query, title, artist, album, sharedPlaylistId, allowDuplicate)
    }

    suspend fun downloadJobs(): ApiResult<List<DownloadJob>> =
        downloadCall("DL-003") { shared.downloadJobs() }

    suspend fun downloadCancel(jobId: String): ApiResult<Boolean> =
        downloadCall("DL-011") { shared.downloadCancel(jobId); true }

    // ---------- Artwork search (best effort) ----------

    /** Cover Art Archive by MusicBrainz release id, falling back to iTunes Search. Returns an image URL or null. */
    suspend fun searchArtwork(artist: String, album: String, musicBrainzId: String?): String? = withContext(Dispatchers.IO) {
        if (!musicBrainzId.isNullOrBlank()) {
            val caa = "https://coverartarchive.org/release/" + URLEncoder.encode(musicBrainzId, "UTF-8") + "/front"
            try {
                val req = Request.Builder().url(caa).head().build()
                http.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) return@withContext caa
                }
            } catch (e: CancellationException) { throw e } catch (_: Exception) { /* fall through */ }
        }
        try {
            val q = URLEncoder.encode("$artist $album", "UTF-8")
            val req = Request.Builder()
                .url("https://itunes.apple.com/search?term=$q&entity=album&limit=3")
                .build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val body = resp.body?.string() ?: return@withContext null
                val json = gson.fromJson(body, com.google.gson.JsonObject::class.java)
                val results = json.getAsJsonArray("results")
                if (results != null && results.size() > 0) {
                    val art = results[0].asJsonObject.get("artworkUrl100")?.asString
                    if (!art.isNullOrBlank()) return@withContext art.replace("100x100bb", "600x600bb")
                }
            }
        } catch (e: CancellationException) { throw e } catch (_: Exception) { /* ignore */ }
        null
    }

    // ---------- ListenBrainz scrobbling (best effort) ----------

    /** [listenedAtSec] is when the track STARTED (v2.6 submits after half
     *  the track, so "now" would be the wrong listen time). */
    suspend fun submitListen(song: Song, listenedAtSec: Long = System.currentTimeMillis() / 1000) = withContext(Dispatchers.IO) {
        if (!settings.listenBrainzEnabled) return@withContext
        val token = settings.listenBrainzToken
        if (token.isBlank()) return@withContext
        try {
            val payload = mapOf(
                "listen_type" to "single",
                "payload" to listOf(
                    mapOf(
                        "listened_at" to listenedAtSec,
                        "track_metadata" to mapOf(
                            "artist_name" to song.displayArtist,
                            "track_name" to song.displayTitle,
                            "release_name" to song.displayAlbum,
                            "additional_info" to mapOf(
                                "duration_ms" to song.durationMs,
                                "media_player" to "NavidromePlayer"
                            )
                        )
                    )
                )
            )
            val body = gson.toJson(payload).toRequestBody("application/json".toMediaType())
            val req = Request.Builder()
                .url("https://api.listenbrainz.org/1/submit-listens")
                .header("Authorization", "Token $token")
                .post(body)
                .build()
            http.newCall(req).execute().close()
        } catch (e: CancellationException) { throw e } catch (_: Exception) { /* scrobbling must never break playback */ }
    }
}
