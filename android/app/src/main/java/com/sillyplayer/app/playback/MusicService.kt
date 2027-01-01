package com.sillyplayer.app.playback

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.media.app.NotificationCompat as MediaNotificationCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.ForwardingPlayer
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionResult
import com.sillyplayer.app.MainActivity
import com.sillyplayer.app.NavidromeApp
import com.sillyplayer.app.data.Album
import com.sillyplayer.app.data.ApiResult
import com.sillyplayer.app.data.Artist
import com.sillyplayer.app.data.ErrorLog
import com.sillyplayer.app.data.Playlist
import com.sillyplayer.app.data.Song
import com.sillyplayer.app.ui.countLabel
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

/**
 * MediaLibraryService for Android Auto (and any MediaBrowser client).
 * Browse tree:
 *   root
 *   ├─ home        (recently played + quick picks)
 *   ├─ playlists   (Discovery + custom playlists)
 *   ├─ songs       (all songs)
 *   ├─ albums
 *   ├─ artists
 *   └─ liked       (starred songs)
 *
 * v2.6 — Android Auto audit (the owner: app loads in the car, "Unknown
 * sources" already on, but Auto still counted as not working):
 * - Search implemented (onSearch/onGetSearchResult) and voice
 *   playFromSearch resolved in onSetMediaItems. Before, a search item
 *   reached the player with no stream URI and simply failed.
 * - Tapping a song in a car list now queues the whole list it came from
 *   (windowed around the tap), so Next/Previous work in the car. Before,
 *   the legacy bridge sent one mediaId and the queue had exactly 1 song.
 * - Media types + duration/track/disc/year/genre metadata on every item;
 *   root categories carry folder media types and content-style hints, so
 *   Auto renders tabs/grids instead of a generic list.
 * - onGetItem answers for albums/playlists/artists/nodes, not just songs.
 * - Playback resumption returns recent songs (media-button / Auto resume
 *   after process death used to fail outright).
 * - Artwork URIs are server URLs: Auto runs in another process and cannot
 *   open app-private downloaded-art files.
 * - Songs node: one search3 call for the whole library (2,287 tracks)
 *   with the per-album walk as fallback; the old walk stopped at the
 *   first 80 albums / 2,000 songs.
 *
 * v2.1 — Android Auto reliability fixes (the owner's car test, Nov 30):
 * - Root children are returned synchronously; they are static and must never
 *   wait on a coroutine or the network.
 * - Every other node is served from an in-memory cache when fresh, loads
 *   server data concurrently (no more 30 sequential song fetches for Home,
 *   no more sequential per-album fetches for Songs), and is bounded by a
 *   10 s timeout. Partial results are kept on timeout.
 * - A browse future NEVER completes exceptionally: on timeout / error /
 *   not-logged-in the car gets a browsable message item instead of a
 *   spinner that never resolves. (Media3 replicates a failed future to the
 *   browser, and car UIs commonly render that as an endless loading loop.)
 *
 * v2.5 — ForegroundServiceDidNotStartInTimeException fix (CRASH-010,
 * Dec 14 02:17 + twice more at 02:19 — essentially every play action):
 * PlayerManager.ensureServiceRunning() calls startForegroundService() on
 * every play, which obliges this service to call startForeground() within
 * ~5 s. MediaSessionService.onStartCommand never does that, and Media3's
 * MediaNotificationManager only re-promotes when a listened player event
 * (timeline / playback state / playWhenReady / metadata) drives its async
 * notification chain to the startForeground branch. A play action that
 * produces no such event after the start request — tapping a queued song
 * while already playing (seek + play() no-op), resuming, cold start before
 * the manager's internal controller connects — left the obligation unmet
 * and Android killed the process ~5 s later. Fix: onStartCommand promotes
 * to foreground synchronously, using Media3's own notification ID/channel
 * so the placeholder and Media3's notification are one and the same, then
 * asks Media3 to refresh its full notification. Every start request is
 * now satisfied by construction, whatever the player does next.
 */
class MusicService : MediaLibraryService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var session: MediaLibrarySession
    private val songCache = ConcurrentHashMap<String, Song>()

    private val app get() = applicationContext as NavidromeApp
    private val repo get() = app.repo
    private val playerManager get() = app.playerManager

    companion object {
        /** Hard bound on any single browse load. The car shows a spinner
         *  until the callback fires, so this must always fire. */
        private const val BROWSE_TIMEOUT_MS = 10_000L
        private const val CACHE_TTL_MS = 5 * 60 * 1000L
        private const val HOME_CACHE_TTL_MS = 60 * 1000L
        private const val ROOT_ID = "root"

        /** Transport commands a Listen Together guest may not issue from
         *  Android Auto / the notification / a headset (v3.2). */
        private val GUEST_BLOCKED_COMMANDS = setOf(
            Player.COMMAND_PLAY_PAUSE,
            Player.COMMAND_PREPARE,
            Player.COMMAND_STOP,
            Player.COMMAND_SEEK_TO_DEFAULT_POSITION,
            Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
            Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
            Player.COMMAND_SEEK_TO_PREVIOUS,
            Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
            Player.COMMAND_SEEK_TO_NEXT,
            Player.COMMAND_SEEK_TO_MEDIA_ITEM,
            Player.COMMAND_SEEK_BACK,
            Player.COMMAND_SEEK_FORWARD,
            Player.COMMAND_SET_SPEED_AND_PITCH,
            Player.COMMAND_SET_SHUFFLE_MODE,
            Player.COMMAND_SET_REPEAT_MODE,
            Player.COMMAND_SET_MEDIA_ITEM,
            Player.COMMAND_CHANGE_MEDIA_ITEMS
        )
        private const val MSG_PREFIX = "msg:"
    }

    /** A load that failed in a way the user should see as a message item
     *  instead of an empty list or a spinner. */
    private class BrowseFailure(message: String) : Exception(message)

    private data class Cached(val atMs: Long, val items: List<MediaItem>)
    private val browseCache = ConcurrentHashMap<String, Cached>()

    private data class CachedAlbums(val atMs: Long, val albums: List<Album>)
    private var albumsCache: CachedAlbums? = null

    /** The last song list the car browsed. Android Auto's legacy bridge
     *  sends only the tapped song's mediaId; expanding it back into this
     *  list is what gives the car a real queue (Next/Previous). */
    @Volatile private var lastBrowsedSongs: List<MediaItem> = emptyList()

    /** Search results by query, for onGetSearchResult after onSearch. */
    private val searchCache = ConcurrentHashMap<String, List<MediaItem>>()

    override fun onCreate() {
        super.onCreate()
        // Tapping Now Playing in the car opens the phone app.
        val sessionActivity = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        // Session player wrapper: car/notification/headset Next and
        // Previous go through PlayerManager's distinct-track logic.
        // ExoPlayer's own seekToNextMediaItem under REPEAT_MODE_ONE
        // restarts the current song, so the car's Next button could
        // never escape a looping track.
        val sessionPlayer = object : ForwardingPlayer(playerManager.player) {
            override fun seekToNextMediaItem() {
                playerManager.next()
            }
            override fun seekToNext() {
                playerManager.next()
            }
            override fun seekToPreviousMediaItem() {
                playerManager.previous()
            }
            override fun seekToPrevious() {
                playerManager.previous()
            }
        }
        session = MediaLibrarySession.Builder(this, sessionPlayer, LibraryCallback())
            .setSessionActivity(sessionActivity)
            .build()
        createNotificationChannel()
    }

    /**
     * Creates Media3's default notification channel with the exact same id,
     * name, and importance Media3 itself uses (verified against the
     * media3-session 1.4.1 bytecode: DEFAULT_CHANNEL_ID, IMPORTANCE_LOW).
     * createNotificationChannel is idempotent, so whichever of us runs
     * first wins and the other is a no-op — but our placeholder foreground
     * notification (below) needs the channel to exist before Media3's
     * first notification update creates it.
     */
    private fun createNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            DefaultMediaNotificationProvider.DEFAULT_CHANNEL_ID,
            getString(DefaultMediaNotificationProvider.DEFAULT_CHANNEL_NAME_RESOURCE_ID),
            NotificationManager.IMPORTANCE_LOW
        )
        manager.createNotificationChannel(channel)
    }

    /**
     * v2.5: satisfy the startForegroundService() obligation synchronously.
     * Every start request (PlayerManager.ensureServiceRunning on each play
     * action, media-button intents) lands here; promoting immediately —
     * before returning — guarantees startForeground() is called well inside
     * Android's ~5 s window no matter what the player/notification chain
     * does afterwards. We then ask Media3 to refresh its full notification
     * (controls + artwork) under the same notification id; if nothing is
     * actually playing, Media3 demotes us again via its normal
     * maybeStopForegroundService path, which is correct and crash-free
     * because the obligation was already met.
     */
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val result = super.onStartCommand(intent, flags, startId)
        promoteToForeground()
        // Refresh Media3's rich notification over our placeholder. If
        // playback isn't actually ongoing this demotes us again — fine.
        runCatching { onUpdateNotification(session, true) }
        return result
    }

    private fun promoteToForeground() {
        try {
            val notification = buildForegroundNotification()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    DefaultMediaNotificationProvider.DEFAULT_NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                )
            } else {
                startForeground(
                    DefaultMediaNotificationProvider.DEFAULT_NOTIFICATION_ID,
                    notification
                )
            }
        } catch (e: Exception) {
            // Promotion refused (e.g. background-start restrictions). The
            // startForegroundService obligation is still outstanding, and
            // letting it expire kills the whole process; stopping the
            // service first cancels it. Playback on the phone continues;
            // the session is recreated on the next play / car bind.
            Log.w("NavidromePlayer", "startForeground refused, stopping service: ${e.message}")
            ErrorLog.log(
                "AUTO-007",
                "The playback service could not start in the foreground. " +
                    "Music keeps playing on the phone; Android Auto may need the app reopened.",
                e.javaClass.simpleName
            )
            stopSelf()
        }
    }

    /**
     * Placeholder foreground notification, posted under Media3's own
     * notification id/channel so it is the same notification Media3
     * manages — its next update replaces this in place (no duplicate, no
     * flicker fight). Content mirrors the current song so even if no
     * Media3 update follows (e.g. seek while playing fires no listened
     * event), what stays in the shade is still sensible.
     */
    private fun buildForegroundNotification(): Notification {
        val song = playerManager.state.value.currentSong
        val contentIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(
            this, DefaultMediaNotificationProvider.DEFAULT_CHANNEL_ID
        )
            .setSmallIcon(androidx.media3.session.R.drawable.media3_notification_small_icon)
            .setContentTitle(song?.displayTitle ?: "Navidrome Player")
            .setContentText(song?.displayArtist ?: "Playing")
            .setContentIntent(contentIntent)
            .setCategory(NotificationCompat.CATEGORY_TRANSPORT)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setStyle(
                MediaNotificationCompat.MediaStyle()
                    .setMediaSession(session.sessionCompatToken)
            )
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    override fun onDestroy() {
        session.release()
        super.onDestroy()
    }

    // ---------- MediaItem builders ----------

    private fun browsable(
        id: String,
        title: String,
        subtitle: String? = null,
        mediaType: Int = MediaMetadata.MEDIA_TYPE_FOLDER_MIXED
    ): MediaItem =
        MediaItem.Builder()
            .setMediaId(id)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setSubtitle(subtitle)
                    .setMediaType(mediaType)
                    .setArtwork(null, title)
                    .setIsBrowsable(true)
                    .setIsPlayable(false)
                    .build()
            )
            .build()

    /** A browsable item that explains a problem instead of spinning forever.
     *  Tapping it loads the "msg:" node, which answers with an empty list. */
    private fun messageItem(key: String, title: String, subtitle: String): MediaItem =
        MediaItem.Builder()
            .setMediaId("$MSG_PREFIX$key")
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setSubtitle(subtitle)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                    .setArtwork(null, title)
                    .setIsBrowsable(true)
                    .setIsPlayable(false)
                    .build()
            )
            .build()

    private fun playableSong(song: Song): MediaItem {
        song.id?.let {
            // Bound the cache: it only exists so onGetItem/onAddMediaItems
            // can resolve ids the car already saw.
            if (songCache.size > 1000) songCache.clear()
            songCache[it] = song
        }
        // So PlayerManager can rebuild phone UI state when the car starts
        // playback through the session.
        playerManager.registerSongs(listOf(song))
        // Downloaded file wins, so the car can play it with no network.
        // Live radio always streams from the station URL.
        val uri = if (song.isRadio) repo.streamUrl(song)
        else DownloadedFiles.downloadedAudioUri(applicationContext, song) ?: repo.streamUrl(song)
        return MediaItem.Builder()
            .setMediaId("song:${song.id}")
            .setUri(uri)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(song.displayTitle)
                    .setArtist(song.displayArtist)
                    .setAlbumTitle(if (song.isRadio) "Free Radio • LIVE" else song.displayAlbum)
                    // Remote URL only, never the downloaded-art file:
                    // Android Auto is another process and cannot open
                    // app-private files (artworkUrlFor returns file://
                    // for downloaded songs — the blank grey square in
                    // the car). No remote art = placeholder bytes.
                    .setArtwork(
                        repo.remoteArtworkUrlFor(song, 400),
                        song.album ?: song.displayTitle
                    )
                    .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                    .setDurationMs(song.durationMs.takeIf { it > 0 })
                    .setTrackNumber(song.track)
                    .setDiscNumber(song.discNumber)
                    .setReleaseYear(song.year)
                    .setGenre(song.genre)
                    .setIsBrowsable(false)
                    .setIsPlayable(true)
                    .build()
            )
            .build()
    }

    private fun playableAlbum(album: Album): MediaItem =
        MediaItem.Builder()
            .setMediaId("album:${album.id}")
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(album.name ?: "Unknown album")
                    .setArtist(album.artist ?: "")
                    .setSubtitle(album.songCount?.let { countLabel(it, "song") })
                    .setArtwork(repo.remoteArtworkUrlForAlbum(album, 400), album.name)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_ALBUM)
                    .setReleaseYear(album.year)
                    .setGenre(album.genre)
                    .setTotalTrackCount(album.songCount)
                    .setIsBrowsable(true)
                    .setIsPlayable(true)
                    .build()
            )
            .build()

    private fun playableArtist(artist: Artist): MediaItem =
        MediaItem.Builder()
            .setMediaId("artist:${artist.id}")
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(artist.name ?: "Unknown artist")
                    .setSubtitle(countLabel(artist.albumCount ?: 0, "album"))
                    .setArtwork(
                        repo.coverArtUrl(artist.coverArt, 400)
                            ?: repo.coverArtUrl(artist.id, 400),
                        artist.name
                    )
                    .setMediaType(MediaMetadata.MEDIA_TYPE_ARTIST)
                    .setIsBrowsable(true)
                    .setIsPlayable(false)
                    .build()
            )
            .build()

    private fun playablePlaylist(pl: Playlist): MediaItem =
        MediaItem.Builder()
            .setMediaId("playlist:${pl.id}")
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(pl.displayName)
                    .setSubtitle(countLabel(pl.songCount ?: 0, "song"))
                    .setArtwork(
                        repo.artworkUrlForPlaylist(pl, 400)
                            ?.takeIf { it.startsWith("http") },
                        pl.displayName
                    )
                    .setMediaType(MediaMetadata.MEDIA_TYPE_PLAYLIST)
                    .setTotalTrackCount(pl.songCount)
                    .setIsBrowsable(true)
                    .setIsPlayable(true)
                    .build()
            )
            .build()

    /** v3.9 shared playlist tile (own + shared share the Playlists node). */
    private fun playableSharedPlaylist(
        summary: com.sillyplayer.app.data.SharedPlaylistSummary
    ): MediaItem =
        MediaItem.Builder()
            .setMediaId("sharedplaylist:${summary.id}")
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(summary.name)
                    .setSubtitle(
                        "Shared · ${countLabel(summary.songCount, "song")}" +
                            (summary.createdBy?.let { " · by $it" } ?: "")
                    )
                    .setArtwork(
                        repo.sharedCoverUrl(summary.coverUrl)
                            ?.takeIf { it.startsWith("http") },
                        summary.name
                    )
                    .setMediaType(MediaMetadata.MEDIA_TYPE_PLAYLIST)
                    .setTotalTrackCount(summary.songCount)
                    .setIsBrowsable(true)
                    .setIsPlayable(true)
                    .build()
            )
            .build()

    /** v3.9 Free Radio station tile. Media id "station:<id>" (not
     *  "song:") so a tap plays just the station, never expands into
     *  the whole station list as a queue. */
    private fun playableStation(
        station: com.sillyplayer.app.data.RadioStation
    ): MediaItem =
        MediaItem.Builder()
            .setMediaId("station:${station.id}")
            .setUri(station.streamUrl)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(station.name)
                    .setArtist(station.provider ?: "Free Radio")
                    .setSubtitle(
                        "● LIVE" + (station.genre?.let { " · $it" } ?: "")
                    )
                    .setAlbumTitle("Free Radio • LIVE")
                    .setArtwork(station.artUrl, station.name)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_RADIO_STATION)
                    .setGenre(station.genre)
                    .setIsBrowsable(false)
                    .setIsPlayable(true)
                    .build()
            )
            .build()

    private fun rootItems(): List<MediaItem> = listOf(
        browsable("home", "Home", "Recently played & quick picks", MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
        // v3.0: Moods at the top, next to Home (the owner's ask).
        browsable("moods", "Moods & Smart Radio", "Tap a mood, get a queue", MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
        browsable("playlists", "Playlists", null, MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS),
        browsable("radio", "Free Radio", "Live stations, free forever", MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
        browsable("songs", "Songs", null, MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
        browsable("albums", "Albums", null, MediaMetadata.MEDIA_TYPE_FOLDER_ALBUMS),
        browsable("artists", "Artists", null, MediaMetadata.MEDIA_TYPE_FOLDER_ARTISTS),
        browsable("liked", "Liked Songs", null, MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
    )

    /**
     * v3.0 Moods: big square playable tiles. Tapping one plays a
     * mood-matched queue (resolveItems expands "mood:<id>"). Tile art
     * is generated in code (gradient + symbol + name) and carried as
     * artworkData bytes — Auto cannot open app-private files, and a
     * server URL cannot draw a mood. 320px JPEG keeps each tile ~20 KB
     * so the whole grid stays well inside binder limits.
     */
    private fun moodItems(): List<MediaItem> =
        listOf(
            // v4.1 Smart Radio tile, first in the grid like the widget.
            MediaItem.Builder()
                .setMediaId("smart:radio")
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle("Smart Radio")
                        .setSubtitle("Endless picks from your library")
                        .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                        .setArtworkData(
                            MoodTileArt.smartBytes(),
                            MediaMetadata.PICTURE_TYPE_FRONT_COVER
                        )
                        .setIsBrowsable(false)
                        .setIsPlayable(true)
                        .build()
                )
                .build()
        ) + com.sillyplayer.app.data.Mood.entries.map { mood ->
            MediaItem.Builder()
                .setMediaId("mood:${mood.id}")
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(mood.title)
                        .setSubtitle(mood.subtitle)
                        .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                        .setArtworkData(
                            MoodTileArt.bytes(mood),
                            MediaMetadata.PICTURE_TYPE_FRONT_COVER
                        )
                        .setIsBrowsable(false)
                        .setIsPlayable(true)
                        .build()
                )
                .build()
        }

    private fun paged(items: List<MediaItem>, page: Int, pageSize: Int): ImmutableList<MediaItem> {
        if (pageSize <= 0) return ImmutableList.copyOf(items)
        val from = (page.toLong() * pageSize).coerceIn(0L, items.size.toLong()).toInt()
        val to = ((page.toLong() + 1) * pageSize).coerceIn(0L, items.size.toLong()).toInt()
        return ImmutableList.copyOf(items.subList(from, to))
    }

    // ---------- Browse plumbing (v2.1) ----------

    /**
     * Runs a browse load with a hard timeout. The returned future is ALWAYS
     * completed with a list — on timeout or failure the car gets a message
     * item. It is never completed exceptionally: a failed future is what
     * the car renders as an endless loading spinner.
     */
    private fun childrenFuture(
        page: Int,
        pageSize: Int,
        params: MediaLibraryService.LibraryParams?,
        loader: suspend () -> List<MediaItem>
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
        val result = SettableFuture.create<LibraryResult<ImmutableList<MediaItem>>>()
        scope.launch {
            try {
                val items = withTimeoutOrNull(BROWSE_TIMEOUT_MS) { loader() }
                val list = items ?: listOf(
                    messageItem(
                        "timeout",
                        "Couldn't load this list (AUTO-007)",
                        "The server took too long to answer. Go back and try again."
                    )
                )
                // Remember song lists so a tapped song can expand back
                // into its list as the car queue (see onSetMediaItems).
                if (list.isNotEmpty() && list.all { it.mediaId.startsWith("song:") }) {
                    lastBrowsedSongs = list
                }
                result.set(LibraryResult.ofItemList(paged(list, page, pageSize), params))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val title = if (e is BrowseFailure) (e.message ?: "Couldn't load this list (AUTO-007)")
                    else "Couldn't load this list (AUTO-007)"
                ErrorLog.log(
                    "AUTO-007",
                    "Android Auto could not load this list. Try again from the car screen.",
                    e.message
                )
                result.set(
                    LibraryResult.ofItemList(
                        ImmutableList.of(
                            messageItem("error", title, "Check your connection and try again.")
                        ),
                        params
                    )
                )
            }
        }
        return result
    }

    /** Returns cached children when fresh, otherwise loads and caches them.
     *  A failed load throws and is not cached. */
    private suspend fun cachedChildren(
        key: String,
        ttlMs: Long,
        loader: suspend () -> List<MediaItem>
    ): List<MediaItem> {
        val now = System.currentTimeMillis()
        browseCache[key]?.let { if (now - it.atMs < ttlMs) return it.items }
        val items = loader()
        if (browseCache.size > 64) browseCache.clear()
        browseCache[key] = Cached(now, items)
        return items
    }

    /** Album list, cached. The first page is checked as an ApiResult so a
     *  server failure surfaces as a message instead of an empty list. */
    private suspend fun cachedAlbums(): List<Album> {
        val now = System.currentTimeMillis()
        albumsCache?.let { if (now - it.atMs < CACHE_TTL_MS) return it.albums }
        when (val first = repo.getAlbums("alphabeticalByName", 100, 0)) {
            is ApiResult.Err -> throw BrowseFailure("Couldn't load albums (AUTO-007)")
            is ApiResult.Ok -> {
                val all = if (first.value.size < 100) first.value else repo.getAllAlbums()
                albumsCache = CachedAlbums(now, all)
                return all
            }
        }
    }

    // ---------- Browse callback ----------

    private inner class LibraryCallback : MediaLibrarySession.Callback {
        /**
         * v2.9: a play/pause command from the notification or the car
         * while the player sits in STATE_IDLE after an error would
         * otherwise be a no-op (play() does not re-prepare) — the stuck
         * state the owner hit Dec 14. Re-prepare fresh first; the default
         * handling then applies the command as usual.
         */
        override fun onPlayerCommandRequest(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            command: Int
        ): Int {
            // v3.6 shared control: car / notification / headset transport
            // works for host and guest alike; changes broadcast to the
            // session via PlayerManager's playback-changed listener.
            if (command == Player.COMMAND_PLAY_PAUSE) {
                playerManager.recoverIfIdle()
                playerManager.prepareRadioResume()
            }
            return super.onPlayerCommandRequest(session, controller, command)
        }

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: MediaLibraryService.LibraryParams?
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val root = MediaItem.Builder()
                .setMediaId(ROOT_ID)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle("Navidrome Player")
                        .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                        .setIsBrowsable(true)
                        .setIsPlayable(false)
                        .build()
                )
                .build()
            // Content-style hints: category grid for browsable nodes
            // (albums/artists/playlists render as grids in the car), list
            // for playable songs. Without these Auto falls back to a
            // generic presentation.
            val extras = Bundle().apply {
                putInt(
                    androidx.media.utils.MediaConstants.DESCRIPTION_EXTRAS_KEY_CONTENT_STYLE_BROWSABLE,
                    androidx.media.utils.MediaConstants.DESCRIPTION_EXTRAS_VALUE_CONTENT_STYLE_CATEGORY_GRID_ITEM
                )
                putInt(
                    androidx.media.utils.MediaConstants.DESCRIPTION_EXTRAS_KEY_CONTENT_STYLE_PLAYABLE,
                    androidx.media.utils.MediaConstants.DESCRIPTION_EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM
                )
            }
            val rootParams = MediaLibraryService.LibraryParams.Builder()
                .setExtras(extras)
                .build()
            return Futures.immediateFuture(LibraryResult.ofItem(root, rootParams))
        }

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: MediaLibraryService.LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            // Tapping a message item: answer with an empty list, never a hang.
            if (parentId.startsWith(MSG_PREFIX)) {
                return Futures.immediateFuture(LibraryResult.ofItemList(ImmutableList.of(), params))
            }
            // Root is static: answer synchronously, never via a coroutine.
            if (parentId == ROOT_ID) {
                return Futures.immediateFuture(
                    LibraryResult.ofItemList(paged(rootItems(), page, pageSize), params)
                )
            }
            // Moods are static too (8 tiles, artwork drawn in code): no
            // network, no spinner. Grid content style so Auto renders
            // big square buttons instead of a list.
            if (parentId == "moods") {
                val extras = Bundle().apply {
                    putInt(
                        androidx.media.utils.MediaConstants.DESCRIPTION_EXTRAS_KEY_CONTENT_STYLE_PLAYABLE,
                        androidx.media.utils.MediaConstants.DESCRIPTION_EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM
                    )
                    putInt(
                        androidx.media.utils.MediaConstants.DESCRIPTION_EXTRAS_KEY_CONTENT_STYLE_BROWSABLE,
                        androidx.media.utils.MediaConstants.DESCRIPTION_EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM
                    )
                }
                val gridParams = MediaLibraryService.LibraryParams.Builder()
                    .setExtras(extras)
                    .build()
                return Futures.immediateFuture(
                    LibraryResult.ofItemList(paged(moodItems(), page, pageSize), gridParams)
                )
            }
            // Not logged in yet: say so instead of failing network calls.
            if (!repo.creds.isConfigured) {
                return Futures.immediateFuture(
                    LibraryResult.ofItemList(
                        ImmutableList.of(
                            messageItem(
                                "login",
                                "Log in on your phone to browse",
                                "Open Navidrome Player on your phone and sign in to your server first."
                            )
                        ),
                        params
                    )
                )
            }
            return childrenFuture(page, pageSize, params) {
                when {
                    parentId == "home" -> cachedChildren("home", HOME_CACHE_TTL_MS) { homeItems() }
                    parentId == "playlists" -> cachedChildren("playlists", CACHE_TTL_MS) { playlistItems() }
                    parentId.startsWith("playlist:") -> cachedChildren(parentId, CACHE_TTL_MS) {
                        playlistSongs(parentId.removePrefix("playlist:"))
                    }
                    parentId.startsWith("sharedplaylist:") -> cachedChildren(parentId, CACHE_TTL_MS) {
                        sharedPlaylistSongs(parentId.removePrefix("sharedplaylist:"))
                    }
                    parentId == "radio" -> cachedChildren("radio", CACHE_TTL_MS) { radioItems() }
                    parentId == "songs" -> cachedChildren("songs", CACHE_TTL_MS) { allSongs() }
                    parentId == "albums" -> cachedChildren("albums", CACHE_TTL_MS) { albumItems() }
                    parentId.startsWith("album:") -> cachedChildren(parentId, CACHE_TTL_MS) {
                        albumSongs(parentId.removePrefix("album:"))
                    }
                    parentId == "artists" -> cachedChildren("artists", CACHE_TTL_MS) { artistItems() }
                    parentId.startsWith("artist:") -> cachedChildren(parentId, CACHE_TTL_MS) {
                        artistAlbums(parentId.removePrefix("artist:"))
                    }
                    parentId == "liked" -> cachedChildren("liked", CACHE_TTL_MS) { likedSongs() }
                    else -> emptyList()
                }
            }
        }

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val result = SettableFuture.create<LibraryResult<MediaItem>>()
            scope.launch {
                try {
                    val item = withTimeoutOrNull(BROWSE_TIMEOUT_MS) {
                        when {
                            mediaId == ROOT_ID -> browsable(ROOT_ID, "Navidrome Player")
                            mediaId.startsWith(MSG_PREFIX) ->
                                messageItem(mediaId.removePrefix(MSG_PREFIX), "Navidrome Player", "")
                            mediaId in setOf("home", "moods", "playlists", "radio", "songs", "albums", "artists", "liked") ->
                                rootItems().firstOrNull { it.mediaId == mediaId }
                            mediaId.startsWith("mood:") ->
                                moodItems().firstOrNull { it.mediaId == mediaId }
                            mediaId.startsWith("song:") -> {
                                val id = mediaId.removePrefix("song:")
                                val song = songCache[id] ?: when (val r = repo.getSong(id)) {
                                    is ApiResult.Ok -> r.value
                                    is ApiResult.Err -> null
                                }
                                song?.let { playableSong(it) }
                            }
                            mediaId.startsWith("album:") ->
                                when (val r = repo.getAlbum(mediaId.removePrefix("album:"))) {
                                    is ApiResult.Ok -> playableAlbum(r.value)
                                    is ApiResult.Err -> null
                                }
                            mediaId.startsWith("playlist:") ->
                                when (val r = repo.getPlaylist(mediaId.removePrefix("playlist:"))) {
                                    is ApiResult.Ok -> playablePlaylist(r.value)
                                    is ApiResult.Err -> null
                                }
                            mediaId.startsWith("station:") -> {
                                val stationId = mediaId.removePrefix("station:")
                                when (val r = repo.radioStations()) {
                                    is ApiResult.Ok -> r.value.firstOrNull { it.id == stationId }
                                        ?.let { playableStation(it) }
                                    is ApiResult.Err -> null
                                }
                            }
                            mediaId.startsWith("sharedplaylist:") -> {
                                val sharedId = mediaId.removePrefix("sharedplaylist:")
                                when (val r = repo.sharedPlaylists()) {
                                    is ApiResult.Ok -> r.value.firstOrNull { it.id == sharedId }
                                        ?.let { playableSharedPlaylist(it) }
                                    is ApiResult.Err -> null
                                }
                            }
                            mediaId.startsWith("artistshuffle:") -> {
                                val artistId = mediaId.removePrefix("artistshuffle:")
                                when (val r = repo.getArtist(artistId)) {
                                    is ApiResult.Ok -> shuffleArtistItem(artistId, r.value.name)
                                    is ApiResult.Err -> shuffleArtistItem(artistId, null)
                                }
                            }
                            mediaId.startsWith("artist:") ->
                                when (val r = repo.getArtist(mediaId.removePrefix("artist:"))) {
                                    is ApiResult.Ok -> playableArtist(
                                        Artist(
                                            id = r.value.id,
                                            name = r.value.name,
                                            albumCount = r.value.album?.size,
                                            coverArt = null
                                        )
                                    )
                                    is ApiResult.Err -> null
                                }
                            else -> null
                        }
                    }
                    if (item != null) result.set(LibraryResult.ofItem(item, null))
                    else result.set(LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    ErrorLog.log("AUTO-007", "Android Auto could not load this item.", e.message)
                    result.set(LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE))
                }
            }
            return result
        }

        override fun onAddMediaItems(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>
        ): ListenableFuture<List<MediaItem>> {
            val result = SettableFuture.create<List<MediaItem>>()
            val original = mediaItems.toList()
            scope.launch {
                try {
                    // On timeout the car gets the original items back — they
                    // already carry the stream URIs, so playback can start.
                    val out = withTimeoutOrNull(BROWSE_TIMEOUT_MS) { resolveItems(original) } ?: original
                    result.set(out)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    ErrorLog.log("AUTO-007", "Android Auto could not queue this item.", e.message)
                    result.set(original)
                }
            }
            return result
        }

        /**
         * The path Android Auto playback actually takes: the legacy bridge
         * turns a tap (playFromMediaId) or a voice request (playFromSearch)
         * into onSetMediaItems with ONE item. v2.5 relied on the default,
         * which resolved that single item — so the car queue had exactly
         * one song (Next did nothing, playback stopped after the track),
         * and a voice-search item carried no stream URI at all.
         */
        override fun onSetMediaItems(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
            startIndex: Int,
            startPositionMs: Long
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            // A tap in the car picks a new queue: repeat-one from an
            // earlier queue must not loop its first song forever.
            playerManager.clearRepeatOneForNewQueue()
            val result = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
            val original = mediaItems.toList()
            scope.launch {
                try {
                    val resolved = withTimeoutOrNull(BROWSE_TIMEOUT_MS) {
                        resolveForPlayback(original, startIndex)
                    }
                    if (resolved != null) {
                        result.set(
                            MediaSession.MediaItemsWithStartPosition(
                                resolved.first, resolved.second, startPositionMs
                            )
                        )
                    } else {
                        result.set(
                            MediaSession.MediaItemsWithStartPosition(
                                original, startIndex.coerceIn(0, (original.size - 1).coerceAtLeast(0)), startPositionMs
                            )
                        )
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    ErrorLog.log("AUTO-007", "Android Auto could not start playback.", e.message)
                    result.set(
                        MediaSession.MediaItemsWithStartPosition(
                            original, startIndex.coerceIn(0, (original.size - 1).coerceAtLeast(0)), startPositionMs
                        )
                    )
                }
            }
            return result
        }

        /** Playback resumption: media-button / Auto "resume" after the
         *  process died. Returns recent songs; the default implementation
         *  fails, which the car shows as nothing happening. */
        override fun onPlaybackResumption(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val result = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
            scope.launch {
                try {
                    val items = withTimeoutOrNull(BROWSE_TIMEOUT_MS) {
                        val recent = repo.getRecentSongs().take(20)
                        val songs = if (recent.isNotEmpty()) recent
                        else when (val r = repo.getRandomSongs(20)) {
                            is ApiResult.Ok -> r.value
                            is ApiResult.Err -> emptyList()
                        }
                        songs.map { playableSong(it) }
                    }.orEmpty()
                    if (items.isEmpty()) {
                        result.setException(UnsupportedOperationException("Nothing to resume"))
                    } else {
                        lastBrowsedSongs = items
                        result.set(MediaSession.MediaItemsWithStartPosition(items, 0, 0L))
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    result.setException(e)
                }
            }
            return result
        }

        override fun onSearch(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            params: MediaLibraryService.LibraryParams?
        ): ListenableFuture<LibraryResult<Void>> {
            scope.launch {
                val items = try {
                    withTimeoutOrNull(BROWSE_TIMEOUT_MS) { searchItems(query) } ?: emptyList()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    ErrorLog.log("AUTO-007", "Android Auto search failed.", e.message)
                    emptyList()
                }
                if (searchCache.size > 16) searchCache.clear()
                searchCache[query] = items
                runCatching { session.notifySearchResultChanged(browser, query, items.size, params) }
            }
            return Futures.immediateFuture(LibraryResult.ofVoid(params))
        }

        override fun onGetSearchResult(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            page: Int,
            pageSize: Int,
            params: MediaLibraryService.LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            val cached = searchCache[query]
            if (cached != null) {
                return Futures.immediateFuture(
                    LibraryResult.ofItemList(paged(cached, page, pageSize), params)
                )
            }
            return childrenFuture(page, pageSize, params) { searchItems(query) }
        }
    }

    /** Search results for the car: songs first (playable), then albums and
     *  artists (browsable). Also records the song context for queue
     *  expansion when a result is tapped. */
    private suspend fun searchItems(query: String): List<MediaItem> {
        if (query.isBlank() || !repo.creds.isConfigured) return emptyList()
        return when (val r = repo.search(query, songCount = 50, albumCount = 20, artistCount = 20)) {
            is ApiResult.Ok -> {
                val (artists, albums, songs) = r.value
                val songItems = songs.map { playableSong(it) }
                if (songItems.isNotEmpty()) lastBrowsedSongs = songItems
                songItems + albums.map { playableAlbum(it) } + artists.map { playableArtist(it) }
            }
            is ApiResult.Err -> throw BrowseFailure("Search failed (AUTO-007)")
        }
    }

    /**
     * Turns what the car asked to play into a real queue:
     * - voice search item -> search results queue
     * - single song from a browsed list -> that list, windowed ±250 around
     *   the tap, starting at the tapped song
     * - album/playlist -> expanded by resolveItems
     * Returns (items, startIndex).
     */
    private suspend fun resolveForPlayback(
        mediaItems: List<MediaItem>,
        startIndex: Int
    ): Pair<List<MediaItem>, Int> {
        val single = mediaItems.singleOrNull()
        if (single != null) {
            val query = single.requestMetadata.searchQuery
            if (!query.isNullOrBlank()) {
                val songs = when (val r = repo.search(query, songCount = 50, albumCount = 0, artistCount = 0)) {
                    is ApiResult.Ok -> r.value.third
                    is ApiResult.Err -> emptyList()
                }
                if (songs.isNotEmpty()) {
                    val items = songs.map { playableSong(it) }
                    lastBrowsedSongs = items
                    return items to 0
                }
                // No match: play recents/quick picks rather than silence,
                // and say why in Diagnostics.
                ErrorLog.log(
                    "AUTO-007",
                    "Android Auto voice search found no match for \"$query\"; playing quick picks instead."
                )
                val fallback = homeItems()
                if (fallback.isNotEmpty()) return fallback to 0
            }
            if (single.mediaId.startsWith("song:")) {
                val context = lastBrowsedSongs
                val pos = context.indexOfFirst { it.mediaId == single.mediaId }
                if (pos >= 0 && context.size > 1) {
                    val from = (pos - 250).coerceAtLeast(0)
                    val to = (pos + 251).coerceAtMost(context.size)
                    return context.subList(from, to) to (pos - from)
                }
            }
        }
        val resolved = resolveItems(mediaItems)
        val safeStart = startIndex.coerceIn(0, (resolved.size - 1).coerceAtLeast(0))
        return resolved to safeStart
    }

    /** Expands browsable items (album / playlist) into playable songs.
     *  A failed expansion keeps the original item instead of dropping it. */
    private suspend fun resolveItems(mediaItems: List<MediaItem>): List<MediaItem> {
        val out = mutableListOf<MediaItem>()
        for (item in mediaItems) {
            val id = item.mediaId
            val searchQuery = item.requestMetadata.searchQuery
            when {
                !searchQuery.isNullOrBlank() -> {
                    when (val r = repo.search(searchQuery, songCount = 50, albumCount = 0, artistCount = 0)) {
                        is ApiResult.Ok -> out += r.value.third.map { playableSong(it) }
                        is ApiResult.Err -> out += item
                    }
                }
                id.startsWith("song:") -> {
                    val songId = id.removePrefix("song:")
                    val song = songCache[songId] ?: if (songId.startsWith("radio:")) {
                        when (val r = repo.radioStations()) {
                            is ApiResult.Ok -> r.value
                                .firstOrNull { it.id == songId.removePrefix("radio:") }
                                ?.toSong()
                            is ApiResult.Err -> null
                        }
                    } else when (val r = repo.getSong(songId)) {
                        is ApiResult.Ok -> r.value
                        is ApiResult.Err -> null
                    }
                    if (song != null) out += playableSong(song) else out += item
                }
                id.startsWith("album:") -> {
                    when (val r = repo.getAlbumSongs(id.removePrefix("album:"))) {
                        is ApiResult.Ok -> out += r.value.map { playableSong(it) }
                        is ApiResult.Err -> out += item
                    }
                }
                id.startsWith("playlist:") -> {
                    when (val r = repo.getPlaylist(id.removePrefix("playlist:"))) {
                        is ApiResult.Ok -> out += r.value.song.orEmpty().map { playableSong(it) }
                        is ApiResult.Err -> out += item
                    }
                }
                id.startsWith("station:") -> {
                    val stationId = id.removePrefix("station:")
                    val station = when (val r = repo.radioStations()) {
                        is ApiResult.Ok -> r.value.firstOrNull { it.id == stationId }
                        is ApiResult.Err -> null
                    }
                    if (station != null) out += playableSong(station.toSong()) else out += item
                }
                id.startsWith("sharedplaylist:") -> {
                    when (val r = repo.sharedPlaylist(id.removePrefix("sharedplaylist:"))) {
                        is ApiResult.Ok -> out += r.value.entries.map { playableSong(it.song) }
                        is ApiResult.Err -> out += item
                    }
                }
                id.startsWith("artistshuffle:") -> {
                    val artistId = id.removePrefix("artistshuffle:")
                    val name = when (val r = repo.getArtist(artistId)) {
                        is ApiResult.Ok -> r.value.name
                        is ApiResult.Err -> null
                    }
                    val songs = repo.artistSongs(artistId, name).shuffled()
                    if (songs.isNotEmpty()) {
                        val items = songs.map { playableSong(it) }
                        lastBrowsedSongs = items
                        out += items
                    } else out += item
                }
                id == "smart:radio" -> {
                    // v4.1 Smart Radio in the car: build the initial
                    // station, hand it to Media3, and adopt the queue
                    // so the manager refills it endlessly. In a Listen
                    // Together session it refuses (queue safety) and
                    // falls back to quick picks instead of silence.
                    if (app.listenTogether.state.value.inSession) {
                        ErrorLog.log(
                            "SMART-023",
                            "Smart Radio was not started in the car during " +
                                "Listen Together, so nobody's queue was replaced."
                        )
                        out += homeItems()
                    } else {
                        val current = playerManager.state.value.currentSong
                        val seed = if (current != null && !current.isRadio) {
                            com.sillyplayer.app.data.SmartSeed.fromSong(current)
                        } else {
                            com.sillyplayer.app.data.SmartSeed(
                                label = "Smart Radio · your favourites"
                            )
                        }
                        val picks = app.smartRadio.buildInitialQueue(seed)
                        val queue = (listOfNotNull(
                            current?.takeIf { !it.isRadio }
                        ) + picks).distinctBy { it.id }
                        if (queue.isNotEmpty()) {
                            app.smartRadio.adoptAutoQueue(seed, queue)
                            val items = queue.map { playableSong(it) }
                            lastBrowsedSongs = items
                            out += items
                        } else {
                            ErrorLog.log(
                                "SMART-023",
                                "Smart Radio could not build a station in the car."
                            )
                            out += item
                        }
                    }
                }
                id.startsWith("mood:") -> {
                    // v3.0: tap a mood tile, get a ~40-track mood queue.
                    // Built from the cached whole-library list (one
                    // search3 at most), so it is fast on mobile data and
                    // Next/Previous walk the queue like any other list.
                    val mood = com.sillyplayer.app.data.Mood.byId(id.removePrefix("mood:"))
                    val queue = mood?.let { repo.moodQueue(it, 40) }.orEmpty()
                    if (queue.isNotEmpty()) {
                        val items = queue.map { playableSong(it) }
                        lastBrowsedSongs = items
                        out += items
                    } else {
                        ErrorLog.log(
                            "AUTO-007",
                            "Android Auto could not build a mood queue. Try again from the car screen."
                        )
                        out += item
                    }
                }
                else -> out += item
            }
        }
        return out
    }

    // ---------- Data for the tree ----------

    private suspend fun homeItems(): List<MediaItem> {
        // Recents and quick picks load concurrently; v2.5 fetched recents
        // first and only then asked for random songs, which on a slow
        // mobile connection could eat the whole browse timeout.
        var sawError = false
        val (recent, random) = coroutineScope {
            val recentDeferred = async {
                withTimeoutOrNull<List<Song>>(8000L) {
                    coroutineScope {
                        repo.settings.recentSongIds.take(10).map { id ->
                            async<Song?> {
                                when (val r = repo.getSong(id)) {
                                    is ApiResult.Ok -> r.value
                                    is ApiResult.Err -> null
                                }
                            }
                        }.awaitAll().filterNotNull()
                    }
                }
            }
            val randomDeferred = async {
                when (val r = repo.getRandomSongs(10)) {
                    is ApiResult.Ok -> r.value
                    is ApiResult.Err -> null
                }
            }
            recentDeferred.await() to randomDeferred.await()
        }
        if (recent == null || random == null) sawError = true
        val out = mutableListOf<Song>()
        out += recent.orEmpty()
        // Dedupe by id, not title: two different songs can share a title.
        val seen = out.mapNotNull { it.id }.toMutableSet()
        for (song in random.orEmpty()) {
            if (out.size >= 10) break
            if (song.id == null || seen.add(song.id)) out += song
        }
        if (out.isEmpty() && sawError) throw BrowseFailure("Couldn't load Home (AUTO-007)")
        return out.map { playableSong(it) }
    }

    /** v3.9: own + shared playlists in the saved order (★ favorites
     *  first), same as phone and web. Shared/order/covers are
     *  best-effort — if the backend is down the car still gets the
     *  own playlists. */
    private suspend fun playlistItems(): List<MediaItem> {
        val own = when (val r = repo.getPlaylists()) {
            is ApiResult.Ok -> r.value
            is ApiResult.Err -> throw BrowseFailure("Couldn't load playlists (AUTO-007)")
        }
        repo.refreshPlaylistCovers()
        val shared = when (val r = repo.sharedPlaylists()) {
            is ApiResult.Ok -> r.value
            is ApiResult.Err -> emptyList()
        }
        val order = when (val r = repo.playlistOrder()) {
            is ApiResult.Ok -> r.value
            is ApiResult.Err -> com.sillyplayer.app.data.PlaylistOrder()
        }
        val ownByKey = own.filter { !it.id.isNullOrBlank() }.associateBy { it.id!! }
        val sharedByKey = shared.associateBy { it.orderKey }
        val keys = com.sillyplayer.app.data.PlaylistOrdering.orderedKeys(
            ownByKey.keys.toList() + sharedByKey.keys.toList(),
            order.order, order.favorites
        )
        return keys.mapNotNull { key ->
            ownByKey[key]?.let { playablePlaylist(it) }
                ?: sharedByKey[key]?.let { playableSharedPlaylist(it) }
        }
    }

    private suspend fun sharedPlaylistSongs(id: String): List<MediaItem> {
        return when (val r = repo.sharedPlaylist(id)) {
            is ApiResult.Ok -> r.value.entries.map { playableSong(it.song) }
            is ApiResult.Err -> throw BrowseFailure("Couldn't load this shared playlist (AUTO-007)")
        }
    }

    private suspend fun radioItems(): List<MediaItem> {
        return when (val r = repo.radioStations()) {
            is ApiResult.Ok -> r.value.map { playableStation(it) }
            is ApiResult.Err -> throw BrowseFailure("Couldn't load Free Radio (RADIO-020)")
        }
    }

    private fun shuffleArtistItem(artistId: String, name: String?): MediaItem =
        MediaItem.Builder()
            .setMediaId("artistshuffle:$artistId")
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(if (name.isNullOrBlank()) "Shuffle artist" else "Shuffle $name")
                    .setSubtitle("All tracks, shuffled")
                    .setArtwork(null, name ?: "Shuffle")
                    .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                    .setIsBrowsable(false)
                    .setIsPlayable(true)
                    .build()
            )
            .build()

    private suspend fun playlistSongs(id: String): List<MediaItem> {
        return when (val r = repo.getPlaylist(id)) {
            is ApiResult.Ok -> r.value.song.orEmpty().map { playableSong(it) }
            is ApiResult.Err -> throw BrowseFailure("Couldn't load this playlist (AUTO-007)")
        }
    }

    private suspend fun allSongs(): List<MediaItem> {
        // One search3 call with an empty query returns the whole library
        // from Navidrome — far faster than walking every album, and it
        // covers all 2,287 tracks (the old walk stopped at 80 albums /
        // 2,000 songs). v3.0: shared 5-minute cache with the phone Songs
        // list and Moods, so the car, phone, and mood queues never each
        // re-fetch the library. If a server returns nothing for an empty
        // query, fall back to the per-album walk over ALL albums with
        // bounded concurrency (v3.0: unbounded hundreds of simultaneous
        // calls on mobile data timed out as SRV-001).
        repo.allSongsCached()?.let { songs ->
            return songs
                .sortedWith(compareBy({ it.displayArtist.lowercase() }, { it.displayTitle.lowercase() }))
                .map { playableSong(it) }
        }
        val albums = cachedAlbums()
        val collected = Collections.synchronizedList(mutableListOf<Song>())
        val gate = kotlinx.coroutines.sync.Semaphore(8)
        withTimeoutOrNull<Unit>(9000L) {
            coroutineScope {
                albums.map { album ->
                    async {
                        gate.withPermit {
                            val id = album.id ?: return@withPermit
                            when (val r = repo.getAlbumSongs(id)) {
                                is ApiResult.Ok -> collected += r.value
                                is ApiResult.Err -> { /* one bad album must not kill the list */ }
                            }
                        }
                    }
                }.joinAll()
            }
        }
        if (collected.isEmpty() && albums.isNotEmpty()) {
            throw BrowseFailure("Couldn't load songs (AUTO-007)")
        }
        return collected.take(3000).map { playableSong(it) }
    }

    private suspend fun albumItems(): List<MediaItem> {
        return cachedAlbums().map { playableAlbum(it) }
    }

    private suspend fun albumSongs(id: String): List<MediaItem> {
        return when (val r = repo.getAlbumSongs(id)) {
            is ApiResult.Ok -> r.value.map { playableSong(it) }
            is ApiResult.Err -> throw BrowseFailure("Couldn't load this album (AUTO-007)")
        }
    }

    private suspend fun artistItems(): List<MediaItem> {
        return when (val r = repo.getArtists()) {
            is ApiResult.Ok -> r.value.map { playableArtist(it) }
            is ApiResult.Err -> throw BrowseFailure("Couldn't load artists (AUTO-007)")
        }
    }

    private suspend fun artistAlbums(id: String): List<MediaItem> {
        return when (val r = repo.getArtist(id)) {
            is ApiResult.Ok -> listOf(shuffleArtistItem(id, r.value.name)) +
                r.value.album.orEmpty().map { playableAlbum(it) }
            is ApiResult.Err -> throw BrowseFailure("Couldn't load this artist (AUTO-007)")
        }
    }

    private suspend fun likedSongs(): List<MediaItem> {
        return when (val r = repo.getStarredSongs()) {
            is ApiResult.Ok -> r.value.map { playableSong(it) }
            is ApiResult.Err -> throw BrowseFailure("Couldn't load Liked Songs (AUTO-007)")
        }
    }
}
