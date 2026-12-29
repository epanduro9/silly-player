package com.sillyplayer.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.ImageSearch
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import com.sillyplayer.app.data.AppError
import com.sillyplayer.app.data.ErrorLog
import com.sillyplayer.app.data.PlayerStyle
import com.sillyplayer.app.data.Song
import com.sillyplayer.app.playback.PlaybackUiState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private fun fmt(ms: Long): String {
    val s = (ms / 1000).toInt()
    return "%d:%02d".format(s / 60, s % 60)
}

/** Deterministic waveform amplitudes for one song, so the waveform never
 *  jumps around on recomposition. */
private fun waveformAmps(song: Song, count: Int): List<Float> {
    var seed = (song.id?.hashCode() ?: 7).toLong()
    fun next(): Float {
        seed = (seed * 1103515245 + 12345) and 0x7fffffff
        return 0.25f + (seed % 1000) / 1000f * 0.75f
    }
    return List(count) { next() }
}

/**
 * Smooth ball progress for the TVA charts (v2.5, the owner: "make it so that
 * the little ball follows the chart"). Playback position state ticks every
 * 500 ms; animating linearly between ticks turns the jump into a glide
 * along the waveform. Keyed by song so a new track snaps to the start
 * instead of gliding backwards across the chart. Backgrounding stops the
 * position polling (PlayerManager.setUiVisible), so the target freezes
 * and the animation settles — nothing animates while backgrounded.
 */
@Composable
private fun rememberBallProgress(songId: String?, progress: Float): Float {
    return key(songId) {
        val animated by animateFloatAsState(
            targetValue = progress,
            animationSpec = tween(durationMillis = 500, easing = LinearEasing),
            label = "tvaBallProgress"
        )
        animated
    }
}

/** Y value on a polyline at x, linearly interpolated between vertices —
 *  what lets the TVA ball ride the chart line itself. */
private fun yOnPoints(points: List<Offset>, x: Float): Float {
    if (points.isEmpty()) return 0f
    if (x <= points.first().x) return points.first().y
    if (x >= points.last().x) return points.last().y
    val idx = points.indexOfFirst { it.x >= x }
    val a = points[idx - 1]
    val b = points[idx]
    val t = if (b.x > a.x) (x - a.x) / (b.x - a.x) else 0f
    return a.y + (b.y - a.y) * t
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlayerScreen(vm: AppViewModel) {
    val p = LocalPalette.current
    val state by vm.player.state.collectAsState()
    // v3.6 Listen Together shared control: host and guest both drive
    // playback; the note below just says you're listening together.
    val syncState by vm.listenTogether.state.collectAsState()
    val guestLocked = false
    val inSession = syncState.inSession
    val dlState by vm.downloads.state.collectAsState()
    val style by vm.playerStyle.collectAsState()
    val themeId by vm.theme.collectAsState()
    val song = state.currentSong
    var addSong by remember { mutableStateOf<Song?>(null) }
    var showArtworkDialog by remember { mutableStateOf(false) }
    var showLyrics by remember { mutableStateOf(false) }
    // Bumps whenever custom artwork changes, so the remembered art URL
    // refreshes without recomputing on every 500 ms position tick.
    var artworkVersion by remember { mutableIntStateOf(0) }

    if (song == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Nothing playing yet — pick a song.", color = p.muted, fontSize = 16.sp)
        }
        return
    }
    // Stable URL now (StableAuth): one URL per song, cached by Coil.
    // Remembered per song so the 500 ms position ticks never re-resolve it.
    val artUrl = state.queueArtUrl ?: remember(song, artworkVersion) { vm.repo.artworkUrlFor(song, 800) }
    val isTva = style == PlayerStyle.TVA_MONITOR || style == PlayerStyle.TVA_TEMPAD

    // v2.2: the whole player is ONE LazyColumn. v2 used a fixed Column with
    // the queue in a nested LazyColumn, so when the TVA visuals + controls
    // were taller than the viewport the later children were measured with
    // almost no remaining height — the Monitor action row was clamped to
    // thin strips. A single scrolling list can never clamp a child.
    Box(Modifier.fillMaxSize()) {
    if (style == PlayerStyle.FRUTIGER_AQUARIUM) {
        FrutigerAquariumPlayer(
            vm = vm,
            state = state,
            song = song,
            artUrl = artUrl,
            dlState = dlState,
            onAddArtwork = { showArtworkDialog = true },
            onAddToPlaylist = { addSong = it }
        )
        // v4.1: the aquarium has no action row of its own for these,
        // so Lyrics/Sleep float over the tank (top end) and the Smart
        // Radio status sits along the bottom.
        Row(
            modifier = Modifier.align(Alignment.TopEnd).padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!song.isRadio) Button(
                onClick = { showLyrics = true },
                colors = ButtonDefaults.buttonColors(containerColor = p.card, contentColor = p.text),
                shape = RoundedCornerShape(20.dp)
            ) {
                Icon(Icons.Default.Lyrics, contentDescription = null, tint = p.accent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Lyrics", maxLines = 1, softWrap = false)
            }
            SleepTimerButton(vm)
        }
        Box(
            Modifier.align(Alignment.BottomCenter)
                .fillMaxWidth().padding(horizontal = 12.dp)
        ) { SmartRadioStatusBar(vm, song) }
    } else if (LocalCarLayout.current) {
        // v3.3: landscape head-unit composition (art left, controls
        // right). The aquarium already has its own landscape layout.
        CarPlayerLayout(
            vm = vm, state = state, song = song, artUrl = artUrl,
            style = style, themeId = themeId, guestLocked = guestLocked, inSession = inSession,
            hostName = syncState.hostName, dlState = dlState,
            onAddArtwork = { showArtworkDialog = true },
            onAddToPlaylist = { addSong = it },
            onShowLyrics = { showLyrics = true }
        )
    } else Box(Modifier.fillMaxSize()) {
        if (style == PlayerStyle.TVA_TEMPAD) LeatherTexture()
        // v2.9: the Vaporwave scene is the full-bleed background
        // behind artwork/title/controls — no card (the owner's request).
        // It is opaque, so it also covers the theme backdrop's own
        // grid: one continuous scene, no double grid.
        if (style == PlayerStyle.VAPORWAVE_RIDE) {
            VaporwaveSceneBackground(state.isPlaying, Modifier.fillMaxSize())
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            item {
                PlayerArtVisual(style, artUrl, song, state)
            }
            if (!isTva) {
                item {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Spacer(Modifier.height(16.dp))
                        Text(song.displayTitle, color = p.text, fontSize = 22.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(song.displayArtist, color = p.muted, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            item {
                Column {
                    Spacer(Modifier.height(16.dp))
                    if (inSession) {
                        Text(
                            "Listening together — you both control playback",
                            color = p.accent, fontSize = 13.sp,
                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                    }
                    // v2.7: every theme gets an animated themed progress
                    // line (the owner's standing request). Styles with their
                    // own progress identity win so theme and style agree:
                    // TVA styles keep the ECG ball, Ocean keeps its wave.
                    if (song.isRadio) {
                        LiveRadioRow(state)
                    } else {
                        ThemedSeekBar(
                            positionMs = state.positionMs,
                            durationMs = state.durationMs,
                            themeId = seekThemeFor(style, themeId),
                            isPlaying = state.isPlaying,
                            onSeek = { vm.player.seekTo(it) }
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(fmt(state.positionMs), color = p.muted, fontSize = 12.sp)
                            Text(fmt(state.durationMs), color = p.muted, fontSize = 12.sp)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    if (isTva) {
                        TvaControlRow(vm = vm, state = state, chunky = style == PlayerStyle.TVA_TEMPAD)
                        Spacer(Modifier.height(12.dp))
                        if (!song.isRadio) {
                            TvaActionRow(
                                vm = vm,
                                song = song,
                                chunky = style == PlayerStyle.TVA_TEMPAD,
                                onAddArtwork = { showArtworkDialog = true }
                            )
                            TextButton(onClick = { showArtworkDialog = true }) {
                                Text("Search artwork online", color = p.accent, fontSize = 13.sp)
                            }
                        }
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (!song.isRadio) {
                                Button(
                                    onClick = { showLyrics = true },
                                    colors = ButtonDefaults.buttonColors(containerColor = p.card, contentColor = p.text),
                                    shape = RoundedCornerShape(20.dp)
                                ) {
                                    Icon(Icons.Default.Lyrics, contentDescription = null, tint = p.accent, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Lyrics", maxLines = 1, softWrap = false)
                                }
                                Button(
                                    onClick = { vm.startSmartRadioFromSong(song) },
                                    colors = ButtonDefaults.buttonColors(containerColor = p.card, contentColor = p.text),
                                    shape = RoundedCornerShape(20.dp)
                                ) {
                                    Icon(Icons.Default.Radio, contentDescription = null, tint = p.accent, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Smart Radio", maxLines = 1, softWrap = false)
                                }
                            }
                            SleepTimerButton(vm)
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth()
                                .alpha(if (guestLocked) 0.45f else 1f),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = { vm.player.toggleShuffle() }) {
                                Icon(Icons.Default.Shuffle, contentDescription = "Shuffle", tint = if (state.shuffle) p.accent else p.muted, modifier = Modifier.size(28.dp))
                            }
                            IconButton(onClick = { vm.player.previous() }) {
                                Icon(Icons.Default.SkipPrevious, contentDescription = "Previous", tint = p.text, modifier = Modifier.size(40.dp))
                            }
                            IconButton(
                                onClick = { vm.player.togglePlayPause() },
                                modifier = Modifier.size(72.dp).background(p.accent, CircleShape)
                            ) {
                                Icon(
                                    if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = if (state.isPlaying) "Pause" else "Play",
                                    tint = p.onAccent, modifier = Modifier.size(36.dp)
                                )
                            }
                            IconButton(onClick = { vm.player.next() }) {
                                Icon(Icons.Default.SkipNext, contentDescription = "Next", tint = p.text, modifier = Modifier.size(40.dp))
                            }
                            IconButton(onClick = { vm.player.cycleRepeat() }) {
                                Icon(
                                    if (state.repeat == Player.REPEAT_MODE_ONE) Icons.Default.RepeatOne else Icons.Default.Repeat,
                                    contentDescription = "Repeat",
                                    tint = if (state.repeat != Player.REPEAT_MODE_OFF) p.accent else p.muted,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                        // FlowRow: the three pills wrap as whole buttons onto a second
                        // line if needed — never mid-word ("Add artw ork" in v1).
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                          if (!song.isRadio) {
                            Button(
                                onClick = { addSong = song },
                                colors = ButtonDefaults.buttonColors(containerColor = p.card, contentColor = p.text),
                                shape = RoundedCornerShape(20.dp)
                            ) { Text("Add to playlist", maxLines = 1, softWrap = false) }
                            Button(
                                onClick = { vm.toggleStar(song) },
                                colors = ButtonDefaults.buttonColors(containerColor = p.card, contentColor = p.text),
                                shape = RoundedCornerShape(20.dp)
                            ) {
                                Icon(
                                    if (song.isStarred) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                    contentDescription = null, tint = p.accent, modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Like", maxLines = 1, softWrap = false)
                            }
                            Button(
                                onClick = { vm.player.moreLikeThis(song) },
                                colors = ButtonDefaults.buttonColors(containerColor = p.card, contentColor = p.text),
                                shape = RoundedCornerShape(20.dp)
                            ) { Text("More like this", maxLines = 1, softWrap = false) }
                            Button(
                                onClick = { showArtworkDialog = true },
                                colors = ButtonDefaults.buttonColors(containerColor = p.card, contentColor = p.text),
                                shape = RoundedCornerShape(20.dp)
                            ) { Text("Add artwork", maxLines = 1, softWrap = false) }
                            Button(
                                onClick = { showLyrics = true },
                                colors = ButtonDefaults.buttonColors(containerColor = p.card, contentColor = p.text),
                                shape = RoundedCornerShape(20.dp)
                            ) {
                                Icon(Icons.Default.Lyrics, contentDescription = null, tint = p.accent, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Lyrics", maxLines = 1, softWrap = false)
                            }
                            Button(
                                onClick = { vm.startSmartRadioFromSong(song) },
                                colors = ButtonDefaults.buttonColors(containerColor = p.card, contentColor = p.text),
                                shape = RoundedCornerShape(20.dp)
                            ) {
                                Icon(Icons.Default.Radio, contentDescription = null, tint = p.accent, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Smart Radio", maxLines = 1, softWrap = false)
                            }
                          }
                            SleepTimerButton(vm)
                        }
                    }
                    // v3.8: volume slider + mute, every player style.
                    // Local to this phone (never synced); composes
                    // with ReplayGain in PlayerManager.
                    Spacer(Modifier.height(8.dp))
                    SmartRadioStatusBar(vm, song)
                    VolumeControl(
                        volume = state.volume,
                        muted = state.muted,
                        onVolumeChange = { vm.player.setUserVolume(it) },
                        onToggleMute = { vm.player.toggleMute() }
                    )
                }
            }
            // TVA footers (mockup elements that were missing in v2.1).
            if (style == PlayerStyle.TVA_MONITOR) {
                item {
                    Spacer(Modifier.height(16.dp))
                    TvaMonitorFooter()
                }
            }
            if (style == PlayerStyle.TVA_TEMPAD) {
                item {
                    Spacer(Modifier.height(16.dp))
                    Text(
                        "TVA • SUBSONIC API",
                        color = Color(0xFFFF9A3D), fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace, letterSpacing = 2.sp
                    )
                }
            }
            item {
                Spacer(Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Up next", color = p.text, fontSize = 16.sp, modifier = Modifier.weight(1f))
                    if (state.isPlaying) {
                        Text("Playing", color = p.accent, fontSize = 12.sp)
                    }
                }
            }
            val queue = state.queue
            val idx = state.queueIndex
            if (idx >= 0 && idx + 1 < queue.size) {
                itemsIndexed(
                    queue.subList(idx + 1, queue.size),
                    key = { offset, q -> "${q.id}-${idx + 1 + offset}" }
                ) { offset, q ->
                    SongRow(
                        q, vm.repo.artworkUrlFor(q, 200), vm.settings.showFlacBadge,
                        // Indexed offset, not indexOf(q): with duplicate
                        // songs in the queue indexOf finds the first copy.
                        onClick = { vm.player.playQueue(queue, idx + 1 + offset, keepSource = true) },
                        onLike = { vm.toggleStar(q) },
                        onAddToPlaylist = { addSong = q },
                        onStartRadio = { vm.startSmartRadioFromSong(q) },
                        downloadState = vm.downloadStateFor(q, dlState),
                        onDownload = { vm.downloadSong(q) },
                        onRemoveDownload = { vm.removeDownload(q) }
                    )
                }
            }
        }
    }
    if (showLyrics) {
        KaraokeLyricsOverlay(vm, song) { showLyrics = false }
    }
    }
    addSong?.let { s ->
        AddToPlaylistDialog(vm = vm, song = s, onDismiss = { addSong = null })
    }
    if (showArtworkDialog && song != null && !song.isRadio) {
        ArtworkDialog(vm = vm, song = song, onArtworkChanged = { artworkVersion++ }, onDismiss = { showArtworkDialog = false })
    }
}

private fun progressOf(state: com.sillyplayer.app.playback.PlaybackUiState): Float =
    if (state.durationMs > 0) {
        (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f)
    } else 0f

/** v3.9 Free Radio: no seek bar — a LIVE badge and listening time.
 *  Resume always rejoins the live edge (PlayerManager). */
@Composable
private fun LiveRadioRow(state: com.sillyplayer.app.playback.PlaybackUiState, big: Boolean = false) {
    val p = LocalPalette.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Box(
            Modifier.clip(RoundedCornerShape(8.dp)).background(Color(0xFFE63B2E))
                .padding(horizontal = 10.dp, vertical = 4.dp)
        ) {
            Text("● LIVE", color = Color.White, fontSize = if (big) 16.sp else 13.sp)
        }
        Spacer(Modifier.width(10.dp))
        Text(
            "Live radio · listening ${fmt(state.positionMs)}",
            color = p.muted, fontSize = if (big) 16.sp else 13.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis
        )
    }
}

/** The art visual for a player style — shared by portrait and car. */
@Composable
private fun PlayerArtVisual(
    style: PlayerStyle,
    artUrl: String?,
    song: Song,
    state: com.sillyplayer.app.playback.PlaybackUiState
) {
    when (style) {
        PlayerStyle.VINYL -> VinylArt(artUrl, song, state.isPlaying)
        PlayerStyle.SQUARE -> CoverImage(artUrl, song.displayAlbum, Modifier.size(300.dp), decodePx = 800, crossfade = true)
        PlayerStyle.TVA_MONITOR -> TvaMonitorVisual(song, state.positionMs, state.durationMs)
        PlayerStyle.TVA_TEMPAD -> TvaTempadVisual(song, state.positionMs, state.durationMs)
        PlayerStyle.OCEAN_BUBBLE -> OceanBubbleArt(artUrl, song, state.isPlaying)
        PlayerStyle.SNOW_GLOBE -> SnowGlobeArt(artUrl, song, state.isPlaying)
        PlayerStyle.NATURE_WREATH -> NatureWreathArt(artUrl, song)
        PlayerStyle.CLOUD_REST -> CloudRestArt(artUrl, song, state.isPlaying)
        PlayerStyle.GALAXY_PLANET -> GalaxyPlanetArt(artUrl, song, state.isPlaying)
        PlayerStyle.SAKURA_BLOSSOM -> SakuraBlossomArt(artUrl, song, state.isPlaying)
        PlayerStyle.VAPORWAVE_RIDE -> VaporwaveRideArt(artUrl, song, state.isPlaying)
        PlayerStyle.RAINY_GLASS -> RainyGlassArt(artUrl, song, state.isPlaying)
        PlayerStyle.CAFE_CUP -> CafeCupArt(artUrl, song, state.isPlaying)
        PlayerStyle.PIXEL_FRAME -> PixelFrameArt(artUrl, song, state.isPlaying)
        PlayerStyle.V8_TACH -> V8TachArt(artUrl, song, state.isPlaying)
        PlayerStyle.COMMAND_HUD -> CommandHudArt(artUrl, song, state.isPlaying)
        PlayerStyle.AQUA_GEL -> AquaGelArt(artUrl, song, state.isPlaying)
        PlayerStyle.METRO_TILES -> MetroTilesArt(artUrl, song, state.isPlaying)
        PlayerStyle.AURORA_ORB -> AuroraOrbArt(artUrl, song, state.isPlaying)
        PlayerStyle.RIVER_FALLS -> RiverFallsArt(artUrl, song, state.isPlaying)
        PlayerStyle.EARTHRISE -> EarthriseArt(artUrl, song, state.isPlaying)
        PlayerStyle.MOON_PHASES -> MoonPhasesArt(artUrl, song, state.isPlaying)
        PlayerStyle.CHIIKAWA_MEADOW -> ChiikawaMeadowArt(artUrl, song, state.isPlaying, progressOf(state))
        PlayerStyle.HACHIWARE_STARS -> HachiwareStarsArt(artUrl, song, state.isPlaying, progressOf(state))
        PlayerStyle.USAGI_BOUNCE -> UsagiBounceArt(artUrl, song, state.isPlaying, progressOf(state))
        PlayerStyle.MOMONGA_GLIDE -> MomongaGlideArt(artUrl, song, state.isPlaying, progressOf(state))
        PlayerStyle.CINNAMOROLL_CAFE -> CinnamorollCafeArt(artUrl, song, state.isPlaying, progressOf(state))
        PlayerStyle.TOTORO_HOLLOW -> GhibliArt(GhibliKind.TOTORO, artUrl, song, state.isPlaying, progressOf(state))
        PlayerStyle.BATHHOUSE_LANTERNS -> GhibliArt(GhibliKind.BATHHOUSE, artUrl, song, state.isPlaying, progressOf(state))
        PlayerStyle.HOWL_TURRET -> GhibliArt(GhibliKind.HOWL, artUrl, song, state.isPlaying, progressOf(state))
        PlayerStyle.KIKI_BAKERY -> GhibliArt(GhibliKind.KIKI, artUrl, song, state.isPlaying, progressOf(state))
        PlayerStyle.PONYO_WAVE -> GhibliArt(GhibliKind.PONYO, artUrl, song, state.isPlaying, progressOf(state))
        PlayerStyle.LAPUTA_ISLAND -> GhibliArt(GhibliKind.LAPUTA, artUrl, song, state.isPlaying, progressOf(state))
        PlayerStyle.MONONOKE_KODAMA -> GhibliArt(GhibliKind.MONONOKE, artUrl, song, state.isPlaying, progressOf(state))
        PlayerStyle.ARRIETTY_CLOVER -> GhibliArt(GhibliKind.ARRIETTY, artUrl, song, state.isPlaying, progressOf(state))
        PlayerStyle.WHISPER_WINDOW -> GhibliArt(GhibliKind.WHISPER, artUrl, song, state.isPlaying, progressOf(state))
        PlayerStyle.WIND_FLIGHT -> GhibliArt(GhibliKind.WIND, artUrl, song, state.isPlaying, progressOf(state))
        // Handled with its own layout; never reached here.
        PlayerStyle.FRUTIGER_AQUARIUM -> OceanBubbleArt(artUrl, song, state.isPlaying)
    }
}

/**
 * v2.7: every theme gets an animated themed progress line (the owner's
 * standing request). Styles with their own progress identity win so
 * theme and style agree: TVA styles keep the ECG ball, Ocean its wave.
 */
private fun seekThemeFor(
    style: PlayerStyle,
    themeId: com.sillyplayer.app.data.AppThemeId
): com.sillyplayer.app.data.AppThemeId = when (style) {
    PlayerStyle.TVA_MONITOR, PlayerStyle.TVA_TEMPAD ->
        com.sillyplayer.app.data.AppThemeId.TVA
    PlayerStyle.OCEAN_BUBBLE -> com.sillyplayer.app.data.AppThemeId.OCEAN
    PlayerStyle.SNOW_GLOBE -> com.sillyplayer.app.data.AppThemeId.SNOW
    PlayerStyle.NATURE_WREATH -> com.sillyplayer.app.data.AppThemeId.NATURE
    PlayerStyle.CLOUD_REST -> com.sillyplayer.app.data.AppThemeId.CLOUD
    PlayerStyle.GALAXY_PLANET -> com.sillyplayer.app.data.AppThemeId.GALAXY
    PlayerStyle.SAKURA_BLOSSOM -> com.sillyplayer.app.data.AppThemeId.SAKURA
    PlayerStyle.VAPORWAVE_RIDE -> com.sillyplayer.app.data.AppThemeId.VAPORWAVE
    PlayerStyle.RAINY_GLASS -> com.sillyplayer.app.data.AppThemeId.RAINY_DAY
    PlayerStyle.CAFE_CUP -> com.sillyplayer.app.data.AppThemeId.COZY_CAFE
    PlayerStyle.PIXEL_FRAME -> com.sillyplayer.app.data.AppThemeId.PIXEL_ARCADE
    PlayerStyle.V8_TACH -> com.sillyplayer.app.data.AppThemeId.V8_ENGINE
    PlayerStyle.COMMAND_HUD -> com.sillyplayer.app.data.AppThemeId.COMMAND_CENTER
    PlayerStyle.AQUA_GEL -> com.sillyplayer.app.data.AppThemeId.AQUA
    PlayerStyle.METRO_TILES -> com.sillyplayer.app.data.AppThemeId.METRO
    PlayerStyle.AURORA_ORB -> com.sillyplayer.app.data.AppThemeId.AURORA
    PlayerStyle.RIVER_FALLS -> com.sillyplayer.app.data.AppThemeId.MOUNTAIN_RIVER
    PlayerStyle.EARTHRISE -> com.sillyplayer.app.data.AppThemeId.ON_THE_MOON
    PlayerStyle.MOON_PHASES -> com.sillyplayer.app.data.AppThemeId.MOONLIGHT
    PlayerStyle.CHIIKAWA_MEADOW -> com.sillyplayer.app.data.AppThemeId.CHIIKAWA
    PlayerStyle.HACHIWARE_STARS -> com.sillyplayer.app.data.AppThemeId.HACHIWARE
    PlayerStyle.USAGI_BOUNCE -> com.sillyplayer.app.data.AppThemeId.USAGI
    PlayerStyle.MOMONGA_GLIDE -> com.sillyplayer.app.data.AppThemeId.MOMONGA
    PlayerStyle.CINNAMOROLL_CAFE -> com.sillyplayer.app.data.AppThemeId.CINNAMOROLL
    PlayerStyle.TOTORO_HOLLOW -> com.sillyplayer.app.data.AppThemeId.TOTORO_FOREST
    PlayerStyle.BATHHOUSE_LANTERNS -> com.sillyplayer.app.data.AppThemeId.SPIRITED_BATHHOUSE
    PlayerStyle.HOWL_TURRET -> com.sillyplayer.app.data.AppThemeId.HOWL_CASTLE
    PlayerStyle.KIKI_BAKERY -> com.sillyplayer.app.data.AppThemeId.KIKI_DELIVERY
    PlayerStyle.PONYO_WAVE -> com.sillyplayer.app.data.AppThemeId.PONYO_OCEAN
    PlayerStyle.LAPUTA_ISLAND -> com.sillyplayer.app.data.AppThemeId.LAPUTA_SKY
    PlayerStyle.MONONOKE_KODAMA -> com.sillyplayer.app.data.AppThemeId.MONONOKE_FOREST
    PlayerStyle.ARRIETTY_CLOVER -> com.sillyplayer.app.data.AppThemeId.ARRIETTY_GARDEN
    PlayerStyle.WHISPER_WINDOW -> com.sillyplayer.app.data.AppThemeId.WHISPER_HEART
    PlayerStyle.WIND_FLIGHT -> com.sillyplayer.app.data.AppThemeId.WIND_RISES
    else -> themeId
}

/**
 * v3.3 car / landscape player: themed art scene on the left, title +
 * seek + big transport + actions + queue on the right, over a calm
 * scrim panel so text stays readable over every backdrop (the web
 * polish lesson). Controls fit with no scrolling at head-unit heights
 * (see CarLayoutMath.playerControlsHeightDp); the queue scrolls below
 * them. Art styles render at their designed size inside a ScaledStage,
 * so all 23 styles compose exactly as designed at any panel size.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CarPlayerLayout(
    vm: AppViewModel,
    state: com.sillyplayer.app.playback.PlaybackUiState,
    song: Song,
    artUrl: String?,
    style: PlayerStyle,
    themeId: com.sillyplayer.app.data.AppThemeId,
    guestLocked: Boolean,
    inSession: Boolean = false,
    hostName: String?,
    dlState: com.sillyplayer.app.playback.DownloadState,
    onAddArtwork: () -> Unit,
    onAddToPlaylist: (Song) -> Unit,
    onShowLyrics: () -> Unit = {}
) {
    val p = LocalPalette.current
    val isTva = style == PlayerStyle.TVA_MONITOR || style == PlayerStyle.TVA_TEMPAD
    Box(Modifier.fillMaxSize()) {
        if (style == PlayerStyle.TVA_TEMPAD) LeatherTexture()
        if (style == PlayerStyle.VAPORWAVE_RIDE) {
            VaporwaveSceneBackground(state.isPlaying, Modifier.fillMaxSize())
        }
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
            val stageDp = CarLayoutMath.artStageDp(
                maxWidth.value.toInt(), maxHeight.value.toInt()
            ).dp
            Row(
                modifier = Modifier.fillMaxSize().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Left: the themed scene, scaled as one composition.
                Box(
                    modifier = Modifier.width(stageDp).fillMaxHeight(),
                    contentAlignment = Alignment.Center
                ) {
                    val (designW, designH) = when (style) {
                        PlayerStyle.TVA_MONITOR -> 460.dp to 400.dp
                        PlayerStyle.TVA_TEMPAD -> 440.dp to 430.dp
                        PlayerStyle.VINYL, PlayerStyle.SQUARE -> 320.dp to 320.dp
                        PlayerStyle.TOTORO_HOLLOW, PlayerStyle.BATHHOUSE_LANTERNS,
                        PlayerStyle.HOWL_TURRET, PlayerStyle.KIKI_BAKERY,
                        PlayerStyle.PONYO_WAVE, PlayerStyle.LAPUTA_ISLAND,
                        PlayerStyle.MONONOKE_KODAMA, PlayerStyle.ARRIETTY_CLOVER,
                        PlayerStyle.WHISPER_WINDOW, PlayerStyle.WIND_FLIGHT ->
                            340.dp to 384.dp
                        else -> 360.dp to 350.dp
                    }
                    ScaledStage(designW, designH, targetWidth = stageDp) {
                        PlayerArtVisual(style, artUrl, song, state)
                    }
                }
                Spacer(Modifier.width(24.dp))
                // Right: controls + queue on a calm scrim panel.
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(24.dp))
                        .background(p.surface.copy(alpha = 0.55f))
                        .padding(horizontal = 20.dp, vertical = 12.dp)
                ) {
                    if (!isTva) {
                        Text(
                            song.displayTitle, color = p.text, fontSize = 30.sp,
                            lineHeight = 34.sp, maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            song.displayArtist, color = p.muted, fontSize = 18.sp,
                            lineHeight = 22.sp, maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(10.dp))
                    }
                    if (inSession) {
                        Text(
                            "Listening together — you both control playback",
                            color = p.accent, fontSize = 15.sp,
                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(bottom = 6.dp)
                        )
                    }
                    if (song.isRadio) {
                        LiveRadioRow(state, big = true)
                    } else {
                        ThemedSeekBar(
                            positionMs = state.positionMs,
                            durationMs = state.durationMs,
                            themeId = seekThemeFor(style, themeId),
                            isPlaying = state.isPlaying,
                            onSeek = { vm.player.seekTo(it) }
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(fmt(state.positionMs), color = p.muted, fontSize = 14.sp)
                            Text(fmt(state.durationMs), color = p.muted, fontSize = 14.sp)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    if (isTva) {
                        TvaControlRow(vm = vm, state = state, chunky = style == PlayerStyle.TVA_TEMPAD)
                        Spacer(Modifier.height(10.dp))
                        if (!song.isRadio) TvaActionRow(
                            vm = vm, song = song,
                            chunky = style == PlayerStyle.TVA_TEMPAD,
                            onAddArtwork = onAddArtwork
                        )
                        Spacer(Modifier.height(8.dp))
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (!song.isRadio) {
                                Button(
                                    onClick = onShowLyrics,
                                    modifier = Modifier.height(52.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = p.card, contentColor = p.text),
                                    shape = RoundedCornerShape(26.dp)
                                ) {
                                    Icon(Icons.Default.Lyrics, contentDescription = null, tint = p.accent, modifier = Modifier.size(22.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Lyrics", fontSize = 16.sp, maxLines = 1, softWrap = false)
                                }
                                Button(
                                    onClick = { vm.startSmartRadioFromSong(song) },
                                    modifier = Modifier.height(52.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = p.card, contentColor = p.text),
                                    shape = RoundedCornerShape(26.dp)
                                ) {
                                    Icon(Icons.Default.Radio, contentDescription = null, tint = p.accent, modifier = Modifier.size(22.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Smart Radio", fontSize = 16.sp, maxLines = 1, softWrap = false)
                                }
                            }
                            SleepTimerButton(vm, big = true)
                        }
                    } else {
                        CarTransportRow(vm = vm, state = state, guestLocked = guestLocked)
                        Spacer(Modifier.height(12.dp))
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                          if (!song.isRadio) {
                            Button(
                                onClick = { onAddToPlaylist(song) },
                                modifier = Modifier.height(52.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = p.card, contentColor = p.text),
                                shape = RoundedCornerShape(26.dp)
                            ) { Text("Add to playlist", fontSize = 16.sp, maxLines = 1, softWrap = false) }
                            Button(
                                onClick = { vm.toggleStar(song) },
                                modifier = Modifier.height(52.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = p.card, contentColor = p.text),
                                shape = RoundedCornerShape(26.dp)
                            ) {
                                Icon(
                                    if (song.isStarred) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                    contentDescription = null, tint = p.accent,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Like", fontSize = 16.sp, maxLines = 1, softWrap = false)
                            }
                            Button(
                                onClick = { vm.player.moreLikeThis(song) },
                                modifier = Modifier.height(52.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = p.card, contentColor = p.text),
                                shape = RoundedCornerShape(26.dp)
                            ) { Text("More like this", fontSize = 16.sp, maxLines = 1, softWrap = false) }
                            Button(
                                onClick = onAddArtwork,
                                modifier = Modifier.height(52.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = p.card, contentColor = p.text),
                                shape = RoundedCornerShape(26.dp)
                            ) { Text("Add artwork", fontSize = 16.sp, maxLines = 1, softWrap = false) }
                            Button(
                                onClick = onShowLyrics,
                                modifier = Modifier.height(52.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = p.card, contentColor = p.text),
                                shape = RoundedCornerShape(26.dp)
                            ) {
                                Icon(Icons.Default.Lyrics, contentDescription = null, tint = p.accent, modifier = Modifier.size(22.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Lyrics", fontSize = 16.sp, maxLines = 1, softWrap = false)
                            }
                            Button(
                                onClick = { vm.startSmartRadioFromSong(song) },
                                modifier = Modifier.height(52.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = p.card, contentColor = p.text),
                                shape = RoundedCornerShape(26.dp)
                            ) {
                                Icon(Icons.Default.Radio, contentDescription = null, tint = p.accent, modifier = Modifier.size(22.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Smart Radio", fontSize = 16.sp, maxLines = 1, softWrap = false)
                            }
                          }
                            SleepTimerButton(vm, big = true)
                        }
                    }
                    SmartRadioStatusBar(vm, song, big = true)
                    // v3.8: big-target volume row for the head unit.
                    Spacer(Modifier.height(4.dp))
                    VolumeControl(
                        volume = state.volume,
                        muted = state.muted,
                        onVolumeChange = { vm.player.setUserVolume(it) },
                        onToggleMute = { vm.player.toggleMute() }
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Up next", color = p.text, fontSize = 18.sp, modifier = Modifier.weight(1f))
                        if (state.isPlaying) {
                            Text("Playing", color = p.accent, fontSize = 13.sp)
                        }
                    }
                    val queue = state.queue
                    val idx = state.queueIndex
                    if (idx >= 0 && idx + 1 < queue.size) {
                        LazyColumn(Modifier.weight(1f)) {
                            itemsIndexed(
                                queue.subList(idx + 1, queue.size),
                                key = { offset, q -> "${q.id}-${idx + 1 + offset}" }
                            ) { offset, q ->
                                SongRow(
                                    q, vm.repo.artworkUrlFor(q, 200), vm.settings.showFlacBadge,
                                    onClick = { vm.player.playQueue(queue, idx + 1 + offset, keepSource = true) },
                                    onLike = { vm.toggleStar(q) },
                                    onAddToPlaylist = { onAddToPlaylist(q) },
                                    onStartRadio = { vm.startSmartRadioFromSong(q) },
                                    downloadState = vm.downloadStateFor(q, dlState),
                                    onDownload = { vm.downloadSong(q) },
                                    onRemoveDownload = { vm.removeDownload(q) }
                                )
                            }
                        }
                    } else {
                        Text(
                            "Nothing queued after this song.",
                            color = p.muted, fontSize = 14.sp,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                }
            }
        }
    }
}

/** Big driving-safe transport row; sizes derive from the column width
 *  (CarLayoutMath.transportSizesDp) so five buttons always fit. */
@Composable
private fun CarTransportRow(
    vm: AppViewModel,
    state: com.sillyplayer.app.playback.PlaybackUiState,
    guestLocked: Boolean
) {
    val p = LocalPalette.current
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
        val (sr, pn, play) = CarLayoutMath.transportSizesDp(maxWidth.value.toInt())
        Row(
            modifier = Modifier.fillMaxWidth()
                .alpha(if (guestLocked) 0.45f else 1f),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { vm.player.toggleShuffle() }, modifier = Modifier.size(sr.dp)) {
                Icon(
                    Icons.Default.Shuffle, contentDescription = "Shuffle",
                    tint = if (state.shuffle) p.accent else p.muted,
                    modifier = Modifier.size((sr * 0.55f).dp)
                )
            }
            IconButton(onClick = { vm.player.previous() }, modifier = Modifier.size(pn.dp)) {
                Icon(
                    Icons.Default.SkipPrevious, contentDescription = "Previous",
                    tint = p.text, modifier = Modifier.size((pn * 0.62f).dp)
                )
            }
            IconButton(
                onClick = { vm.player.togglePlayPause() },
                modifier = Modifier.size(play.dp).background(p.accent, CircleShape)
            ) {
                Icon(
                    if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = if (state.isPlaying) "Pause" else "Play",
                    tint = p.onAccent, modifier = Modifier.size((play * 0.52f).dp)
                )
            }
            IconButton(onClick = { vm.player.next() }, modifier = Modifier.size(pn.dp)) {
                Icon(
                    Icons.Default.SkipNext, contentDescription = "Next",
                    tint = p.text, modifier = Modifier.size((pn * 0.62f).dp)
                )
            }
            IconButton(onClick = { vm.player.cycleRepeat() }, modifier = Modifier.size(sr.dp)) {
                Icon(
                    if (state.repeat == Player.REPEAT_MODE_ONE) Icons.Default.RepeatOne else Icons.Default.Repeat,
                    contentDescription = "Repeat",
                    tint = if (state.repeat != Player.REPEAT_MODE_OFF) p.accent else p.muted,
                    modifier = Modifier.size((sr * 0.55f).dp)
                )
            }
        }
    }
}

@Composable
private fun VinylArt(artUrl: String?, song: Song, isPlaying: Boolean) {
    val p = LocalPalette.current
    var angle by remember { mutableFloatStateOf(0f) }
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val resumed = lifecycleState == Lifecycle.State.RESUMED
    LaunchedEffect(isPlaying, resumed) {
        while (isPlaying && resumed) {
            angle = (angle + 5f) % 360f
            delay(100)
        }
    }
    Box(
        modifier = Modifier.size(300.dp).rotate(angle),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(color = Color(0xFF111111), radius = size.minDimension / 2)
            for (i in 1..6) {
                drawCircle(
                    color = Color.White.copy(alpha = 0.08f),
                    radius = size.minDimension / 2 * (i / 6.5f),
                    style = Stroke(width = 1.5f)
                )
            }
        }
        CoverImage(
            url = artUrl,
            contentDescription = song.displayAlbum,
            modifier = Modifier.size(120.dp).clip(CircleShape).border(2.dp, p.accent, CircleShape),
            decodePx = 400,
            crossfade = true
        )
    }
}

// ---------- TVA Monitor: big hanging oval screen ----------

@Composable
private fun TvaMonitorVisual(song: Song, positionMs: Long, durationMs: Long) {
    val cream = Color(0xFFE8D9B0)
    // v2.2: lighter olive-green glass — v2.1's was so dark the waveform sat
    // on near-black. The mockup glass is a readable olive green.
    val screenGreen = Color(0xFF3D4A33)
    val waveOrange = Color(0xFFFF9A3D)
    val amps = remember(song.id) { waveformAmps(song, 24) }
    val progress = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    // v2.5: the ball glides along the ECG line instead of jumping tick to tick.
    val ballProgress = rememberBallProgress(song.id, progress)

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            "NOW PLAYING  •  NAVIDROME (SUBSONIC)",
            color = cream, fontSize = 11.sp, letterSpacing = 2.sp,
            maxLines = 1, softWrap = false
        )
        Spacer(Modifier.height(4.dp))
        // Hanging yoke (v2.2): two cables from above meet a horizontal
        // yoke bar, which the oval hangs from — the mockup's mount. v2.1
        // had three thin diagonal lines that read as an antenna.
        Canvas(modifier = Modifier.fillMaxWidth().height(56.dp)) {
            val cx = size.width / 2
            val halfSpan = size.width * 0.28f
            val barY = size.height * 0.62f
            // Cables from the top edge down to the yoke bar.
            drawLine(cream, Offset(cx - halfSpan, 0f), Offset(cx - halfSpan, barY), strokeWidth = 4f)
            drawLine(cream, Offset(cx + halfSpan, 0f), Offset(cx + halfSpan, barY), strokeWidth = 4f)
            // The yoke bar itself, with rounded ends.
            drawLine(
                cream, Offset(cx - halfSpan - 8f, barY), Offset(cx + halfSpan + 8f, barY),
                strokeWidth = 7f, cap = StrokeCap.Round
            )
            // Short links from the bar down to the oval's top edge.
            drawLine(cream, Offset(cx - halfSpan * 0.62f, barY), Offset(cx - halfSpan * 0.62f, size.height), strokeWidth = 4f)
            drawLine(cream, Offset(cx + halfSpan * 0.62f, barY), Offset(cx + halfSpan * 0.62f, size.height), strokeWidth = 4f)
        }
        // The oval screen: cream frame, olive-green glass with faint
        // scanlines, glowing ECG waveform, and side knobs on the frame.
        Box(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
                    .clip(RoundedCornerShape(percent = 50))
                    .background(screenGreen)
                    .border(6.dp, cream, RoundedCornerShape(percent = 50)),
                contentAlignment = Alignment.Center
            ) {
                WaveformCanvas(
                    amps = amps,
                    progress = ballProgress,
                    color = waveOrange,
                    modifier = Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 36.dp)
                )
                Scanlines(Modifier.fillMaxSize())
            }
            MonitorKnob(Modifier.align(Alignment.CenterStart).offset(x = (-6).dp))
            MonitorKnob(Modifier.align(Alignment.CenterEnd).offset(x = 6.dp))
        }
        Spacer(Modifier.height(16.dp))
        // Mockup titles are ALL CAPS.
        Text(
            song.displayTitle.uppercase(), color = Color(0xFFF5E6C8), fontSize = 24.sp,
            fontWeight = FontWeight.Bold, letterSpacing = 1.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis
        )
        Text(
            song.displayArtist.uppercase(), color = Color(0xFFC8A882), fontSize = 16.sp,
            letterSpacing = 1.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF5A4A28))
                .padding(horizontal = 12.dp, vertical = 4.dp)
        ) {
            Text(
                if (song.isFlac) "LOSSLESS FLAC" else "NAV IDROME  •  SUBSONIC",
                color = Color(0xFFF5E6C8), fontSize = 11.sp, letterSpacing = 1.sp
            )
        }
    }
}

/** Faint horizontal scanlines over the Monitor glass (v2.2, from the mockup). */
@Composable
private fun Scanlines(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        var y = 0f
        while (y < size.height) {
            drawLine(
                color = Color.White.copy(alpha = 0.05f),
                start = Offset(0f, y), end = Offset(size.width, y),
                strokeWidth = 1f
            )
            y += 6f
        }
    }
}

/** Small round knob on the Monitor's oval frame (v2.2, from the mockup). */
@Composable
private fun MonitorKnob(modifier: Modifier = Modifier) {
    Canvas(modifier.then(Modifier.size(20.dp))) {
        val r = size.minDimension / 2
        drawCircle(color = Color(0xFFE8D9B0), radius = r)
        drawCircle(color = Color(0xFF3A2E1E), radius = r, style = Stroke(width = 2f))
        drawCircle(color = Color(0xFF6B4A2A), radius = r * 0.35f)
    }
}

/**
 * Monitor footer (v2.2, from the mockup): a small drawn analog clock +
 * "TVA • 1973" on the left, and the "CONNECTED • SUBSONIC API • SECURE"
 * pill on the right.
 */
@Composable
private fun TvaMonitorFooter() {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TvaClockEmblem(diameter = 40.dp)
            Spacer(Modifier.width(8.dp))
            Text("TVA • 1973", color = Color(0xFFF5E6C8), fontSize = 13.sp, letterSpacing = 1.sp)
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF5A4A28))
                .padding(horizontal = 10.dp, vertical = 5.dp)
        ) {
            Text(
                "CONNECTED • SUBSONIC API • SECURE",
                color = Color(0xFFF5E6C8), fontSize = 10.sp, letterSpacing = 1.sp,
                maxLines = 1, softWrap = false
            )
        }
    }
}

/**
 * Subtle diagonal crosshatch over the whole player background while the
 * TemPad style is active (v2.2) — the mockup's brown leather texture.
 * Drawn in code; the theme background stays underneath.
 */
@Composable
private fun LeatherTexture() {
    Canvas(Modifier.fillMaxSize()) {
        val step = 30f
        var x = -size.height
        while (x < size.width) {
            drawLine(
                color = Color.White.copy(alpha = 0.025f),
                start = Offset(x, 0f), end = Offset(x + size.height, size.height),
                strokeWidth = 1.5f
            )
            drawLine(
                color = Color.Black.copy(alpha = 0.05f),
                start = Offset(x + step / 2, 0f), end = Offset(x + step / 2 + size.height, size.height),
                strokeWidth = 1.5f
            )
            x += step
        }
        var x2 = 0f
        while (x2 < size.width + size.height) {
            drawLine(
                color = Color.White.copy(alpha = 0.025f),
                start = Offset(x2, 0f), end = Offset(x2 - size.height, size.height),
                strokeWidth = 1.5f
            )
            x2 += step
        }
    }
}

// ---------- TVA TemPad: chunky handheld device ----------

@Composable
private fun Screw(modifier: Modifier = Modifier, diameter: Dp = 16.dp) {
    // NOTE: the parameter must not be named `size` — it would shadow
    // DrawScope.size inside the Canvas lambda.
    Canvas(modifier.then(Modifier.size(diameter))) {
        val r = size.minDimension / 2
        drawCircle(color = Color(0xFF9A8B6A), radius = r)
        drawCircle(color = Color(0xFF6B5B45), radius = r, style = Stroke(width = 2f))
        val slot = r * 0.65f
        drawLine(
            color = Color(0xFF3A2E1E),
            start = Offset(center.x - slot, center.y - slot),
            end = Offset(center.x + slot, center.y + slot),
            strokeWidth = 3f
        )
    }
}

@Composable
private fun TvaTempadVisual(song: Song, positionMs: Long, durationMs: Long) {
    val waveOrange = Color(0xFFFF9A3D)
    val cream = Color(0xFFF5E6C8)
    val amps = remember(song.id) { waveformAmps(song, 36) }
    val progress = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    // v2.5: same gliding ball as the Monitor, riding the spectrum bar tops.
    val ballProgress = rememberBallProgress(song.id, progress)

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        // Header bar from the mockup: hamburger + "NAVIDROME • TVA THEME".
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.Menu, contentDescription = null, tint = waveOrange, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                "NAVIDROME • TVA THEME",
                color = waveOrange, fontSize = 14.sp,
                fontFamily = FontFamily.Monospace, letterSpacing = 2.sp,
                maxLines = 1, softWrap = false
            )
        }
        Spacer(Modifier.height(12.dp))
        // The device body: brown leather-textured shell, olive metal frame
        // with corner screws, black glass screen with orange pixel text.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xFF4A3226))
                .border(3.dp, Color(0xFF2E1F14), RoundedCornerShape(20.dp))
                .padding(12.dp)
        ) {
            // Olive frame; screws sit on ITS corners (v2.2 — v2.1 put them
            // on the screen bezel, where the mockup has none). The frame
            // padding is 16dp so each 16dp screw sits exactly in the
            // frame border, not overlapping the screen.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFF5A6B4A))
                    .padding(16.dp)
            ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF0D0B08))
                    .padding(16.dp)
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        "NOW PLAYING",
                        color = waveOrange, fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace, letterSpacing = 2.sp
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        song.displayTitle.uppercase(), color = waveOrange, fontSize = 20.sp,
                        fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    // v2.2: artist and format on separate lines — v2.1
                    // crammed them on one line and the artist truncated
                    // ("CIGARETTES AFTER SEX — LOSS…").
                    Text(
                        song.displayArtist.uppercase(),
                        color = cream, fontSize = 13.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        if (song.isFlac) "LOSSLESS FLAC" else "SUBSONIC",
                        color = waveOrange, fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace, letterSpacing = 1.sp
                    )
                    Spacer(Modifier.height(10.dp))
                    BarWaveform(
                        amps = amps,
                        progress = ballProgress,
                        color = waveOrange,
                        modifier = Modifier.fillMaxWidth().height(56.dp)
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(fmt(positionMs), color = waveOrange, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                        Spacer(Modifier.width(8.dp))
                        Box(
                            modifier = Modifier.weight(1f).height(4.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(Color(0xFF5A4A28))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(progress)
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(waveOrange)
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(fmt(durationMs), color = waveOrange, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                    }
                }
            }
            // Corner screws on the olive frame (v2.2).
            Screw(Modifier.align(Alignment.TopStart))
            Screw(Modifier.align(Alignment.TopEnd))
            Screw(Modifier.align(Alignment.BottomStart))
            Screw(Modifier.align(Alignment.BottomEnd))
        }
    }
    } // outer Column (header + device)
}

// ---------- Waveforms ----------

/** ECG-style glowing line for the Monitor (v2.2): a mostly flat baseline
 * with tall spikes in both directions, uniformly bright — the mockup shows
 * no dimmed "future" portion. v2.5: the position marker is a little ball
 * that rides the line itself (the owner's request) — its height follows the
 * waveform's peaks and valleys as the song progresses, instead of sitting
 * on the baseline. Progress arrives pre-smoothed (rememberBallProgress). */
@Composable
private fun WaveformCanvas(amps: List<Float>, progress: Float, color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val midY = size.height / 2
        val stepX = size.width / (amps.size - 1).coerceAtLeast(1)
        // One geometry for line and ball, so the ball is always exactly
        // on the chart. Mostly flat baseline; every 5th point is a tall
        // spike, alternating up and down, height from the track's amps.
        val points = amps.mapIndexed { i, amp ->
            val isSpike = i % 5 == 2
            val height = if (isSpike) amp else amp * 0.06f
            val dir = if (i % 2 == 0) -1f else 0.75f
            Offset(i * stepX, midY + dir * height * size.height * 0.46f)
        }
        val path = Path().apply {
            moveTo(0f, midY)
            points.forEach { lineTo(it.x, it.y) }
        }
        drawPath(path, color = color.copy(alpha = 0.30f), style = Stroke(width = 5f))
        drawPath(path, color = color, style = Stroke(width = 3.5f))
        // The ball: glow, orange body, cream core, riding the line.
        val px = size.width * progress.coerceIn(0f, 1f)
        val center = Offset(px, yOnPoints(points, px))
        drawCircle(color = color.copy(alpha = 0.35f), radius = 15f, center = center)
        drawCircle(color = color, radius = 8.5f, center = center)
        drawCircle(color = Color(0xFFF5E6C8), radius = 3.5f, center = center)
    }
}

/** Vertical-bar spectrum, like the TemPad screen. v2.5: the same little
 * ball as the Monitor, riding the tops of the bars (interpolated between
 * adjacent bar heights so it glides instead of stepping). */
@Composable
private fun BarWaveform(amps: List<Float>, progress: Float, color: Color, modifier: Modifier) {
    Canvas(modifier) {
        val n = 36
        val barW = size.width / n
        val tops = (0 until n).map { i ->
            val amp = amps[i % amps.size]
            val h = amp * size.height * 0.92f
            Offset(i * barW + barW * 0.5f, (size.height - h) / 2)
        }
        for (i in 0 until n) {
            val amp = amps[i % amps.size]
            val h = amp * size.height * 0.92f
            val x = i * barW + barW * 0.15f
            val bright = i.toFloat() / n < progress
            drawRect(
                color = color.copy(alpha = if (bright) 1f else 0.35f),
                topLeft = Offset(x, (size.height - h) / 2),
                size = Size(barW * 0.7f, h)
            )
        }
        val px = size.width * progress.coerceIn(0f, 1f)
        val center = Offset(px, yOnPoints(tops, px))
        drawCircle(color = color.copy(alpha = 0.35f), radius = 11f, center = center)
        drawCircle(color = color, radius = 6.5f, center = center)
        drawCircle(color = Color(0xFFF5E6C8), radius = 2.5f, center = center)
    }
}

// ---------- TVA controls ----------

/**
 * Chunky TVA transport buttons. Monitor: wide rounded rectangles with a
 * label under each (PREV / PAUSE / NEXT). TemPad: chunky olive squares with
 * the icon and label inside the button itself. Both keep shuffle/repeat as
 * small text buttons underneath so no feature is lost in TVA styles.
 */
@Composable
private fun TvaControlRow(vm: AppViewModel, state: PlaybackUiState, chunky: Boolean) {
    val p = LocalPalette.current
    // v2.2: Monitor buttons are warm brown with cream labels, as in the
    // mockup — v2.1 used the theme card colour, which looked grey.
    val buttonBg = if (chunky) Color(0xFF5A6B4A) else Color(0xFF6B4A2A)
    val buttonContent = if (chunky) Color(0xFFFFB37A) else Color(0xFFF5E6C8)
    val items = listOf(
        Triple(Icons.Default.SkipPrevious, "PREV") { vm.player.previous() },
        Triple(
            if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
            if (state.isPlaying) "PAUSE" else "PLAY"
        ) { vm.player.togglePlayPause() },
        Triple(Icons.Default.SkipNext, "NEXT") { vm.player.next() }
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items.forEach { (icon, label, onClick) ->
            if (chunky) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(buttonBg)
                        .border(2.dp, Color(0xFF3A2E1E), RoundedCornerShape(16.dp))
                        .clickable(onClick = onClick),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(icon, contentDescription = label, tint = buttonContent, modifier = Modifier.size(32.dp))
                        Spacer(Modifier.height(4.dp))
                        Text(label, color = buttonContent, fontSize = 11.sp, fontFamily = FontFamily.Monospace, maxLines = 1, softWrap = false)
                    }
                }
            } else {
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(64.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .background(buttonBg)
                            .clickable(onClick = onClick),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(icon, contentDescription = label, tint = buttonContent, modifier = Modifier.size(32.dp))
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(label, color = if (chunky) buttonContent else Color(0xFFC8A882), fontSize = 11.sp, letterSpacing = 1.sp, maxLines = 1, softWrap = false)
                }
            }
        }
    }
    Spacer(Modifier.height(8.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TextButton(onClick = { vm.player.toggleShuffle() }) {
            Text(
                "Shuffle: ${if (state.shuffle) "On" else "Off"}",
                color = if (state.shuffle) p.accent else p.muted, fontSize = 13.sp
            )
        }
        TextButton(onClick = { vm.player.cycleRepeat() }) {
            Text(
                "Repeat: ${when (state.repeat) {
                    Player.REPEAT_MODE_ALL -> "All"
                    Player.REPEAT_MODE_ONE -> "One"
                    else -> "Off"
                }}",
                color = if (state.repeat != Player.REPEAT_MODE_OFF) p.accent else p.muted, fontSize = 13.sp
            )
        }
    }
}

/**
 * TVA action buttons: Like / More like this / Add artwork. Monitor: wide
 * warm-brown pills with icon above the label (mockup). TemPad: chunky
 * olive squares with a raised highlight strip, matching its transport row.
 * v2.2 also guarantees full height: the player is one scrolling LazyColumn
 * now, so this row can never be clamped to thin strips as in v2.1.
 */
@Composable
private fun TvaActionRow(vm: AppViewModel, song: Song, chunky: Boolean, onAddArtwork: () -> Unit) {
    val p = LocalPalette.current
    val buttonBg = if (chunky) Color(0xFF5A6B4A) else Color(0xFF6B4A2A)
    val buttonContent = if (chunky) Color(0xFFFFB37A) else Color(0xFFF5E6C8)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        TvaActionButton(chunky, buttonBg, buttonContent, { vm.toggleStar(song) }, "Like") {
            Icon(
                if (song.isStarred) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                contentDescription = null, tint = p.accent, modifier = Modifier.size(if (chunky) 24.dp else 20.dp)
            )
        }
        TvaActionButton(chunky, buttonBg, buttonContent, { vm.player.moreLikeThis(song) }, "More like this") {
            Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = p.accent, modifier = Modifier.size(if (chunky) 24.dp else 20.dp))
        }
        TvaActionButton(chunky, buttonBg, buttonContent, onAddArtwork, "Add artwork") {
            Icon(Icons.Default.ImageSearch, contentDescription = null, tint = buttonContent, modifier = Modifier.size(if (chunky) 24.dp else 20.dp))
        }
    }
}

/** One TVA action button. Monitor: wide pill, icon above label. TemPad:
 * chunky square with a raised highlight strip. */
@Composable
private fun RowScope.TvaActionButton(
    chunky: Boolean,
    buttonBg: Color,
    buttonContent: Color,
    onClick: () -> Unit,
    label: String,
    icon: @Composable () -> Unit
) {
    if (chunky) {
        Box(
            modifier = Modifier
                .weight(1f)
                .aspectRatio(1f)
                .clip(RoundedCornerShape(16.dp))
                .background(buttonBg)
                .border(2.dp, Color(0xFF3A2E1E), RoundedCornerShape(16.dp))
                .clickable(onClick = onClick)
        ) {
            // Raised look: lighter strip across the top.
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(5.dp)
                    .background(Color.White.copy(alpha = 0.15f))
            )
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                icon()
                Spacer(Modifier.height(4.dp))
                Text(label, color = buttonContent, fontSize = 10.sp, fontFamily = FontFamily.Monospace, maxLines = 1, softWrap = false)
            }
        }
    } else {
        Box(
            modifier = Modifier
                .weight(1f)
                .height(56.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(buttonBg)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                icon()
                Text(label, color = buttonContent, fontSize = 11.sp, maxLines = 1, softWrap = false)
            }
        }
    }
}

// ---------- Artwork dialog: pick from device or search online ----------

@Composable
private fun ArtworkDialog(vm: AppViewModel, song: Song, onArtworkChanged: () -> Unit, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    var searching by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val albumId = song.albumId
        if (uri != null && albumId != null) {
            val map = vm.settings.customArtwork.toMutableMap()
            map[albumId] = uri.toString()
            vm.settings.customArtwork = map
            onArtworkChanged()
            vm.showMessage("Artwork updated for this album.")
            onDismiss()
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add artwork", color = p.text) },
        text = {
            Column {
                Text("${song.displayTitle} — ${song.displayArtist}", color = p.muted, fontSize = 14.sp)
                Spacer(Modifier.height(12.dp))
                Text("Pick an image from your device, or search online.", color = p.text, fontSize = 14.sp)
            }
        },
        confirmButton = {
            TextButton(onClick = { picker.launch("image/*") }) {
                Text("Pick from device", color = p.accent)
            }
        },
        dismissButton = {
            if (!vm.settings.searchMissingArtwork) {
                TextButton(onClick = onDismiss) { Text("Cancel", color = p.muted) }
            } else TextButton(onClick = {
                if (searching) return@TextButton
                searching = true
                scope.launch {
                    val url = vm.repo.searchArtwork(song.displayArtist, song.displayAlbum, song.musicBrainzId)
                    searching = false
                    if (url != null && song.albumId != null) {
                        val map = vm.settings.customArtwork.toMutableMap()
                        map[song.albumId] = url
                        vm.settings.customArtwork = map
                        onArtworkChanged()
                        vm.showMessage("Found artwork online.")
                        onDismiss()
                    } else {
                        val err = AppError(
                            "ART-006",
                            "Artwork search found no cover for this album. Try picking an image from your device.",
                            "${song.displayArtist} — ${song.displayAlbum}"
                        )
                        ErrorLog.log(err)
                        vm.showError(err)
                        onDismiss()
                    }
                }
            }) {
                Text(if (searching) "Searching…" else "Search online", color = p.accent)
            }
        },
        containerColor = p.surface
    )
}
