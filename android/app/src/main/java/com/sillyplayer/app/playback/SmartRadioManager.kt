package com.sillyplayer.app.playback

import android.content.Context
import com.sillyplayer.app.data.ApiResult
import com.sillyplayer.app.data.ErrorLog
import com.sillyplayer.app.data.NavidromeRepository
import com.sillyplayer.app.data.SmartRadioMatcher
import com.sillyplayer.app.data.SmartSeed
import com.sillyplayer.app.data.Song
import com.sillyplayer.app.data.isOnline
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** v4.1 Smart Radio status for Home / player / widget surfaces. */
data class SmartRadioState(
    val active: Boolean = false,
    val loading: Boolean = false,
    val seedLabel: String = "Smart Radio",
    /** In a Listen Together session: refills pause (see manager). */
    val suspendedForSession: Boolean = false,
    /** Last station-building failure (SMART-023), for honest UI. */
    val error: String? = null
)

/**
 * v4.1 Smart Radio engine, app-scoped so the phone UI, the home-screen
 * widget and Android Auto all start the same station the same way.
 *
 * How it stays endless without fighting anything else:
 *  - The station queue carries PlayerManager's queueSource tag
 *    ([SOURCE_TAG]). The watcher refills (append, never rebuild) only
 *    while that tag is still on the queue and few tracks remain.
 *  - Playing anything else (tap a song/album/mood, Auto picks its own
 *    list, a Listen Together remote queue lands) clears the tag, and
 *    the watcher deactivates — Smart Radio never resurrects itself
 *    over a queue the owner chose.
 *  - Listen Together: starting a station while in a session is
 *    refused with an explanation (it would replace everyone's
 *    queue). If a session starts over a running station (hosting),
 *    refills suspend until the session ends, so the partner's queue
 *    never grows behind their back; joining a session replaces the
 *    queue and ends the station outright.
 *  - Thumbs down skips the track and steers future picks away from
 *    it (and its artist/genre); thumbs up pulls similar tracks in.
 *    Votes persist in SettingsStore.
 */
class SmartRadioManager(
    private val context: Context,
    private val repo: NavidromeRepository,
    private val playerManager: PlayerManager,
    private val isInSession: () -> Boolean,
    private val downloads: () -> List<Song> = { emptyList() }
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val _state = MutableStateFlow(SmartRadioState())
    val state: StateFlow<SmartRadioState> = _state.asStateFlow()

    /** Plain-language toast (station started, refused, thumbed…). */
    var onMessage: ((String) -> Unit)? = null

    private var anchor: SmartSeed = SmartSeed()
    private var playedIds: MutableSet<String> = mutableSetOf()
    private var refillJob: Job? = null
    private var startJob: Job? = null
    /** Android Auto adoption: queue ids Media3 is about to set. */
    private var expectedAutoIds: List<String> = emptyList()

    companion object {
        const val SOURCE_TAG = "smart-radio"
        private const val INITIAL_PICKS = 24
        private const val REFILL_PICKS = 15
        private const val REFILL_WHEN_REMAINING = 3
    }

    init {
        // Watcher: refill near the end, deactivate on takeover,
        // suspend refills inside Listen Together.
        scope.launch {
            playerManager.state.collect { playback ->
                val smart = _state.value
                if (!smart.active) return@collect
                if (smart.loading) {
                    // Android Auto adoption: Media3 sets the timeline
                    // directly; when our expected queue lands, tag it
                    // so refills continue in the car.
                    if (expectedAutoIds.isNotEmpty() &&
                        playback.queue.map { it.id } == expectedAutoIds
                    ) {
                        expectedAutoIds = emptyList()
                        playerManager.setQueueSource(SOURCE_TAG)
                        _state.update { it.copy(loading = false) }
                    }
                    return@collect
                }
                if (playback.queueSource != SOURCE_TAG) {
                    deactivate()
                    return@collect
                }
                playback.currentSong?.id?.let { playedIds += it }
                val suspended = isInSession()
                if (suspended != smart.suspendedForSession) {
                    _state.update { it.copy(suspendedForSession = suspended) }
                }
                val remaining = playback.queue.size - 1 - playback.queueIndex
                if (!suspended && remaining in 0..REFILL_WHEN_REMAINING) {
                    refill()
                }
            }
        }
    }

    // ---------- starting ----------

    fun startFromSong(song: Song) {
        if (song.isRadio) {
            onMessage?.invoke("Smart Radio builds from your library — pick a song, not a live station.")
            return
        }
        start(SmartSeed.fromSong(song), seedSong = song)
    }

    fun startFromArtist(artistId: String?, artistName: String?) {
        startJob?.cancel()
        startJob = scope.launch {
            val sample = withContext(Dispatchers.IO) {
                if (artistId.isNullOrBlank()) null
                else repo.artistSongs(artistId, artistName).firstOrNull()
            }
            start(SmartSeed.fromArtist(artistId, artistName, sample), seedSong = null)
        }
    }

    /** Home tile / widget: from the current song, else a favourites mix. */
    fun startGeneric() {
        val current = playerManager.state.value.currentSong
        if (current != null && !current.isRadio) {
            startFromSong(current)
        } else {
            start(SmartSeed(label = "Smart Radio · your favourites"), seedSong = null)
        }
    }

    private fun start(seed: SmartSeed, seedSong: Song?) {
        if (isInSession()) {
            onMessage?.invoke(
                "You're in Listen Together — leave the session first so Smart Radio " +
                    "doesn't replace everyone's queue."
            )
            return
        }
        if (!repo.creds.isConfigured) {
            onMessage?.invoke("Sign in to your server first, then Smart Radio can build a station.")
            return
        }
        startJob?.cancel()
        _state.update {
            it.copy(active = true, loading = true, seedLabel = seed.label, error = null)
        }
        startJob = scope.launch {
            val library = loadLibrary()
            if (library.isEmpty()) {
                failStation()
                return@launch
            }
            val picks = withContext(Dispatchers.Default) {
                SmartRadioMatcher.pick(
                    seed = seed,
                    library = library,
                    count = INITIAL_PICKS,
                    excludeIds = setOfNotNull(seedSong?.id),
                    thumbs = repo.settings.smartThumbs
                )
            }
            val queue = (listOfNotNull(seedSong) + picks).distinctBy { it.id }
            if (queue.isEmpty()) {
                failStation()
                return@launch
            }
            anchor = seed
            playedIds = queue.mapNotNull { it.id }.toMutableSet()
            // A station plays in order; shuffle/repeat would fight
            // the refill bookkeeping and the seed-first promise.
            playerManager.setShuffleRepeat(shuffle = false, repeatOff = true)
            playerManager.playQueue(queue, 0, sourceTag = SOURCE_TAG)
            _state.update { it.copy(active = true, loading = false) }
            onMessage?.invoke("${seed.label} — endless picks from your library")
        }
    }

    private fun failStation() {
        val offline = !isOnline(context)
        val message = if (offline) {
            "Smart Radio needs your library — you're offline and nothing is downloaded."
        } else {
            "Smart Radio could not load your library. Check the connection and try again."
        }
        ErrorLog.log("SMART-023", message)
        _state.update { it.copy(active = false, loading = false, error = message) }
        onMessage?.invoke(message)
    }

    /**
     * Whole library from the shared 5-minute cache; random songs as a
     * fallback; downloaded songs when offline. Never a per-album walk.
     */
    private suspend fun loadLibrary(): List<Song> {
        repo.allSongsCached()?.takeIf { it.isNotEmpty() }?.let { return it }
        if (!isOnline(context)) return downloads()
        return when (val r = repo.getRandomSongs(200)) {
            is ApiResult.Ok -> r.value.ifEmpty { downloads() }
            is ApiResult.Err -> downloads()
        }
    }

    /**
     * Android Auto started a station: [queue] is being handed to
     * Media3, which sets the timeline itself. Adopt it when it lands
     * (watcher), then refill like any other station. Gives up after
     * 15 s if the queue never appears.
     */
    fun adoptAutoQueue(seed: SmartSeed, queue: List<Song>) {
        if (queue.isEmpty()) return
        // Same as a phone-started station: shuffle/repeat would fight
        // the refill bookkeeping (a leftover repeat-one looped the
        // car's station seed forever).
        playerManager.setShuffleRepeat(shuffle = false, repeatOff = true)
        anchor = seed
        playedIds = queue.mapNotNull { it.id }.toMutableSet()
        expectedAutoIds = queue.mapNotNull { it.id }
        _state.update {
            it.copy(active = true, loading = true, seedLabel = seed.label, error = null)
        }
        scope.launch {
            kotlinx.coroutines.delay(15_000L)
            if (_state.value.loading && expectedAutoIds.isNotEmpty()) {
                expectedAutoIds = emptyList()
                deactivate()
            }
        }
    }

    /** Build an initial station queue without playing it (Auto). */
    suspend fun buildInitialQueue(seed: SmartSeed): List<Song> {
        val library = loadLibrary()
        if (library.isEmpty()) return emptyList()
        return withContext(Dispatchers.Default) {
            SmartRadioMatcher.pick(
                seed = seed,
                library = library,
                count = INITIAL_PICKS,
                thumbs = repo.settings.smartThumbs
            )
        }
    }

    // ---------- refill / exit ----------

    private fun refill() {
        if (refillJob?.isActive == true) return
        refillJob = scope.launch {
            val playback = playerManager.state.value
            if (playback.queueSource != SOURCE_TAG || isInSession()) return@launch
            val library = loadLibrary()
            if (library.isEmpty()) return@launch
            val current = playback.currentSong
            val seed = if (current != null && !current.isRadio) {
                SmartSeed.fromSong(current)
            } else {
                anchor
            }
            val exclude = playedIds + playback.queue.mapNotNull { it.id }
            val picks = withContext(Dispatchers.Default) {
                SmartRadioMatcher.pick(
                    seed = seed,
                    anchor = anchor,
                    library = library,
                    count = REFILL_PICKS,
                    excludeIds = exclude,
                    thumbs = repo.settings.smartThumbs
                )
            }
            // Re-check ownership after the load: the owner may have
            // played something else (or joined a session) meanwhile.
            val now = playerManager.state.value
            if (now.queueSource != SOURCE_TAG || isInSession()) return@launch
            var fresh = picks.filter { pick ->
                now.queue.none { it.id == pick.id }
            }
            if (fresh.isEmpty()) {
                // Pool exhausted (everything playable is already queued
                // or played this station): forget the played set beyond
                // the current queue and pick again, so the station is
                // actually endless instead of silently ending. Pruning
                // first makes long-ago tracks eligible again.
                if (now.queueIndex > 80) playerManager.pruneQueueBefore()
                val queued = playerManager.state.value.queue
                playedIds = queued.mapNotNull { it.id }.toMutableSet()
                val retry = withContext(Dispatchers.Default) {
                    SmartRadioMatcher.pick(
                        seed = seed,
                        anchor = anchor,
                        library = library,
                        count = REFILL_PICKS,
                        excludeIds = playedIds,
                        thumbs = repo.settings.smartThumbs
                    )
                }
                val after = playerManager.state.value
                if (after.queueSource != SOURCE_TAG || isInSession()) return@launch
                fresh = retry.filter { pick ->
                    after.queue.none { it.id == pick.id }
                }
                if (fresh.isEmpty()) return@launch
            } else if (now.queueIndex > 80) {
                // Keep the endless queue bounded even while fresh
                // picks remain.
                playerManager.pruneQueueBefore()
            }
            playedIds += fresh.mapNotNull { it.id }
            playerManager.addToQueue(fresh)
        }
    }

    /** Exit: queue keeps playing, it just stops refilling. */
    fun stop() {
        if (!_state.value.active) return
        playerManager.clearQueueSource()
        deactivate()
        onMessage?.invoke("Smart Radio off — the queue will play out.")
    }

    private fun deactivate() {
        refillJob?.cancel()
        refillJob = null
        _state.update {
            it.copy(active = false, loading = false, suspendedForSession = false)
        }
    }

    // ---------- thumbs steering ----------

    /** Current vote for a song: +1 / -1 / 0. */
    fun thumbFor(songId: String?): Int =
        songId?.let { repo.settings.smartThumbs[it] } ?: 0

    fun thumbUp(song: Song) {
        val id = song.id ?: return
        if (song.isRadio) return
        val next = if (thumbFor(id) == 1) 0 else 1
        repo.settings.setSmartThumb(id, next)
        onMessage?.invoke(
            if (next == 1) "More like “${song.displayTitle}” in Smart Radio."
            else "Thumbs up removed."
        )
        // Nudge the station: a refill check happens on the next
        // state tick; nothing else to do — picks read thumbs live.
    }

    fun thumbDown(song: Song) {
        val id = song.id ?: return
        if (song.isRadio) return
        repo.settings.setSmartThumb(id, -1)
        onMessage?.invoke("Less like “${song.displayTitle}” — skipping.")
        val playback = playerManager.state.value
        if (playback.currentSong?.id == id) {
            if (playback.queueIndex + 1 < playback.queue.size) {
                playerManager.next()
            } else if (_state.value.active) {
                // Last track: refill first, then skip into it.
                refill()
                scope.launch {
                    kotlinx.coroutines.delay(600L)
                    val now = playerManager.state.value
                    if (now.currentSong?.id == id &&
                        now.queueIndex + 1 < now.queue.size
                    ) {
                        playerManager.next()
                    }
                }
            }
        }
    }
}
