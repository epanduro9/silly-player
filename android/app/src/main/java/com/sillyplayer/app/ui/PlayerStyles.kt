package com.sillyplayer.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import com.sillyplayer.app.data.AppThemeId
import com.sillyplayer.app.data.Song
import com.sillyplayer.app.playback.DownloadState
import com.sillyplayer.app.playback.PlaybackUiState
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * v2.6 player styles, one per new theme, drawn in code from the owner's
 * approved mockups. All animation runs through rememberAnimatedSeconds:
 * RESUMED-only, draw-phase invalidation, ~30 fps cap.
 */

// ---------- Seek bars (themed + animated for every theme, v2.7) ----------

/**
 * A seek bar with scrub state: dragging moves the thumb locally and only
 * seeks on release. (The old Material Slider sought on every value change
 * — dozens of ExoPlayer seeks per drag.) The track/thumb drawing is
 * themed and animated per theme — the owner: "I also love for the line
 * where it shows the progress of the song to be animated and themed" —
 * see drawThemedSeek in ThemeDecor.kt. Touch mapping uses the same
 * 12 dp insets the drawing does, so the thumb sits under the finger.
 */
@Composable
fun ThemedSeekBar(
    positionMs: Long,
    durationMs: Long,
    themeId: AppThemeId,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 36.dp,
    isPlaying: Boolean = true
) {
    val p = LocalPalette.current
    val progress = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    var scrub by remember { mutableStateOf<Float?>(null) }
    // Clear the scrub value once playback position catches up to it, so the
    // thumb does not snap back to the pre-seek position for a tick.
    LaunchedEffect(progress) {
        val s = scrub
        if (s != null && abs(progress - s) < 0.03f) scrub = null
    }
    // If the seek never lands (error, stream stall), don't leave the thumb
    // pinned at the scrub position forever.
    LaunchedEffect(scrub) {
        if (scrub != null) {
            kotlinx.coroutines.delay(2000)
            scrub = null
        }
    }
    val shown = scrub ?: progress
    // v4.0: seek scenes calm down when paused (phase clock, no jump).
    val time = rememberAnimatedSeconds(active = true, speed = if (isPlaying) 1f else 0.35f)
    val density = androidx.compose.ui.platform.LocalDensity.current
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .pointerInput(durationMs) {
                val inset = with(density) { 12.dp.toPx() }
                fun frac(x: Float): Float =
                    ((x - inset) / (size.width - inset * 2)).coerceIn(0f, 1f)
                detectTapGestures { offset ->
                    val f = frac(offset.x)
                    scrub = f
                    onSeek((f * durationMs).toLong())
                }
            }
            .pointerInput(durationMs) {
                val inset = with(density) { 12.dp.toPx() }
                fun frac(x: Float): Float =
                    ((x - inset) / (size.width - inset * 2)).coerceIn(0f, 1f)
                detectDragGestures(
                    onDragStart = { offset -> scrub = frac(offset.x) },
                    onDragEnd = { scrub?.let { onSeek((it * durationMs).toLong()) } },
                    onDragCancel = { scrub = null },
                    onDrag = { change, _ ->
                        change.consume()
                        scrub = frac(change.position.x)
                    }
                )
            }
    ) {
        // Clip the seek scene to its strip (plus a small margin for
        // thumb glow/ears): an unclipped canvas let oversized seek
        // motifs paint over the artwork, title and controls (v4.2).
        val margin = 10.dp.toPx()
        clipRect(left = -margin, top = -margin,
            right = size.width + margin, bottom = size.height + margin) {
            drawThemedSeek(themeId, p, time.value, shown)
        }
    }
}

// ---------- Ocean: glowing bubble ring ----------

@Composable
fun OceanBubbleArt(artUrl: String?, song: Song, isPlaying: Boolean) {
    val time = rememberAnimatedSeconds(active = true, speed = if (isPlaying) 1f else 0.4f)
    Box(Modifier.size(320.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val t = time.value
            val c = center
            val ringR = size.minDimension * 0.40f
            // Outer glow.
            for (i in 3 downTo 1) {
                drawCircle(
                    Color(0xFF5EEAD4).copy(alpha = 0.05f + (3 - i) * 0.03f),
                    ringR + i * size.minDimension * 0.022f, c
                )
            }
            // Bubbles drifting up around the ring.
            for (i in 0 until 16) {
                val angle = hash01(i, 91) * PI.toFloat() * 2f
                val dist = ringR * (1.04f + hash01(i, 92) * 0.22f)
                val rise = ((t * (0.02f + hash01(i, 93) * 0.03f) + hash01(i, 94)) % 1f - 0.5f) * size.minDimension * 0.10f
                val pos = Offset(
                    c.x + cos(angle) * dist + sin(t * 1.5f + i) * 4f,
                    c.y + sin(angle) * dist - rise
                )
                drawBubble(pos, size.minDimension * (0.014f + hash01(i, 95) * 0.030f), alpha = 0.75f)
            }
            // The glowing ring itself.
            drawCircle(
                Brush.sweepGradient(
                    listOf(Color(0xFF5EEAD4), Color(0xFF38BDF8), Color(0xFFBFF7EC), Color(0xFF5EEAD4)),
                    center = c
                ),
                ringR, c, style = Stroke(width = size.minDimension * 0.035f)
            )
            drawCircle(Color.White.copy(alpha = 0.5f), ringR, c, style = Stroke(width = 1.5f))
        }
        CoverImage(
            url = artUrl,
            contentDescription = song.displayAlbum,
            modifier = Modifier.size(248.dp).clip(CircleShape),
            decodePx = 800,
            crossfade = true
        )
        // Glass highlight over the art.
        Canvas(Modifier.size(248.dp)) {
            drawArc(
                Color.White.copy(alpha = 0.35f),
                startAngle = 140f, sweepAngle = 70f, useCenter = false,
                topLeft = Offset(size.width * 0.06f, size.height * 0.06f),
                size = Size(size.width * 0.88f, size.height * 0.88f),
                style = Stroke(width = size.width * 0.035f, cap = StrokeCap.Round)
            )
        }
    }
}

// ---------- Snow: snow globe ----------

@Composable
fun SnowGlobeArt(artUrl: String?, song: Song, isPlaying: Boolean) {
    val time = rememberAnimatedSeconds(active = true, speed = if (isPlaying) 1f else 0.5f)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(300.dp), contentAlignment = Alignment.Center) {
            CoverImage(
                url = artUrl,
                contentDescription = song.displayAlbum,
                modifier = Modifier.size(252.dp).clip(CircleShape),
                decodePx = 800,
                crossfade = true
            )
            Canvas(Modifier.fillMaxSize()) {
                val t = time.value
                val c = center
                val domeR = size.minDimension * 0.47f
                // Snow falling inside the globe, clipped to the dome.
                val dome = Path().apply {
                    addOval(androidx.compose.ui.geometry.Rect(c.x - domeR, c.y - domeR, c.x + domeR, c.y + domeR))
                }
                clipPath(dome) {
                    drawCircle(Color(0xFFDCECF8).copy(alpha = 0.18f), domeR, c)
                    // Aurora ribbons inside the dome (v2.7, matching the
                    // upgraded Snow backdrop).
                    val auroraColors = listOf(Color(0xFF3FE8B0), Color(0xFF4FD8E8), Color(0xFFB79CED))
                    for (band in auroraColors.indices) {
                        val baseY = c.y - domeR * (0.78f - band * 0.16f)
                        val path = Path().apply {
                            var x = c.x - domeR
                            moveTo(x, baseY + sin(t * 0.4f + band * 2.1f) * domeR * 0.05f)
                            while (x <= c.x + domeR) {
                                val u = (x - (c.x - domeR)) / (domeR * 2f)
                                lineTo(
                                    x,
                                    baseY + sin(u * PI.toFloat() * 1.6f + t * 0.4f + band * 2.1f) * domeR * 0.06f
                                )
                                x += domeR / 18f
                            }
                            x = c.x + domeR
                            while (x >= c.x - domeR) {
                                val u = (x - (c.x - domeR)) / (domeR * 2f)
                                lineTo(
                                    x,
                                    baseY + domeR * 0.20f +
                                        sin(u * PI.toFloat() * 1.6f + 0.7f + t * 0.4f + band * 2.1f) * domeR * 0.07f
                                )
                                x -= domeR / 18f
                            }
                            close()
                        }
                        drawPath(
                            path,
                            Brush.verticalGradient(
                                listOf(auroraColors[band].copy(alpha = 0.34f), auroraColors[band].copy(alpha = 0.02f)),
                                startY = baseY - domeR * 0.08f, endY = baseY + domeR * 0.28f
                            )
                        )
                    }
                    // Pine silhouettes at the back of the globe.
                    for (i in 0 until 5) {
                        val x = c.x + (i - 2) * domeR * 0.42f + (hash01(i, 411) - 0.5f) * domeR * 0.12f
                        drawPine(
                            x, c.y + domeR * 0.88f, domeR * (0.52f + hash01(i, 412) * 0.22f),
                            Color(0xFF35657F).copy(alpha = 0.55f), snowAlpha = 0.85f
                        )
                    }
                    for (i in 0 until 60) {
                        val xFrac = hash01(i, 101)
                        val speed = 0.03f + hash01(i, 102) * 0.06f
                        val yFrac = (t * speed + hash01(i, 103)) % 1f
                        val sway = sin(t * 1.4f + i * 1.9f) * size.width * 0.012f
                        drawCircle(
                            Color.White.copy(alpha = 0.65f + hash01(i, 104) * 0.35f),
                            1.6f + hash01(i, 105) * 3.4f,
                            Offset(c.x + (xFrac - 0.5f) * domeR * 2f + sway, c.y + (yFrac - 0.5f) * domeR * 2f)
                        )
                    }
                    // Snow pile at the bottom of the globe.
                    drawOval(
                        Color.White.copy(alpha = 0.9f),
                        topLeft = Offset(c.x - domeR * 0.85f, c.y + domeR * 0.62f),
                        size = Size(domeR * 1.7f, domeR * 0.55f)
                    )
                }
                // Glass dome rim + highlight.
                drawCircle(
                    Brush.sweepGradient(
                        listOf(Color.White, Color(0xFF9CC3E5), Color.White, Color(0xFF5B8DEF), Color.White),
                        center = c
                    ),
                    domeR, c, style = Stroke(width = size.minDimension * 0.028f)
                )
                drawArc(
                    Color.White.copy(alpha = 0.75f),
                    startAngle = 150f, sweepAngle = 65f, useCenter = false,
                    topLeft = Offset(c.x - domeR * 0.86f, c.y - domeR * 0.86f),
                    size = Size(domeR * 1.72f, domeR * 1.72f),
                    style = Stroke(width = size.minDimension * 0.030f, cap = StrokeCap.Round)
                )
                drawSnowflake(
                    Offset(c.x + domeR * 0.72f, c.y - domeR * 0.78f),
                    size.minDimension * 0.045f,
                    Color(0xFF9CC3E5).copy(alpha = 0.8f), strokeWidth = 2f
                )
            }
        }
        // Globe base.
        Canvas(Modifier.width(220.dp).height(46.dp)) {
            val base = Path().apply {
                moveTo(size.width * 0.10f, 0f)
                lineTo(size.width * 0.90f, 0f)
                quadraticBezierTo(size.width * 0.99f, size.height * 0.55f, size.width * 0.94f, size.height)
                lineTo(size.width * 0.06f, size.height)
                quadraticBezierTo(size.width * 0.01f, size.height * 0.55f, size.width * 0.10f, 0f)
                close()
            }
            drawPath(
                base,
                Brush.verticalGradient(
                    listOf(Color(0xFF9A6B42), Color(0xFF6B4630)),
                    startY = 0f, endY = size.height
                )
            )
            drawPath(base, Color.White.copy(alpha = 0.6f), style = Stroke(width = 1.5f))
            // Snow cap + a flake emblem on the base.
            drawOval(
                Color.White.copy(alpha = 0.95f),
                topLeft = Offset(size.width * 0.08f, -size.height * 0.16f),
                size = Size(size.width * 0.84f, size.height * 0.34f)
            )
            drawSnowflake(center, size.height * 0.30f, Color.White.copy(alpha = 0.9f), strokeWidth = 2f)
        }
    }
}

// ---------- Nature: leaf wreath ----------

@Composable
fun NatureWreathArt(artUrl: String?, song: Song) {
    Box(Modifier.size(330.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val c = center
            val ringR = size.minDimension * 0.385f
            // Vine ring.
            drawCircle(Color(0xFF6B8E4E), ringR, c, style = Stroke(width = 5f))
            drawCircle(Color(0xFF8BD17C).copy(alpha = 0.5f), ringR * 1.02f, c, style = Stroke(width = 2f))
            // Leaves all around, alternating greens and tilt.
            val greens = listOf(
                Color(0xFF7FB069), Color(0xFFA8C686), Color(0xFF5C9466),
                Color(0xFF8BD17C), Color(0xFF6A9A5B)
            )
            val leaves = 26
            for (i in 0 until leaves) {
                val angle = i * 360f / leaves
                val rad = angle * PI / 180.0
                val base = Offset(
                    c.x + cos(rad).toFloat() * ringR,
                    c.y + sin(rad).toFloat() * ringR
                )
                val len = size.minDimension * (0.105f + hash01(i, 111) * 0.045f)
                // Leaf points outward, tilted alternately like a wreath.
                drawLeaf(base, len, angleDeg = angle + 90f + if (i % 2 == 0) 26f else -26f, color = greens[i % greens.size])
            }
            // Berries.
            for (i in 0 until 10) {
                val angle = (i * 36f + 14f) * PI / 180.0
                val pos = Offset(
                    c.x + cos(angle).toFloat() * ringR * 1.03f,
                    c.y + sin(angle).toFloat() * ringR * 1.03f
                )
                drawCircle(Color(0xFFD93A4E), size.minDimension * 0.016f, pos)
                drawCircle(Color(0xFFF28B6B), size.minDimension * 0.010f, Offset(pos.x + 5f, pos.y + 4f))
            }
            // Fern sprigs at the bottom of the wreath.
            for (side in floatArrayOf(-1f, 1f)) {
                val base = Offset(c.x + side * ringR * 0.35f, c.y + ringR * 0.95f)
                for (j in 0 until 5) {
                    drawLeaf(
                        base, size.minDimension * (0.10f - j * 0.012f),
                        angleDeg = 180f + side * (18f + j * 16f),
                        color = Color(0xFF5C9466).copy(alpha = 0.9f)
                    )
                }
            }
        }
        CoverImage(
            url = artUrl,
            contentDescription = song.displayAlbum,
            modifier = Modifier.size(232.dp).clip(CircleShape)
                .border(5.dp, Color(0xFFF3E9CF), CircleShape),
            decodePx = 800,
            crossfade = true
        )
    }
}

// ---------- Cloud: art resting on a cloud ----------

@Composable
fun CloudRestArt(artUrl: String?, song: Song, isPlaying: Boolean) {
    val time = rememberAnimatedSeconds(active = true, speed = if (isPlaying) 1f else 0.5f)
    Box(Modifier.width(350.dp).height(330.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val t = time.value
            // Little rainbow, top right (mockup).
            val rainbowCenter = Offset(size.width * 0.80f, size.height * 0.30f)
            val rainbowColors = listOf(
                Color(0xFFF7B8D0), Color(0xFFFBD9A8), Color(0xFFF9F3B8),
                Color(0xFFB8E6C9), Color(0xFFA8D8F8), Color(0xFFD5C6F5)
            )
            for ((i, color) in rainbowColors.withIndex()) {
                val r = size.width * (0.150f - i * 0.016f)
                drawArc(
                    color.copy(alpha = 0.9f),
                    startAngle = 180f, sweepAngle = 180f, useCenter = false,
                    topLeft = Offset(rainbowCenter.x - r, rainbowCenter.y - r),
                    size = Size(r * 2, r * 2),
                    style = Stroke(width = size.width * 0.015f, cap = StrokeCap.Round)
                )
            }
            drawCloudBlob(Offset(rainbowCenter.x - size.width * 0.135f, rainbowCenter.y), size.width * 0.13f, Color.White)
            drawCloudBlob(Offset(rainbowCenter.x + size.width * 0.135f, rainbowCenter.y), size.width * 0.13f, Color.White)
            // Side clouds drifting.
            val drift = sin(t * 0.35f) * size.width * 0.012f
            drawCloudBlob(Offset(size.width * 0.14f + drift, size.height * 0.34f), size.width * 0.30f, Color.White.copy(alpha = 0.95f))
            drawCloudBlob(Offset(size.width * 0.90f - drift, size.height * 0.52f), size.width * 0.26f, Color.White.copy(alpha = 0.9f))
            // Sparkles.
            for (i in 0 until 6) {
                val tw = 0.35f + 0.65f * (0.5f + 0.5f * sin(t * 2.2f + i * 2.0f))
                drawSparkle(
                    Offset(hash01(i, 121) * size.width, hash01(i, 122) * size.height * 0.55f),
                    size.width * 0.018f,
                    Color.White.copy(alpha = 0.85f * tw)
                )
            }
        }
        // The art, sitting in the cloud.
        CoverImage(
            url = artUrl,
            contentDescription = song.displayAlbum,
            modifier = Modifier.size(212.dp).clip(RoundedCornerShape(28.dp))
                .border(3.dp, Color.White.copy(alpha = 0.85f), RoundedCornerShape(28.dp)),
            decodePx = 800,
            crossfade = true
        )
        // The big cloud it rests on, overlapping the art's bottom edge.
        Canvas(Modifier.fillMaxSize()) {
            val t = time.value
            val bob = sin(t * 0.8f) * size.height * 0.006f
            // Soft shadow under the cloud.
            drawOval(
                Color(0xFF7FB2E5).copy(alpha = 0.25f),
                topLeft = Offset(size.width * 0.16f, size.height * 0.86f + bob),
                size = Size(size.width * 0.68f, size.height * 0.07f)
            )
            drawCloudBlob(
                Offset(size.width * 0.5f, size.height * 0.76f + bob),
                size.width * 0.82f, Color.White
            )
            drawCloudBlob(
                Offset(size.width * 0.5f, size.height * 0.79f + bob),
                size.width * 0.82f, Color(0xFFF7B8D0).copy(alpha = 0.16f)
            )
        }
    }
}

// ---------- Galaxy: ringed planet ----------

@Composable
fun GalaxyPlanetArt(artUrl: String?, song: Song, isPlaying: Boolean) {
    val time = rememberAnimatedSeconds(active = true, speed = if (isPlaying) 1f else 0.45f)
    Box(Modifier.width(350.dp).height(330.dp), contentAlignment = Alignment.Center) {
        // Nebula glow + stars behind the planet.
        Canvas(Modifier.fillMaxSize()) {
            val t = time.value
            val nebula = listOf(Color(0xFFF27EA9), Color(0xFF8B5CF6), Color(0xFF4D8DFF))
            for (i in nebula.indices) {
                val c = Offset(
                    size.width * (0.24f + i * 0.26f) + sin(t * 0.22f + i * 2f) * size.width * 0.02f,
                    size.height * (0.34f + 0.18f * sin(t * 0.18f + i * 2.6f))
                )
                val r = size.width * 0.34f
                drawCircle(
                    Brush.radialGradient(
                        listOf(nebula[i].copy(alpha = 0.26f), nebula[i].copy(alpha = 0f)),
                        center = c, radius = r
                    ), r, c
                )
            }
            for (i in 0 until 44) {
                val tw = 0.3f + 0.7f * (0.5f + 0.5f * sin(t * (1f + hash01(i, 1101)) + i * 2.7f))
                drawCircle(
                    Color.White.copy(alpha = 0.85f * tw),
                    1.1f + hash01(i, 1102) * 1.7f,
                    Offset(hash01(i, 1103) * size.width, hash01(i, 1104) * size.height)
                )
            }
            for (i in 0 until 6) {
                val tw = 0.3f + 0.7f * (0.5f + 0.5f * sin(t * 1.9f + i * 2.2f))
                drawSparkle(
                    Offset(hash01(i, 1105) * size.width, hash01(i, 1106) * size.height * 0.8f),
                    size.width * 0.018f, Color(0xFFFFE9B8).copy(alpha = 0.9f * tw)
                )
            }
            // Back half of the gold ring (behind the planet).
            val c = center
            val ringW = size.width * 0.92f
            val ringH = size.height * 0.30f
            rotate(-16f, c) {
                drawArc(
                    Color(0xFFF2C879).copy(alpha = 0.55f),
                    startAngle = 180f, sweepAngle = 180f, useCenter = false,
                    topLeft = Offset(c.x - ringW / 2, c.y - ringH / 2),
                    size = Size(ringW, ringH),
                    style = Stroke(width = size.width * 0.020f)
                )
                drawArc(
                    Color(0xFFFFE9B8).copy(alpha = 0.40f),
                    startAngle = 180f, sweepAngle = 180f, useCenter = false,
                    topLeft = Offset(c.x - ringW * 0.44f, c.y - ringH * 0.44f),
                    size = Size(ringW * 0.88f, ringH * 0.88f),
                    style = Stroke(width = size.width * 0.010f)
                )
            }
        }
        // The planet: album art as a sphere with a lit limb.
        Box(contentAlignment = Alignment.Center) {
            CoverImage(
                url = artUrl,
                contentDescription = song.displayAlbum,
                modifier = Modifier.size(228.dp).clip(CircleShape),
                decodePx = 800,
                crossfade = true
            )
            Canvas(Modifier.size(228.dp)) {
                // Sphere shading: bright upper-left, deep shadow lower-right.
                drawCircle(
                    Brush.radialGradient(
                        listOf(
                            Color.White.copy(alpha = 0.20f),
                            Color.Transparent,
                            Color(0xFF14102E).copy(alpha = 0.55f)
                        ),
                        center = Offset(size.width * 0.32f, size.height * 0.30f),
                        radius = size.width * 0.85f
                    ), size.width / 2, center
                )
                // Gold rim light.
                drawArc(
                    Color(0xFFF2C879).copy(alpha = 0.8f),
                    startAngle = 130f, sweepAngle = 110f, useCenter = false,
                    topLeft = Offset(2f, 2f), size = Size(size.width - 4f, size.height - 4f),
                    style = Stroke(width = 3f, cap = StrokeCap.Round)
                )
            }
        }
        // Front half of the ring + orbiting moon, over the planet.
        Canvas(Modifier.fillMaxSize()) {
            val t = time.value
            val c = center
            val ringW = size.width * 0.92f
            val ringH = size.height * 0.30f
            rotate(-16f, c) {
                drawArc(
                    Brush.horizontalGradient(
                        listOf(Color(0xFFF2C879), Color(0xFFFFE9B8), Color(0xFFF2C879)),
                        startX = c.x - ringW / 2, endX = c.x + ringW / 2
                    ),
                    startAngle = 0f, sweepAngle = 180f, useCenter = false,
                    topLeft = Offset(c.x - ringW / 2, c.y - ringH / 2),
                    size = Size(ringW, ringH),
                    style = Stroke(width = size.width * 0.022f)
                )
                drawArc(
                    Color(0xFFFFE9B8).copy(alpha = 0.65f),
                    startAngle = 0f, sweepAngle = 180f, useCenter = false,
                    topLeft = Offset(c.x - ringW * 0.44f, c.y - ringH * 0.44f),
                    size = Size(ringW * 0.88f, ringH * 0.88f),
                    style = Stroke(width = size.width * 0.011f)
                )
                // Glints travelling along the ring.
                for (i in 0 until 3) {
                    val a = (t * 0.35f + i / 3f) % 1f * PI.toFloat()
                    val gx = c.x + cos(a.toDouble()).toFloat() * ringW / 2
                    val gy = c.y + sin(a.toDouble()).toFloat() * ringH / 2
                    val tw = 0.4f + 0.6f * (0.5f + 0.5f * sin(t * 3f + i * 2.4f))
                    drawSparkle(Offset(gx, gy), size.width * 0.020f * tw, Color(0xFFFFE9B8).copy(alpha = 0.95f * tw))
                }
            }
            // Little moon on its orbit, shrinking as it passes behind.
            val orbitA = t * 0.45f
            val mx = c.x + cos(orbitA.toDouble()).toFloat() * size.width * 0.44f
            val my = c.y + sin(orbitA.toDouble()).toFloat() * size.height * 0.30f - size.height * 0.10f
            val depth = 0.65f + 0.35f * sin(orbitA.toDouble()).toFloat()
            val mr = size.width * 0.030f * depth
            drawCircle(Color(0xFFE6DCFF).copy(alpha = 0.35f * depth), mr * 2.2f, Offset(mx, my))
            drawCircle(
                Brush.radialGradient(
                    listOf(Color.White, Color(0xFFB79CED)),
                    center = Offset(mx - mr * 0.35f, my - mr * 0.35f), radius = mr * 1.6f
                ), mr, Offset(mx, my)
            )
        }
    }
}

// ---------- Sakura: blossom frame ----------

@Composable
fun SakuraBlossomArt(artUrl: String?, song: Song, isPlaying: Boolean) {
    val time = rememberAnimatedSeconds(active = true, speed = if (isPlaying) 1f else 0.55f)
    Box(Modifier.width(350.dp).height(340.dp), contentAlignment = Alignment.Center) {
        // Soft shadow + the art.
        Box(
            Modifier.size(246.dp).offset(y = 6.dp)
                .background(Color(0xFFC44A68).copy(alpha = 0.18f), RoundedCornerShape(30.dp))
        )
        CoverImage(
            url = artUrl,
            contentDescription = song.displayAlbum,
            modifier = Modifier.size(246.dp).clip(RoundedCornerShape(30.dp))
                .border(3.dp, Color.White.copy(alpha = 0.9f), RoundedCornerShape(30.dp)),
            decodePx = 800,
            crossfade = true
        )
        // Branches framing the art + petals falling in front of it.
        Canvas(Modifier.fillMaxSize()) {
            val t = time.value
            drawBlossomBranch(Offset(-size.width * 0.03f, size.height * 0.02f), size.width * 0.58f, 16f, seed = 1201)
            drawBlossomBranch(Offset(size.width * 1.03f, size.height * 0.06f), size.width * 0.46f, 166f, seed = 1221)
            drawBlossomBranch(Offset(-size.width * 0.02f, size.height * 0.99f), size.width * 0.42f, -24f, seed = 1241, blossomScale = 0.9f)
            drawBlossomBranch(Offset(size.width * 1.02f, size.height * 0.98f), size.width * 0.50f, 204f, seed = 1261, blossomScale = 0.9f)
            // Petals swirling down in front of the art.
            for (i in 0 until 22) {
                val speed = 0.055f + hash01(i, 1281) * 0.05f
                val yFrac = (t * speed + hash01(i, 1282)) % 1f
                val sway = sin(t * (1f + hash01(i, 1283) * 0.8f) + i * 2.3f) * size.width * 0.035f
                drawPetal(
                    Offset(hash01(i, 1284) * size.width + sway, yFrac * size.height),
                    size.width * (0.026f + hash01(i, 1285) * 0.02f),
                    angleDeg = t * (34f + hash01(i, 1286) * 44f) * (if (i % 2 == 0) 1f else -1f) + i * 41f,
                    color = (if (i % 3 == 0) Color(0xFFF4A9C0) else Color(0xFFF8C9D8)).copy(alpha = 0.88f)
                )
            }
        }
    }
}

// ---------- Rainy Day: art behind rainy glass ----------

@Composable
fun RainyGlassArt(artUrl: String?, song: Song, isPlaying: Boolean) {
    val time = rememberAnimatedSeconds(active = true, speed = if (isPlaying) 1f else 0.6f)
    Box(Modifier.width(340.dp).height(330.dp), contentAlignment = Alignment.Center) {
        // Warm lamp glow behind the window.
        Canvas(Modifier.fillMaxSize()) {
            val t = time.value
            val flicker = 0.8f + 0.2f * sin(t * 1.3f) + 0.08f * sin(t * 4.7f)
            val c = Offset(size.width * 0.78f, size.height * 0.82f)
            drawCircle(
                Brush.radialGradient(
                    listOf(Color(0xFFF2B25C).copy(alpha = 0.38f * flicker), Color(0xFFF2B25C).copy(alpha = 0f)),
                    center = c, radius = size.width * 0.55f
                ), size.width * 0.55f, c
            )
        }
        Box(contentAlignment = Alignment.Center) {
            CoverImage(
                url = artUrl,
                contentDescription = song.displayAlbum,
                modifier = Modifier.size(262.dp).clip(RoundedCornerShape(26.dp)),
                decodePx = 800,
                crossfade = true
            )
            // The glass: fog, beads, running droplets, streaks — clipped
            // to the art's rounded corners.
            Canvas(Modifier.size(262.dp)) {
                val t = time.value
                val glass = Path().apply {
                    addRoundRect(
                        androidx.compose.ui.geometry.RoundRect(
                            androidx.compose.ui.geometry.Rect(0f, 0f, size.width, size.height),
                            androidx.compose.ui.geometry.CornerRadius(26.dp.toPx(), 26.dp.toPx())
                        )
                    )
                }
                clipPath(glass) {
                    // Dusk tint + condensation fog at the edges.
                    drawRect(Color(0xFF26313D).copy(alpha = 0.18f))
                    drawRect(
                        Brush.verticalGradient(
                            listOf(Color.White.copy(alpha = 0.10f), Color.Transparent, Color.White.copy(alpha = 0.16f)),
                            startY = 0f, endY = size.height
                        )
                    )
                    // Rain streaks sliding past outside.
                    for (i in 0 until 26) {
                        val speed = 0.6f + hash01(i, 1301) * 0.5f
                        val yFrac = (t * speed + hash01(i, 1302)) % 1f
                        val x = hash01(i, 1303) * size.width
                        val len = size.height * (0.05f + hash01(i, 1304) * 0.06f)
                        val y = yFrac * size.height
                        drawLine(
                            Color(0xFFCFE2F2).copy(alpha = 0.20f),
                            Offset(x, y), Offset(x - len * 0.16f, y + len), 1.4f, StrokeCap.Round
                        )
                    }
                    // Beaded droplets.
                    for (i in 0 until 46) {
                        drawDroplet(
                            Offset(hash01(i, 1311) * size.width, hash01(i, 1312) * size.height),
                            size.width * (0.008f + hash01(i, 1313) * 0.016f),
                            alpha = 0.5f + hash01(i, 1314) * 0.45f
                        )
                    }
                    // Droplets running down the glass with wet trails.
                    for (i in 0 until 6) {
                        val cycle = 0.06f + hash01(i, 1321) * 0.05f
                        val u = (t * cycle + hash01(i, 1322)) % 1f
                        val y = (u * u * 0.7f + u * 0.3f) * size.height
                        val x = hash01(i, 1323) * size.width + sin(u * 24f + i * 3f) * size.width * 0.005f
                        val r = size.width * (0.013f + hash01(i, 1324) * 0.009f)
                        for (k in 1..6) {
                            val ty = y - k * r * 2.6f
                            if (ty < 0f) break
                            drawDroplet(
                                Offset(x + sin(u * 24f - k + i * 3f) * size.width * 0.004f, ty),
                                r * (1f - k * 0.13f), alpha = 0.55f - k * 0.07f
                            )
                        }
                        drawDroplet(Offset(x, y), r, alpha = 0.95f)
                    }
                    // Amber lamp reflection, lower right.
                    val lamp = Offset(size.width * 0.82f, size.height * 0.86f)
                    drawCircle(
                        Brush.radialGradient(
                            listOf(Color(0xFFF2B25C).copy(alpha = 0.30f), Color(0xFFF2B25C).copy(alpha = 0f)),
                            center = lamp, radius = size.width * 0.42f
                        ), size.width * 0.42f, lamp
                    )
                }
                // Window frame.
                drawRoundRect(
                    Color(0xFF1C242E).copy(alpha = 0.85f),
                    topLeft = Offset(1.5f, 1.5f),
                    size = Size(size.width - 3f, size.height - 3f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(26.dp.toPx(), 26.dp.toPx()),
                    style = Stroke(width = 3f)
                )
                drawRoundRect(
                    Color.White.copy(alpha = 0.22f),
                    topLeft = Offset(5f, 5f),
                    size = Size(size.width - 10f, size.height - 10f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(23.dp.toPx(), 23.dp.toPx()),
                    style = Stroke(width = 1.2f)
                )
            }
        }
    }
}

// ---------- Vaporwave: neon ride into the city ----------

/**
 * v2.9: the scene is the player's full-bleed background — one
 * continuous neon ride behind the artwork, title and controls.
 * (v2.7/v2.8 drew it in a rounded-square card under the art; the owner:
 * "you see the square where the motorcycle was you can remove it...
 * its already on top of the moving background so theres no need for
 * that square".) Scene speed follows the playing state (slows right
 * down when paused, like the aquarium fish).
 */
@Composable
fun VaporwaveSceneBackground(isPlaying: Boolean, modifier: Modifier = Modifier) {
    val time = rememberAnimatedSeconds(active = true, speed = if (isPlaying) 1f else 0.22f)
    Canvas(modifier) {
        drawVaporwaveScene(time.value)
    }
}

/** Album art in its double neon frame, floating over the scene. */
@Composable
fun VaporwaveRideArt(artUrl: String?, song: Song, isPlaying: Boolean) {
    val time = rememberAnimatedSeconds(active = true, speed = if (isPlaying) 1f else 0.22f)
    Box(contentAlignment = Alignment.Center) {
        CoverImage(
            url = artUrl,
            contentDescription = song.displayAlbum,
            modifier = Modifier.size(196.dp).clip(RoundedCornerShape(14.dp)),
            decodePx = 800,
            crossfade = true
        )
        Canvas(Modifier.size(212.dp)) {
            val t = time.value
            val pulse = 0.75f + 0.25f * sin(t * 2.4f)
            drawRoundRect(
                Color(0xFFFF2E9A).copy(alpha = 0.35f * pulse),
                topLeft = Offset(2f, 2f), size = Size(size.width - 4f, size.height - 4f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(18.dp.toPx(), 18.dp.toPx()),
                style = Stroke(width = 7f)
            )
            drawRoundRect(
                Color(0xFFFF2E9A),
                topLeft = Offset(5f, 5f), size = Size(size.width - 10f, size.height - 10f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(16.dp.toPx(), 16.dp.toPx()),
                style = Stroke(width = 2.4f)
            )
            drawRoundRect(
                Color(0xFF00E5FF).copy(alpha = 0.9f),
                topLeft = Offset(10f, 10f), size = Size(size.width - 20f, size.height - 20f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(14.dp.toPx(), 14.dp.toPx()),
                style = Stroke(width = 1.6f)
            )
        }
    }
}

/**
 * The neon city ride scene, all a function of [t]. Composed for the
 * full player screen (v2.9): striped sun haloing the artwork up top,
 * skyline flanking it, grid highway filling the lower screen behind
 * the title/seek/controls, with a soft scrim so text stays readable
 * over the grid. Heights scale off width so the composition holds in
 * portrait and landscape.
 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawVaporwaveScene(t: Float) {
    val horizonY = size.height * 0.38f
    val cx = size.width / 2
    // Sky.
    drawRect(
        Brush.verticalGradient(
            colorStops = arrayOf(
                0f to Color(0xFF2A0A4A),
                0.34f to Color(0xFF8E2A7A),
                0.52f to Color(0xFF4A1160),
                1f to Color(0xFF16042B)
            ),
            startY = 0f, endY = size.height
        )
    )
    for (i in 0 until 42) {
        val tw = 0.3f + 0.7f * (0.5f + 0.5f * sin(t * (1f + hash01(i, 1401)) + i * 2.9f))
        drawCircle(
            Color.White.copy(alpha = 0.8f * tw),
            1.1f + hash01(i, 1402) * 1.4f,
            Offset(hash01(i, 1403) * size.width, hash01(i, 1404) * horizonY * 0.85f)
        )
    }
    // Striped sun haloing the artwork, sinking toward the horizon.
    drawStripedSun(Offset(cx, horizonY - size.width * 0.32f), size.width * 0.21f)
    // Skyline: towers both sides, gap in the middle for the highway.
    for (side in intArrayOf(-1, 1)) {
        var edge = cx + side * size.width * 0.055f
        for (i in 0 until 7) {
            val bw = size.width * (0.045f + hash01(i + side * 10, 1411) * 0.05f)
            val bh = size.width * (0.16f + hash01(i + side * 10, 1412) * 0.30f) *
                (0.55f + i * 0.11f)
            val x = if (side < 0) edge - bw else edge
            val top = horizonY - bh
            drawRect(Color(0xFF1B0533), topLeft = Offset(x, top), size = Size(bw, bh + 2f))
            // Neon edge facing the highway.
            val edgeX = if (side < 0) x + bw else x
            drawLine(
                (if (i % 2 == 0) Color(0xFF00E5FF) else Color(0xFFFF2E9A)).copy(alpha = 0.8f),
                Offset(edgeX, top), Offset(edgeX, horizonY), 1.8f
            )
            // Antenna + blinking beacon on the taller towers.
            if (bh > size.width * 0.34f) {
                val ax = x + bw / 2
                drawLine(Color(0xFF1B0533), Offset(ax, top), Offset(ax, top - size.width * 0.05f), 2.4f)
                val blink = if (sin(t * 2.6f + i * 1.9f + side) > 0.55f) 0.95f else 0.12f
                drawCircle(Color(0xFFFF2E9A).copy(alpha = blink), 2.6f, Offset(ax, top - size.width * 0.055f))
            }
            // Lit windows.
            val cols = (bw / 9.dp.toPx()).toInt().coerceIn(1, 5)
            val rows = (bh / 11.dp.toPx()).toInt().coerceIn(2, 16)
            for (colI in 0 until cols) {
                for (rowI in 0 until rows) {
                    val seed = (i + side * 10) * 100 + colI * 17 + rowI
                    if (hash01(seed, 1413) < 0.45f) continue
                    val flicker = if (hash01(seed, 1414) > 0.92f)
                        0.35f + 0.65f * (0.5f + 0.5f * sin(t * 5f + seed)) else 1f
                    val wc = when (seed % 3) {
                        0 -> Color(0xFF00E5FF)
                        1 -> Color(0xFFFFD9A0)
                        else -> Color(0xFFFF7AC2)
                    }
                    drawRect(
                        wc.copy(alpha = 0.85f * flicker),
                        topLeft = Offset(
                            x + 3.dp.toPx() + colI * (bw - 6.dp.toPx()) / cols.coerceAtLeast(1),
                            top + 5.dp.toPx() + rowI * (bh - 8.dp.toPx()) / rows.coerceAtLeast(1)
                        ),
                        size = Size(2.6.dp.toPx(), 3.4.dp.toPx())
                    )
                }
            }
            edge += side * (bw + size.width * 0.012f)
        }
    }
    // Grid highway scrolling toward the viewer.
    drawNeonGrid(
        horizonY = horizonY, t = t, speed = 0.85f,
        lineColor = Color(0xFF00E5FF), glowColor = Color(0xFFFF2E9A)
    )
    // Bright highway edge lines converging on the vanishing point.
    for (side in intArrayOf(-1, 1)) {
        drawLine(
            Color(0xFFFF2E9A).copy(alpha = 0.35f),
            Offset(cx + side * size.width * 0.012f, horizonY),
            Offset(cx + side * size.width * 0.44f, size.height),
            7f, StrokeCap.Round
        )
        drawLine(
            Color(0xFFFF2E9A),
            Offset(cx + side * size.width * 0.012f, horizonY),
            Offset(cx + side * size.width * 0.44f, size.height),
            2.6f, StrokeCap.Round
        )
    }
    // Readability scrim over the lower scene: title, seek bar and
    // controls sit on the grid now that the scene is full-bleed.
    // Drawn before the streaks/palms/trails so the motion still pops.
    drawRect(
        Brush.verticalGradient(
            colorStops = arrayOf(
                0f to Color.Transparent,
                0.40f to Color(0xFF16042B).copy(alpha = 0.38f),
                1f to Color(0xFF16042B).copy(alpha = 0.52f)
            ),
            startY = size.height * 0.24f, endY = size.height
        ),
        topLeft = Offset(0f, size.height * 0.24f),
        size = Size(size.width, size.height * 0.76f)
    )
    // Speed streaks rushing past at the edges.
    for (i in 0 until 10) {
        val u = (t * (0.9f + hash01(i, 1421) * 0.6f) + hash01(i, 1422)) % 1f
        val side = if (i % 2 == 0) -1f else 1f
        val y = horizonY + u * u * (size.height - horizonY)
        val x = cx + side * (size.width * 0.06f + u * size.width * 0.42f)
        val len = (6f + u * 30f).dp.toPx() * 0.45f
        drawLine(
            (if (i % 3 == 0) Color(0xFFFF2E9A) else Color(0xFF00E5FF)).copy(alpha = 0.55f * u),
            Offset(x, y), Offset(x + side * len * 0.35f, y + len), 2.2f, StrokeCap.Round
        )
    }
    // Chrome palms framing the road from the bottom corners.
    drawPalm(
        Offset(size.width * 0.012f, size.height * 1.01f), size.width * 0.55f,
        lean = 0.5f, color = Color(0xFF12031F), rim = Color(0xFF00E5FF).copy(alpha = 0.7f)
    )
    drawPalm(
        Offset(size.width * 0.988f, size.height * 1.01f), size.width * 0.55f,
        lean = -0.5f, color = Color(0xFF12031F), rim = Color(0xFFFF2E9A).copy(alpha = 0.7f)
    )
    // v2.8: motorcycle removed at the owner's request ("doesnt really look
    // like one... just remove that and keep the moving background").
    // The motion now comes from light rushing past the viewer.
    drawRoadLightTrails(t, horizonY)
}

/**
 * Motion without a vehicle (v2.8): long neon light trails streaming
 * along the highway lanes toward the viewer, plus streetlight glows
 * sweeping past at the road edges. Everything is a function of [t],
 * whose speed already follows the playing state.
 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawRoadLightTrails(
    t: Float, horizonY: Float
) {
    val cx = size.width / 2
    val roadH = size.height - horizonY
    val pink = Color(0xFFFF2E9A)
    val cyan = Color(0xFF00E5FF)
    // Lane light trails: dashes that accelerate toward the viewer
    // (u^2 perspective), stretching as they near.
    for (lane in -2..2) {
        if (lane == 0) continue
        val laneFrac = lane * 0.16f
        val color = if (lane < 0) cyan else pink
        for (i in 0 until 3) {
            val u = (t * 0.55f + i / 3f + (lane + 2) * 0.13f) % 1f
            val u2 = (u + 0.16f).coerceAtMost(1f)
            fun point(uu: Float): Offset {
                val p = uu * uu
                return Offset(
                    cx + laneFrac * size.width * (0.06f + p * 1.9f),
                    horizonY + p * roadH
                )
            }
            val a = point(u)
            val b = point(u2)
            drawLine(
                color.copy(alpha = 0.16f * u), a, b,
                (1f + u * 7f), StrokeCap.Round
            )
            drawLine(
                color.copy(alpha = 0.75f * u), a, b,
                (0.8f + u * 2.6f), StrokeCap.Round
            )
        }
    }
    // Streetlight glows sweeping past both edges.
    for (side in intArrayOf(-1, 1)) {
        for (i in 0 until 3) {
            val u = (t * 0.42f + i / 3f + if (side < 0) 0.17f else 0f) % 1f
            val p = u * u
            val x = cx + side * size.width * (0.07f + p * 0.46f)
            val y = horizonY + p * roadH * 0.96f
            val r = (2f + p * 15f).dp.toPx() * 0.55f
            val glow = if (side < 0) cyan else pink
            drawCircle(
                Brush.radialGradient(
                    listOf(glow.copy(alpha = 0.50f * u), glow.copy(alpha = 0f)),
                    center = Offset(x, y), radius = r * 2.6f
                ), r * 2.6f, Offset(x, y)
            )
            drawCircle(Color.White.copy(alpha = 0.85f * u), r * 0.32f, Offset(x, y))
        }
    }
}


// ---------- Frutiger Aero: the aquarium player (the owner: "be extra") ----------

private val AQUARIUM_FISH = listOf(
    // Clownfish, blue tang, yellow tang, silver, pink, teal, purple, orange.
    FishSpec(Color(0xFFFF8A3D), Color(0xFFFFE3C2), Color(0xFFFF8A3D), Color.White, 0.30f, 0.052f, 0.10f, 1.05f),
    FishSpec(Color(0xFF2E5BFF), Color(0xFF7FA8FF), Color(0xFFFFD93D), null, 0.18f, 0.042f, 0.55f, 1.15f),
    FishSpec(Color(0xFFFFD93D), Color(0xFFFFF3B0), Color(0xFFF5C542), null, 0.50f, 0.058f, 0.78f, 0.95f),
    FishSpec(Color(0xFFB8C9D9), Color(0xFFF2F7FC), Color(0xFF8FA8BC), null, 0.44f, 0.066f, 0.32f, 0.75f),
    FishSpec(Color(0xFFFF9EC7), Color(0xFFFFE0EE), Color(0xFFFF7FB2), Color.White, 0.60f, 0.048f, 0.90f, 0.85f),
    FishSpec(Color(0xFF1FC8B8), Color(0xFFB8F2EC), Color(0xFF14A396), null, 0.38f, 0.038f, 0.02f, 0.90f),
    FishSpec(Color(0xFF9B6BFF), Color(0xFFDECFFF), Color(0xFF7B4DE8), Color.White, 0.66f, 0.055f, 0.45f, 0.80f),
    FishSpec(Color(0xFFFF6B4A), Color(0xFFFFD9C2), Color(0xFFFF8A3D), null, 0.24f, 0.072f, 0.68f, 0.65f)
)

private val FOREGROUND_FISH = listOf(
    FishSpec(Color(0xFFFF8A3D), Color(0xFFFFE3C2), Color(0xFFFF8A3D), Color.White, 0.84f, 0.040f, 0.25f, 1.25f),
    FishSpec(Color(0xFF2E5BFF), Color(0xFF7FA8FF), Color(0xFFFFD93D), null, 0.12f, 0.034f, 0.80f, 1.05f)
)

/** The tank itself: water, light, plants, coral, sand, bubbles, fish.
 *  Fish swim left-to-right and wrap; everything is a function of [t]. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawAquariumScene(t: Float) {
    // Water.
    drawRect(
        Brush.verticalGradient(
            listOf(Color(0xFF4FC3E8), Color(0xFF1493C4), Color(0xFF0A6E9E), Color(0xFF075E86)),
            startY = 0f, endY = size.height
        )
    )
    // Sunlit surface shimmer.
    drawOval(
        Brush.radialGradient(
            listOf(Color(0xFFFFF3C2).copy(alpha = 0.55f), Color(0xFFFFF3C2).copy(alpha = 0f)),
            center = Offset(size.width * 0.62f, -size.height * 0.06f),
            radius = size.width * 0.55f
        ),
        topLeft = Offset(size.width * 0.07f, -size.height * 0.30f),
        size = Size(size.width * 1.1f, size.height * 0.48f)
    )
    // Light rays slanting down.
    for (i in 0 until 5) {
        val x0 = size.width * (0.10f + i * 0.20f) + sin(t * 0.3f + i) * size.width * 0.01f
        val ray = Path().apply {
            moveTo(x0, 0f)
            lineTo(x0 + size.width * 0.07f, 0f)
            lineTo(x0 - size.width * 0.10f, size.height * 0.85f)
            lineTo(x0 - size.width * 0.20f, size.height * 0.85f)
            close()
        }
        drawPath(ray, Color.White.copy(alpha = 0.07f + 0.03f * sin(t * 0.7f + i * 1.4f)))
    }
    // Distant plant silhouettes.
    for ((fx, seed) in listOf(0.06f to 3, 0.30f to 7, 0.55f to 11, 0.80f to 15, 0.96f to 19)) {
        drawSeaweed(size.width * fx, size.height, size.height * 0.30f, t * 0.7f, seed)
    }
    // Sand bed + pebbles.
    val sand = Path().apply {
        moveTo(0f, size.height)
        quadraticBezierTo(size.width * 0.25f, size.height * 0.93f, size.width * 0.5f, size.height * 0.96f)
        quadraticBezierTo(size.width * 0.75f, size.height * 0.99f, size.width, size.height * 0.945f)
        lineTo(size.width, size.height)
        close()
    }
    drawPath(sand, Color(0xFFE8D9A8).copy(alpha = 0.95f))
    for (i in 0 until 26) {
        drawOval(
            Color(0xFFC9B37E).copy(alpha = 0.7f),
            topLeft = Offset(hash01(i, 131) * size.width, size.height * (0.955f + hash01(i, 132) * 0.04f)),
            size = Size(size.width * 0.018f, size.height * 0.010f)
        )
    }
    // Foreground plants + coral.
    drawSeaweed(size.width * 0.10f, size.height * 0.995f, size.height * 0.25f, t, 23)
    drawSeaweed(size.width * 0.90f, size.height * 0.995f, size.height * 0.27f, t, 29)
    drawSeaweed(size.width * 0.68f, size.height * 0.99f, size.height * 0.18f, t, 31)
    drawCoral(Offset(size.width * 0.20f, size.height * 0.985f), size.height * 0.20f, Color(0xFFFF8FA3), seed = 5)
    drawCoral(Offset(size.width * 0.80f, size.height * 0.99f), size.height * 0.16f, Color(0xFFFFA26B), seed = 9)
    drawCoral(Offset(size.width * 0.45f, size.height * 0.995f), size.height * 0.12f, Color(0xFFC39BFF), seed = 13)
    // Bubble columns rising.
    for (i in 0 until 30) {
        val xFrac = hash01(i, 141)
        val speed = 0.05f + hash01(i, 142) * 0.09f
        val yFrac = 1f - ((t * speed + hash01(i, 143)) % 1f)
        val wobble = sin(t * 2.2f + i * 1.7f) * size.width * 0.006f
        drawBubble(
            Offset(xFrac * size.width + wobble, yFrac * size.height),
            size.minDimension * (0.008f + hash01(i, 144) * 0.018f),
            alpha = 0.65f
        )
    }
    // The fish: left to right, wrap around, gentle bobbing.
    val baseLen = size.minDimension * 0.20f
    for (spec in AQUARIUM_FISH) {
        val xFrac = ((t * spec.speed + spec.phase) % 1.30f) - 0.15f
        val bob = sin(t * 1.8f + spec.phase * 11f) * size.height * 0.012f
        drawFish(
            Offset(xFrac * size.width, spec.yFrac * size.height + bob),
            length = baseLen * spec.scale, spec = spec, t = t
        )
    }
    // A little silver school cruising together.
    for (i in 0 until 5) {
        val xFrac = ((t * 0.060f + 0.35f + i * 0.045f) % 1.30f) - 0.15f
        val yFrac = 0.40f + (i % 2) * 0.035f - i * 0.006f
        val bob = sin(t * 2.4f + i * 1.3f) * size.height * 0.008f
        drawFish(
            Offset(xFrac * size.width, yFrac * size.height + bob),
            length = baseLen * 0.42f,
            spec = FishSpec(Color(0xFFCFE3F2), Color.White, Color(0xFF9CC3E5), null, yFrac, 0.06f, i * 0.2f, 0.42f),
            t = t
        )
    }
}

/** Two bigger fish + bubbles in FRONT of the glass panels, for depth. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawAquariumForeground(t: Float) {
    val baseLen = size.minDimension * 0.20f
    for (spec in FOREGROUND_FISH) {
        val xFrac = ((t * spec.speed + spec.phase) % 1.35f) - 0.17f
        val bob = sin(t * 1.6f + spec.phase * 9f) * size.height * 0.014f
        drawFish(
            Offset(xFrac * size.width, spec.yFrac * size.height + bob),
            length = baseLen * spec.scale, spec = spec, t = t
        )
    }
    for (i in 0 until 10) {
        val xFrac = hash01(i, 151)
        val yFrac = 1f - ((t * (0.06f + hash01(i, 152) * 0.07f) + hash01(i, 153)) % 1f)
        drawBubble(
            Offset(xFrac * size.width, yFrac * size.height),
            size.minDimension * (0.014f + hash01(i, 154) * 0.022f),
            alpha = 0.8f
        )
    }
}

/** Album art inside a glass bubble with droplets on the rim. */
@Composable
private fun ArtBubble(artUrl: String?, song: Song, diameter: Dp) {
    Box(Modifier.size(diameter), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val c = center
            val r = size.minDimension * 0.48f
            drawCircle(Color.White.copy(alpha = 0.16f), r, c)
            drawCircle(
                Brush.sweepGradient(
                    listOf(Color.White, Color(0xFF9FE3F7), Color.White, Color(0xFF35D0F5), Color.White),
                    center = c
                ),
                r, c, style = Stroke(width = size.minDimension * 0.030f)
            )
            // Droplets sitting on the glass.
            for ((angle, dr) in listOf(210f to 0.055f, 320f to 0.040f, 40f to 0.048f, 130f to 0.034f)) {
                val rad = angle * PI / 180.0
                drawBubble(
                    Offset(c.x + cos(rad).toFloat() * r, c.y + sin(rad).toFloat() * r),
                    size.minDimension * dr, alpha = 0.9f
                )
            }
        }
        CoverImage(
            url = artUrl,
            contentDescription = song.displayAlbum,
            modifier = Modifier.size(diameter * 0.80f).clip(CircleShape),
            decodePx = 800,
            crossfade = true
        )
        Canvas(Modifier.size(diameter * 0.80f)) {
            drawArc(
                Color.White.copy(alpha = 0.45f),
                startAngle = 145f, sweepAngle = 60f, useCenter = false,
                topLeft = Offset(size.width * 0.05f, size.height * 0.05f),
                size = Size(size.width * 0.90f, size.height * 0.90f),
                style = Stroke(width = size.width * 0.04f, cap = StrokeCap.Round)
            )
        }
    }
}

/** Frosted-glass panel: translucent white gradient + bright rim. */
@Composable
private fun GlassPanel(
    modifier: Modifier = Modifier,
    verticalPadding: Dp = 12.dp,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .background(
                Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.30f), Color.White.copy(alpha = 0.12f))
                )
            )
            .border(1.dp, Color.White.copy(alpha = 0.55f), RoundedCornerShape(24.dp))
            .padding(horizontal = 18.dp, vertical = verticalPadding)
    ) { content() }
}

@Composable
private fun GlassIconButton(
    icon: ImageVector,
    description: String,
    size: Dp,
    onClick: () -> Unit,
    tint: Color = Color.White,
    filled: Boolean = false
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(
                if (filled) {
                    Brush.verticalGradient(listOf(Color(0xFF6FE3F7), Color(0xFF0A7FA8)))
                } else {
                    Brush.verticalGradient(
                        listOf(Color.White.copy(alpha = 0.32f), Color.White.copy(alpha = 0.14f))
                    )
                }
            )
            .border(1.dp, Color.White.copy(alpha = 0.6f), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = description, tint = tint, modifier = Modifier.size(size * 0.52f))
    }
}

@Composable
private fun GlassPill(label: String, icon: ImageVector?, active: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(Color.White.copy(alpha = if (active) 0.38f else 0.20f))
            .border(1.dp, Color.White.copy(alpha = 0.5f), RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(
                icon, contentDescription = null,
                tint = if (active) Color(0xFFFFD93D) else Color.White,
                modifier = Modifier.size(17.dp)
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(label, color = Color.White, fontSize = 13.sp, maxLines = 1, softWrap = false)
    }
}

private val aquariumTitleStyle = TextStyle(
    color = Color.White,
    shadow = Shadow(Color(0xFF04303A).copy(alpha = 0.55f), Offset(0f, 2f), blurRadius = 6f)
)

/**
 * The Frutiger Aero aquarium player. Portrait: tall tank, art bubble up
 * top, glass title panel, fish at different heights, plants along the
 * bottom, glass controls. Landscape: wide tank, art bubble on the left,
 * glass panel beside it, controls along the bottom. Rotating the phone
 * switches layouts (the activity handles orientation config changes, so
 * nothing restarts). Fish keep swimming while paused, just slower;
 * animation stops entirely when the app is backgrounded.
 */
@Composable
fun FrutigerAquariumPlayer(
    vm: AppViewModel,
    state: PlaybackUiState,
    song: Song,
    artUrl: String?,
    dlState: DownloadState,
    onAddArtwork: () -> Unit,
    onAddToPlaylist: (Song) -> Unit
) {
    val time = rememberAnimatedSeconds(active = true, speed = if (state.isPlaying) 1f else 0.35f)
    var queueOpen by remember { mutableStateOf(false) }
    val queue = state.queue
    val idx = state.queueIndex
    val upNext = if (idx >= 0 && idx + 1 < queue.size) queue.subList(idx + 1, queue.size) else emptyList()

    Column(Modifier.fillMaxSize().background(Color(0xFF075E86))) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val landscape = maxWidth > maxHeight
            // Captured here: inside Column/Row scopes maxWidth/maxHeight
            // would resolve to the wrong receiver.
            val tankWidth = maxWidth
            val tankHeight = maxHeight
            // Tank scene behind everything.
            Canvas(Modifier.fillMaxSize()) { drawAquariumScene(time.value) }

            if (landscape) {
                Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 10.dp)) {
                    Row(
                        Modifier.weight(1f).fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ArtBubble(artUrl, song, diameter = (tankHeight * 0.46f).coerceAtMost(200.dp))
                        Spacer(Modifier.width(18.dp))
                        Column(Modifier.weight(1f)) {
                            GlassPanel(Modifier.fillMaxWidth(), verticalPadding = 8.dp) {
                                Column {
                                    Text(
                                        "Now Playing", color = Color.White.copy(alpha = 0.85f),
                                        fontSize = 11.sp, letterSpacing = 2.sp
                                    )
                                    Text(
                                        song.displayTitle, style = aquariumTitleStyle,
                                        fontSize = 22.sp, fontWeight = FontWeight.Bold,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        "${song.displayArtist} • ${song.displayAlbum}",
                                        color = Color.White.copy(alpha = 0.9f), fontSize = 14.sp,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            AquariumActions(vm, song, onAddArtwork)
                        }
                    }
                    AquariumControls(vm, state, song, compact = true)
                }
            } else {
                Column(
                    Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Spacer(Modifier.height(6.dp))
                    ArtBubble(artUrl, song, diameter = (tankWidth * 0.62f).coerceAtMost(250.dp))
                    Spacer(Modifier.height(12.dp))
                    GlassPanel(Modifier.fillMaxWidth()) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                            Text(
                                song.displayTitle, style = aquariumTitleStyle,
                                fontSize = 24.sp, fontWeight = FontWeight.Bold,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                "${song.displayArtist} • ${song.displayAlbum}",
                                color = Color.White.copy(alpha = 0.9f), fontSize = 15.sp,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    AquariumActions(vm, song, onAddArtwork)
                    Spacer(Modifier.height(10.dp))
                    AquariumControls(vm, state, song, compact = false)
                }
            }
            // Foreground fish swim in front of the glass.
            Canvas(Modifier.fillMaxSize()) { drawAquariumForeground(time.value) }
        }

        // Up-next queue, collapsed by default so the tank gets the screen.
        // SongRow reads palette text colours, and the Frutiger palette is a
        // light theme (dark text) — unreadable on deep water. Give the
        // queue section a dark variant palette.
        val queuePalette = paletteFor(AppThemeId.FRUTIGER_AERO).copy(
            text = Color.White,
            muted = Color(0xFFBFE6F2),
            accent = Color(0xFF5EEAD4),
            card = Color(0xFF0A5E82)
        )
        CompositionLocalProvider(LocalPalette provides queuePalette) {
        Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF064A6B))
                .clickable { queueOpen = !queueOpen }
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                if (upNext.isEmpty()) "Up next — nothing queued"
                else "Up next • ${countLabel(upNext.size, "song")}",
                color = Color.White, fontSize = 14.sp, modifier = Modifier.weight(1f)
            )
            if (state.isPlaying) {
                Text("Playing", color = Color(0xFF5EEAD4), fontSize = 12.sp)
                Spacer(Modifier.width(8.dp))
            }
            Icon(
                if (queueOpen) Icons.Default.KeyboardArrowDown else Icons.Default.KeyboardArrowUp,
                contentDescription = if (queueOpen) "Hide queue" else "Show queue",
                tint = Color.White
            )
        }
        if (queueOpen && upNext.isNotEmpty()) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
                    .background(Color(0xFF064A6B))
            ) {
                itemsIndexed(
                    upNext,
                    key = { offset, q -> "${q.id}-${idx + 1 + offset}" }
                ) { offset, q ->
                    SongRow(
                        q, vm.repo.artworkUrlFor(q, 200), vm.settings.showFlacBadge,
                        onClick = { vm.player.playQueue(queue, idx + 1 + offset) },
                        onLike = { vm.toggleStar(q) },
                        onAddToPlaylist = { onAddToPlaylist(q) },
                        downloadState = vm.downloadStateFor(q, dlState),
                        onDownload = { vm.downloadSong(q) },
                        onRemoveDownload = { vm.removeDownload(q) }
                    )
                }
            }
        }
        }
        }
    }
}

@Composable
private fun AquariumActions(vm: AppViewModel, song: Song, onAddArtwork: () -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        modifier = Modifier.fillMaxWidth()
    ) {
        if (song.isRadio) {
            GlassPill("● LIVE radio", null, active = true) { }
        } else {
            GlassPill(
                "Like",
                if (song.isStarred) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                active = song.isStarred
            ) { vm.toggleStar(song) }
            GlassPill("More like this", null, active = false) { vm.player.moreLikeThis(song) }
            GlassPill("Add artwork", null, active = false) { onAddArtwork() }
        }
    }
}

@Composable
private fun AquariumControls(
    vm: AppViewModel,
    state: PlaybackUiState,
    song: Song,
    compact: Boolean
) {
    // v3.3: on the head unit the glass buttons grow to driving size.
    val car = LocalCarLayout.current
    val sideBtn = if (car) 56.dp else if (compact) 44.dp else 50.dp
    val skipBtn = if (car) 64.dp else if (compact) 50.dp else 58.dp
    val playBtn = if (car) 80.dp else if (compact) 54.dp else 74.dp
    GlassPanel(Modifier.fillMaxWidth(), verticalPadding = if (compact) 6.dp else 12.dp) {
        Column {
            if (song.isRadio) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
                ) {
                    Text(
                        "● LIVE · listening ${fmtTime(state.positionMs)}",
                        color = Color.White, fontSize = 14.sp
                    )
                }
            } else Row(verticalAlignment = Alignment.CenterVertically) {
                Text(fmtTime(state.positionMs), color = Color.White, fontSize = 12.sp)
                Spacer(Modifier.width(10.dp))
                ThemedSeekBar(
                    positionMs = state.positionMs,
                    durationMs = state.durationMs,
                    themeId = AppThemeId.FRUTIGER_AERO,
                    isPlaying = state.isPlaying,
                    onSeek = { vm.player.seekTo(it) },
                    modifier = Modifier.weight(1f),
                    height = if (compact) 28.dp else 36.dp
                )
                Spacer(Modifier.width(10.dp))
                Text(fmtTime(state.durationMs), color = Color.White, fontSize = 12.sp)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                GlassIconButton(
                    Icons.Default.Shuffle, "Shuffle", sideBtn,
                    onClick = { vm.player.toggleShuffle() },
                    tint = if (state.shuffle) Color(0xFFFFD93D) else Color.White
                )
                GlassIconButton(
                    Icons.Default.SkipPrevious, "Previous", skipBtn,
                    onClick = { vm.player.previous() }
                )
                GlassIconButton(
                    if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    if (state.isPlaying) "Pause" else "Play",
                    playBtn,
                    onClick = { vm.player.togglePlayPause() },
                    filled = true
                )
                GlassIconButton(
                    Icons.Default.SkipNext, "Next", skipBtn,
                    onClick = { vm.player.next() }
                )
                GlassIconButton(
                    if (state.repeat == Player.REPEAT_MODE_ONE) Icons.Default.RepeatOne else Icons.Default.Repeat,
                    "Repeat", sideBtn,
                    onClick = { vm.player.cycleRepeat() },
                    tint = if (state.repeat != Player.REPEAT_MODE_OFF) Color(0xFFFFD93D) else Color.White
                )
            }
            // v3.8: volume slider + mute on the glass panel.
            VolumeControl(
                volume = state.volume,
                muted = state.muted,
                onVolumeChange = { vm.player.setUserVolume(it) },
                onToggleMute = { vm.player.toggleMute() },
                compact = compact,
                onDark = true
            )
        }
    }
}

private fun fmtTime(ms: Long): String {
    val s = (ms / 1000).toInt()
    return "%d:%02d".format(s / 60, s % 60)
}

// ---------- v2.8 player styles ----------

/** Cozy Café: art with string lights above and a steaming cup beside it. */
@Composable
fun CafeCupArt(artUrl: String?, song: Song, isPlaying: Boolean) {
    val time = rememberAnimatedSeconds(active = true, speed = if (isPlaying) 1f else 0.55f)
    Box(Modifier.width(340.dp).height(330.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            drawStringLights(size.height * 0.01f, time.value, size.height * 0.05f, bulbs = 8, seed = 3001)
        }
        Box(contentAlignment = Alignment.Center) {
            CoverImage(
                url = artUrl, contentDescription = song.displayAlbum,
                modifier = Modifier.size(256.dp).clip(RoundedCornerShape(22.dp)),
                decodePx = 800, crossfade = true
            )
            Canvas(Modifier.size(272.dp)) {
                drawRoundRect(
                    Color(0xFF96602F).copy(alpha = 0.85f),
                    topLeft = Offset(2f, 2f), size = Size(size.width - 4f, size.height - 4f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(24.dp.toPx(), 24.dp.toPx()),
                    style = Stroke(width = 3f)
                )
            }
        }
        Canvas(Modifier.fillMaxSize()) {
            // Steaming cup overlapping the art's lower-right corner.
            drawCoffeeCup(
                Offset(size.width * 0.82f, size.height * 0.86f),
                size.width * 0.27f, time.value, steamAlpha = 1f
            )
            // Croissant-ish swirl, lower-left (simple golden spiral).
            val c = Offset(size.width * 0.13f, size.height * 0.90f)
            for (k in 3 downTo 1) {
                drawCircle(
                    if (k % 2 == 0) Color(0xFFD9A05B) else Color(0xFF96602F),
                    size.width * 0.016f * k, c
                )
            }
        }
    }
}

/** Pixel Arcade: chunky pixel frame, hopping generic hero, grass. */
@Composable
fun PixelFrameArt(artUrl: String?, song: Song, isPlaying: Boolean) {
    val time = rememberAnimatedSeconds(active = true, speed = if (isPlaying) 1f else 0.45f)
    Box(Modifier.width(340.dp).height(340.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val t = time.value
            val px = size.width * 0.016f
            // Twinkling pixel stars + popping hearts around the frame.
            for (i in 0 until 18) {
                if (sin(t * (1.4f + hash01(i, 3101) * 2f) + i * 2.9f) <= -0.25f) continue
                val c = Offset(hash01(i, 3102) * size.width, hash01(i, 3103) * size.height * 0.82f)
                val col = when (i % 4) {
                    0 -> Color(0xFFFFE14D); 1 -> Color(0xFF2EE6E6)
                    2 -> Color(0xFFFF4FA3); else -> Color.White
                }
                if (i % 4 == 0) drawPixelStar(c, px * 1.2f, col)
                else drawRect(col, topLeft = Offset(c.x - px / 2, c.y - px / 2), size = Size(px, px))
            }
            for (i in 0 until 4) {
                val cycle = (t * 0.24f + hash01(i, 3111)) % 1f
                if (cycle > 0.5f) continue
                val pop = sin(cycle / 0.5f * PI.toFloat())
                val side = if (i % 2 == 0) 0.07f else 0.93f
                drawPixelHeart(
                    Offset(size.width * side, size.height * (0.25f + hash01(i, 3112) * 0.45f)),
                    px * 1.7f * pop, Color(0xFFFF4FA3).copy(alpha = 0.95f * pop)
                )
            }
            drawPixelCloud(Offset(size.width * 0.14f, size.height * 0.09f), px * 1.5f, Color(0xFFBFE3FF))
            drawPixelCloud(Offset(size.width * 0.88f, size.height * 0.13f), px * 1.2f, Color(0xFFBFE3FF).copy(alpha = 0.85f))
        }
        Box(contentAlignment = Alignment.Center) {
            CoverImage(
                url = artUrl, contentDescription = song.displayAlbum,
                modifier = Modifier.size(238.dp).clip(RoundedCornerShape(4.dp)),
                decodePx = 800, crossfade = true
            )
            // Chunky stepped pixel border.
            Canvas(Modifier.size(266.dp)) {
                val px = 7.dp.toPx()
                val colors = listOf(Color(0xFFFF4FA3), Color(0xFF2EE6E6), Color(0xFFFFE14D), Color(0xFF8BD12E))
                var i = 0
                var x = 0f
                while (x < size.width) {
                    drawRect(colors[i % 4], topLeft = Offset(x, 0f), size = Size(px, px))
                    drawRect(colors[(i + 2) % 4], topLeft = Offset(x, size.height - px), size = Size(px, px))
                    x += px; i++
                }
                var y = px
                i = 0
                while (y < size.height - px) {
                    drawRect(colors[(i + 1) % 4], topLeft = Offset(0f, y), size = Size(px, px))
                    drawRect(colors[(i + 3) % 4], topLeft = Offset(size.width - px, y), size = Size(px, px))
                    y += px; i++
                }
            }
        }
        Canvas(Modifier.fillMaxSize()) {
            drawPixelGrass(0f, size.height * 0.99f, size.width, size.height * 0.055f, time.value)
            drawPixelHero(size.width * 0.16f, size.height * 0.985f, size.width * 0.021f, time.value)
        }
    }
}

/** V8 Engine: art inside the tachometer, pistons pumping, flames. */
@Composable
fun V8TachArt(artUrl: String?, song: Song, isPlaying: Boolean) {
    val time = rememberAnimatedSeconds(active = true, speed = if (isPlaying) 1f else 0.30f)
    Box(Modifier.width(340.dp).height(330.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val t = time.value
            // Engine block backdrop: dark panel + chrome bolts.
            drawRoundRect(
                Brush.verticalGradient(listOf(Color(0xFF2A2C33), Color(0xFF141519))),
                topLeft = Offset(size.width * 0.03f, size.height * 0.04f),
                size = Size(size.width * 0.94f, size.height * 0.88f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(18.dp.toPx(), 18.dp.toPx())
            )
            for (bx in listOf(0.07f, 0.93f)) for (by in listOf(0.09f, 0.87f)) {
                drawCircle(Color(0xFFE8ECF2), 4.dp.toPx(), Offset(size.width * bx, size.height * by))
                drawCircle(Color(0xFF6E7684), 4.dp.toPx(), Offset(size.width * bx, size.height * by), style = Stroke(width = 1.6.dp.toPx()))
            }
            // Pistons pumping either side.
            for (side in intArrayOf(-1, 1)) {
                val cx = size.width / 2 + side * size.width * 0.415f
                val pump = sin(t * 9f + if (side < 0) 0f else PI.toFloat()) * size.height * 0.035f
                val top = size.height * 0.30f + pump
                drawRoundRect(
                    Brush.horizontalGradient(listOf(Color(0xFF8A93A3), Color(0xFFE8ECF2), Color(0xFF8A93A3))),
                    topLeft = Offset(cx - size.width * 0.035f, top),
                    size = Size(size.width * 0.07f, size.height * 0.10f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(4.dp.toPx(), 4.dp.toPx())
                )
                drawLine(Color(0xFF6E7684), Offset(cx, top + size.height * 0.10f), Offset(cx, size.height * 0.72f), 5f, StrokeCap.Round)
                drawCircle(Color(0xFFE63B2E), 3.5.dp.toPx(), Offset(cx, top + size.height * 0.05f))
            }
            // Exhaust flames at the bottom corners.
            drawExhaustFlame(Offset(size.width * 0.05f, size.height * 0.90f), size.width * 0.24f, t, dir = 1f, seed = 7)
            drawExhaustFlame(Offset(size.width * 0.95f, size.height * 0.90f), size.width * 0.24f, t, dir = -1f, seed = 8)
        }
        // Art as the dial face center.
        CoverImage(
            url = artUrl, contentDescription = song.displayAlbum,
            modifier = Modifier.size(168.dp).clip(CircleShape),
            decodePx = 800, crossfade = true
        )
        Canvas(Modifier.size(300.dp)) {
            val t = time.value
            // Needle revs with the music: idle low, surging when playing.
            val rev = if (isPlaying)
                0.55f + 0.30f * (0.5f + 0.5f * sin(t * 1.9f)) + 0.08f * sin(t * 5.7f)
            else 0.12f + 0.03f * sin(t * 2.2f)
            drawTachDial(center, size.minDimension / 2, rev.coerceIn(0f, 1f), t)
            // Re-draw center cap over the art edge.
            drawCircle(Color(0xFF141519).copy(alpha = 0.0f), 1f, center)
        }
    }
}

/** Command Center: art on the mission screen, radar, EQ, real readouts. */
@Composable
fun CommandHudArt(artUrl: String?, song: Song, isPlaying: Boolean) {
    val time = rememberAnimatedSeconds(active = true, speed = if (isPlaying) 1f else 0.5f)
    Box(Modifier.width(340.dp).height(340.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val t = time.value
            // HUD panel.
            drawRoundRect(
                Color(0xFF0E1C24),
                topLeft = Offset(size.width * 0.02f, size.height * 0.02f),
                size = Size(size.width * 0.96f, size.height * 0.96f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(14.dp.toPx(), 14.dp.toPx())
            )
            drawRoundRect(
                Color(0xFF35D0F5).copy(alpha = 0.55f),
                topLeft = Offset(size.width * 0.02f, size.height * 0.02f),
                size = Size(size.width * 0.96f, size.height * 0.96f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(14.dp.toPx(), 14.dp.toPx()),
                style = Stroke(width = 1.8f)
            )
            // Corner brackets.
            val bl = size.width * 0.07f
            for ((cx, cy, dx, dy) in listOf(
                listOf(0.045f, 0.045f, 1f, 1f), listOf(0.955f, 0.045f, -1f, 1f),
                listOf(0.045f, 0.955f, 1f, -1f), listOf(0.955f, 0.955f, -1f, -1f)
            )) {
                val x = size.width * cx
                val y = size.height * cy
                drawLine(Color(0xFF3DDC84), Offset(x, y), Offset(x + dx * bl, y), 3f, StrokeCap.Round)
                drawLine(Color(0xFF3DDC84), Offset(x, y), Offset(x, y + dy * bl), 3f, StrokeCap.Round)
            }
            drawRadar(Offset(size.width * 0.845f, size.height * 0.175f), size.width * 0.115f, t)
            drawWaveform(size.width * 0.07f, size.height * 0.885f, size.width * 0.50f, size.height * 0.028f, t, Color(0xFF3DDC84))
            drawEqBars(size.width * 0.62f, size.height * 0.93f, size.width * 0.31f, size.height * 0.075f, t, bars = 12, seed = 3201)
            // Status lights.
            for (i in 0 until 4) {
                val on = sin(t * (1.2f + i * 0.6f) + i * 2.4f) > 0.1f
                val color = when (i % 3) {
                    0 -> Color(0xFF3DDC84); 1 -> Color(0xFF35D0F5); else -> Color(0xFFF2A93B)
                }
                drawCircle(color.copy(alpha = if (on) 0.95f else 0.18f), 3.4.dp.toPx(),
                    Offset(size.width * (0.075f + i * 0.045f), size.height * 0.075f))
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CoverImage(
                url = artUrl, contentDescription = song.displayAlbum,
                modifier = Modifier.size(196.dp).clip(RoundedCornerShape(10.dp))
                    .border(2.dp, Color(0xFF35D0F5).copy(alpha = 0.7f), RoundedCornerShape(10.dp)),
                decodePx = 800, crossfade = true
            )
            Spacer(Modifier.height(10.dp))
            // Real track readouts only — format/bitrate/year/genre from
            // the server tags; absent fields are simply not shown.
            val readouts = buildList {
                song.suffix?.let { add(it.uppercase()) }
                song.bitRate?.let { add("$it kbps") }
                song.year?.let { add(it.toString()) }
                song.genre?.let { add(it) }
            }
            if (readouts.isNotEmpty()) {
                Text(
                    readouts.joinToString("  ·  "),
                    color = Color(0xFF3DDC84), fontSize = 13.sp,
                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Aqua gel (EXTRA treatment): art in a glossy gel frame, dock shelf
 * with gel orbs below, tap the art for a ripple. Pinstripes and
 * brushed metal live in the backdrop/bar/seek.
 */
@Composable
fun AquaGelArt(artUrl: String?, song: Song, isPlaying: Boolean) {
    val time = rememberAnimatedSeconds(active = true, speed = if (isPlaying) 1f else 0.55f)
    var rippleStart by remember { mutableStateOf(-10f) }
    Box(
        Modifier.width(340.dp).height(340.dp)
            .clickable { rippleStart = time.value },
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(contentAlignment = Alignment.Center) {
                CoverImage(
                    url = artUrl, contentDescription = song.displayAlbum,
                    modifier = Modifier.size(232.dp).clip(RoundedCornerShape(26.dp)),
                    decodePx = 800, crossfade = true
                )
                Canvas(Modifier.size(252.dp)) {
                    val t = time.value
                    // Gel frame: thick glossy ring around the art.
                    drawRoundRect(
                        Brush.verticalGradient(
                            listOf(Color(0xFFBDEBFF), Color(0xFF35A8E8), Color(0xFF1479C9)),
                            startY = 0f, endY = size.height
                        ),
                        topLeft = Offset(3f, 3f), size = Size(size.width - 6f, size.height - 6f),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(30.dp.toPx(), 30.dp.toPx()),
                        style = Stroke(width = 13.dp.toPx())
                    )
                    // Gloss highlight along the top of the frame.
                    drawRoundRect(
                        Color.White.copy(alpha = 0.55f),
                        topLeft = Offset(10.dp.toPx(), 5.dp.toPx()),
                        size = Size(size.width - 20.dp.toPx(), 9.dp.toPx()),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(5.dp.toPx(), 5.dp.toPx())
                    )
                    // Bubbles rising inside the gel frame edges.
                    for (i in 0 until 10) {
                        val u = (t * (0.18f + hash01(i, 3301) * 0.14f) + hash01(i, 3302)) % 1f
                        val side = if (i % 2 == 0) 8.dp.toPx() else size.width - 8.dp.toPx()
                        drawCircle(
                            Color.White.copy(alpha = 0.45f * sin(u * PI.toFloat())),
                            (2f + hash01(i, 3303) * 2.5f).dp.toPx(),
                            Offset(side, size.height * (1f - u))
                        )
                    }
                    // Tap ripple rings expanding from the center.
                    val ru = (t - rippleStart) / 1.1f
                    if (ru in 0f..1f) {
                        for (k in 0 until 3) {
                            val u = (ru - k * 0.16f).coerceIn(0f, 1f)
                            if (u <= 0f) continue
                            drawCircle(
                                Color(0xFF35A8E8).copy(alpha = 0.55f * (1f - u)),
                                size.minDimension * 0.52f * u, center,
                                style = Stroke(width = 3.dp.toPx())
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            // Dock shelf with gel orbs.
            Canvas(Modifier.width(300.dp).height(52.dp)) {
                val t = time.value
                val shelfY = size.height * 0.62f
                // Dock slab with perspective-ish front face.
                drawBrushedMetal(Offset(size.width * 0.04f, shelfY), Size(size.width * 0.92f, size.height * 0.30f))
                drawRect(
                    Color.White.copy(alpha = 0.55f),
                    topLeft = Offset(size.width * 0.04f, shelfY),
                    size = Size(size.width * 0.92f, 2.5f)
                )
                for (k in 0 until 5) {
                    val cx = size.width * (0.16f + k * 0.17f)
                    val bob = sin(t * 1.9f + k * 1.7f) * 2.5.dp.toPx()
                    // Reflection on the dock.
                    drawOval(
                        Color(0xFF35A8E8).copy(alpha = 0.28f),
                        topLeft = Offset(cx - 13.dp.toPx(), shelfY + 3.dp.toPx()),
                        size = Size(26.dp.toPx(), 7.dp.toPx())
                    )
                    drawGelOrb(Offset(cx, shelfY - 14.dp.toPx() + bob), 15.dp.toPx(), t + k * 0.8f)
                }
            }
        }
    }
}

/** Metro: art as a big live tile, flipping tiles + EQ beside it. */
@Composable
fun MetroTilesArt(artUrl: String?, song: Song, isPlaying: Boolean) {
    val time = rememberAnimatedSeconds(active = true, speed = if (isPlaying) 1f else 0.5f)
    Box(Modifier.width(340.dp).height(330.dp), contentAlignment = Alignment.Center) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(contentAlignment = Alignment.Center) {
                CoverImage(
                    url = artUrl, contentDescription = song.displayAlbum,
                    modifier = Modifier.size(238.dp).clip(RoundedCornerShape(2.dp)),
                    decodePx = 800, crossfade = true
                )
                Canvas(Modifier.size(238.dp)) {
                    // Flat accent bar along the art tile's bottom.
                    drawRect(Color(0xFF00A8E8), topLeft = Offset(0f, size.height - 10.dp.toPx()), size = Size(size.width, 10.dp.toPx()))
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // Live tiles flipping in turn.
                val tileColors = listOf(Color(0xFFE83E8C), Color(0xFF8BD12E), Color(0xFFF2A93B))
                for (i in 0 until 3) {
                    Canvas(Modifier.size(74.dp)) {
                        val t = time.value
                        val cycle = (t * 0.18f + i * 0.33f) % 1f
                        val flip = if (cycle < 0.22f) abs(cos(cycle / 0.22f * PI.toFloat())) else 1f
                        val w = size.width * flip.coerceAtLeast(0.18f)
                        val x = (size.width - w) / 2
                        drawRect(tileColors[i], topLeft = Offset(x, 0f), size = Size(w, size.height))
                        if (flip > 0.45f) {
                            when (i) {
                                0 -> drawEqBars(x + w * 0.14f, size.height * 0.86f, w * 0.72f, size.height * 0.55f, t, bars = 5, seed = 3401)
                                1 -> drawPixelHeart(Offset(size.width / 2, size.height / 2), size.width * 0.055f, Color.White)
                                else -> drawSparkle(Offset(size.width / 2, size.height / 2), size.width * 0.26f, Color.White)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Aurora: art in a glass orb under flowing ribbons. */
@Composable
fun AuroraOrbArt(artUrl: String?, song: Song, isPlaying: Boolean) {
    val time = rememberAnimatedSeconds(active = true, speed = if (isPlaying) 1f else 0.55f)
    Box(Modifier.width(340.dp).height(330.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val t = time.value
            drawAuroraRibbons(t, topFrac = 0.02f, heightFrac = 0.62f)
            for (i in 0 until 30) {
                val tw = 0.3f + 0.7f * (0.5f + 0.5f * sin(t * 2.2f + i * 2.6f))
                drawCircle(
                    Color.White.copy(alpha = 0.85f * tw), 1.4f,
                    Offset(hash01(i, 3501) * size.width, hash01(i, 3502) * size.height * 0.9f)
                )
            }
        }
        Box(contentAlignment = Alignment.Center) {
            CoverImage(
                url = artUrl, contentDescription = song.displayAlbum,
                modifier = Modifier.size(216.dp).clip(CircleShape),
                decodePx = 800, crossfade = true
            )
            Canvas(Modifier.size(252.dp)) {
                val t = time.value
                val r = size.minDimension / 2
                // Glass orb shell: aurora-tinted rim + specular highlight.
                drawCircle(
                    Brush.linearGradient(
                        listOf(Color(0xFF3DDC9E), Color(0xFF35D0F5), Color(0xFF9B6BFF)),
                        start = Offset(center.x - r, center.y - r),
                        end = Offset(center.x + r, center.y + r)
                    ), r - 4.dp.toPx(), center, style = Stroke(width = 5.dp.toPx())
                )
                drawOval(
                    Brush.radialGradient(
                        listOf(Color.White.copy(alpha = 0.75f), Color.White.copy(alpha = 0f)),
                        center = Offset(center.x - r * 0.42f, center.y - r * 0.55f), radius = r * 0.55f
                    ),
                    topLeft = Offset(center.x - r * 0.85f, center.y - r * 0.92f),
                    size = Size(r * 0.9f, r * 0.55f)
                )
                // Aurora reflection sweeping the lower orb.
                val sweep = sin(t * 0.8f) * r * 0.2f
                drawArc(
                    Color(0xFF3DDC9E).copy(alpha = 0.5f),
                    startAngle = 25f, sweepAngle = 130f, useCenter = false,
                    topLeft = Offset(center.x - r * 0.88f + sweep, center.y - r * 0.88f),
                    size = Size(r * 1.76f, r * 1.76f),
                    style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
                )
                drawSparkle(
                    Offset(center.x + r * 0.78f, center.y - r * 0.72f),
                    9.dp.toPx() * (0.7f + 0.3f * sin(t * 2.8f)), Color.White
                )
            }
        }
    }
}

/**
 * Mountain River: art above a waterfall pouring into a crystal pool —
 * caustics on the pool floor, mist, peaks + sunset behind (the owner's
 * inspo photos).
 */
@Composable
fun RiverFallsArt(artUrl: String?, song: Song, isPlaying: Boolean) {
    val time = rememberAnimatedSeconds(active = true, speed = if (isPlaying) 1f else 0.5f)
    Box(Modifier.width(340.dp).height(344.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val t = time.value
            // Sunset band + peaks behind the art.
            drawRect(
                Brush.verticalGradient(
                    listOf(Color(0xFFBFE6F5), Color(0xFFF7DCC8), Color(0xFFF2B8C6)),
                    startY = 0f, endY = size.height * 0.42f
                ),
                size = Size(size.width, size.height * 0.42f)
            )
            drawMountainPeak(Offset(size.width * 0.10f, size.height * 0.24f), size.width * 0.24f, t)
            drawMountainPeak(Offset(size.width * 0.92f, size.height * 0.21f), size.width * 0.27f, t)
            for (i in 0 until 5) {
                val x = size.width * (0.03f + i * 0.045f)
                drawPine(x, size.height * 0.46f, size.height * 0.13f, Color(0xFF1E5B40), snowAlpha = 0.4f)
                drawPine(size.width - x, size.height * 0.46f, size.height * 0.13f, Color(0xFF17452F), snowAlpha = 0.4f)
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(contentAlignment = Alignment.Center) {
                CoverImage(
                    url = artUrl, contentDescription = song.displayAlbum,
                    modifier = Modifier.size(210.dp).clip(RoundedCornerShape(20.dp)),
                    decodePx = 800, crossfade = true
                )
                Canvas(Modifier.size(224.dp)) {
                    drawRoundRect(
                        Color(0xFF0A7D8C).copy(alpha = 0.8f),
                        topLeft = Offset(2f, 2f), size = Size(size.width - 4f, size.height - 4f),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(22.dp.toPx(), 22.dp.toPx()),
                        style = Stroke(width = 3f)
                    )
                }
            }
            // Waterfall + pool.
            Canvas(Modifier.width(300.dp).height(104.dp)) {
                val t = time.value
                val cx = size.width / 2
                // Falls: layered streaks pouring down.
                for (i in 0 until 22) {
                    val fx = (hash01(i, 3601) - 0.5f) * size.width * 0.42f
                    val speed = 0.9f + hash01(i, 3602) * 0.7f
                    val u = (t * speed + hash01(i, 3603)) % 1f
                    val y = u * size.height * 0.72f
                    drawLine(
                        Color(0xFFBFF0F2).copy(alpha = 0.75f * sin(u * PI.toFloat())),
                        Offset(cx + fx, y), Offset(cx + fx, y + size.height * 0.16f),
                        2.6f, StrokeCap.Round
                    )
                }
                drawRect(
                    Brush.verticalGradient(
                        listOf(Color(0xFF7FE3DC).copy(alpha = 0.35f), Color(0xFF1FB6C4).copy(alpha = 0.10f)),
                        startY = 0f, endY = size.height * 0.75f
                    ),
                    topLeft = Offset(cx - size.width * 0.23f, 0f),
                    size = Size(size.width * 0.46f, size.height * 0.75f)
                )
                // Crystal pool with caustics + foam ring.
                val poolC = Offset(cx, size.height * 0.84f)
                drawOval(
                    Brush.radialGradient(
                        listOf(Color(0xFF7FE3DC), Color(0xFF0E8FA8)),
                        center = poolC, radius = size.width * 0.46f
                    ),
                    topLeft = Offset(cx - size.width * 0.38f, size.height * 0.62f),
                    size = Size(size.width * 0.76f, size.height * 0.40f)
                )
                drawCaustics(cx - size.width * 0.40f, size.height * 0.66f, size.width * 0.80f, size.height * 0.30f, t, seed = 3611)
                for (k in 0 until 3) {
                    val u = (t * 0.5f + k / 3f) % 1f
                    drawOval(
                        Color.White.copy(alpha = 0.38f * (1f - u)),
                        topLeft = Offset(cx - size.width * (0.10f + u * 0.30f), size.height * (0.74f - u * 0.05f)),
                        size = Size(size.width * (0.20f + u * 0.60f), size.height * (0.10f + u * 0.16f)),
                        style = Stroke(width = 2f)
                    )
                }
                // Mist rising off the falls.
                for (i in 0 until 6) {
                    val u = (t * 0.16f + hash01(i, 3621)) % 1f
                    drawCircle(
                        Color.White.copy(alpha = 0.18f * sin(u * PI.toFloat())),
                        size.width * (0.03f + u * 0.05f),
                        Offset(cx + (hash01(i, 3622) - 0.5f) * size.width * 0.4f, size.height * (0.78f - u * 0.4f))
                    )
                }
                // Rocky shore at the pool edge.
                for (i in 0 until 8) {
                    val side = if (i % 2 == 0) -1f else 1f
                    val rx = cx + side * size.width * (0.34f + hash01(i, 3631) * 0.13f)
                    val rw = size.width * (0.05f + hash01(i, 3632) * 0.05f)
                    drawOval(Color(0xFF8A97A3), topLeft = Offset(rx - rw / 2, size.height * 0.88f), size = Size(rw, rw * 0.55f))
                    drawOval(Color.White.copy(alpha = 0.4f), topLeft = Offset(rx - rw * 0.3f, size.height * 0.89f), size = Size(rw * 0.5f, rw * 0.2f))
                }
            }
        }
    }
}

/**
 * On the Moon (Earthrise): art inside the glowing Earth over the
 * cratered surface — footprints and a little lander below. No helmet
 * (the owner's pick).
 */
@Composable
fun EarthriseArt(artUrl: String?, song: Song, isPlaying: Boolean) {
    val time = rememberAnimatedSeconds(active = true, speed = if (isPlaying) 1f else 0.5f)
    Box(Modifier.width(340.dp).height(340.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val t = time.value
            for (i in 0 until 40) {
                val tw = 0.3f + 0.7f * (0.5f + 0.5f * sin(t * 1.8f + i * 2.6f))
                drawCircle(
                    Color.White.copy(alpha = 0.9f * tw), 1.3f,
                    Offset(hash01(i, 4201) * size.width, hash01(i, 4202) * size.height * 0.72f)
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(contentAlignment = Alignment.Center) {
                CoverImage(
                    url = artUrl, contentDescription = song.displayAlbum,
                    modifier = Modifier.size(212.dp).clip(CircleShape),
                    decodePx = 800, crossfade = true
                )
                Canvas(Modifier.size(248.dp)) {
                    val t = time.value
                    val r = size.minDimension / 2
                    // Earth atmosphere glow + rim around the art.
                    drawCircle(
                        Brush.radialGradient(
                            listOf(Color(0xFF4FA8E8).copy(alpha = 0.0f), Color(0xFF4FA8E8).copy(alpha = 0.35f), Color(0xFF4FA8E8).copy(alpha = 0f)),
                            center = center, radius = r
                        ), r, center
                    )
                    // Ocean-blue tint band + drifting cloud wisps over the
                    // art edges so it reads as the Earth sphere.
                    val disc = Path().apply {
                        addOval(androidx.compose.ui.geometry.Rect(center.x - r * 0.855f, center.y - r * 0.855f, center.x + r * 0.855f, center.y + r * 0.855f))
                    }
                    clipPath(disc) {
                        drawRect(
                            Brush.verticalGradient(
                                listOf(Color(0xFF2E7FD8).copy(alpha = 0.20f), Color.Transparent, Color(0xFF123E7A).copy(alpha = 0.28f)),
                                startY = center.y - r, endY = center.y + r
                            )
                        )
                        for (i in 0 until 6) {
                            val u = ((hash01(i, 4211) + t * 0.012f) % 1.3f) - 0.15f
                            drawOval(
                                Color.White.copy(alpha = 0.40f),
                                topLeft = Offset(center.x + (u - 0.5f) * r * 1.9f - r * 0.28f, center.y + (hash01(i, 4212) - 0.5f) * r * 1.3f),
                                size = Size(r * 0.56f, r * 0.13f)
                            )
                        }
                        drawOval(
                            Brush.radialGradient(
                                listOf(Color.White.copy(alpha = 0.5f), Color.White.copy(alpha = 0f)),
                                center = Offset(center.x - r * 0.38f, center.y - r * 0.5f), radius = r * 0.55f
                            ),
                            topLeft = Offset(center.x - r * 0.85f, center.y - r * 0.9f),
                            size = Size(r * 0.9f, r * 0.55f)
                        )
                    }
                    drawCircle(Color(0xFF9FD8FF).copy(alpha = 0.9f), r * 0.855f, center, style = Stroke(width = 3.dp.toPx()))
                }
            }
            Spacer(Modifier.height(6.dp))
            // Lunar surface: craters, footprints, little gold lander.
            Canvas(Modifier.width(320.dp).height(72.dp)) {
                val t = time.value
                val surface = Path().apply {
                    moveTo(0f, size.height)
                    lineTo(0f, size.height * 0.38f)
                    quadraticBezierTo(size.width * 0.35f, size.height * 0.10f, size.width * 0.62f, size.height * 0.34f)
                    quadraticBezierTo(size.width * 0.85f, size.height * 0.52f, size.width, size.height * 0.36f)
                    lineTo(size.width, size.height)
                    close()
                }
                drawPath(
                    surface,
                    Brush.verticalGradient(
                        listOf(Color(0xFF9AA0AE), Color(0xFF4A4F58)),
                        startY = 0f, endY = size.height
                    )
                )
                for (i in 0 until 8) {
                    val cx = hash01(i, 4221) * size.width
                    val cy = size.height * (0.55f + hash01(i, 4222) * 0.38f)
                    val rw = size.width * (0.05f + hash01(i, 4223) * 0.07f)
                    drawOval(Color(0xFF2E3238).copy(alpha = 0.6f), topLeft = Offset(cx - rw / 2, cy), size = Size(rw, rw * 0.3f))
                }
                for (i in 0 until 7) {
                    val u = i / 6f
                    drawOval(
                        Color(0xFF2E3238).copy(alpha = 0.85f),
                        topLeft = Offset(size.width * (0.16f + u * 0.42f), size.height * (0.88f - u * 0.30f) + if (i % 2 == 0) -2f else 2f),
                        size = Size(size.width * 0.026f, size.height * 0.10f)
                    )
                }
                // Little lander: gold body, legs, blinking beacon.
                val lx = size.width * 0.80f
                val ly = size.height * 0.42f
                val lw = size.width * 0.11f
                for (side in intArrayOf(-1, 1)) {
                    drawLine(Color(0xFFC9CDD6), Offset(lx + side * lw * 0.35f, ly + lw * 0.4f), Offset(lx + side * lw * 0.75f, ly + lw * 0.95f), 3f, StrokeCap.Round)
                    drawCircle(Color(0xFFC9CDD6), 3.5.dp.toPx(), Offset(lx + side * lw * 0.75f, ly + lw * 0.98f))
                }
                drawRoundRect(
                    Brush.verticalGradient(listOf(Color(0xFFF2C14E), Color(0xFFB07A1E))),
                    topLeft = Offset(lx - lw / 2, ly - lw * 0.35f),
                    size = Size(lw, lw * 0.75f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(4.dp.toPx(), 4.dp.toPx())
                )
                drawCircle(Color(0xFF2E7FD8), lw * 0.16f, Offset(lx, ly))
                val blink = sin(t * 3.2f) > 0.3f
                drawCircle(Color(0xFFE63B2E).copy(alpha = if (blink) 0.95f else 0.15f), 3.dp.toPx(), Offset(lx, ly - lw * 0.52f))
                // Dust motes in low gravity.
                for (i in 0 until 12) {
                    val u = (t * 0.05f + hash01(i, 4231)) % 1f
                    drawCircle(
                        Color(0xFFC9CDD6).copy(alpha = 0.55f * sin(u * PI.toFloat())), 1.8f,
                        Offset(hash01(i, 4232) * size.width + sin(t * 0.8f + i * 2.1f) * 8f, size.height * (0.9f - u * 0.7f))
                    )
                }
            }
        }
    }
}

/**
 * Moonlight: art inside the huge cratered full moon, clouds crossing,
 * moon phases row underneath.
 */
@Composable
fun MoonPhasesArt(artUrl: String?, song: Song, isPlaying: Boolean) {
    val time = rememberAnimatedSeconds(active = true, speed = if (isPlaying) 1f else 0.5f)
    Box(Modifier.width(340.dp).height(340.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val t = time.value
            for (i in 0 until 36) {
                val tw = 0.25f + 0.75f * (0.5f + 0.5f * sin(t * 2f + i * 2.6f))
                drawCircle(
                    Color.White.copy(alpha = 0.85f * tw), 1.3f,
                    Offset(hash01(i, 4301) * size.width, hash01(i, 4302) * size.height * 0.85f)
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(contentAlignment = Alignment.Center) {
                CoverImage(
                    url = artUrl, contentDescription = song.displayAlbum,
                    modifier = Modifier.size(208.dp).clip(CircleShape),
                    decodePx = 800, crossfade = true
                )
                Canvas(Modifier.size(256.dp)) {
                    val t = time.value
                    val r = size.minDimension / 2
                    val breathe = 0.85f + 0.15f * sin(t * 0.9f)
                    drawCircle(
                        Brush.radialGradient(
                            listOf(Color(0xFFF2D98C).copy(alpha = 0.0f), Color(0xFFF2D98C).copy(alpha = 0.38f * breathe), Color(0xFFF2D98C).copy(alpha = 0f)),
                            center = center, radius = r
                        ), r, center
                    )
                    // Moon-gold tint + craters over the art edges.
                    val disc = Path().apply {
                        addOval(androidx.compose.ui.geometry.Rect(center.x - r * 0.815f, center.y - r * 0.815f, center.x + r * 0.815f, center.y + r * 0.815f))
                    }
                    clipPath(disc) {
                        drawRect(
                            Brush.verticalGradient(
                                listOf(Color(0xFFF2D98C).copy(alpha = 0.16f), Color.Transparent, Color(0xFFD9B96A).copy(alpha = 0.22f)),
                                startY = center.y - r, endY = center.y + r
                            )
                        )
                        val craters = listOf(
                            Triple(-0.62f, -0.45f, 0.15f), Triple(0.58f, -0.55f, 0.11f),
                            Triple(0.66f, 0.35f, 0.17f), Triple(-0.55f, 0.55f, 0.12f),
                            Triple(0.10f, 0.72f, 0.10f)
                        )
                        for ((fx, fy, fr) in craters) {
                            val c = Offset(center.x + fx * r * 0.815f, center.y + fy * r * 0.815f)
                            drawCircle(Color(0xFFD9B96A).copy(alpha = 0.40f), fr * r, c)
                            drawCircle(Color(0xFFB8934A).copy(alpha = 0.35f), fr * r, c, style = Stroke(width = 2f))
                        }
                    }
                    drawCircle(Color(0xFFF2D98C).copy(alpha = 0.9f), r * 0.815f, center, style = Stroke(width = 3.dp.toPx()))
                    // Clouds crossing the moon.
                    for (i in 0 until 3) {
                        val u = (t * (0.020f + i * 0.008f) + hash01(i, 4311)) % 1.5f - 0.25f
                        drawCloudBlob(
                            Offset(u * size.width, size.height * (0.30f + i * 0.22f)),
                            size.width * 0.42f, Color(0xFF3A4070).copy(alpha = 0.66f)
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            // Phases row: crescent -> full, glow travelling across.
            Canvas(Modifier.width(280.dp).height(40.dp)) {
                val t = time.value
                val phases = 7
                for (i in 0 until phases) {
                    val fx = (i + 0.5f) / phases
                    val c = Offset(size.width * fx, size.height / 2)
                    val glow = 0.5f + 0.5f * sin(t * 1.6f - i * 0.9f)
                    drawCircle(Color(0xFFF2D98C).copy(alpha = 0.16f + 0.20f * glow), 15.dp.toPx(), c)
                    drawMoonPhase(c, 11.dp.toPx(), phase = i / (phases - 1f))
                }
            }
        }
    }
}

// ---------- v3.9 pals player styles (Web v8 parity) ----------
//
// Ears frame the artwork, motifs bob around it, a dotted ring turns
// slowly and a progress arc fills around the frame. Original shapes
// drawn in code — no copied artwork or logos. One generic scene,
// five configurations (see palsCfg in ThemeDecor.kt).

@Composable
fun PalsArt(
    kind: PalsKind,
    artUrl: String?,
    song: Song,
    isPlaying: Boolean,
    progress: Float = 0f
) {
    val cfg = palsCfg(kind)
    val time = rememberAnimatedSeconds(active = true, speed = if (isPlaying) 1f else 0.55f)
    Box(Modifier.width(340.dp).height(364.dp), contentAlignment = Alignment.Center) {
        // Behind the art: halo, dotted ring, bobbing motifs.
        Canvas(Modifier.fillMaxSize()) {
            val t = time.value
            val cx = size.width / 2f
            val cy = size.height / 2f + 8.dp.toPx()
            val r = 126.dp.toPx()
            val bob = if (isPlaying) sin(t * 2.6f) * 4.dp.toPx() else sin(t * 1.2f) * 2.dp.toPx()
            // Soft halo.
            drawCircle(
                Brush.radialGradient(
                    listOf(cfg.accent.copy(alpha = 0.30f + 0.07f * sin(t * 1.8f)), cfg.accent.copy(alpha = 0f)),
                    center = Offset(cx, cy + bob), radius = r * 1.55f
                ),
                r * 1.55f, Offset(cx, cy + bob)
            )
            // Dotted ring slowly turning.
            val ringR = r * 1.16f
            for (i in 0 until 36) {
                val a = (i / 36f) * 2f * PI.toFloat() + t * 0.12f
                drawCircle(
                    cfg.accent.copy(alpha = 0.60f), 3.dp.toPx(),
                    Offset(cx + cos(a) * ringR, cy + bob + sin(a) * ringR)
                )
            }
            // Progress arc around the frame.
            if (progress > 0.001f) {
                drawArc(
                    cfg.accent, startAngle = -90f, sweepAngle = 360f * progress.coerceIn(0f, 1f),
                    useCenter = false,
                    topLeft = Offset(cx - ringR, cy + bob - ringR),
                    size = Size(ringR * 2, ringR * 2),
                    style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round)
                )
            }
            // Motifs bobbing around the frame (kept off the art itself).
            val spots = listOf(
                0.08f to 0.16f, 0.92f to 0.14f, 0.05f to 0.55f,
                0.95f to 0.58f, 0.14f to 0.90f, 0.86f to 0.92f
            )
            spots.forEachIndexed { i, (fx, fy) ->
                val yBob = sin(t * (1.6f + i * 0.23f) + i * 1.9f) * 5.dp.toPx()
                drawPalsMotif(
                    kind, Offset(size.width * fx, size.height * fy + yBob),
                    16.dp.toPx(), t, alpha = 0.95f, seed = i
                )
            }
        }
        // The artwork, gently bobbing with the scene.
        val bobDp = if (isPlaying) {
            (sin(time.value * 2.6f) * 4f).dp
        } else {
            (sin(time.value * 1.2f) * 2f).dp
        }
        Box(
            Modifier.offset(y = bobDp + 8.dp),
            contentAlignment = Alignment.Center
        ) {
            CoverImage(
                url = artUrl, contentDescription = song.displayAlbum,
                modifier = Modifier
                    .size(252.dp)
                    .clip(RoundedCornerShape(34.dp))
                    .border(3.dp, cfg.accent.copy(alpha = 0.55f), RoundedCornerShape(34.dp)),
                decodePx = 800, crossfade = true
            )
            // Ears on top of the frame + blush cheeks + sparkles.
            Canvas(Modifier.size(300.dp)) {
                val t = time.value
                val artTop = center.y - 126.dp.toPx()
                val bounce = if (kind == PalsKind.USAGI) {
                    kotlin.math.abs(sin(t * 2.4f)) * 6.dp.toPx()
                } else 0f
                drawEarPair(
                    center.x, artTop + 10.dp.toPx(), 202.dp.toPx(),
                    cfg.earKind, cfg.ear, cfg.inner,
                    tilt = sin(t * 2f) * 0.045f, bounce = bounce
                )
                drawCircle(
                    cfg.blush.copy(alpha = 0.65f), 13.dp.toPx(),
                    Offset(center.x - 104.dp.toPx(), center.y + 74.dp.toPx())
                )
                drawCircle(
                    cfg.blush.copy(alpha = 0.65f), 13.dp.toPx(),
                    Offset(center.x + 104.dp.toPx(), center.y + 74.dp.toPx())
                )
                drawSparkle(
                    Offset(center.x + 128.dp.toPx(), artTop + 26.dp.toPx()),
                    9.dp.toPx() * (0.75f + 0.25f * sin(t * 2.8f)),
                    cfg.accent.copy(alpha = 0.85f)
                )
                drawSparkle(
                    Offset(center.x - 130.dp.toPx(), artTop + 58.dp.toPx()),
                    7.dp.toPx() * (0.75f + 0.25f * cos(t * 2.3f)),
                    cfg.accent.copy(alpha = 0.7f)
                )
            }
        }
    }
}

@Composable
fun ChiikawaMeadowArt(artUrl: String?, song: Song, isPlaying: Boolean, progress: Float = 0f) =
    PalsArt(PalsKind.CHIIKAWA, artUrl, song, isPlaying, progress)

@Composable
fun HachiwareStarsArt(artUrl: String?, song: Song, isPlaying: Boolean, progress: Float = 0f) =
    PalsArt(PalsKind.HACHIWARE, artUrl, song, isPlaying, progress)

@Composable
fun UsagiBounceArt(artUrl: String?, song: Song, isPlaying: Boolean, progress: Float = 0f) =
    PalsArt(PalsKind.USAGI, artUrl, song, isPlaying, progress)

@Composable
fun MomongaGlideArt(artUrl: String?, song: Song, isPlaying: Boolean, progress: Float = 0f) =
    PalsArt(PalsKind.MOMONGA, artUrl, song, isPlaying, progress)

@Composable
fun CinnamorollCafeArt(artUrl: String?, song: Song, isPlaying: Boolean, progress: Float = 0f) =
    PalsArt(PalsKind.CINNAMOROLL, artUrl, song, isPlaying, progress)
