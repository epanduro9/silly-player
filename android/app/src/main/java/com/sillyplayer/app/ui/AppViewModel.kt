package com.sillyplayer.app.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.sillyplayer.app.NavidromeApp
import com.sillyplayer.app.data.Album
import com.sillyplayer.app.data.ApiResult
import com.sillyplayer.app.data.AppError
import com.sillyplayer.app.data.AppThemeId
import com.sillyplayer.app.data.Artist
import com.sillyplayer.app.data.ArtistDetail
import com.sillyplayer.app.data.PlayerStyle
import com.sillyplayer.app.data.Playlist
import com.sillyplayer.app.data.PlaylistOrder
import com.sillyplayer.app.data.RadioStation
import com.sillyplayer.app.data.SharedPlaylist
import com.sillyplayer.app.data.SharedPlaylistSummary
import com.sillyplayer.app.data.Song
import com.sillyplayer.app.data.StreamQuality
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withPermit

/** A Discovery playlist card with its REAL contents: the count and cover
 *  art come from a full getPlaylist call, not the list header. If the server
 *  says 0 songs, the card honestly says 0 — that is a library fact, not an
 *  app bug. */
data class DiscoveryCard(
    val playlist: Playlist,
    val songCount: Int,
    val artUrl: String?
)

data class HomeData(
    val discovery: List<DiscoveryCard> = emptyList(),
    val recent: List<Song> = emptyList(),
    val quickPicks: List<Song> = emptyList(),
    /** v4.4 Recently Added: newest albums + their songs, tap to play. */
    val recentlyAddedAlbums: List<Album> = emptyList(),
    val recentlyAddedSongs: List<Song> = emptyList(),
    val loading: Boolean = true,
    val error: AppError? = null
)

/**
 * v4.4 "Add music" downloader state. [notConfigured] is the calm
 * self-host state (DL-001): the screen explains instead of erroring.
 * [error] carries a DL-xxx code shown plainly on the screen.
 */
data class DownloaderData(
    val query: String = "",
    val searching: Boolean = false,
    val result: com.sillyplayer.app.data.DownloadSearchResult? = null,
    val jobs: List<com.sillyplayer.app.data.DownloadJob> = emptyList(),
    val jobsLoading: Boolean = false,
    val jobsLoaded: Boolean = false,
    val notConfigured: Boolean = false,
    val error: AppError? = null,
    val startingIds: Set<String> = emptySet(),
    val cancellingIds: Set<String> = emptySet(),
    /** Optional: also add finished downloads to this shared playlist. */
    val sharedPlaylistId: String? = null,
    /** GET /download/status; null until first check. */
    val status: com.sillyplayer.app.data.DownloadStatus? = null,
    /** DL-004 / DL-010 confirm waiting on the user. */
    val pendingConfirm: DownloadConfirm? = null
)

/** A download the server (or the result flags) wants confirmed first. */
data class DownloadConfirm(
    val kind: String, // "lowQuality" | "duplicate"
    val code: String,
    val message: String,
    val candidate: com.sillyplayer.app.data.DownloadCandidate?,
    val youtube: Boolean = false
)

data class LibraryData(
    val artists: List<Artist> = emptyList(),
    val albums: List<Album> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    val likedCount: Int = 0,
    val loading: Boolean = true,
    val error: AppError? = null
)

/** Library > Songs: every song we could load, cached for the session.
 *  v2.2 kept this in composition state, so leaving the Library tab threw
 *  it away and returning re-ran hundreds of sequential fetches. */
data class SongsData(
    val songs: List<Song> = emptyList(),
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val capped: Boolean = false,
    val error: AppError? = null
)

/** Discovery "More like [artist]" picks, cached per seed artist. v2.2
 *  recomputed these in a composition-scoped effect on every visit. */
data class DiscoveryData(
    val label: String? = null,
    val songs: List<Song> = emptyList(),
    val loading: Boolean = false
)

/**
 * v3.9 shared-backend state: shared playlists (the owner + partner),
 * per-user playlist order/favorites, custom playlist covers and
 * Free Radio stations. Loaded alongside Home/Library; a backend
 * failure leaves the rest of the app untouched and surfaces here.
 */
data class SharedData(
    val sharedPlaylists: List<SharedPlaylistSummary> = emptyList(),
    val order: PlaylistOrder = PlaylistOrder(),
    /** Navidrome playlist id -> resolved custom cover URL. */
    val playlistCovers: Map<String, String> = emptyMap(),
    val radio: List<RadioStation> = emptyList(),
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val error: AppError? = null,
    val radioError: AppError? = null
)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val navApp = app as NavidromeApp
    val repo = navApp.repo
    val player = navApp.playerManager
    val downloads = navApp.downloads
    val listenTogether = navApp.listenTogether
    val smartRadio = navApp.smartRadio
    val updater = navApp.updater
    val creds = repo.creds
    val settings = repo.settings

    private val _setupDone = MutableStateFlow(creds.isConfigured)
    val setupDone: StateFlow<Boolean> = _setupDone.asStateFlow()

    private val _theme = MutableStateFlow(settings.theme)
    val theme: StateFlow<AppThemeId> = _theme.asStateFlow()

    private val _playerStyle = MutableStateFlow(settings.playerStyle)
    val playerStyle: StateFlow<PlayerStyle> = _playerStyle.asStateFlow()

    // v3.3: car / landscape layout mode, observed by MainActivity so the
    // Settings toggle re-layouts the whole app immediately.
    private val _carLayoutMode = MutableStateFlow(settings.carLayoutMode)
    val carLayoutMode: StateFlow<com.sillyplayer.app.data.CarLayoutMode> =
        _carLayoutMode.asStateFlow()

    private val _home = MutableStateFlow(HomeData())
    val home: StateFlow<HomeData> = _home.asStateFlow()

    private val _library = MutableStateFlow(LibraryData())
    val library: StateFlow<LibraryData> = _library.asStateFlow()

    private val _liked = MutableStateFlow<List<Song>>(emptyList())
    val liked: StateFlow<List<Song>> = _liked.asStateFlow()

    private val _songs = MutableStateFlow(SongsData())
    val songs: StateFlow<SongsData> = _songs.asStateFlow()

    private val _discovery = MutableStateFlow(DiscoveryData())
    val discovery: StateFlow<DiscoveryData> = _discovery.asStateFlow()

    private val _shared = MutableStateFlow(SharedData())
    val shared: StateFlow<SharedData> = _shared.asStateFlow()

    private val _downloader = MutableStateFlow(DownloaderData())
    val downloader: StateFlow<DownloaderData> = _downloader.asStateFlow()

    // Refresh bookkeeping: tab screens call refresh on every entry
    // (LaunchedEffect(Unit) re-runs when a tab recomposes). Without a
    // freshness window + in-flight dedup, every tab switch was a full
    // reload storm against the server. Retry buttons pass force = true.
    private var homeJob: Job? = null
    private var libraryJob: Job? = null
    private var likedJob: Job? = null
    private var songsJob: Job? = null
    private var discoveryJob: Job? = null
    private var sharedJob: Job? = null
    private var lastSharedRefreshMs = 0L
    private var lastHomeRefreshMs = 0L
    private var lastLibraryRefreshMs = 0L
    private var lastLikedRefreshMs = 0L
    private var discoverySeedKey: String? = null

    private companion object {
        const val FRESH_MS = 60_000L
        const val SONGS_CAP = 3000
    }

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _error = MutableStateFlow<AppError?>(null)
    val error: StateFlow<AppError?> = _error.asStateFlow()

    fun showError(error: AppError) {
        _error.value = error
    }

    fun clearError() {
        _error.value = null
    }

    fun showMessage(msg: String) {
        _message.value = msg
    }

    init {
        // v3.2 Listen Together: session toasts/errors surface through the
        // same snackbar + error dialog as everything else, and a guest
        // tapping a locked control gets told why nothing happened.
        listenTogether.onMessage = { showMessage(it) }
        listenTogether.onError = { showError(it) }
        player.onGuestBlocked = {
            showMessage("You're listening together — you both control playback.")
        }
        // v4.1: sleep timer + Smart Radio messages through the snackbar.
        player.onSleepTimerFinished = { showMessage(it) }
        smartRadio.onMessage = { showMessage(it) }
        // v3.5: launch update check — throttled to once per 6h inside
        // the manager, silent on failure. MainActivity re-triggers on
        // resume so a head unit that stays open for days still checks.
        updater.checkAuto()
    }

    fun clearMessage() {
        _message.value = null
    }

    // ---------- v3.1 Play next / Add to queue ----------

    fun playNext(song: Song) {
        val wasEmpty = player.state.value.queue.isEmpty()
        player.playNext(song)
        showMessage(
            if (wasEmpty) "Playing ${song.displayTitle}"
            else "Playing next: ${song.displayTitle}"
        )
    }

    fun queueSong(song: Song) {
        val wasEmpty = player.state.value.queue.isEmpty()
        player.addToQueue(song)
        showMessage(
            if (wasEmpty) "Playing ${song.displayTitle}"
            else "Added to queue: ${song.displayTitle}"
        )
    }

    fun playNextAll(songs: List<Song>, label: String) {
        if (songs.isEmpty()) return
        val wasEmpty = player.state.value.queue.isEmpty()
        player.playNext(songs)
        showMessage(
            if (wasEmpty) "Playing $label (${songs.size} songs)"
            else "Playing next: $label (${songs.size} songs)"
        )
    }

    fun queueAll(songs: List<Song>, label: String) {
        if (songs.isEmpty()) return
        val wasEmpty = player.state.value.queue.isEmpty()
        player.addToQueue(songs)
        showMessage(
            if (wasEmpty) "Playing $label (${songs.size} songs)"
            else "Added to queue: $label (${songs.size} songs)"
        )
    }

    // ---------- v2.7 Surprise me ----------
    private val _surpriseLoading = MutableStateFlow(false)
    val surpriseLoading: StateFlow<Boolean> = _surpriseLoading.asStateFlow()

    /** Tap: a 30-song random mix from the whole library as the queue. */
    fun surpriseMix() {
        if (_surpriseLoading.value) return
        viewModelScope.launch {
            _surpriseLoading.value = true
            when (val r = repo.getRandomSongs(30)) {
                is ApiResult.Ok -> {
                    if (r.value.isEmpty()) {
                        showMessage("Surprise me found no songs on the server.")
                    } else {
                        player.playQueue(r.value, 0)
                        showMessage("Surprise mix - ${r.value.size} random songs")
                    }
                }
                is ApiResult.Err -> showMessage("Surprise me failed (${r.code}). Check the connection and try again.")
            }
            _surpriseLoading.value = false
        }
    }

    /** Hold: one random album, played start to finish. */
    fun surpriseAlbum() {
        if (_surpriseLoading.value) return
        viewModelScope.launch {
            _surpriseLoading.value = true
            when (val r = repo.getAlbums("random", 1)) {
                is ApiResult.Ok -> {
                    val album = r.value.firstOrNull()
                    val albumId = album?.id
                    if (album == null || albumId == null) {
                        showMessage("Surprise me found no albums on the server.")
                    } else {
                        when (val songs = repo.getAlbumSongs(albumId)) {
                            is ApiResult.Ok -> {
                                if (songs.value.isEmpty()) {
                                    showMessage("Surprise album had no songs.")
                                } else {
                                    player.playQueue(songs.value, 0)
                                    showMessage("Surprise album: ${album.name ?: "Unknown album"}")
                                }
                            }
                            is ApiResult.Err -> showMessage("Surprise album failed (${songs.code}).")
                        }
                    }
                }
                is ApiResult.Err -> showMessage("Surprise me failed (${r.code}). Check the connection and try again.")
            }
            _surpriseLoading.value = false
        }
    }

    fun setTheme(id: AppThemeId) {
        settings.theme = id
        _theme.value = id
        // v2.6: the five new themes come with a matching player style
        // (that is what their mockups show). Picking one switches the
        // style too; it can still be changed afterwards in Settings.
        matchingPlayerStyle(id)?.let { setPlayerStyle(it) }
        // v4.1: widgets wear the theme too.
        com.sillyplayer.app.widget.WidgetUpdater.updateAll(navApp)
    }

    fun setPlayerStyle(style: PlayerStyle) {
        settings.playerStyle = style
        _playerStyle.value = style
    }

    fun setQuality(q: StreamQuality) {
        settings.streamQuality = q
    }

    fun setCarLayoutMode(mode: com.sillyplayer.app.data.CarLayoutMode) {
        settings.carLayoutMode = mode
        _carLayoutMode.value = mode
    }

    fun setReplayGain(enabled: Boolean) {
        settings.replayGain = enabled
        player.applyReplayGain()
    }

    /** Test the server connection, then save credentials if it works. */
    fun connectAndSave(server: String, user: String, pass: String, onResult: (Boolean, String?) -> Unit) {
        viewModelScope.launch {
            creds.serverUrl = server.trimEnd('/')
            creds.username = user
            creds.password = pass
            repo.rebuildApi()
            when (val r = repo.ping()) {
                is ApiResult.Ok -> {
                    _setupDone.value = true
                    refreshAll(force = true)
                    onResult(true, null)
                }
                is ApiResult.Err -> {
                    showError(AppError(r.code, r.message))
                    onResult(false, r.message)
                }
            }
        }
    }

    fun disconnect() {
        creds.clear()
        repo.rebuildApi()
        _setupDone.value = false
    }

    fun refreshAll(force: Boolean = false) {
        refreshHome(force)
        refreshLibrary(force)
        refreshLiked(force)
        refreshShared(force)
    }

    /**
     * v3.9: shared playlists + order/favorites + custom covers +
     * radio, concurrently. Each piece fails independently — radio
     * being down never hides shared playlists and vice versa.
     */
    fun refreshShared(force: Boolean = false) {
        if (sharedJob?.isActive == true) return
        val now = System.currentTimeMillis()
        if (!force && _shared.value.loaded && now - lastSharedRefreshMs < FRESH_MS) return
        sharedJob = viewModelScope.launch {
            _shared.update { it.copy(loading = true) }
            val sharedDeferred = async { repo.sharedPlaylists() }
            val orderDeferred = async { repo.playlistOrder() }
            val coversDeferred = async { repo.refreshPlaylistCovers() }
            val radioDeferred = async { repo.radioStations() }
            var firstError: AppError? = null
            val playlists = when (val r = sharedDeferred.await()) {
                is ApiResult.Ok -> r.value
                is ApiResult.Err -> {
                    firstError = AppError(r.code, r.message)
                    _shared.value.sharedPlaylists
                }
            }
            val order = when (val r = orderDeferred.await()) {
                is ApiResult.Ok -> r.value
                is ApiResult.Err -> {
                    if (firstError == null) firstError = AppError(r.code, r.message)
                    _shared.value.order
                }
            }
            val covers = when (val r = coversDeferred.await()) {
                is ApiResult.Ok -> r.value
                is ApiResult.Err -> _shared.value.playlistCovers
            }
            var radioError: AppError? = null
            val radio = when (val r = radioDeferred.await()) {
                is ApiResult.Ok -> r.value
                is ApiResult.Err -> {
                    radioError = AppError(r.code, r.message)
                    _shared.value.radio
                }
            }
            lastSharedRefreshMs = System.currentTimeMillis()
            _shared.update {
                it.copy(
                    sharedPlaylists = playlists,
                    order = order,
                    playlistCovers = covers,
                    radio = radio,
                    loading = false,
                    loaded = true,
                    error = firstError,
                    radioError = radioError
                )
            }
        }
    }

    fun refreshHome(force: Boolean = false) {
        if (homeJob?.isActive == true) return
        val now = System.currentTimeMillis()
        if (!force && now - lastHomeRefreshMs < FRESH_MS && _home.value.error == null) return
        homeJob = viewModelScope.launch {
            _home.update { it.copy(loading = true, error = null) }
            // v3.0: everything independent loads concurrently. Before, Home
            // was a serial chain (playlists -> 3 playlist fetches ->
            // recents -> picks); on mobile data each hop added seconds of
            // spinner, and a timeout anywhere blanked the whole screen.
            val playlistsDeferred = async { repo.getPlaylists() }
            val recentDeferred = async { repo.getRecentSongs() }
            val picksDeferred = async { repo.getRandomSongs(10) }
            val recentlyAddedDeferred = async { repo.recentlyAdded() }
            val playlists = when (val r = playlistsDeferred.await()) {
                is ApiResult.Ok -> r.value
                is ApiResult.Err -> {
                    // Keep showing cached Home if we have it; the error
                    // screen is only for a cold start with nothing cached.
                    val (raAlbums, raSongs) = recentlyAddedDeferred.await()
                    val hasContent = _home.value.discovery.isNotEmpty() ||
                        _home.value.recent.isNotEmpty() || _home.value.quickPicks.isNotEmpty() ||
                        raAlbums.isNotEmpty() || raSongs.isNotEmpty()
                    if (hasContent) {
                        _home.update {
                            it.copy(
                                loading = false,
                                recentlyAddedAlbums = raAlbums.ifEmpty { it.recentlyAddedAlbums },
                                recentlyAddedSongs = raSongs.ifEmpty { it.recentlyAddedSongs }
                            )
                        }
                        showMessage("Home could not refresh (${r.code}) — showing what was already loaded.")
                    } else {
                        _home.update { it.copy(loading = false, error = AppError(r.code, r.message)) }
                    }
                    return@launch
                }
            }
            val discovery = playlists.filter {
                it.displayName.contains("comfort zone", true) ||
                    it.displayName.contains("fresh picks", true) ||
                    it.displayName.contains("deep cuts", true)
            }
            // Full contents per playlist: the real song count and the first
            // track's cover art for the card image. getPlaylists only returns
            // headers, and a Discovery playlist has no coverArt of its own.
            val cards = coroutineScope {
                discovery.map { pl ->
                    async {
                        val id = pl.id ?: return@async null
                        when (val full = repo.getPlaylist(id)) {
                            is ApiResult.Ok -> {
                                val songs = full.value.song.orEmpty()
                                DiscoveryCard(
                                    playlist = full.value,
                                    songCount = songs.size,
                                    artUrl = repo.customCoverUrl(pl.id)
                                        ?: songs.firstOrNull()?.let { repo.artworkUrlFor(it, 400) }
                                        ?: repo.coverArtUrl(pl.coverArt, 400)
                                )
                            }
                            is ApiResult.Err -> DiscoveryCard(pl, pl.songCount ?: 0, repo.coverArtUrl(pl.coverArt, 400))
                        }
                    }
                }.awaitAll().filterNotNull()
            }
            val recent = recentDeferred.await()
            val picks = when (val r = picksDeferred.await()) {
                is ApiResult.Ok -> r.value
                is ApiResult.Err -> emptyList()
            }
            val (raAlbums, raSongs) = recentlyAddedDeferred.await()
            lastHomeRefreshMs = System.currentTimeMillis()
            _home.update {
                it.copy(
                    discovery = cards, recent = recent, quickPicks = picks,
                    recentlyAddedAlbums = raAlbums, recentlyAddedSongs = raSongs,
                    loading = false
                )
            }
        }
    }

    fun refreshLibrary(force: Boolean = false) {
        if (libraryJob?.isActive == true) return
        val now = System.currentTimeMillis()
        if (!force && now - lastLibraryRefreshMs < FRESH_MS && _library.value.error == null) return
        libraryJob = viewModelScope.launch {
            _library.update { it.copy(loading = true, error = null) }
            // v3.0: four independent calls concurrently (was a serial
            // chain), and a failed refresh keeps the cached library on
            // screen instead of replacing it with an error.
            val artistsDeferred = async { repo.getArtists() }
            // Paged all-albums: a single 500 page silently truncates
            // once the library passes 500 albums.
            val albumsDeferred = async { repo.getAllAlbumsResult() }
            val playlistsDeferred = async { repo.getPlaylists() }
            val likedDeferred = async { repo.getStarredSongs() }
            val artists = when (val r = artistsDeferred.await()) {
                is ApiResult.Ok -> r.value
                is ApiResult.Err -> {
                    val hasContent = _library.value.artists.isNotEmpty() ||
                        _library.value.albums.isNotEmpty()
                    if (hasContent) {
                        _library.update { it.copy(loading = false) }
                        showMessage("Library could not refresh (${r.code}) — showing what was already loaded.")
                    } else {
                        _library.update { it.copy(loading = false, error = AppError(r.code, r.message)) }
                    }
                    return@launch
                }
            }
            val albums = when (val r = albumsDeferred.await()) {
                is ApiResult.Ok -> r.value
                is ApiResult.Err -> _library.value.albums
            }
            val playlists = when (val r = playlistsDeferred.await()) {
                is ApiResult.Ok -> r.value
                is ApiResult.Err -> _library.value.playlists
            }
            val likedCount = when (val r = likedDeferred.await()) {
                is ApiResult.Ok -> r.value.size
                is ApiResult.Err -> _library.value.likedCount
            }
            lastLibraryRefreshMs = System.currentTimeMillis()
            _library.update {
                it.copy(artists = artists, albums = albums, playlists = playlists, likedCount = likedCount, loading = false)
            }
        }
    }

    fun refreshLiked(force: Boolean = false) {
        if (likedJob?.isActive == true) return
        val now = System.currentTimeMillis()
        if (!force && now - lastLikedRefreshMs < FRESH_MS) return
        likedJob = viewModelScope.launch {
            when (val r = repo.getStarredSongs()) {
                is ApiResult.Ok -> {
                    lastLikedRefreshMs = System.currentTimeMillis()
                    _liked.value = r.value
                }
                is ApiResult.Err -> showMessage("Liked songs could not load (${r.code}): ${r.message}")
            }
        }
    }

    /**
     * Library > Songs: every song, cached in the ViewModel for the
     * session. v3.0: one search3 call via the shared whole-library
     * cache (same data Auto and Moods use). Before, this walked every
     * album with unbounded concurrency — hundreds of simultaneous
     * calls that timed out on mobile data (SRV-001 in the car). The
     * album walk remains only as a fallback, now bounded to 8 at once.
     */
    fun loadAllSongs(force: Boolean = false) {
        if (songsJob?.isActive == true) return
        if (_songs.value.loaded && !force) return
        songsJob = viewModelScope.launch {
            _songs.update { it.copy(loading = true, error = null) }
            repo.allSongsCached(force)?.let { all ->
                _songs.update {
                    it.copy(
                        songs = all.take(SONGS_CAP),
                        loading = false,
                        loaded = true,
                        capped = all.size > SONGS_CAP,
                        error = null
                    )
                }
                return@launch
            }
            val albums = when (val r = repo.getAllAlbumsResult()) {
                is ApiResult.Ok -> r.value
                is ApiResult.Err -> {
                    _songs.update {
                        it.copy(loading = false, error = AppError(r.code, r.message))
                    }
                    return@launch
                }
            }
            val gate = kotlinx.coroutines.sync.Semaphore(8)
            val perAlbum = coroutineScope {
                albums.map { album ->
                    async {
                        gate.withPermit {
                            val id = album.id ?: return@withPermit emptyList<Song>()
                            when (val r = repo.getAlbumSongs(id)) {
                                is ApiResult.Ok -> r.value
                                is ApiResult.Err -> emptyList()
                            }
                        }
                    }
                }.awaitAll()
            }
            val all = perAlbum.flatten().distinctBy { it.id }
            _songs.update {
                it.copy(
                    songs = all.take(SONGS_CAP),
                    loading = false,
                    loaded = true,
                    capped = all.size > SONGS_CAP,
                    error = null
                )
            }
        }
    }

    // ---------- v3.0 Moods (phone) ----------
    private val _moodLoading = MutableStateFlow<com.sillyplayer.app.data.Mood?>(null)
    val moodLoading: StateFlow<com.sillyplayer.app.data.Mood?> = _moodLoading.asStateFlow()

    /** Tap a mood card: play a ~40-track mood-matched queue. Same
     *  matcher and cached library list as the Android Auto tiles. */
    fun playMood(mood: com.sillyplayer.app.data.Mood) {
        if (_moodLoading.value != null) return
        viewModelScope.launch {
            _moodLoading.value = mood
            val queue = repo.moodQueue(mood, 40)
            if (queue.isEmpty()) {
                showMessage("${mood.title} could not load — check the connection and try again.")
            } else {
                player.playQueue(queue, 0)
                showMessage("${mood.title} — ${queue.size} songs")
            }
            _moodLoading.value = null
        }
    }

    /** Discovery picks for a seed song, cached per seed artist. */
    fun loadDiscovery(seed: Song?) {
        if (seed == null) return
        val key = seed.artistId ?: seed.id ?: return
        if (key == discoverySeedKey && _discovery.value.songs.isNotEmpty()) return
        discoveryJob?.cancel()
        discoverySeedKey = key
        discoveryJob = viewModelScope.launch {
            _discovery.update { it.copy(label = "More like ${seed.displayArtist}", loading = true) }
            val picks = repo.moreLikeThisPicks(seed)
            _discovery.update { it.copy(songs = picks.take(15), loading = false) }
        }
    }

    // ---------- Downloads ----------

    /** Callers pass the collected DownloadState so Compose recomposes when a
     *  download finishes. */
    fun downloadStateFor(song: Song, st: com.sillyplayer.app.playback.DownloadState): DownloadUiState {
        val id = song.id
        return DownloadUiState(
            downloaded = downloads.isDownloaded(id),
            downloading = downloads.isDownloading(id),
            progress = if (id != null) st.progress[id] ?: 0f else 0f
        )
    }

    /** Metered-connection guard (v2.6): with "Download on mobile data"
     *  off, download taps on mobile data explain instead of silently
     *  spending the data plan on FLAC files. */
    private fun downloadsBlockedOnMetered(): Boolean {
        if (settings.downloadOnMobileData) return false
        val metered = com.sillyplayer.app.data.isMetered(getApplication())
        if (metered) {
            showMessage("You're on mobile data — downloads are set to Wi-Fi only. Turn on \"Download on mobile data\" in Settings to download anyway.")
        }
        return metered
    }

    fun downloadSong(song: Song) {
        if (song.isRadio) {
            showMessage("Live radio can't be downloaded — it streams while you listen.")
            return
        }
        if (!downloadsBlockedOnMetered()) downloads.downloadSong(song)
    }
    fun removeDownload(song: Song) {
        val id = song.id ?: return
        downloads.removeDownload(id)
    }

    /** Play the downloads list starting at the tapped entry. mediaItemFor
     *  prefers the downloaded file, so this works fully offline. */
    fun playDownloaded(entry: com.sillyplayer.app.playback.DownloadedSong) {
        val all = downloads.state.value.downloaded.values.map { it.toSong() }
        val idx = all.indexOfFirst { it.id == entry.id }.coerceAtLeast(0)
        player.playQueue(all, idx)
    }

    /** v3.9: download a whole list (shared playlist). */
    fun downloadSongs(songs: List<Song>, label: String) {
        val real = songs.filter { !it.isRadio }
        if (real.isEmpty()) { showMessage("Nothing to download in $label"); return }
        if (downloadsBlockedOnMetered()) return
        real.forEach { downloads.downloadSong(it) }
        showMessage("Downloading ${real.size} songs from $label")
    }

    fun downloadAlbum(albumId: String) {
        if (!downloadsBlockedOnMetered()) downloads.downloadAlbum(albumId)
    }

    fun downloadPlaylist(playlistId: String) {
        if (!downloadsBlockedOnMetered()) downloads.downloadPlaylist(playlistId)
    }

    fun toggleStar(song: Song) {
        player.toggleStar(song) { starred ->
            viewModelScope.launch {
                refreshLiked(force = true)
                _library.update { it.copy(likedCount = it.likedCount + if (starred) 1 else -1) }
            }
        }
    }

    // ---------- Playlists (custom) ----------

    fun createPlaylist(name: String, firstSong: Song? = null, onDone: (Playlist?) -> Unit = {}) {
        createPlaylistWithSongs(name, listOfNotNull(firstSong), onDone)
    }

    /** v3.9: new playlist containing [songs] (one song, a whole
     *  album, or a whole artist). */
    fun createPlaylistWithSongs(
        name: String,
        songs: List<Song>,
        onDone: (Playlist?) -> Unit = {}
    ) {
        viewModelScope.launch {
            when (val r = repo.createPlaylistWithSongs(name, songs)) {
                is ApiResult.Ok -> {
                    refreshLibrary(force = true)
                    refreshHome(force = true)
                    if (songs.isNotEmpty()) {
                        showMessage("Created \"$name\" with ${songs.size} songs")
                    }
                    onDone(r.value)
                }
                is ApiResult.Err -> {
                    showMessage("Could not create playlist (${r.code}): ${r.message}")
                    onDone(null)
                }
            }
        }
    }

    fun addSongToPlaylist(playlistId: String, song: Song) =
        addSongsToPlaylist(playlistId, listOf(song))

    /** v3.9: add one song / whole album / whole artist. */
    fun addSongsToPlaylist(playlistId: String, songs: List<Song>, playlistName: String? = null) {
        viewModelScope.launch {
            when (val r = repo.addSongsToPlaylist(playlistId, songs)) {
                is ApiResult.Ok -> showMessage(
                    if (songs.size == 1) "Added to ${playlistName ?: "playlist"}"
                    else "Added ${songs.size} songs to ${playlistName ?: "playlist"}"
                )
                is ApiResult.Err -> showMessage("Could not add (${r.code}): ${r.message}")
            }
        }
    }

    // ---------- v3.9 shared playlists / order / covers / radio ----------

    fun createSharedPlaylist(
        name: String,
        songs: List<Song> = emptyList(),
        onDone: (SharedPlaylist?) -> Unit = {}
    ) {
        viewModelScope.launch {
            when (val r = repo.createSharedPlaylist(name, songs)) {
                is ApiResult.Ok -> {
                    refreshShared(force = true)
                    showMessage(
                        if (songs.isEmpty()) "Shared playlist \"$name\" created — ${com.sillyplayer.app.data.AppConfig.partnerLabel} can see it too"
                        else "Shared playlist \"$name\" created with ${songs.size} songs"
                    )
                    onDone(r.value)
                }
                is ApiResult.Err -> {
                    showMessage("Could not create shared playlist (${r.code}): ${r.message}")
                    onDone(null)
                }
            }
        }
    }

    fun addSongsToShared(
        sharedId: String,
        songs: List<Song>,
        playlistName: String? = null,
        onDone: (SharedPlaylist?) -> Unit = {}
    ) {
        viewModelScope.launch {
            when (val r = repo.addSongsToShared(sharedId, songs)) {
                is ApiResult.Ok -> {
                    val (playlist, added, skipped) = r.value
                    refreshShared(force = true)
                    showMessage(
                        when {
                            added == 0 && skipped > 0 ->
                                "Already in ${playlistName ?: playlist.name} — nothing added"
                            skipped > 0 ->
                                "Added $added to ${playlistName ?: playlist.name} ($skipped already there)"
                            added == 1 -> "Added to ${playlistName ?: playlist.name}"
                            else -> "Added $added songs to ${playlistName ?: playlist.name}"
                        }
                    )
                    onDone(playlist)
                }
                is ApiResult.Err -> {
                    showMessage("Could not add (${r.code}): ${r.message}")
                    onDone(null)
                }
            }
        }
    }

    suspend fun loadSharedPlaylist(id: String): ApiResult<SharedPlaylist> =
        repo.sharedPlaylist(id)

    fun renameSharedPlaylist(id: String, name: String, onDone: (SharedPlaylist?) -> Unit = {}) {
        viewModelScope.launch {
            when (val r = repo.renameSharedPlaylist(id, name)) {
                is ApiResult.Ok -> {
                    refreshShared(force = true)
                    onDone(r.value)
                }
                is ApiResult.Err -> {
                    showMessage("Could not rename (${r.code}): ${r.message}")
                    onDone(null)
                }
            }
        }
    }

    fun deleteSharedPlaylist(id: String, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            when (val r = repo.deleteSharedPlaylist(id)) {
                is ApiResult.Ok -> {
                    refreshShared(force = true)
                    onDone()
                }
                is ApiResult.Err -> showMessage("Could not delete (${r.code}): ${r.message}")
            }
        }
    }

    fun removeSongFromShared(
        id: String,
        entryId: String,
        onDone: (SharedPlaylist?) -> Unit = {}
    ) {
        viewModelScope.launch {
            when (val r = repo.removeSongFromShared(id, entryId)) {
                is ApiResult.Ok -> {
                    refreshShared(force = true)
                    onDone(r.value)
                }
                is ApiResult.Err -> {
                    showMessage("Could not remove (${r.code}): ${r.message}")
                    onDone(null)
                }
            }
        }
    }

    fun reorderShared(
        id: String,
        entryIds: List<String>,
        onDone: (SharedPlaylist?) -> Unit = {}
    ) {
        viewModelScope.launch {
            when (val r = repo.reorderShared(id, entryIds)) {
                is ApiResult.Ok -> onDone(r.value)
                is ApiResult.Err -> {
                    showMessage("Could not save the new order (${r.code}): ${r.message}")
                    onDone(null)
                }
            }
        }
    }

    /** Persist playlist order + favorites (drag reorder / star).
     *  Optimistic locally; reverts with a message on failure. */
    fun savePlaylistOrder(order: PlaylistOrder) {
        val previous = _shared.value.order
        _shared.update { it.copy(order = order) }
        viewModelScope.launch {
            when (val r = repo.savePlaylistOrder(order)) {
                is ApiResult.Ok -> _shared.update { it.copy(order = r.value) }
                is ApiResult.Err -> {
                    _shared.update { it.copy(order = previous) }
                    showMessage("Could not save playlist order (${r.code}): ${r.message}")
                }
            }
        }
    }

    fun togglePlaylistFavorite(key: String, displayedKeys: List<String>) {
        val current = _shared.value.order
        val favorites = if (key in current.favorites) {
            current.favorites - key
        } else {
            current.favorites + key
        }
        savePlaylistOrder(
            com.sillyplayer.app.data.PlaylistOrdering.toOrder(displayedKeys, favorites)
        )
    }

    /** Decode + downscale a picked photo and upload it as a cover.
     *  The server center-crops/resizes to <=512 JPEG regardless. */
    private fun coverBytesFromUri(uri: android.net.Uri): ByteArray? {
        val resolver = getApplication<Application>().contentResolver
        return runCatching {
            val bounds = android.graphics.BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }
            resolver.openInputStream(uri)?.use {
                android.graphics.BitmapFactory.decodeStream(it, null, bounds)
            }
            var sample = 1
            while (bounds.outWidth / sample > 1024 || bounds.outHeight / sample > 1024) {
                sample *= 2
            }
            val opts = android.graphics.BitmapFactory.Options().apply {
                inSampleSize = sample
            }
            val bitmap = resolver.openInputStream(uri)?.use {
                android.graphics.BitmapFactory.decodeStream(it, null, opts)
            } ?: return null
            val out = java.io.ByteArrayOutputStream()
            bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, out)
            out.toByteArray()
        }.getOrNull()
    }

    fun uploadSharedCover(id: String, uri: android.net.Uri, onDone: (SharedPlaylist?) -> Unit = {}) {
        viewModelScope.launch {
            val bytes = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                coverBytesFromUri(uri)
            }
            if (bytes == null) {
                showMessage("That photo could not be read as an image.")
                onDone(null)
                return@launch
            }
            when (val r = repo.uploadSharedCover(id, bytes, "image/jpeg")) {
                is ApiResult.Ok -> {
                    refreshShared(force = true)
                    showMessage("Cover updated")
                    onDone(r.value)
                }
                is ApiResult.Err -> {
                    showMessage("Cover upload failed (${r.code}): ${r.message}")
                    onDone(null)
                }
            }
        }
    }

    fun deleteSharedCover(id: String, onDone: (SharedPlaylist?) -> Unit = {}) {
        viewModelScope.launch {
            when (val r = repo.deleteSharedCover(id)) {
                is ApiResult.Ok -> {
                    refreshShared(force = true)
                    onDone(r.value)
                }
                is ApiResult.Err -> {
                    showMessage("Could not remove cover (${r.code}): ${r.message}")
                    onDone(null)
                }
            }
        }
    }

    fun uploadPlaylistCover(playlistId: String, uri: android.net.Uri, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            val bytes = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                coverBytesFromUri(uri)
            }
            if (bytes == null) {
                showMessage("That photo could not be read as an image.")
                return@launch
            }
            when (val r = repo.uploadPlaylistCover(playlistId, bytes, "image/jpeg")) {
                is ApiResult.Ok -> {
                    _shared.update { it.copy(playlistCovers = repo.playlistCoverUrls) }
                    showMessage("Cover updated")
                    onDone()
                }
                is ApiResult.Err -> showMessage("Cover upload failed (${r.code}): ${r.message}")
            }
        }
    }

    fun deletePlaylistCover(playlistId: String, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            when (val r = repo.deletePlaylistCover(playlistId)) {
                is ApiResult.Ok -> {
                    _shared.update { it.copy(playlistCovers = repo.playlistCoverUrls) }
                    onDone()
                }
                is ApiResult.Err -> showMessage("Could not remove cover (${r.code}): ${r.message}")
            }
        }
    }

    /** Play a Free Radio station live. Tapping the station that is
     *  already playing toggles pause/resume (resume = live edge). */
    fun playRadio(station: RadioStation) {
        val current = player.state.value.currentSong
        if (current?.id == "radio:${station.id}") {
            player.togglePlayPause()
            return
        }
        player.playQueue(listOf(station.toSong()), 0)
        showMessage("LIVE: ${station.name}")
    }

    /** v3.9 Artist Shuffle: every track by the artist, shuffled. */
    fun shuffleArtist(artistId: String, artistName: String?) {
        viewModelScope.launch {
            val songs = repo.artistSongs(artistId, artistName)
            if (songs.isEmpty()) {
                showMessage("No songs found for ${artistName ?: "this artist"}.")
            } else {
                player.playQueue(songs.shuffled(), 0)
                showMessage("Shuffling ${artistName ?: "artist"} — ${songs.size} songs")
            }
        }
    }

    /** Fetch all artist songs for add-to-playlist flows. */
    fun withArtistSongs(
        artistId: String,
        artistName: String?,
        block: (List<Song>) -> Unit
    ) {
        viewModelScope.launch {
            val songs = repo.artistSongs(artistId, artistName)
            if (songs.isEmpty()) {
                showMessage("No songs found for ${artistName ?: "this artist"}.")
            } else {
                block(songs)
            }
        }
    }

    fun removeSongFromPlaylist(playlistId: String, index: Int, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            when (val r = repo.removeSongFromPlaylist(playlistId, index)) {
                is ApiResult.Ok -> onDone()
                is ApiResult.Err -> showMessage("Could not remove (${r.code}): ${r.message}")
            }
        }
    }

    fun renamePlaylist(playlistId: String, name: String, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            when (val r = repo.updatePlaylistName(playlistId, name)) {
                is ApiResult.Ok -> {
                    refreshLibrary(force = true)
                    refreshHome(force = true)
                    onDone()
                }
                is ApiResult.Err -> showMessage("Could not rename (${r.code}): ${r.message}")
            }
        }
    }

    fun deletePlaylist(playlistId: String, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            when (val r = repo.deletePlaylist(playlistId)) {
                is ApiResult.Ok -> {
                    refreshLibrary(force = true)
                    refreshHome(force = true)
                    onDone()
                }
                is ApiResult.Err -> showMessage("Could not delete (${r.code}): ${r.message}")
            }
        }
    }

    // ---------- v4.1 Smart Radio ----------

    fun startSmartRadio() = smartRadio.startGeneric()

    fun startSmartRadioFromSong(song: Song) = smartRadio.startFromSong(song)

    fun startSmartRadioFromArtist(artistId: String?, artistName: String?) =
        smartRadio.startFromArtist(artistId, artistName)

    // ---------- v4.4 Recently Added + Add music ----------

    /** Tap a Recently Added album card: play the album start to finish. */
    fun playAlbum(album: Album) {
        val id = album.id ?: return
        viewModelScope.launch {
            when (val r = repo.getAlbumSongs(id)) {
                is ApiResult.Ok -> {
                    if (r.value.isEmpty()) {
                        showMessage("That album has no songs yet.")
                    } else {
                        player.playQueue(r.value, 0)
                        showMessage("Playing ${album.name ?: "album"}")
                    }
                }
                is ApiResult.Err -> showError(AppError(r.code, r.message))
            }
        }
    }

    private var downloadJobsJob: Job? = null
    private var downloadSearchJob: Job? = null

    fun setDownloaderQuery(query: String) {
        _downloader.update { it.copy(query = query) }
    }

    fun setDownloaderSharedPlaylist(id: String?) {
        _downloader.update { it.copy(sharedPlaylistId = id) }
    }

    fun clearDownloaderError() {
        _downloader.update { it.copy(error = null) }
    }

    /** GET /download/status on opening Add music: enabled=false (or a
     *  DL-001) flips to the calm not-configured state; youtube.enabled
     *  hides the YouTube fallback button. */
    fun refreshDownloadStatus() {
        viewModelScope.launch {
            when (val r = repo.downloadStatus()) {
                is ApiResult.Ok -> _downloader.update {
                    it.copy(
                        status = r.value,
                        notConfigured = !r.value.enabled
                    )
                }
                is ApiResult.Err -> _downloader.update {
                    it.copy(
                        notConfigured = r.notConfigured || it.notConfigured,
                        error = if (r.notConfigured) null else it.error
                    )
                }
            }
        }
    }

    /** Jobs/progress list. Also the not-configured probe: a DL-001
     *  here flips the screen to its calm setup state. */
    fun refreshDownloadJobs() {
        if (downloadJobsJob?.isActive == true) return
        downloadJobsJob = viewModelScope.launch {
            _downloader.update { it.copy(jobsLoading = true) }
            when (val r = repo.downloadJobs()) {
                is ApiResult.Ok -> {
                    val hadActive = _downloader.value.jobs.any { it.isActive }
                    _downloader.update {
                        it.copy(
                            jobs = r.value, jobsLoading = false,
                            jobsLoaded = true, notConfigured = false
                        )
                    }
                    // A job just landed in the library: refresh Home so
                    // Recently Added shows it without an app restart.
                    if (hadActive && r.value.none { it.isActive } &&
                        r.value.any { it.isDone }
                    ) {
                        refreshHome(force = true)
                    }
                }
                is ApiResult.Err -> _downloader.update {
                    it.copy(
                        jobsLoading = false, jobsLoaded = true,
                        notConfigured = r.notConfigured || it.notConfigured,
                        // Polling failures stay quiet once jobs are on
                        // screen; the first-load failure is shown plainly.
                        error = if (r.notConfigured || it.jobsLoaded) it.error
                            else AppError(r.code, r.message)
                    )
                }
            }
        }
    }

    fun searchDownloads(input: String) {
        val query = input.trim()
        if (query.isBlank() || _downloader.value.searching) return
        downloadSearchJob?.cancel()
        downloadSearchJob = viewModelScope.launch {
            _downloader.update {
                it.copy(query = query, searching = true, error = null)
            }
            when (val r = repo.downloadSearch(query)) {
                is ApiResult.Ok -> _downloader.update {
                    it.copy(
                        searching = false, result = r.value,
                        notConfigured = false
                    )
                }
                is ApiResult.Err -> _downloader.update {
                    it.copy(
                        searching = false,
                        notConfigured = r.notConfigured || it.notConfigured,
                        error = if (r.notConfigured) null
                            else AppError(r.code, r.message)
                    )
                }
            }
        }
    }

    fun startDownload(
        candidate: com.sillyplayer.app.data.DownloadCandidate,
        allowLowQuality: Boolean = false,
        allowDuplicate: Boolean = false
    ) {
        if (candidate.id in _downloader.value.startingIds) return
        // Result flags already tell us: ask before the round trip.
        if (candidate.inLibrary && !allowDuplicate) {
            _downloader.update {
                it.copy(pendingConfirm = DownloadConfirm(
                    kind = "duplicate", code = "DL-010",
                    message = "\"${candidate.displayTitle}\" is already in your library. Download another copy anyway?",
                    candidate = candidate
                ))
            }
            return
        }
        if (candidate.belowQualityFloor && !allowLowQuality) {
            _downloader.update {
                it.copy(pendingConfirm = DownloadConfirm(
                    kind = "lowQuality", code = "DL-004",
                    message = "This file is below the quality floor" +
                        (candidate.bitRateKbps?.let { b -> " ($b kbps)" } ?: "") +
                        ". Download it anyway?",
                    candidate = candidate
                ))
            }
            return
        }
        val state = _downloader.value
        viewModelScope.launch {
            _downloader.update {
                it.copy(startingIds = it.startingIds + candidate.id, error = null)
            }
            when (val r = repo.downloadStart(
                candidate, state.sharedPlaylistId, allowLowQuality, allowDuplicate
            )) {
                is ApiResult.Ok -> {
                    showMessage("Downloading ${candidate.displayTitle}…")
                    refreshDownloadJobs()
                }
                is ApiResult.Err -> _downloader.update {
                    it.copy(
                        notConfigured = r.notConfigured || it.notConfigured,
                        pendingConfirm = r.downloadConfirm?.let { kind ->
                            DownloadConfirm(kind, r.code, r.message, candidate)
                        } ?: it.pendingConfirm,
                        error = if (r.notConfigured || r.downloadConfirm != null) null
                            else AppError(r.code, r.message)
                    )
                }
            }
            _downloader.update { it.copy(startingIds = it.startingIds - candidate.id) }
        }
    }

    /** YouTube fallback for the current query/link. */
    fun startYoutubeFallback(allowDuplicate: Boolean = false) {
        val state = _downloader.value
        val query = state.query.trim()
        if (query.isBlank() || "youtube" in state.startingIds) return
        viewModelScope.launch {
            _downloader.update {
                it.copy(startingIds = it.startingIds + "youtube", error = null)
            }
            when (val r = repo.downloadStartYoutube(
                query = query,
                title = state.result?.resolvedTitle,
                artist = state.result?.resolvedArtist,
                album = state.result?.resolvedAlbum,
                sharedPlaylistId = state.sharedPlaylistId,
                allowDuplicate = allowDuplicate
            )) {
                is ApiResult.Ok -> {
                    showMessage("Downloading from YouTube…")
                    refreshDownloadJobs()
                }
                is ApiResult.Err -> _downloader.update {
                    it.copy(
                        notConfigured = r.notConfigured || it.notConfigured,
                        pendingConfirm = r.downloadConfirm?.let { kind ->
                            DownloadConfirm(kind, r.code, r.message, null, youtube = true)
                        } ?: it.pendingConfirm,
                        error = if (r.notConfigured || r.downloadConfirm != null) null
                            else AppError(r.code, r.message)
                    )
                }
            }
            _downloader.update { it.copy(startingIds = it.startingIds - "youtube") }
        }
    }

    /** User answered the DL-004/DL-010 confirm dialog. */
    fun confirmPendingDownload() {
        val pending = _downloader.value.pendingConfirm ?: return
        _downloader.update { it.copy(pendingConfirm = null) }
        when {
            pending.youtube -> startYoutubeFallback(allowDuplicate = true)
            pending.candidate != null -> startDownload(
                pending.candidate,
                allowLowQuality = pending.kind == "lowQuality",
                allowDuplicate = pending.kind == "duplicate"
            )
        }
    }

    fun dismissPendingDownload() {
        _downloader.update { it.copy(pendingConfirm = null) }
    }

    fun cancelDownload(job: com.sillyplayer.app.data.DownloadJob) {
        if (job.id in _downloader.value.cancellingIds) return
        viewModelScope.launch {
            _downloader.update {
                it.copy(cancellingIds = it.cancellingIds + job.id, error = null)
            }
            when (val r = repo.downloadCancel(job.id)) {
                is ApiResult.Ok -> {
                    showMessage("Download cancelled")
                    refreshDownloadJobs()
                }
                is ApiResult.Err -> _downloader.update {
                    it.copy(error = AppError(r.code, r.message))
                }
            }
            _downloader.update { it.copy(cancellingIds = it.cancellingIds - job.id) }
        }
    }

    // ---------- v4.1 Duet Stats ----------

    data class DuetData(
        val stats: com.sillyplayer.app.data.DuetStats? = null,
        val loading: Boolean = false,
        val toggling: Boolean = false,
        val error: AppError? = null
    )

    private val _duet = MutableStateFlow(DuetData())
    val duet: StateFlow<DuetData> = _duet.asStateFlow()
    private var duetJob: Job? = null
    private var lastDuetRefreshMs = 0L

    fun refreshDuet(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && _duet.value.stats != null &&
            now - lastDuetRefreshMs < FRESH_MS
        ) return
        if (duetJob?.isActive == true && !force) return
        duetJob?.cancel()
        duetJob = viewModelScope.launch {
            _duet.update { it.copy(loading = true, error = null) }
            when (val r = repo.duetStats()) {
                is ApiResult.Ok -> {
                    lastDuetRefreshMs = System.currentTimeMillis()
                    _duet.update {
                        it.copy(stats = r.value, loading = false, error = null)
                    }
                }
                is ApiResult.Err -> _duet.update {
                    it.copy(
                        loading = false,
                        error = AppError(r.code, r.message)
                    )
                }
            }
        }
    }

    fun setDuetEnabled(enabled: Boolean) {
        if (_duet.value.toggling) return
        viewModelScope.launch {
            _duet.update { it.copy(toggling = true, error = null) }
            when (val r = repo.duetSetEnabled(enabled)) {
                is ApiResult.Ok -> {
                    _duet.update { data ->
                        data.copy(
                            toggling = false,
                            stats = data.stats?.copy(enabled = r.value)
                        )
                    }
                    showMessage(
                        if (r.value) {
                            "Duet Stats on — listening together counts again."
                        } else {
                            "Duet Stats off — nothing is being counted."
                        }
                    )
                    refreshDuet(force = true)
                }
                is ApiResult.Err -> _duet.update {
                    it.copy(
                        toggling = false,
                        error = AppError(r.code, r.message)
                    )
                }
            }
        }
    }

    // ---------- v4.1 karaoke lyrics ----------

    private val lyricsCache =
        mutableMapOf<String, com.sillyplayer.app.data.LyricsResult?>()

    suspend fun loadLyrics(
        song: Song
    ): ApiResult<com.sillyplayer.app.data.LyricsResult?> {
        val key = song.id ?: "${song.artist}|${song.title}"
        if (lyricsCache.containsKey(key)) {
            return ApiResult.Ok(lyricsCache[key])
        }
        val result = repo.getLyrics(song)
        if (result is ApiResult.Ok) {
            if (lyricsCache.size > 40) lyricsCache.clear()
            lyricsCache[key] = result.value
        }
        return result
    }

    // ---------- Detail loaders (used by detail screens) ----------
    // These return the ApiResult so detail screens can show a proper error
    // state with the code + Retry. v2.2 collapsed failures to null/empty
    // plus a toast, leaving blank or "Unknown album" screens.

    suspend fun loadPlaylist(id: String): ApiResult<Playlist> = repo.getPlaylist(id)

    suspend fun loadAlbum(id: String): ApiResult<Album> = repo.getAlbum(id)

    suspend fun loadArtistDetail(id: String): ApiResult<ArtistDetail> = repo.getArtist(id)

    suspend fun searchAll(query: String): ApiResult<Triple<List<Artist>, List<Album>, List<Song>>> =
        repo.search(query)
}
