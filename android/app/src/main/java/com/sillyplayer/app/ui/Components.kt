package com.sillyplayer.app.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Celebration
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Nightlight
import androidx.compose.material.icons.filled.Spa
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.ui.graphics.Brush
import com.sillyplayer.app.data.SongSort
import kotlin.math.PI
import kotlin.random.Random
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.VolumeDown
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import kotlin.math.cos
import kotlin.math.sin
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.sillyplayer.app.data.Album
import com.sillyplayer.app.data.Mood
import com.sillyplayer.app.data.Playlist
import com.sillyplayer.app.data.Song

/** "1 album" / "5 albums" — count labels must not say "1 albums". */
fun countLabel(count: Int, singular: String): String =
    if (count == 1) "1 $singular" else "$count ${singular}s"

@Composable
fun CoverImage(
    url: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    /**
     * Hard cap on the decoded bitmap size in pixels. The server is already
     * asked for a small image for rows/cards, but custom artwork and
     * downloaded art are local files that ignore that — a full-size phone
     * photo decoded unbounded is tens of MB in one bitmap. Bounding the
     * decode here means no cover can ever blow up memory, whatever its
     * source. Rows 200, cards 400, player 800.
     */
    decodePx: Int = 256,
    /** Crossfade only for large art; in scrolling lists it churns bitmaps. */
    crossfade: Boolean = false
) {
    val context = LocalContext.current
    // Generated placeholder sits BEHIND the image: gradient (hue from
    // the album label) + initial letter, matching the web player and
    // the Android Auto placeholder bytes. While the image loads — or
    // when the song truly has no picture / the fetch fails — the user
    // sees deliberate-looking art, never a blank grey/black square.
    // The image, when it arrives, covers the placeholder.
    val label = contentDescription?.takeIf { it.isNotBlank() } ?: "♪"
    val hue = remember(label) {
        com.sillyplayer.app.playback.CoverArt.hueFor(label).toFloat()
    }
    val gradient = remember(hue) {
        Brush.linearGradient(
            listOf(
                Color.hsv(hue, 0.62f, 0.62f),
                Color.hsv((hue + 55f) % 360f, 0.62f, 0.40f)
            )
        )
    }
    Box(
        modifier = modifier.background(gradient),
        contentAlignment = Alignment.Center
    ) {
        Text(
            com.sillyplayer.app.playback.CoverArt.initialFor(label),
            color = Color.White.copy(alpha = 0.92f),
            fontSize = 22.sp,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
        )
        if (!url.isNullOrBlank()) {
            val request = remember(url, decodePx, crossfade) {
                ImageRequest.Builder(context)
                    .data(url)
                    .size(decodePx)
                    .crossfade(if (crossfade) 200 else 0)
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize().clip(RoundedCornerShape(8.dp))
            )
        }
    }
}

/** Download state for one song row: downloaded, in progress, or not started. */
data class DownloadUiState(
    val downloaded: Boolean,
    val downloading: Boolean,
    val progress: Float = 0f
)

@Composable
fun SongRow(
    song: Song,
    artworkUrl: String?,
    showFlacBadge: Boolean,
    onClick: () -> Unit,
    onLike: () -> Unit,
    onAddToPlaylist: () -> Unit,
    // v3.1: overflow menu actions; shown when non-null.
    onPlayNext: (() -> Unit)? = null,
    onAddToQueue: (() -> Unit)? = null,
    // v4.1: start Smart Radio from this song (overflow menu).
    onStartRadio: (() -> Unit)? = null,
    downloadState: DownloadUiState? = null,
    onDownload: (() -> Unit)? = null,
    onRemoveDownload: (() -> Unit)? = null,
    /** v3.9: extra small line under the artist (e.g. "added by the partner"
     *  in a shared playlist). */
    extraLine: String? = null
) {
    val p = LocalPalette.current
    // v3.3 car layout: taller rows, bigger art/text, 56dp icon targets —
    // glanceable and tappable on a head unit. Phone sizes unchanged.
    val car = LocalCarLayout.current
    val iconTarget = if (car) 56.dp else 48.dp
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = if (car) 12.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CoverImage(url = artworkUrl, contentDescription = song.displayAlbum, modifier = Modifier.size(if (car) 64.dp else 52.dp), decodePx = 200)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                song.displayTitle,
                color = p.text,
                fontSize = if (car) 17.sp else 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    song.displayArtist,
                    color = p.muted,
                    fontSize = if (car) 14.sp else 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (song.isRadio) {
                    Text(" LIVE", color = Color(0xFFE63B2E), fontSize = 11.sp)
                } else if (showFlacBadge && song.isFlac) {
                    Text(
                        " FLAC",
                        color = p.accent,
                        fontSize = 11.sp
                    )
                }
            }
            if (extraLine != null) {
                Text(
                    extraLine,
                    color = p.accent,
                    fontSize = if (car) 13.sp else 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (!song.isRadio) IconButton(onClick = onLike, modifier = Modifier.size(iconTarget)) {
            Icon(
                if (song.isStarred) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                contentDescription = "Like",
                tint = if (song.isStarred) p.accent else p.muted
            )
        }
        // v3.1: overflow menu (Play next / Add to queue / Add to
        // playlist) replaces the old lone + button, themed like the
        // sort menu.
        var menuOpen by remember { mutableStateOf(false) }
        Box {
            IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(iconTarget)) {
                Icon(Icons.Default.MoreVert, contentDescription = "More options", tint = p.muted)
            }
            DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
                containerColor = p.surface
            ) {
                if (onPlayNext != null) {
                    DropdownMenuItem(
                        text = { Text("Play next", color = p.text, fontSize = 14.sp) },
                        leadingIcon = {
                            Icon(Icons.Default.SkipNext, contentDescription = null, tint = p.accent, modifier = Modifier.size(18.dp))
                        },
                        onClick = { menuOpen = false; onPlayNext() }
                    )
                }
                if (onAddToQueue != null) {
                    DropdownMenuItem(
                        text = { Text("Add to queue", color = p.text, fontSize = 14.sp) },
                        leadingIcon = {
                            Icon(Icons.Default.QueueMusic, contentDescription = null, tint = p.accent, modifier = Modifier.size(18.dp))
                        },
                        onClick = { menuOpen = false; onAddToQueue() }
                    )
                }
                if (onStartRadio != null && !song.isRadio) {
                    DropdownMenuItem(
                        text = { Text("Start Smart Radio", color = p.text, fontSize = 14.sp) },
                        leadingIcon = {
                            Icon(Icons.Default.Radio, contentDescription = null, tint = p.accent, modifier = Modifier.size(18.dp))
                        },
                        onClick = { menuOpen = false; onStartRadio() }
                    )
                }
                DropdownMenuItem(
                    text = { Text("Add to playlist", color = p.text, fontSize = 14.sp) },
                    leadingIcon = {
                        Icon(Icons.Default.PlaylistAdd, contentDescription = null, tint = p.accent, modifier = Modifier.size(18.dp))
                    },
                    onClick = { menuOpen = false; onAddToPlaylist() }
                )
            }
        }
        if (!song.isRadio && onDownload != null && downloadState != null) {
            when {
                downloadState.downloaded -> IconButton(onClick = { onRemoveDownload?.invoke() }, modifier = Modifier.size(iconTarget)) {
                    Icon(Icons.Default.DownloadDone, contentDescription = "Downloaded — tap to remove", tint = p.accent)
                }
                downloadState.downloading -> Box(
                    modifier = Modifier.size(48.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        progress = { downloadState.progress.coerceIn(0f, 1f) },
                        color = p.accent,
                        modifier = Modifier.size(22.dp)
                    )
                }
                else -> IconButton(onClick = onDownload, modifier = Modifier.size(iconTarget)) {
                    Icon(Icons.Default.Download, contentDescription = "Download", tint = p.muted)
                }
            }
        }
    }
}

@Composable
fun AlbumCard(album: Album, artworkUrl: String?, cardWidth: Dp = 150.dp, onClick: () -> Unit) {
    val p = LocalPalette.current
    val car = LocalCarLayout.current
    Column(
        modifier = Modifier
            .width(cardWidth)
            .clickable(onClick = onClick)
    ) {
        CoverImage(url = artworkUrl, contentDescription = album.name, modifier = Modifier.size(cardWidth), decodePx = 400)
        Spacer(Modifier.height(6.dp))
        Text(
            album.name ?: "Unknown album",
            color = p.text,
            fontSize = if (car) 16.sp else 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            album.artist ?: "",
            color = p.muted,
            fontSize = if (car) 13.sp else 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun PlaylistCard(pl: Playlist, artworkUrl: String?, cardWidth: Dp = 150.dp, onClick: () -> Unit) {
    val p = LocalPalette.current
    val car = LocalCarLayout.current
    Column(
        modifier = Modifier
            .width(cardWidth)
            .clickable(onClick = onClick)
    ) {
        CoverImage(url = artworkUrl, contentDescription = pl.displayName, modifier = Modifier.size(cardWidth), decodePx = 400)
        Spacer(Modifier.height(6.dp))
        Text(
            pl.displayName,
            color = p.text,
            fontSize = if (car) 16.sp else 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            countLabel(pl.songCount ?: 0, "song"),
            color = p.muted,
            fontSize = if (car) 13.sp else 12.sp
        )
    }
}

/**
 * The mini-player "song bar" (v2.7): every theme gets its own living
 * bar — gradient, animated motifs and a themed progress line drawn by
 * [drawMiniBarDecor] behind the art/title/buttons. the owner loved the
 * Frutiger glass bar and the Ocean bar and asked for the same treatment
 * everywhere, animations included. Behaviour is unchanged: tap opens
 * the player, pause/next work as before.
 */
@Composable
fun MiniPlayer(
    song: Song?,
    artworkUrl: String?,
    isPlaying: Boolean,
    themeId: com.sillyplayer.app.data.AppThemeId,
    progress: Float,
    onClick: () -> Unit,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    // v3.2: false while a Listen Together guest (host controls playback);
    // buttons dim and taps explain via PlayerManager's guest lock.
    controlsEnabled: Boolean = true,
    // v3.8: slim volume row under the title row. Slider/mute consume
    // their own gestures, so dragging volume never opens the player.
    volume: Float = 1f,
    muted: Boolean = false,
    onVolumeChange: (Float) -> Unit = {},
    onToggleMute: () -> Unit = {},
    // v4.1: sleep countdown / Smart Radio status under the artist.
    statusLine: String? = null
) {
    if (song == null) return
    val p = LocalPalette.current
    // v3.3: wide car mini-player — bigger art, text and targets.
    val car = LocalCarLayout.current
    // v4.0: song-bar scenes calm down when paused.
    val time = rememberAnimatedSeconds(active = true, speed = if (isPlaying) 1f else 0.4f)
    // Smooth the 500 ms position ticks into a glide; keyed by song so a
    // new track snaps to the start instead of sliding backwards.
    val animatedProgress by androidx.compose.runtime.key(song.id) {
        androidx.compose.animation.core.animateFloatAsState(
            targetValue = progress.coerceIn(0f, 1f),
            animationSpec = androidx.compose.animation.core.tween(
                500, easing = androidx.compose.animation.core.LinearEasing
            ),
            label = "miniProgress"
        )
    }
    val shape = RoundedCornerShape(
        if (themeId == com.sillyplayer.app.data.AppThemeId.CLOUD) 26.dp else 20.dp
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .clip(shape)
            .clickable(onClick = onClick)
    ) {
        Canvas(Modifier.matchParentSize()) {
            drawMiniBarDecor(themeId, p, time.value, animatedProgress)
        }
        Column {
        Row(
            modifier = Modifier.padding(start = 10.dp, end = 6.dp, top = if (car) 12.dp else 9.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CoverImage(
                url = artworkUrl, contentDescription = song.displayAlbum,
                modifier = Modifier
                    .size(if (car) 56.dp else 44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .border(
                        1.5.dp, p.accent.copy(alpha = 0.65f), RoundedCornerShape(12.dp)
                    ),
                decodePx = 200
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(song.displayTitle, color = p.text, fontSize = if (car) 17.sp else 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (song.isRadio) "● LIVE · ${song.displayArtist}" else song.displayArtist,
                    color = if (song.isRadio) Color(0xFFE63B2E) else p.muted,
                    fontSize = if (car) 14.sp else 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                if (statusLine != null) {
                    Text(
                        statusLine, color = p.accent,
                        fontSize = if (car) 13.sp else 11.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
            }
            // Play/pause in an accent disc (chunky square on TVA, like
            // its hardware buttons).
            Box(
                modifier = Modifier
                    .size(if (car) 60.dp else 44.dp)
                    .clip(
                        if (themeId == com.sillyplayer.app.data.AppThemeId.TVA)
                            RoundedCornerShape(10.dp) else CircleShape
                    )
                    .background(if (controlsEnabled) p.accent else p.accent.copy(alpha = 0.45f))
                    .clickable(onClick = onToggle),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = if (isPlaying) "Pause" else "Play",
                    tint = p.onAccent
                )
            }
            IconButton(onClick = onNext, modifier = Modifier.size(if (car) 60.dp else 48.dp)) {
                Icon(
                    Icons.Default.SkipNext, contentDescription = "Next",
                    tint = if (controlsEnabled) p.text else p.muted,
                    modifier = Modifier.size(if (car) 34.dp else 24.dp)
                )
            }
        }
        VolumeControl(
            volume = volume,
            muted = muted,
            onVolumeChange = onVolumeChange,
            onToggleMute = onToggleMute,
            compact = !car,
            modifier = Modifier.padding(
                start = 6.dp, end = 12.dp,
                bottom = if (car) 8.dp else 4.dp
            )
        )
        }
    }
}

/**
 * v3.8 in-app volume: mute toggle + slider + percent, shared by the
 * full player, mini player and car layout (all read the same
 * PlaybackUiState, so they can never disagree). The level composes
 * with ReplayGain in PlayerManager (VolumeMath) and persists in
 * SettingsStore. [compact] is the mini player's slim row; [onDark]
 * is white-on-glass for the aquarium player.
 */
@Composable
fun VolumeControl(
    volume: Float,
    muted: Boolean,
    onVolumeChange: (Float) -> Unit,
    onToggleMute: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    onDark: Boolean = false
) {
    val p = LocalPalette.current
    val car = LocalCarLayout.current
    val iconTint = when {
        onDark -> Color.White
        muted || volume <= 0f -> p.muted
        else -> p.text
    }
    val shown = if (muted) 0f else volume
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onToggleMute,
            modifier = Modifier.size(if (car) 56.dp else if (compact) 36.dp else 44.dp)
        ) {
            Icon(
                when {
                    muted || volume <= 0f -> Icons.Default.VolumeOff
                    volume < 0.5f -> Icons.Default.VolumeDown
                    else -> Icons.Default.VolumeUp
                },
                contentDescription = if (muted) "Unmute" else "Mute",
                tint = iconTint,
                modifier = Modifier.size(if (car) 30.dp else if (compact) 20.dp else 24.dp)
            )
        }
        Slider(
            value = shown,
            onValueChange = onVolumeChange,
            valueRange = 0f..1f,
            modifier = Modifier.weight(1f),
            colors = SliderDefaults.colors(
                thumbColor = if (onDark) Color.White else p.accent,
                activeTrackColor = if (onDark) Color(0xFF5EEAD4) else p.accent,
                inactiveTrackColor = if (onDark) Color.White.copy(alpha = 0.35f)
                    else p.muted.copy(alpha = 0.35f)
            )
        )
        Text(
            "${(shown * 100).toInt()}%",
            color = if (onDark) Color.White else p.muted,
            fontSize = if (car) 15.sp else 12.sp,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.width(if (car) 52.dp else 40.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.End
        )
    }
}

@Composable
fun SectionHeader(title: String, onSeeAll: (() -> Unit)? = null, trailing: (@Composable () -> Unit)? = null) {
    val p = LocalPalette.current
    val car = LocalCarLayout.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = if (car) 10.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, color = p.text, fontSize = if (car) 21.sp else 18.sp, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        if (trailing != null) {
            trailing()
            Spacer(Modifier.width(8.dp))
        }
        if (onSeeAll != null) {
            Text(
                "See all",
                color = p.accent,
                fontSize = 13.sp,
                modifier = Modifier.clickable(onClick = onSeeAll)
            )
        }
    }
}

/**
 * Drawn retro clock emblem — the TVA identity motif (v2.2). Drawn entirely
 * in code (cream face, orange ring, tick marks, hands at ~10:08); no logo
 * artwork or images, so no copyrighted material is used.
 */
@Composable
fun TvaClockEmblem(modifier: Modifier = Modifier, diameter: Dp = 44.dp) {
    Canvas(modifier.then(Modifier.size(diameter))) {
        val r = size.minDimension / 2
        // Cream face.
        drawCircle(color = Color(0xFFF5E6C8), radius = r)
        // Orange ring.
        drawCircle(color = Color(0xFFFF9A3D), radius = r, style = Stroke(width = r * 0.14f))
        // Tick marks (longer at 12/3/6/9).
        for (i in 0 until 12) {
            val angle = (i * 30f - 90f) * (Math.PI / 180.0).toFloat()
            val outer = r * 0.82f
            val inner = r * (if (i % 3 == 0) 0.60f else 0.72f)
            drawLine(
                color = Color(0xFF3A2E1E),
                start = Offset(center.x + cos(angle) * inner, center.y + sin(angle) * inner),
                end = Offset(center.x + cos(angle) * outer, center.y + sin(angle) * outer),
                strokeWidth = r * 0.06f
            )
        }
        // Hands at ~10:08.
        val hourAngle = ((10f + 8f / 60f) * 30f - 90f) * (Math.PI / 180.0).toFloat()
        val minAngle = (8f * 6f - 90f) * (Math.PI / 180.0).toFloat()
        drawLine(
            color = Color(0xFF3A2E1E), start = center,
            end = Offset(center.x + cos(hourAngle) * r * 0.45f, center.y + sin(hourAngle) * r * 0.45f),
            strokeWidth = r * 0.10f, cap = StrokeCap.Round
        )
        drawLine(
            color = Color(0xFF3A2E1E), start = center,
            end = Offset(center.x + cos(minAngle) * r * 0.68f, center.y + sin(minAngle) * r * 0.68f),
            strokeWidth = r * 0.08f, cap = StrokeCap.Round
        )
        drawCircle(color = Color(0xFFFF9A3D), radius = r * 0.08f)
    }
}

/**
 * Full-screen error block: stable code + plain message + Retry + Copy
 * details. Used by Home/Library error states so a server error never shows
 * as a bare message with no code (the v1 Library 502 screen).
 */
@Composable
fun ErrorBox(
    error: com.sillyplayer.app.data.AppError,
    serverHost: String?,
    onRetry: () -> Unit
) {
    val p = LocalPalette.current
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(16.dp)) {
        Text("Error code: ${error.code}", color = p.accent, fontSize = 15.sp)
        Spacer(Modifier.height(8.dp))
        Text(error.message, color = p.text, fontSize = 14.sp)
        if (!error.detail.isNullOrBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(error.detail, color = p.muted, fontSize = 12.sp)
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Button(
                onClick = onRetry,
                colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.onAccent),
                shape = RoundedCornerShape(20.dp)
            ) { Text("Retry") }
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = {
                clipboard.setText(AnnotatedString(error.copyText(serverHost)))
                copied = true
            }) { Text(if (copied) "Copied" else "Copy details", color = p.accent) }
        }
    }
}

/** Error dialog: stable code + plain message + Copy details (code, message, time, host only). */
@Composable
fun ErrorDialog(
    error: com.sillyplayer.app.data.AppError,
    serverHost: String?,
    onDismiss: () -> Unit,
    onCopied: () -> Unit = {}
) {
    val p = LocalPalette.current
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Something went wrong", color = p.text) },
        text = {
            Column {
                Text("Error code: ${error.code}", color = p.accent, fontSize = 15.sp)
                Spacer(Modifier.height(8.dp))
                Text(error.message, color = p.text, fontSize = 14.sp)
                if (!error.detail.isNullOrBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(error.detail, color = p.muted, fontSize = 12.sp)
                }
                Spacer(Modifier.height(8.dp))
                Text(error.timeText, color = p.muted, fontSize = 12.sp)
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = {
                clipboard.setText(androidx.compose.ui.text.AnnotatedString(error.copyText(serverHost)))
                onCopied()
                onDismiss()
            }) {
                Text("Copy details", color = p.accent)
            }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) {
                Text("Dismiss", color = p.muted)
            }
        },
        containerColor = p.surface
    )
}

// ---------- v2.7 reorganize: sort + randomize ----------

/** Orders a list by [sort]. [randomSeed] makes RANDOM stable across
 *  recompositions — the list only reshuffles when the seed changes
 *  (each Randomize tap), never on its own. */
fun <T> List<T>.sortedFor(sort: SongSort, randomSeed: Long, songOf: (T) -> com.sillyplayer.app.data.Song): List<T> =
    when (sort) {
        SongSort.DEFAULT -> this
        SongSort.TITLE_ASC -> sortedBy { songOf(it).displayTitle.lowercase() }
        SongSort.TITLE_DESC -> sortedByDescending { songOf(it).displayTitle.lowercase() }
        SongSort.ARTIST -> sortedWith(
            compareBy({ songOf(it).artist?.lowercase() ?: "" }, { songOf(it).displayTitle.lowercase() })
        )
        SongSort.ALBUM -> sortedWith(
            compareBy(
                { songOf(it).album?.lowercase() ?: "" },
                { songOf(it).discNumber ?: 1 },
                { songOf(it).track ?: 0 },
                { songOf(it).displayTitle.lowercase() }
            )
        )
        SongSort.DURATION_ASC -> sortedBy { songOf(it).duration ?: 0 }
        SongSort.DURATION_DESC -> sortedByDescending { songOf(it).duration ?: 0 }
        SongSort.RANDOM -> shuffled(Random(randomSeed))
    }

fun List<com.sillyplayer.app.data.Song>.sortedFor(sort: SongSort, randomSeed: Long) =
    sortedFor(sort, randomSeed) { it }

fun songSortLabel(sort: SongSort): String = when (sort) {
    SongSort.DEFAULT -> "Default order"
    SongSort.TITLE_ASC -> "Title A-Z"
    SongSort.TITLE_DESC -> "Title Z-A"
    SongSort.ARTIST -> "Artist A-Z"
    SongSort.ALBUM -> "Album A-Z"
    SongSort.DURATION_ASC -> "Shortest first"
    SongSort.DURATION_DESC -> "Longest first"
    SongSort.RANDOM -> "Random order"
}

/** Sort control row for song lists: current order chip (opens the menu)
 *  plus a one-tap Randomize button that shuffles the list itself.
 *  Themed from the active palette like everything else. */
@Composable
fun SortBar(
    sort: SongSort,
    onSortChange: (SongSort) -> Unit,
    onRandomize: () -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalPalette.current
    val car = LocalCarLayout.current
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(p.card)
                    .border(1.dp, p.accent.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                    .clickable { menuOpen = true }
                    .padding(horizontal = 14.dp, vertical = if (car) 13.dp else 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Sort, contentDescription = "Sort", tint = p.accent, modifier = Modifier.size(if (car) 20.dp else 17.dp))
                Spacer(Modifier.width(6.dp))
                Text(songSortLabel(sort), color = p.text, fontSize = if (car) 15.sp else 13.sp)
            }
            DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
                containerColor = p.surface
            ) {
                SongSort.entries.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(songSortLabel(option), color = p.text, fontSize = 14.sp) },
                        leadingIcon = {
                            if (option == sort) {
                                Icon(Icons.Default.Check, contentDescription = null, tint = p.accent, modifier = Modifier.size(18.dp))
                            } else {
                                Spacer(Modifier.size(18.dp))
                            }
                        },
                        onClick = {
                            menuOpen = false
                            if (option == SongSort.RANDOM) onRandomize() else onSortChange(option)
                        }
                    )
                }
            }
        }
        Spacer(Modifier.weight(1f))
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(p.accent)
                .clickable { onRandomize() }
                .padding(horizontal = 14.dp, vertical = if (car) 13.dp else 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.Shuffle, contentDescription = null, tint = p.onAccent, modifier = Modifier.size(if (car) 20.dp else 17.dp))
            Spacer(Modifier.width(6.dp))
            Text("Randomize", color = p.onAccent, fontSize = if (car) 15.sp else 13.sp)
        }
    }
}

// ---------- v2.7 Surprise me ----------

/** Home discovery button: tap = random mix queue, hold = random album.
 *  Animated accent gradient with drifting orbs and twinkling sparkles so
 *  it carries whatever theme is active. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SurpriseMeCard(
    loading: Boolean,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalPalette.current
    val tState = rememberAnimatedSeconds(active = true)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(20.dp))
            .combinedClickable(onClick = onTap, onLongClick = onLongPress)
    ) {
        Canvas(Modifier.matchParentSize()) {
            val t = tState.value
            drawRect(
                Brush.horizontalGradient(
                    listOf(p.accent.copy(alpha = 0.92f), p.accent2.copy(alpha = 0.92f))
                )
            )
            // Drifting glow orbs.
            for (i in 0 until 5) {
                val fx = ((i * 0.23f + t * 0.012f * (1 + i % 3)) % 1.15f) - 0.07f
                val fy = 0.5f + 0.34f * sin(t * 0.7f + i * 1.7f)
                drawCircle(
                    Color.White.copy(alpha = 0.13f),
                    radius = size.height * (0.32f + 0.1f * (i % 3)),
                    center = Offset(size.width * fx, size.height * fy)
                )
            }
            // Twinkling four-point sparkles.
            for (i in 0 until 14) {
                val sx = size.width * ((i * 37 % 100) / 100f)
                val sy = size.height * ((i * 53 % 100) / 100f)
                val tw = 0.35f + 0.65f * (0.5f + 0.5f * sin(t * 2.2f + i * 2.39f))
                val r = size.height * 0.075f * tw
                val c = Color.White.copy(alpha = 0.55f * tw)
                val path = androidx.compose.ui.graphics.Path().apply {
                    moveTo(sx, sy - r)
                    quadraticBezierTo(sx, sy, sx + r, sy)
                    quadraticBezierTo(sx, sy, sx, sy + r)
                    quadraticBezierTo(sx, sy, sx - r, sy)
                    quadraticBezierTo(sx, sy, sx, sy - r)
                    close()
                }
                drawPath(path, c)
            }
            // A few orbiting dots around the icon end.
            val cx = size.height * 0.72f
            val cy = size.height * 0.5f
            for (i in 0 until 3) {
                val a = t * 1.4f + i * (2f * PI.toFloat() / 3f)
                drawCircle(
                    Color.White.copy(alpha = 0.8f),
                    radius = 2.6f,
                    center = Offset(cx + cos(a) * size.height * 0.34f, cy + sin(a) * size.height * 0.34f)
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(46.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.22f)),
                contentAlignment = Alignment.Center
            ) {
                if (loading) {
                    CircularProgressIndicator(color = p.onAccent, modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
                } else {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = p.onAccent, modifier = Modifier.size(26.dp))
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("Surprise me", color = p.onAccent, fontSize = 18.sp)
                Text(
                    if (loading) "Digging through your library..." else "Tap for a random mix - hold for a random album",
                    color = p.onAccent.copy(alpha = 0.85f), fontSize = 13.sp,
                    maxLines = 2,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )
            }
            // v3.1: breathing room so the shuffle icon doesn't crowd
            // the subtitle's first line.
            Spacer(Modifier.width(10.dp))
            Icon(Icons.Default.Shuffle, contentDescription = null, tint = p.onAccent.copy(alpha = 0.9f), modifier = Modifier.size(22.dp))
        }
    }
}

// ---------- v3.0 Moods ----------

private fun moodIcon(mood: Mood) = when (mood) {
    Mood.ENERGETIC -> Icons.Default.Bolt
    Mood.CALM -> Icons.Default.Spa
    Mood.HAPPY -> Icons.Default.WbSunny
    Mood.MELANCHOLY -> Icons.Default.Cloud
    Mood.FOCUS -> Icons.Default.CenterFocusStrong
    Mood.WORKOUT -> Icons.Default.FitnessCenter
    Mood.NIGHT_DRIVE -> Icons.Default.Nightlight
    Mood.PARTY -> Icons.Default.Celebration
}

/** Home mood tile: same gradient identity as the Android Auto tiles,
 *  with a slowly drifting glow (draw-phase only, RESUMED-gated clock).
 *  Tap plays a mood-matched queue. */
@Composable
fun MoodCard(
    mood: Mood,
    loading: Boolean,
    modifier: Modifier = Modifier,
    tileWidth: Dp = 132.dp,
    tileHeight: Dp = 128.dp,
    onTap: () -> Unit
) {
    val tState = rememberAnimatedSeconds(active = true)
    // v3.3: car tiles are bigger; text/icon scale with the tile so the
    // subtitle never clips (the v3.1 lesson) at any tile size.
    val big = tileWidth > 150.dp
    Box(
        modifier = modifier
            // v3.1: 104dp clipped the subtitle at the bottom edge
            // (padding 28 + icon 28 + spacer + two text lines > 104,
            // worse at larger font scales). 128dp fits with headroom.
            .size(width = tileWidth, height = tileHeight)
            .clip(RoundedCornerShape(20.dp))
            .clickable { onTap() }
    ) {
        Canvas(Modifier.matchParentSize()) {
            val t = tState.value
            drawRect(
                Brush.linearGradient(
                    listOf(Color(mood.colorA), Color(mood.colorB))
                )
            )
            // Drifting glow orbs, phase-offset per mood.
            val phase = mood.ordinal * 1.37f
            for (i in 0 until 3) {
                val fx = 0.2f + 0.3f * i + 0.05f * sin(t * 0.5f + phase + i * 2.1f)
                val fy = 0.3f + 0.25f * ((i + mood.ordinal) % 3) +
                    0.06f * cos(t * 0.4f + phase + i * 1.3f)
                drawCircle(
                    Color.White.copy(alpha = 0.14f),
                    radius = size.height * (0.30f + 0.08f * i),
                    center = Offset(size.width * fx, size.height * fy)
                )
            }
        }
        Column(
            modifier = Modifier.fillMaxWidth().padding(if (big) 18.dp else 14.dp)
        ) {
            if (loading) {
                CircularProgressIndicator(
                    color = Color.White,
                    modifier = Modifier.size(if (big) 36.dp else 28.dp),
                    strokeWidth = 3.dp
                )
            } else {
                Icon(
                    moodIcon(mood),
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(if (big) 36.dp else 28.dp)
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                mood.title, color = Color.White, fontSize = if (big) 21.sp else 17.sp,
                lineHeight = if (big) 24.sp else 20.sp, maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
            Text(
                mood.subtitle,
                color = Color.White.copy(alpha = 0.85f),
                fontSize = if (big) 14.sp else 12.sp,
                lineHeight = if (big) 17.sp else 15.sp,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
            )
        }
    }
}
