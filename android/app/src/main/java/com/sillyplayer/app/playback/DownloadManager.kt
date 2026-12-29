package com.sillyplayer.app.playback

import android.content.Context
import android.net.Uri
import com.sillyplayer.app.data.AppError
import com.sillyplayer.app.data.ErrorLog
import com.sillyplayer.app.data.NavidromeRepository
import com.sillyplayer.app.data.RetryTransientInterceptor
import com.sillyplayer.app.data.navidromeHttpClient
import com.sillyplayer.app.data.Song
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream

/**
 * Where downloaded files live. Pure file-naming helpers so the data layer
 * (Repository.artworkUrlFor) and the playback layer (PlayerManager,
 * MusicService) can resolve local files without owning a DownloadManager.
 *
 * Audio:  filesDir/downloads/<songId>.<suffix>
 * Art:    filesDir/downloads/<songId>.art.jpg
 * In-flight downloads write to <songId>.tmp and are renamed on completion,
 * so a partial file is never mistaken for a finished download.
 */
object DownloadedFiles {
    @Volatile private var cachedDir: File? = null

    /** In-memory index of file names in the downloads dir. artworkUrlFor()
     *  runs for every list row on every recomposition; v2.2 did a
     *  File.exists()+length() stat per row per recomposition on the main
     *  thread. The index is built once from a directory listing and kept
     *  current by DownloadManager as downloads land or are removed. */
    @Volatile private var index: Set<String>? = null

    fun dir(context: Context): File {
        cachedDir?.let { return it }
        val d = File(context.filesDir, "downloads").also { it.mkdirs() }
        cachedDir = d
        return d
    }

    private fun fileIndex(context: Context): Set<String> {
        index?.let { return it }
        synchronized(this) {
            index?.let { return it }
            val names = dir(context).listFiles()
                ?.filter { it.isFile && it.length() > 0 && !it.name.endsWith(".tmp") }
                ?.map { it.name }
                ?.toSet()
                ?: emptySet()
            index = names
            return names
        }
    }

    /** Called by DownloadManager when a file lands or is removed. */
    fun noteFileChanged(name: String, present: Boolean) {
        synchronized(this) {
            val current = index ?: return
            index = if (present) current + name else current - name
        }
    }

    private fun safeSuffix(suffix: String?): String {
        val s = suffix?.lowercase()?.filter { it.isLetterOrDigit() }?.take(8)
        return if (s.isNullOrBlank()) "bin" else s
    }

    /** Song IDs can come from shared playlists / the relay (other-user
     *  controlled), so never interpolate one raw into a path. Safe IDs
     *  keep their existing filename; anything else is sanitized plus a
     *  hash suffix to avoid collisions. */
    fun safeId(songId: String?): String? {
        if (songId.isNullOrBlank()) return null
        if (songId.matches(Regex("[A-Za-z0-9._-]+")) && !songId.contains("..")) return songId
        val cleaned = songId.replace(Regex("[^A-Za-z0-9._-]"), "_").take(80)
        return cleaned + "-" + Integer.toHexString(songId.hashCode())
    }

    fun audioFile(context: Context, song: Song): File =
        File(dir(context), "${safeId(song.id) ?: "unknown"}.${safeSuffix(song.suffix)}")

    fun artFile(context: Context, songId: String?): File? {
        val safe = safeId(songId) ?: return null
        return File(dir(context), "$safe.art.jpg")
    }

    /** file:// URI of the downloaded audio, or null when not downloaded. */
    fun downloadedAudioUri(context: Context, song: Song): String? {
        val f = audioFile(context, song)
        return if (f.name in fileIndex(context)) Uri.fromFile(f).toString() else null
    }

    /** file:// URI of the downloaded cover art, or null when not downloaded. */
    fun downloadedArtUri(context: Context, song: Song): String? {
        val f = artFile(context, song.id) ?: return null
        return if (f.name in fileIndex(context)) Uri.fromFile(f).toString() else null
    }
}

data class DownloadedSong(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val coverArtId: String?,
    val durationMs: Long,
    val suffix: String?,
    val sizeBytes: Long,
    val downloadedAt: Long
) {
    fun toSong(): Song = Song(
        id = id, title = title, album = album, albumId = null, artist = artist,
        artistId = null, duration = (durationMs / 1000).toInt(), track = null,
        discNumber = null, bitRate = null, suffix = suffix, size = sizeBytes,
        contentType = null, coverArt = coverArtId, genre = null, year = null,
        starred = null, musicBrainzId = null, path = null
    )
}

data class DownloadState(
    val downloading: Set<String> = emptySet(),
    val progress: Map<String, Float> = emptyMap(),
    val downloaded: Map<String, DownloadedSong> = emptyMap(),
    val failed: Map<String, String> = emptyMap() // songId -> error code
)

/**
 * Offline downloads. Simple and robust on purpose for v2: one file per song
 * in app-private storage, tracked in SharedPreferences. No WorkManager, no
 * foreground service — downloads run while the app is open; a killed
 * download leaves a .tmp file that is pruned on the next attempt.
 */
class DownloadManager(
    private val context: Context,
    private val repo: NavidromeRepository
) {
    private val gson = Gson()
    private val prefs = context.getSharedPreferences("navidrome_downloads", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val http = navidromeHttpClient()
        .addInterceptor(RetryTransientInterceptor())
        .build()

    private val _state = MutableStateFlow(loadPersisted())
    val state: StateFlow<DownloadState> = _state.asStateFlow()

    init {
        // Prune entries whose files vanished (e.g. cache cleared) and stale .tmp files.
        val kept = _state.value.downloaded.filterValues { entry ->
            val song = entry.toSong()
            DownloadedFiles.audioFile(context, song).let { it.exists() && it.length() > 0 }
        }
        if (kept.size != _state.value.downloaded.size) {
            _state.update { it.copy(downloaded = kept) }
            persist(kept)
        }
        DownloadedFiles.dir(context).listFiles()
            ?.filter { it.name.endsWith(".tmp") }
            ?.forEach { it.delete() }
    }

    private fun loadPersisted(): DownloadState {
        val json = prefs.getString("downloaded_json", "{}") ?: "{}"
        val map = runCatching {
            gson.fromJson<Map<String, DownloadedSong>>(json, object : TypeToken<Map<String, DownloadedSong>>() {}.type)
        }.getOrDefault(emptyMap())
        return DownloadState(downloaded = map)
    }

    private fun persist(map: Map<String, DownloadedSong>) {
        prefs.edit().putString("downloaded_json", gson.toJson(map)).apply()
    }

    fun isDownloaded(songId: String?): Boolean =
        songId != null && _state.value.downloaded.containsKey(songId)

    fun isDownloading(songId: String?): Boolean =
        songId != null && _state.value.downloading.contains(songId)

    fun totalBytes(): Long = _state.value.downloaded.values.sumOf { it.sizeBytes }

    fun downloadSong(song: Song) {
        val id = song.id ?: return
        if (isDownloaded(id) || isDownloading(id)) return
        scope.launch {
            _state.update { it.copy(downloading = it.downloading + id, failed = it.failed - id) }
            try {
                val audioFile = DownloadedFiles.audioFile(context, song)
                val tmp = File(DownloadedFiles.dir(context), "${DownloadedFiles.safeId(id)}.tmp")
                // Throttle progress state updates: v2.2 updated the shared
                // state per 64 KB chunk, recomposing every screen that
                // collects download state hundreds of times per song.
                var lastReported = -1f
                // downloadUrl transcodes formats the phone cannot decode
                // (ALAC/.m4a, APE, WMA...) to FLAC, so downloads of those
                // albums are playable offline, and always fetches original
                // quality — v3.0 mobile-data streaming compression must
                // not shrink downloads. The file keeps the source
                // suffix in its name; ExoPlayer sniffs the real format
                // from the bytes, and name-based lookup stays consistent.
                downloadToFile(repo.downloadUrl(song), tmp) { done, total ->
                    if (total > 0) {
                        val frac = done.toFloat() / total
                        if (frac - lastReported >= 0.01f || frac >= 1f) {
                            lastReported = frac
                            _state.update { st -> st.copy(progress = st.progress + (id to frac)) }
                        }
                    }
                }
                if (!tmp.renameTo(audioFile)) {
                    tmp.delete()
                    throw java.io.IOException("Could not move download into place")
                }
                DownloadedFiles.noteFileChanged(audioFile.name, present = true)
                // Cover art rides along so the song looks right offline too.
                // Via a .tmp file + rename, like the audio: a half-written
                // art file must never be mistaken for a finished one.
                val artUrl = repo.coverArtUrl(song.coverArt)
                if (artUrl != null) {
                    runCatching {
                        val artFile = DownloadedFiles.artFile(context, id)!!
                        val artTmp = File(DownloadedFiles.dir(context), "${DownloadedFiles.safeId(id)}.art.tmp")
                        downloadToFile(artUrl, artTmp) { _, _ -> }
                        if (artTmp.renameTo(artFile)) {
                            DownloadedFiles.noteFileChanged(artFile.name, present = true)
                        } else artTmp.delete()
                    }
                }
                val entry = DownloadedSong(
                    id = id, title = song.displayTitle, artist = song.displayArtist,
                    album = song.displayAlbum, coverArtId = song.coverArt,
                    durationMs = song.durationMs, suffix = song.suffix,
                    sizeBytes = audioFile.length(), downloadedAt = System.currentTimeMillis()
                )
                val updated = _state.value.downloaded + (id to entry)
                _state.update {
                    it.copy(
                        downloading = it.downloading - id,
                        progress = it.progress - id,
                        downloaded = updated
                    )
                }
                persist(updated)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                runCatching {
                    File(DownloadedFiles.dir(context), "${DownloadedFiles.safeId(id)}.tmp").delete()
                }
                val err = AppError(
                    "DL-009",
                    "Download failed for \"${song.displayTitle}\". Check your connection and try again.",
                    e.message
                )
                ErrorLog.log(err)
                _state.update {
                    it.copy(
                        downloading = it.downloading - id,
                        progress = it.progress - id,
                        failed = it.failed + (id to err.code)
                    )
                }
            }
        }
    }

    fun downloadAlbum(albumId: String) {
        scope.launch {
            when (val r = repo.getAlbumSongs(albumId)) {
                is com.sillyplayer.app.data.ApiResult.Ok -> r.value.forEach { downloadSong(it) }
                is com.sillyplayer.app.data.ApiResult.Err -> {
                    ErrorLog.log(AppError("DL-009", "Could not download album: ${r.message}"))
                }
            }
        }
    }

    fun downloadPlaylist(playlistId: String) {
        scope.launch {
            when (val r = repo.getPlaylist(playlistId)) {
                is com.sillyplayer.app.data.ApiResult.Ok -> r.value.song.orEmpty().forEach { downloadSong(it) }
                is com.sillyplayer.app.data.ApiResult.Err -> {
                    ErrorLog.log(AppError("DL-009", "Could not download playlist: ${r.message}"))
                }
            }
        }
    }

    fun removeDownload(songId: String) {
        val entry = _state.value.downloaded[songId] ?: return
        val song = entry.toSong()
        val audio = DownloadedFiles.audioFile(context, song)
        audio.delete()
        DownloadedFiles.noteFileChanged(audio.name, present = false)
        DownloadedFiles.artFile(context, songId)?.let { art ->
            art.delete()
            DownloadedFiles.noteFileChanged(art.name, present = false)
        }
        val updated = _state.value.downloaded - songId
        _state.update { it.copy(downloaded = updated) }
        persist(updated)
    }

    fun clearFailed(songId: String) {
        _state.update { it.copy(failed = it.failed - songId) }
    }

    private suspend fun downloadToFile(url: String, dest: File, onProgress: (Long, Long) -> Unit) =
        withContext(Dispatchers.IO) {
            val req = Request.Builder().url(url).build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw java.io.IOException("HTTP ${resp.code}")
                val body = resp.body ?: throw java.io.IOException("Empty response")
                val total = body.contentLength()
                var done = 0L
                body.byteStream().use { input ->
                    FileOutputStream(dest).use { output ->
                        val buf = ByteArray(64 * 1024)
                        var n: Int
                        while (input.read(buf).also { n = it } != -1) {
                            output.write(buf, 0, n)
                            done += n
                            onProgress(done, total)
                        }
                    }
                }
            }
        }
}
