package com.sillyplayer.app.data

import com.google.gson.annotations.SerializedName
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Query
import java.math.BigInteger
import java.security.MessageDigest
import java.util.UUID

// ---------- Subsonic response models (Gson) ----------

data class SubsonicResponse(
    @SerializedName("subsonic-response") val response: SubResponse?
)

data class SubResponse(
    val status: String?,
    val version: String?,
    val error: SubError?,
    val artists: Artists?,
    val albumList: AlbumList?,
    val albumList2: AlbumList2?,
    val album: Album?,
    val artist: ArtistDetail?,
    val playlist: Playlist?,
    val playlists: Playlists?,
    val starred: Starred?,
    val randomSongs: RandomSongs?,
    val searchResult2: SearchResult2?,
    val searchResult3: SearchResult3?,
    val song: Song?,
    /** v4.1 OpenSubsonic structured lyrics (getLyricsBySongId). */
    val lyricsList: LyricsList? = null,
    /** v4.1 classic lyrics blob (getLyrics). */
    val lyrics: ClassicLyrics? = null
)

data class LyricsList(val structuredLyrics: List<StructuredLyrics>?)
data class StructuredLyrics(
    val displayArtist: String?,
    val displayTitle: String?,
    val lang: String?,
    val synced: Boolean?,
    val line: List<StructuredLyricLine>?
)
data class StructuredLyricLine(val start: Long?, val value: String?)
data class ClassicLyrics(val artist: String?, val title: String?, val value: String?)

data class SubError(val code: Int?, val message: String?)

/**
 * getArtists shape: artists.index[].artist[] — artists are grouped under
 * letter indexes, there is NO flat artists.artist list. v2.2 modelled it
 * flat, so Gson always produced null and the Artists tab was permanently
 * blank (no spinner, no error — just an empty list). Flatten the indexes
 * in the repository.
 */
data class Artists(val index: List<ArtistIndex>?)
data class ArtistIndex(val name: String?, val artist: List<Artist>?)

data class Artist(
    val id: String?,
    val name: String?,
    val albumCount: Int?,
    val coverArt: String?
)

data class ArtistDetail(
    val id: String?,
    val name: String?,
    val album: List<Album>?
)

data class AlbumList(val album: List<Album>?)
data class AlbumList2(val album: List<Album>?)

data class Album(
    val id: String?,
    val name: String?,
    val artist: String?,
    val artistId: String?,
    val coverArt: String?,
    val songCount: Int?,
    val duration: Int?,
    val year: Int?,
    val genre: String?,
    val musicBrainzId: String?,
    val song: List<Song>?,
    /** When the album landed in the library (getAlbumList2 newest /
     *  recent); ISO string when the server sends it. v4.4 Recently Added. */
    val created: String? = null
)

data class Song(
    val id: String?,
    val title: String?,
    val album: String?,
    val albumId: String?,
    val artist: String?,
    val artistId: String?,
    val duration: Int?,
    val track: Int?,
    val discNumber: Int?,
    val bitRate: Int?,
    val suffix: String?,
    val size: Long?,
    val contentType: String?,
    val coverArt: String?,
    val genre: String?,
    val year: Int?,
    val starred: String?,
    val musicBrainzId: String?,
    val path: String?,
    /** OpenSubsonic extras Navidrome may send (v3.0 Moods): tempo and
     *  play count when the files/server carry them; null when absent.
     *  Mood matching treats both as bonus signals, never requirements. */
    val bpm: Int? = null,
    val playCount: Int? = null,
    /** OpenSubsonic ReplayGain tags. Navidrome sends these when the files
     *  carry gain tags; absent (null) when they don't. */
    val replayGain: ReplayGain? = null,
    /** v3.9 Free Radio: a live station riding the Song model so the
     *  queue / mini player / Listen Together machinery all work.
     *  [radioStream] is the public live stream URL (no credentials),
     *  [radioArt] the station art URL. id is "radio:<stationId>",
     *  duration 0. Null for ordinary library songs. */
    val radioStream: String? = null,
    val radioArt: String? = null,
    /** When the song landed in the library, ISO string when sent.
     *  v4.4 Recently Added ordering; null on older servers. */
    val created: String? = null
) {
    val isRadio: Boolean get() = radioStream != null || (id?.startsWith("radio:") == true)
    val isStarred: Boolean get() = starred != null
    val isFlac: Boolean get() = suffix?.equals("flac", ignoreCase = true) == true
    val durationMs: Long get() = (duration ?: 0) * 1000L
    val displayTitle: String get() = title ?: "Unknown title"
    val displayArtist: String get() = artist ?: "Unknown artist"
    val displayAlbum: String get() = album ?: "Unknown album"
}

data class ReplayGain(
    val trackGain: Double?,
    val albumGain: Double?,
    val trackPeak: Double?,
    val albumPeak: Double?
)

data class Playlist(
    val id: String?,
    val name: String?,
    val songCount: Int?,
    val duration: Int?,
    val coverArt: String?,
    /**
     * getPlaylist returns its tracks under "entry", NOT "song" (unlike
     * getAlbum / getStarred / search3, which use "song"). v2.6 modelled
     * this as plain `song`, so Gson always produced null: Home Discovery
     * cards showed "0 songs" with placeholder art, playlist detail was
     * empty, Auto playlist browse was empty, and playlist downloads
     * fetched nothing. "song" stays as an alternate in case a server
     * ever sends that shape instead.
     */
    @SerializedName(value = "entry", alternate = ["song"])
    val song: List<Song>?,
    val owner: String?,
    val public: Boolean?
) {
    val displayName: String get() = name ?: "Untitled playlist"
}

data class Playlists(val playlist: List<Playlist>?)

data class Starred(
    val artist: List<Artist>?,
    val album: List<Album>?,
    val song: List<Song>?
)

data class RandomSongs(val song: List<Song>?)

data class SearchResult2(
    val artist: List<Artist>?,
    val album: List<Album>?,
    val song: List<Song>?
)

data class SearchResult3(
    val artist: List<Artist>?,
    val album: List<Album>?,
    val song: List<Song>?
)

// ---------- Retrofit API ----------

interface SubsonicApi {
    @GET("ping")
    suspend fun ping(): SubsonicResponse

    @GET("getArtists")
    suspend fun getArtists(): SubsonicResponse

    @GET("getArtist")
    suspend fun getArtist(@Query("id") id: String): SubsonicResponse

    @GET("getAlbumList2")
    suspend fun getAlbumList2(
        @Query("type") type: String,
        @Query("size") size: Int = 100,
        @Query("offset") offset: Int = 0,
        @Query("genre") genre: String? = null
    ): SubsonicResponse

    @GET("getAlbum")
    suspend fun getAlbum(@Query("id") id: String): SubsonicResponse

    @GET("getSong")
    suspend fun getSong(@Query("id") id: String): SubsonicResponse

    @GET("getPlaylists")
    suspend fun getPlaylists(): SubsonicResponse

    @GET("getPlaylist")
    suspend fun getPlaylist(@Query("id") id: String): SubsonicResponse

    @GET("createPlaylist")
    suspend fun createPlaylist(@Query("name") name: String): SubsonicResponse

    /** v3.9: create with songs in one call (whole album / artist).
     *  Subsonic accepts repeated songId params. */
    @GET("createPlaylist")
    suspend fun createPlaylistWithSongs(
        @Query("name") name: String,
        @Query("songId") songIds: List<String>
    ): SubsonicResponse

    /** v3.9: add many songs in one call (repeated songIdToAdd). */
    @GET("updatePlaylist")
    suspend fun updatePlaylistAddMany(
        @Query("playlistId") playlistId: String,
        @Query("songIdToAdd") songIds: List<String>
    ): SubsonicResponse

    @GET("updatePlaylist")
    suspend fun updatePlaylist(
        @Query("playlistId") playlistId: String,
        @Query("name") name: String? = null,
        @Query("songIdToAdd") songIdToAdd: String? = null,
        @Query("songIndexToRemove") songIndexToRemove: Int? = null
    ): SubsonicResponse

    @GET("deletePlaylist")
    suspend fun deletePlaylist(@Query("id") id: String): SubsonicResponse

    @GET("getStarred")
    suspend fun getStarred(): SubsonicResponse

    @GET("star")
    suspend fun star(@Query("id") id: String): SubsonicResponse

    @GET("unstar")
    suspend fun unstar(@Query("id") id: String): SubsonicResponse

    @GET("getRandomSongs")
    suspend fun getRandomSongs(
        @Query("size") size: Int = 50,
        @Query("genre") genre: String? = null
    ): SubsonicResponse

    /** v4.1 OpenSubsonic structured lyrics for one song. */
    @GET("getLyricsBySongId")
    suspend fun getLyricsBySongId(@Query("id") id: String): SubsonicResponse

    /** v4.1 classic lyrics by artist + title (plain text / LRC). */
    @GET("getLyrics")
    suspend fun getLyrics(
        @Query("artist") artist: String,
        @Query("title") title: String
    ): SubsonicResponse

    @GET("search3")
    suspend fun search3(
        @Query("query") query: String,
        @Query("songCount") songCount: Int = 25,
        @Query("albumCount") albumCount: Int = 10,
        @Query("artistCount") artistCount: Int = 10
    ): SubsonicResponse
}

// ---------- Auth + client ----------

fun md5(input: String): String {
    val md = MessageDigest.getInstance("MD5")
    return BigInteger(1, md.digest(input.toByteArray(Charsets.UTF_8))).toString(16).padStart(32, '0')
}

/** Adds the standard Subsonic auth params to every request. */
class SubsonicAuthInterceptor(
    private val username: () -> String,
    private val password: () -> String
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val salt = UUID.randomUUID().toString().replace("-", "").take(12)
        val token = md5(password() + salt)
        val url = chain.request().url.newBuilder()
            .addQueryParameter("u", username())
            .addQueryParameter("t", token)
            .addQueryParameter("s", salt)
            .addQueryParameter("v", "1.16.1")
            .addQueryParameter("c", "NavidromePlayer")
            .addQueryParameter("f", "json")
            .build()
        return chain.proceed(chain.request().newBuilder().url(url).build())
    }
}

/**
 * Retries once on transient failures. All Subsonic calls are GETs.
 * - 502/503 from the proxy (original v2.2 behaviour).
 * - v3.0: IO failures (read/connect timeout, DNS hiccup, connection
 *   reset) on READ endpoints, after a 1.5 s backoff — mirroring the
 *   PLAY-004 playback recovery. the owner hit SRV-001 in the car far from
 *   home on mobile data; a single slow response should not dead-end a
 *   list. Mutations whose repeat could duplicate data (createPlaylist,
 *   updatePlaylist) are never retried; star/unstar/delete are
 *   idempotent and may retry.
 */
class RetryTransientInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val nonRetryable = NON_RETRYABLE.any { request.url.encodedPath.endsWith(it) }
        try {
            val response = chain.proceed(request)
            if (!nonRetryable && (response.code == 502 || response.code == 503)) {
                response.close()
                Thread.sleep(RETRY_BACKOFF_MS)
                return chain.proceed(request)
            }
            return response
        } catch (e: java.io.IOException) {
            if (nonRetryable) throw e
            Thread.sleep(RETRY_BACKOFF_MS)
            return chain.proceed(request)
        }
    }

    private companion object {
        const val RETRY_BACKOFF_MS = 1_500L
        val NON_RETRYABLE = listOf("createPlaylist", "updatePlaylist")
    }
}

/** Shared client tuning (v3.0): OkHttp's defaults (10 s) are too tight
 *  for a home server reached over mobile data — a big getArtists /
 *  search3 response through home upload can legitimately take longer.
 *  15 s connect / 30 s read, then the one retry above. */
fun navidromeHttpClient(): OkHttpClient.Builder = OkHttpClient.Builder()
    .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
    .readTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
    .writeTimeout(15, java.util.concurrent.TimeUnit.SECONDS)

fun buildSubsonicApi(serverUrl: String, username: () -> String, password: () -> String): SubsonicApi {
    val client = navidromeHttpClient()
        .addInterceptor(SubsonicAuthInterceptor(username, password))
        .addInterceptor(RetryTransientInterceptor())
        .build()
    val base = serverUrl.trimEnd('/') + "/rest/"
    return Retrofit.Builder()
        .baseUrl(base)
        .client(client)
        .addConverterFactory(GsonConverterFactory.create())
        .build()
        .create(SubsonicApi::class.java)
}

/** Builds a stream/cover-art URL with auth params (for ExoPlayer and Coil). */
/**
 * Stable auth params for URLs that get cached (cover art, streams).
 *
 * v1 bug (the art glitch): authedUrl minted a NEW random salt on every call,
 * and artworkUrlFor() runs inside composables, so every recomposition - the
 * player screen recomposes every 500 ms while playing - produced a different
 * URL. Coil and ExoPlayer key their caches on the URL, so the cache never
 * hit: the art refetched constantly (glitch in/out) and a single failed fetch
 * left a blank/black area. One salt per credential set is valid Subsonic
 * auth, so the URL is now stable and the caches actually work.
 */
object StableAuth {
    @Volatile private var cachedKey: String? = null
    @Volatile private var cachedSalt: String? = null

    fun saltFor(username: String, password: String): String {
        val key = md5("$username\u0000$password")
        val salt = cachedSalt
        if (salt != null && cachedKey == key) return salt
        val fresh = UUID.randomUUID().toString().replace("-", "").take(12)
        cachedSalt = fresh
        cachedKey = key
        return fresh
    }
}

fun authedUrl(
    serverUrl: String, username: String, password: String, path: String,
    extra: Map<String, String> = emptyMap(), saltOverride: String? = null
): String {
    // A persisted salt (SettingsStore) keeps cover/stream URLs identical
    // across process restarts, so Coil's disk cache and Android Auto's
    // cached artwork URI keep hitting instead of refetching (and showing
    // blank/grey while they do). In-memory StableAuth is the fallback.
    val salt = saltOverride?.takeIf { it.isNotBlank() }
        ?: StableAuth.saltFor(username, password)
    val token = md5(password + salt)
    val sb = StringBuilder()
    sb.append(serverUrl.trimEnd('/')).append("/rest/").append(path)
    fun enc(v: String) = java.net.URLEncoder.encode(v, "UTF-8")
    sb.append("?u=").append(enc(username))
    sb.append("&t=").append(enc(token))
    sb.append("&s=").append(enc(salt))
    sb.append("&v=1.16.1&c=NavidromePlayer&f=json")
    for ((k, v) in extra) sb.append('&').append(enc(k)).append('=').append(enc(v))
    return sb.toString()
}
