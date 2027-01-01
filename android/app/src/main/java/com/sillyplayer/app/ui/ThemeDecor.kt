package com.sillyplayer.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.sillyplayer.app.data.AppThemeId
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * v2.6 theme decoration, drawn entirely in code (no images, no copyrighted
 * artwork): app-wide animated backdrops for Ocean / Snow / Nature / Cloud /
 * Frutiger Aero, plus the shared drawing helpers the matching player
 * styles use (bubbles, snowflakes, leaves, clouds, fish, seaweed).
 *
 * Performance rules, learned from the v2.3 lag fixes:
 * - The frame clock only runs while the activity is RESUMED
 *   (repeatOnLifecycle) — nothing animates while backgrounded.
 * - Time is read inside the Canvas draw lambda, so a tick invalidates the
 *   draw phase only, never recomposition. Lists scrolling above the
 *   backdrop do not recompose because snow fell.
 * - Updates are capped at ~30 fps; these are gentle motions, 60 fps would
 *   just burn battery.
 * - Every particle position is a deterministic function of (index, time):
 *   no per-frame allocation, no state lists to keep in sync.
 */

private val DECOR_THEMES = setOf(
    AppThemeId.PASTEL_DREAM, AppThemeId.COTTON_CANDY, AppThemeId.MIDNIGHT,
    AppThemeId.MATCHA, AppThemeId.SUNSET, AppThemeId.TVA,
    AppThemeId.OCEAN, AppThemeId.SNOW, AppThemeId.NATURE,
    AppThemeId.CLOUD, AppThemeId.FRUTIGER_AERO,
    AppThemeId.GALAXY, AppThemeId.SAKURA, AppThemeId.VAPORWAVE, AppThemeId.RAINY_DAY,
    AppThemeId.COZY_CAFE, AppThemeId.PIXEL_ARCADE,
    AppThemeId.V8_ENGINE, AppThemeId.COMMAND_CENTER,
    AppThemeId.AQUA, AppThemeId.METRO, AppThemeId.AURORA,
    AppThemeId.MOUNTAIN_RIVER,
    AppThemeId.ON_THE_MOON, AppThemeId.MOONLIGHT,
    // v3.9 pals themes (Web v8 parity).
    AppThemeId.CHIIKAWA, AppThemeId.HACHIWARE, AppThemeId.USAGI,
    AppThemeId.MOMONGA, AppThemeId.CINNAMOROLL,
    // v4.0 Ghibli-inspired themes (Web v10 parity).
    AppThemeId.TOTORO_FOREST, AppThemeId.SPIRITED_BATHHOUSE,
    AppThemeId.HOWL_CASTLE, AppThemeId.KIKI_DELIVERY, AppThemeId.PONYO_OCEAN,
    AppThemeId.LAPUTA_SKY, AppThemeId.MONONOKE_FOREST,
    AppThemeId.ARRIETTY_GARDEN, AppThemeId.WHISPER_HEART, AppThemeId.WIND_RISES
)

/** Seconds of animation time, accumulated only while RESUMED and [active].
 *  [speed] scales the flow (the aquarium fish drift slower when paused). */
@Composable
fun rememberAnimatedSeconds(active: Boolean, speed: Float = 1f): State<Float> {
    val time = remember { mutableFloatStateOf(0f) }
    val speedState = rememberUpdatedState(speed)
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(active, lifecycleOwner) {
        if (!active) return@LaunchedEffect
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var lastFrame = -1L
            var lastEmit = 0L
            var acc = time.floatValue
            while (true) {
                withFrameNanos { frame ->
                    if (lastFrame > 0L) {
                        val dt = ((frame - lastFrame) / 1_000_000_000f).coerceAtMost(0.05f)
                        acc += dt * speedState.value
                    }
                    lastFrame = frame
                    if (frame - lastEmit >= 33_000_000L) {
                        time.floatValue = acc
                        lastEmit = frame
                    }
                }
            }
        }
    }
    return time
}

/** Deterministic pseudo-random in [0,1) from an index + salt, so particle
 *  layouts are stable across frames and recompositions. */
fun hash01(index: Int, salt: Int): Float {
    var h = (index * 374761393 + salt * 668265263)
    h = (h xor (h shr 13)) * 1274126177
    h = h xor (h shr 16)
    return (h and 0xFFFF) / 65535f
}

/**
 * Full-screen themed backdrop behind the app content. Old themes get their
 * flat palette colour (unchanged from v2.5); the five v2.6 themes get a
 * gradient + animated motifs from their mockups. [animated] = false draws
 * one frozen frame (theme-picker previews).
 */
@Composable
fun ThemeBackdrop(themeId: AppThemeId, animated: Boolean = true, modifier: Modifier = Modifier, speed: Float = 1f) {
    val p = paletteFor(themeId)
    val time = rememberAnimatedSeconds(active = animated && themeId in DECOR_THEMES, speed = speed)
    Canvas(modifier.fillMaxSize()) {
        val t = if (animated) time.value else 1.35f
        // Clip to the backdrop's own bounds: canvases do not clip by
        // default, and backdrop shapes must never paint over the
        // bottom nav / mini player below this box.
        clipRect { drawThemeBackdrop(themeId, p, t) }
    }
}

fun DrawScope.drawThemeBackdrop(themeId: AppThemeId, p: Palette, t: Float) {
    when (themeId) {
        AppThemeId.PASTEL_DREAM -> drawPastelBackdrop(t)
        AppThemeId.COTTON_CANDY -> drawCottonBackdrop(t)
        AppThemeId.MIDNIGHT -> drawMidnightBackdrop(t)
        AppThemeId.MATCHA -> drawMatchaBackdrop(t)
        AppThemeId.SUNSET -> drawSunsetBackdrop(t)
        AppThemeId.TVA -> drawTvaBackdrop(t)
        AppThemeId.OCEAN -> drawOceanBackdrop(t)
        AppThemeId.SNOW -> drawSnowBackdrop(t)
        AppThemeId.NATURE -> drawNatureBackdrop(t)
        AppThemeId.CLOUD -> drawCloudBackdrop(t)
        AppThemeId.FRUTIGER_AERO -> drawFrutigerBackdrop(t)
        AppThemeId.GALAXY -> drawGalaxyBackdrop(t)
        AppThemeId.SAKURA -> drawSakuraBackdrop(t)
        AppThemeId.VAPORWAVE -> drawVaporwaveBackdrop(t)
        AppThemeId.RAINY_DAY -> drawRainyBackdrop(t)
        AppThemeId.COZY_CAFE -> drawCafeBackdrop(t)
        AppThemeId.PIXEL_ARCADE -> drawPixelBackdrop(t)
        AppThemeId.V8_ENGINE -> drawV8Backdrop(t)
        AppThemeId.COMMAND_CENTER -> drawCommandBackdrop(t)
        AppThemeId.AQUA -> drawAquaBackdrop(t)
        AppThemeId.METRO -> drawMetroBackdrop(t)
        AppThemeId.AURORA -> drawAuroraBackdrop(t)
        AppThemeId.MOUNTAIN_RIVER -> drawMountainBackdrop(t)
        AppThemeId.ON_THE_MOON -> drawOnMoonBackdrop(t)
        AppThemeId.MOONLIGHT -> drawMoonlightBackdrop(t)
        AppThemeId.CHIIKAWA -> drawPalsBackdrop(PalsKind.CHIIKAWA, t)
        AppThemeId.HACHIWARE -> drawPalsBackdrop(PalsKind.HACHIWARE, t)
        AppThemeId.USAGI -> drawPalsBackdrop(PalsKind.USAGI, t)
        AppThemeId.MOMONGA -> drawPalsBackdrop(PalsKind.MOMONGA, t)
        AppThemeId.CINNAMOROLL -> drawPalsBackdrop(PalsKind.CINNAMOROLL, t)
        AppThemeId.TOTORO_FOREST -> drawGhibliBackdrop(GhibliKind.TOTORO, t)
        AppThemeId.SPIRITED_BATHHOUSE -> drawGhibliBackdrop(GhibliKind.BATHHOUSE, t)
        AppThemeId.HOWL_CASTLE -> drawGhibliBackdrop(GhibliKind.HOWL, t)
        AppThemeId.KIKI_DELIVERY -> drawGhibliBackdrop(GhibliKind.KIKI, t)
        AppThemeId.PONYO_OCEAN -> drawGhibliBackdrop(GhibliKind.PONYO, t)
        AppThemeId.LAPUTA_SKY -> drawGhibliBackdrop(GhibliKind.LAPUTA, t)
        AppThemeId.MONONOKE_FOREST -> drawGhibliBackdrop(GhibliKind.MONONOKE, t)
        AppThemeId.ARRIETTY_GARDEN -> drawGhibliBackdrop(GhibliKind.ARRIETTY, t)
        AppThemeId.WHISPER_HEART -> drawGhibliBackdrop(GhibliKind.WHISPER, t)
        AppThemeId.WIND_RISES -> drawGhibliBackdrop(GhibliKind.WIND, t)
        else -> drawRect(p.bg)
    }
}

// ---------- Shared motif helpers ----------

/** A glossy bubble: translucent fill, bright rim, specular highlight. */
fun DrawScope.drawBubble(center: Offset, radius: Float, alpha: Float = 0.55f) {
    drawCircle(Color.White.copy(alpha = 0.10f * alpha + 0.04f), radius, center)
    drawCircle(Color.White.copy(alpha = alpha), radius, center, style = Stroke(width = radius * 0.10f + 1f))
    drawCircle(
        Color.White.copy(alpha = 0.85f * alpha),
        radius * 0.28f,
        Offset(center.x - radius * 0.38f, center.y - radius * 0.42f)
    )
}

/** Six-armed snowflake with little branch ticks. */
fun DrawScope.drawSnowflake(center: Offset, radius: Float, color: Color, strokeWidth: Float = 2f) {
    for (arm in 0 until 6) {
        val a = arm * PI / 3.0
        val dx = cos(a).toFloat()
        val dy = sin(a).toFloat()
        val tip = Offset(center.x + dx * radius, center.y + dy * radius)
        drawLine(color, center, tip, strokeWidth, StrokeCap.Round)
        // Two branch ticks near the tip, angled back toward the centre.
        for (frac in floatArrayOf(0.55f, 0.8f)) {
            val base = Offset(center.x + dx * radius * frac, center.y + dy * radius * frac)
            for (side in floatArrayOf(-1f, 1f)) {
                val ba = a + side * PI / 4.0
                val bl = radius * 0.28f
                drawLine(
                    color, base,
                    Offset(base.x + cos(ba).toFloat() * bl, base.y + sin(ba).toFloat() * bl),
                    strokeWidth * 0.8f, StrokeCap.Round
                )
            }
        }
    }
}

/** One pointed-oval leaf, drawn pointing up from [base], rotated by
 *  [angleDeg]. [length] is base-to-tip. */
fun DrawScope.drawLeaf(base: Offset, length: Float, angleDeg: Float, color: Color) {
    rotate(angleDeg, base) {
        val w = length * 0.34f
        val path = Path().apply {
            moveTo(base.x, base.y)
            quadraticBezierTo(base.x - w, base.y - length * 0.45f, base.x, base.y - length)
            quadraticBezierTo(base.x + w, base.y - length * 0.45f, base.x, base.y)
            close()
        }
        drawPath(path, color)
        // Centre vein.
        drawLine(
            Color.White.copy(alpha = 0.25f),
            Offset(base.x, base.y - length * 0.08f),
            Offset(base.x, base.y - length * 0.92f),
            strokeWidth = length * 0.03f + 0.8f,
            cap = StrokeCap.Round
        )
    }
}

/** A fluffy cloud centred at [center]; [width] is its full width.
 *  One silhouette path (not stacked alpha circles, which showed
 *  scalloped outlines on light skies) with clipped top light and
 *  base shade. */
fun DrawScope.drawCloudBlob(center: Offset, width: Float, color: Color) {
    val h = width * 0.42f
    val x = center.x; val y = center.y
    val path = Path().apply {
        moveTo(x - width * 0.46f, y + h * 0.34f)
        quadraticBezierTo(x - width * 0.52f, y + h * 0.02f, x - width * 0.34f, y - h * 0.10f)
        quadraticBezierTo(x - width * 0.30f, y - h * 0.52f, x - width * 0.08f, y - h * 0.46f)
        quadraticBezierTo(x + width * 0.04f, y - h * 0.72f, x + width * 0.20f, y - h * 0.44f)
        quadraticBezierTo(x + width * 0.42f, y - h * 0.42f, x + width * 0.44f, y - h * 0.08f)
        quadraticBezierTo(x + width * 0.54f, y + h * 0.18f, x + width * 0.40f, y + h * 0.36f)
        quadraticBezierTo(x, y + h * 0.52f, x - width * 0.46f, y + h * 0.34f)
        close()
    }
    drawPath(path, color)
    clipPath(path) {
        drawOval(Color.White.copy(alpha = 0.28f * color.alpha),
            topLeft = Offset(x - width * 0.34f, y - h * 0.72f),
            size = Size(width * 0.62f, h * 0.62f))
        drawOval(Color(0xFF7FA8C8).copy(alpha = 0.16f * color.alpha),
            topLeft = Offset(x - width * 0.46f, y + h * 0.18f),
            size = Size(width * 0.92f, h * 0.52f))
    }
}

/** Four-point sparkle (the Cloud / Frutiger twinkle). */
fun DrawScope.drawSparkle(center: Offset, radius: Float, color: Color) {
    val path = Path().apply {
        moveTo(center.x, center.y - radius)
        quadraticBezierTo(center.x, center.y, center.x + radius, center.y)
        quadraticBezierTo(center.x, center.y, center.x, center.y + radius)
        quadraticBezierTo(center.x, center.y, center.x - radius, center.y)
        quadraticBezierTo(center.x, center.y, center.x, center.y - radius)
        close()
    }
    drawPath(path, color)
}

/**
 * A proper crescent moon (v2.8 redraw — the owner: the old one "doesnt
 * really look like a moon"). The v2.7 version used an even-odd path,
 * which also fills the part of the cut-out circle that sticks OUTSIDE
 * the disc, so it read as a yellow blob/eclipse. This is a true
 * boolean difference: disc minus an offset circle, bulge lower-left,
 * horns pointing up-right, with a soft halo and a small twinkling
 * star nestled by the upper horn. [t] drives the star twinkle only.
 */
fun DrawScope.drawCrescentMoon(center: Offset, radius: Float, t: Float) {
    val cream = Color(0xFFFFF3C4)
    // Soft halo behind the crescent.
    drawCircle(
        Brush.radialGradient(
            listOf(cream.copy(alpha = 0.32f), cream.copy(alpha = 0f)),
            center = center, radius = radius * 2.2f
        ), radius * 2.2f, center
    )
    val disc = Path().apply {
        addOval(Rect(center.x - radius, center.y - radius, center.x + radius, center.y + radius))
    }
    val cutR = radius * 0.85f
    val cutC = Offset(center.x + radius * 0.38f, center.y - radius * 0.20f)
    val cut = Path().apply {
        addOval(Rect(cutC.x - cutR, cutC.y - cutR, cutC.x + cutR, cutC.y + cutR))
    }
    val crescent = Path().apply { op(disc, cut, PathOperation.Difference) }
    drawPath(crescent, cream)
    // A small star twinkling by the upper horn.
    val tw = 0.55f + 0.45f * sin(t * 2.6f)
    drawSparkle(
        Offset(center.x + radius * 0.95f, center.y - radius * 0.95f),
        radius * 0.34f * tw, Color.White.copy(alpha = 0.9f * tw)
    )
}


// ---------- Original six (parity backdrops; were flat colour) ----------

private fun DrawScope.drawPastelBackdrop(t: Float) {
    drawRect(Brush.verticalGradient(listOf(Color(0xFF2A2636), Color(0xFF1E1B26), Color(0xFF17141F)), startY = 0f, endY = size.height))
    val cols = listOf(Color(0xFFF5A8C4), Color(0xFFC3B2F5), Color(0xFF9AD1F5), Color(0xFFF5A8C4))
    for (i in cols.indices) {
        val cx = size.width * (0.16f + i * 0.24f) + sin(t * 0.18f + i * 1.9f) * size.width * 0.035f
        val cy = size.height * (0.18f + i * 0.20f) + sin(t * 0.14f + i * 2.4f) * size.height * 0.025f
        val r = size.width * (0.34f + hash01(i, 4101) * 0.16f)
        drawCircle(Brush.radialGradient(listOf(cols[i].copy(alpha = 0.30f), cols[i].copy(alpha = 0.10f), cols[i].copy(alpha = 0f)), center = Offset(cx, cy), radius = r), r, Offset(cx, cy))
    }
    for (i in 0 until 54) {
        val tw = 0.3f + 0.7f * (0.5f + 0.5f * sin(t * (1f + hash01(i, 4102)) + i * 2.7f))
        drawCircle(Color.White.copy(alpha = 0.75f * tw), 1f + hash01(i, 4103) * 1.7f,
            Offset(hash01(i, 4104) * size.width, hash01(i, 4105) * size.height))
    }
    for (i in 0 until 16) {
        val u = (t * (0.025f + hash01(i, 4106) * 0.03f) + hash01(i, 4107)) % 1f
        val x = hash01(i, 4108) * size.width + sin(t * 0.8f + i * 2.1f) * size.width * 0.02f
        val y = size.height * (1f - u)
        drawSparkle(Offset(x, y), size.width * (0.010f + hash01(i, 4109) * 0.012f),
            (if (i % 2 == 0) Color(0xFFF5A8C4) else Color(0xFFC3B2F5)).copy(alpha = 0.75f * sin(u * PI.toFloat())))
    }
}

private fun DrawScope.drawCottonBackdrop(t: Float) {
    drawRect(Brush.verticalGradient(listOf(Color(0xFFFFF8FA), Color(0xFFFDEEF3), Color(0xFFE8F2FD)), startY = 0f, endY = size.height))
    drawCandySwirl(Offset(size.width * 0.04f, size.height * 0.10f), size.width * 0.20f, t * 0.35f)
    drawCandySwirl(Offset(size.width * 0.96f, size.height * 0.34f), size.width * 0.16f, -t * 0.3f)
    for (i in 0 until 18) {
        val u = (t * (0.030f + hash01(i, 4111) * 0.035f) + hash01(i, 4112)) % 1f
        val x = hash01(i, 4113) * size.width + sin(t * 1.1f + i * 2.3f) * size.width * 0.018f
        val y = size.height * (1f - u)
        drawHeart(Offset(x, y), size.width * (0.035f + hash01(i, 4114) * 0.035f),
            (if (i % 3 == 0) Color(0xFF8FB8F5) else Color(0xFFE5568C)).copy(alpha = 0.62f * sin(u * PI.toFloat())))
    }
    for (i in 0 until 5) {
        val u = ((hash01(i, 4115) + t * 0.008f) % 1.3f) - 0.15f
        drawCloudBlob(Offset(u * size.width, size.height * (0.88f + hash01(i, 4116) * 0.08f)),
            size.width * (0.34f + hash01(i, 4117) * 0.20f), Color.White.copy(alpha = 0.92f))
    }
}

private fun DrawScope.drawMidnightBackdrop(t: Float) {
    drawRect(Brush.verticalGradient(listOf(Color(0xFF131C38), Color(0xFF0B1226), Color(0xFF060B18)), startY = 0f, endY = size.height))
    for (i in 0 until 90) {
        val tw = 0.25f + 0.75f * (0.5f + 0.5f * sin(t * (0.9f + hash01(i, 4121) * 1.8f) + i * 2.7f))
        drawCircle(Color.White.copy(alpha = 0.85f * tw), 0.9f + hash01(i, 4122) * 1.8f,
            Offset(hash01(i, 4123) * size.width, hash01(i, 4124) * size.height * 0.88f))
    }
    drawCrescentMoon(Offset(size.width * 0.82f, size.height * 0.16f), size.minDimension * 0.075f, t)
    drawShootingStar(t, 0.10f, 0.25f, 0.18f)
    drawShootingStar(t, 0.07f, 0.68f, 0.34f)
    val hills = Path().apply {
        moveTo(0f, size.height); lineTo(0f, size.height * 0.94f)
        quadraticBezierTo(size.width * 0.28f, size.height * 0.885f, size.width * 0.52f, size.height * 0.94f)
        quadraticBezierTo(size.width * 0.78f, size.height * 0.985f, size.width, size.height * 0.925f)
        lineTo(size.width, size.height); close()
    }
    drawPath(hills, Color(0xFF0A1428).copy(alpha = 0.92f))
    for (i in 0 until 9) drawPine(size.width * (0.05f + i * 0.115f), size.height * 0.99f,
        size.height * (0.055f + hash01(i, 4125) * 0.04f), Color(0xFF081020), snowAlpha = 0.18f)
}

private fun DrawScope.drawMatchaBackdrop(t: Float) {
    drawRect(Brush.verticalGradient(listOf(Color(0xFFF7F5EA), Color(0xFFEDF2E2), Color(0xFFDCE8C8)), startY = 0f, endY = size.height))
    val sun = Offset(size.width * 0.82f, size.height * 0.14f)
    drawCircle(Brush.radialGradient(listOf(Color(0xFFFFE9A8).copy(alpha = 0.55f), Color(0xFFFFE9A8).copy(alpha = 0f)), center = sun, radius = size.width * 0.34f), size.width * 0.34f, sun)
    drawCircle(Color(0xFFFFF3C2), size.minDimension * 0.065f, sun)
    for ((base, col) in listOf(0.82f to Color(0xFFB9CFA8), 0.90f to Color(0xFF8FB573), 0.96f to Color(0xFF6A9A5B))) {
        val hill = Path().apply {
            moveTo(0f, size.height); lineTo(0f, size.height * base)
            quadraticBezierTo(size.width * 0.30f, size.height * (base - 0.055f), size.width * 0.55f, size.height * base)
            quadraticBezierTo(size.width * 0.80f, size.height * (base + 0.045f), size.width, size.height * (base - 0.02f))
            lineTo(size.width, size.height); close()
        }
        drawPath(hill, col.copy(alpha = 0.82f))
    }
    drawLeafSprig(Offset(size.width * 0.01f, -size.height * 0.01f), size.width * 0.34f, mirror = false)
    drawLeafSprig(Offset(size.width * 0.99f, -size.height * 0.01f), size.width * 0.34f, mirror = true)
    for (i in 0 until 14) {
        val u = (t * (0.018f + hash01(i, 4131) * 0.025f) + hash01(i, 4132)) % 1f
        val x = hash01(i, 4133) * size.width + sin(t * 0.9f + i * 2.2f) * size.width * 0.03f
        drawLeaf(Offset(x, u * size.height), size.width * (0.045f + hash01(i, 4134) * 0.04f),
            angleDeg = 130f + sin(t * 1.2f + i * 2f) * 55f,
            color = (if (i % 2 == 0) Color(0xFF7FB069) else Color(0xFFA8C686)).copy(alpha = 0.72f))
    }
}

private fun DrawScope.drawSunsetBackdrop(t: Float) {
    drawRect(Brush.verticalGradient(listOf(Color(0xFF4A2418), Color(0xFF7A4023), Color(0xFFB85C33), Color(0xFF2B1A12)), startY = 0f, endY = size.height))
    val sun = Offset(size.width * 0.5f, size.height * 0.34f)
    val r = size.minDimension * 0.20f * (1f + 0.015f * sin(t * 0.9f))
    drawCircle(Brush.radialGradient(listOf(Color(0xFFFFB37A).copy(alpha = 0.55f), Color(0xFFFF8A4C).copy(alpha = 0f)), center = sun, radius = r * 2.4f), r * 2.4f, sun)
    drawCircle(Brush.verticalGradient(listOf(Color(0xFFFFD9A0), Color(0xFFFFB37A), Color(0xFFFF8A4C)), startY = sun.y - r, endY = sun.y + r), r, sun)
    for (i in 0 until 7) {
        val u = ((hash01(i, 4141) + t * (0.008f + i * 0.002f)) % 1.35f) - 0.17f
        val y = size.height * (0.16f + i * 0.075f)
        drawRoundRect(Color(0xFFFDF0E4).copy(alpha = 0.20f + (i % 3) * 0.05f),
            topLeft = Offset(u * size.width, y), size = Size(size.width * (0.34f + hash01(i, 4142) * 0.24f), size.height * 0.018f),
            cornerRadius = CornerRadius(size.height * 0.009f, size.height * 0.009f))
    }
    for (i in 0 until 6) {
        val u = ((hash01(i, 4143) + t * 0.014f) % 1.2f) - 0.1f
        drawGBird(Offset(u * size.width, size.height * (0.18f + hash01(i, 4144) * 0.28f)), 12f + hash01(i, 4145) * 9f, t, i, Color(0xFF2B1A12).copy(alpha = 0.72f))
    }
    val sea = Path().apply {
        moveTo(0f, size.height); lineTo(0f, size.height * 0.78f)
        quadraticBezierTo(size.width * 0.3f, size.height * 0.74f, size.width * 0.55f, size.height * 0.79f)
        quadraticBezierTo(size.width * 0.8f, size.height * 0.83f, size.width, size.height * 0.77f)
        lineTo(size.width, size.height); close()
    }
    drawPath(sea, Color(0xFF331D11).copy(alpha = 0.88f))
    for (i in 0 until 24) {
        val tw = 0.3f + 0.7f * abs(sin(t * 2f + i * 2.4f))
        drawLine(Color(0xFFFFB37A).copy(alpha = 0.55f * tw),
            Offset(size.width * (0.36f + hash01(i, 4146) * 0.28f), size.height * (0.80f + hash01(i, 4147) * 0.17f)),
            Offset(size.width * (0.40f + hash01(i, 4146) * 0.28f), size.height * (0.80f + hash01(i, 4147) * 0.17f)), 2f, StrokeCap.Round)
    }
}

private fun DrawScope.drawTvaBackdrop(t: Float) {
    drawRect(Brush.verticalGradient(listOf(Color(0xFF4A2E1B), Color(0xFF3B2314), Color(0xFF2B1808)), startY = 0f, endY = size.height))
    for (i in 0 until 12) {
        val x = i * size.width / 11f
        drawLine(Color(0xFFF5E6C8).copy(alpha = 0.06f), Offset(x, 0f), Offset(x, size.height), 1.4f)
    }
    for ((fx, fy, s) in listOf(Triple(0.22f, 0.24f, 0.30f), Triple(0.78f, 0.24f, 0.30f), Triple(0.5f, 0.62f, 0.42f))) {
        val c = Offset(size.width * fx, size.height * fy + sin(t * 0.7f + fx * 9f) * size.height * 0.006f)
        val w = size.width * s; val h = w * 0.62f
        drawLine(Color(0xFF2B1808).copy(alpha = 0.8f), Offset(c.x, 0f), Offset(c.x, c.y - h / 2), 2.4f, StrokeCap.Round)
        drawOval(Color(0xFF3D4A33), topLeft = Offset(c.x - w / 2, c.y - h / 2), size = Size(w, h))
        drawOval(Color(0xFFE8D9B0).copy(alpha = 0.85f), topLeft = Offset(c.x - w / 2, c.y - h / 2), size = Size(w, h), style = Stroke(width = 3f))
        val path = Path().apply {
            var x = c.x - w * 0.42f
            moveTo(x, c.y + ecgOffset(0f, h * 0.30f))
            while (x <= c.x + w * 0.42f) {
                val f = (x - (c.x - w * 0.42f)) / (w * 0.84f)
                lineTo(x, c.y + ecgOffset((f + t * 0.03f) % 1f, h * 0.30f)); x += w / 60f
            }
        }
        drawPath(path, Color(0xFFF5E6C8).copy(alpha = 0.9f), style = Stroke(width = 2.4f, cap = StrokeCap.Round))
    }
    drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color(0xFFE8712A).copy(alpha = 0.20f)), startY = size.height * 0.72f, endY = size.height),
        topLeft = Offset(0f, size.height * 0.72f), size = Size(size.width, size.height * 0.28f))
    for ((sx, sy) in listOf(0.06f to 0.06f, 0.94f to 0.06f, 0.06f to 0.94f, 0.94f to 0.94f)) {
        val c = Offset(size.width * sx, size.height * sy)
        drawCircle(Color(0xFFC8A882), 7f, c); drawCircle(Color(0xFF2B1808), 5f, c)
        drawLine(Color(0xFFC8A882), Offset(c.x - 3.5f, c.y), Offset(c.x + 3.5f, c.y), 1.8f, StrokeCap.Round)
    }
}

// ---------- Ocean ----------

private fun DrawScope.drawOceanBackdrop(t: Float) {
    drawRect(
        Brush.verticalGradient(
            listOf(Color(0xFF0E6E8C), Color(0xFF07304A), Color(0xFF041E33)),
            startY = 0f, endY = size.height
        )
    )
    // Layered waves along the top, drifting slowly sideways.
    val waveColors = listOf(
        Color(0xFF7FE7DC).copy(alpha = 0.20f),
        Color(0xFF38BDF8).copy(alpha = 0.16f),
        Color(0xFF0E6E8C).copy(alpha = 0.35f)
    )
    for (layer in 0 until 3) {
        val baseY = size.height * (0.05f + layer * 0.045f)
        val amp = size.height * 0.022f
        val phase = t * (0.25f + layer * 0.12f) + layer * 1.7f
        val path = Path().apply {
            moveTo(0f, 0f)
            lineTo(0f, baseY)
            var x = 0f
            while (x <= size.width) {
                val y = baseY + sin(x / size.width * PI.toFloat() * 2.2f + phase) * amp
                lineTo(x, y)
                x += size.width / 40f
            }
            lineTo(size.width, 0f)
            close()
        }
        drawPath(path, waveColors[layer])
    }
    // Light rays slanting down + translucent fish silhouettes.
    for (i in 0 until 5) {
        val x0 = size.width * (0.08f + i * 0.22f) + sin(t * 0.25f + i) * size.width * 0.01f
        val ray = Path().apply {
            moveTo(x0, 0f); lineTo(x0 + size.width * 0.07f, 0f)
            lineTo(x0 - size.width * 0.12f, size.height * 0.82f)
            lineTo(x0 - size.width * 0.22f, size.height * 0.82f); close()
        }
        drawPath(ray, Color.White.copy(alpha = 0.055f + 0.02f * sin(t * 0.7f + i * 1.4f)))
    }
    for (i in 0 until 7) {
        val dir = if (i % 3 == 0) -1f else 1f
        val fx = ((hash01(i, 4151) + t * 0.016f * dir) % 1.25f + 1.25f) % 1.25f - 0.12f
        val c = Offset(fx * size.width, size.height * (0.24f + hash01(i, 4152) * 0.52f) + sin(t * 1.5f + i * 2f) * 8f)
        val len = size.width * (0.10f + hash01(i, 4153) * 0.08f)
        rotate(if (dir < 0) 180f else 0f, c) {
            drawFish(c, len, FishSpec(Color(0xFF7FE7DC).copy(alpha = 0.28f), Color.White.copy(alpha = 0.18f),
                Color(0xFF38BDF8).copy(alpha = 0.28f), null, 0f, 0f, i * 0.37f, 1f), t)
        }
    }
    // Rising bubbles.
    for (i in 0 until 26) {
        val xFrac = hash01(i, 11)
        val speed = 0.018f + hash01(i, 12) * 0.035f
        val yFrac = 1f - ((t * speed + hash01(i, 13)) % 1f)
        val wobble = sin(t * 1.6f + i * 1.3f) * size.width * 0.006f
        val r = size.width * (0.006f + hash01(i, 14) * 0.016f)
        drawBubble(
            Offset(xFrac * size.width + wobble, yFrac * size.height),
            r, alpha = 0.35f + hash01(i, 15) * 0.3f
        )
    }
    // Dark wave silhouette along the bottom.
    val bottom = Path().apply {
        moveTo(0f, size.height)
        var x = 0f
        while (x <= size.width) {
            val y = size.height * 0.96f + sin(x / size.width * PI.toFloat() * 1.8f + t * 0.2f) * size.height * 0.012f
            lineTo(x, y)
            x += size.width / 40f
        }
        lineTo(size.width, size.height)
        close()
    }
    drawPath(bottom, Color(0xFF03263D).copy(alpha = 0.55f))
}

// ---------- Snow (v2.7 upgrade — the owner: "bland compared to the others") ----------

/** One pine tree silhouette rooted at [baseY], snow resting on its tiers. */
fun DrawScope.drawPine(centerX: Float, baseY: Float, height: Float, color: Color, snowAlpha: Float) {
    val w = height * 0.42f
    // Trunk.
    drawRect(
        color, topLeft = Offset(centerX - height * 0.03f, baseY - height * 0.14f),
        size = Size(height * 0.06f, height * 0.14f)
    )
    // Three tiers, widest at the bottom, each with a snow line on top.
    for (tier in 0 until 3) {
        val tierBaseY = baseY - height * (0.08f + tier * 0.26f)
        val tierTopY = tierBaseY - height * 0.42f
        val tierW = w * (1f - tier * 0.24f)
        val tri = Path().apply {
            moveTo(centerX - tierW / 2, tierBaseY)
            lineTo(centerX, tierTopY)
            lineTo(centerX + tierW / 2, tierBaseY)
            // Slight sag on the bottom edge, like loaded branches.
            quadraticBezierTo(centerX, tierBaseY + height * 0.045f, centerX - tierW / 2, tierBaseY)
            close()
        }
        drawPath(tri, color)
        // Snow resting along the two sloped edges.
        val snow = Color.White.copy(alpha = snowAlpha)
        drawLine(
            snow, Offset(centerX - tierW * 0.36f, tierBaseY - height * 0.13f),
            Offset(centerX, tierTopY + height * 0.015f), height * 0.022f + 1f, StrokeCap.Round
        )
        drawLine(
            snow, Offset(centerX, tierTopY + height * 0.015f),
            Offset(centerX + tierW * 0.36f, tierBaseY - height * 0.13f), height * 0.022f + 1f, StrokeCap.Round
        )
    }
}

/** One icicle hanging from [topY] at [x], [length] long. */
fun DrawScope.drawIcicle(x: Float, topY: Float, length: Float, width: Float) {
    val body = Path().apply {
        moveTo(x - width / 2, topY)
        quadraticBezierTo(x - width * 0.18f, topY + length * 0.55f, x, topY + length)
        quadraticBezierTo(x + width * 0.18f, topY + length * 0.55f, x + width / 2, topY)
        close()
    }
    drawPath(
        body,
        Brush.verticalGradient(
            listOf(Color.White.copy(alpha = 0.95f), Color(0xFFB9DCF5).copy(alpha = 0.55f)),
            startY = topY, endY = topY + length
        )
    )
    // Bright core line.
    drawLine(
        Color.White.copy(alpha = 0.8f),
        Offset(x - width * 0.12f, topY + length * 0.06f),
        Offset(x - width * 0.03f, topY + length * 0.72f),
        width * 0.14f + 0.8f, StrokeCap.Round
    )
}

/** A wavy aurora ribbon across the top of the sky, undulating with [t]. */
private fun DrawScope.drawAuroraBand(t: Float, baseYFrac: Float, thicknessFrac: Float, color: Color, phase: Float) {
    val baseY = size.height * baseYFrac
    val thick = size.height * thicknessFrac
    val path = Path().apply {
        var x = 0f
        moveTo(0f, baseY + sin(phase + t * 0.35f) * size.height * 0.018f)
        while (x <= size.width) {
            val y = baseY + sin(x / size.width * PI.toFloat() * 1.6f + phase + t * 0.35f) * size.height * 0.022f
            lineTo(x, y)
            x += size.width / 36f
        }
        x = size.width
        while (x >= 0f) {
            val y = baseY + thick +
                sin(x / size.width * PI.toFloat() * 1.6f + phase + 0.7f + t * 0.35f) * size.height * 0.026f
            lineTo(x, y)
            x -= size.width / 36f
        }
        close()
    }
    drawPath(
        path,
        Brush.verticalGradient(
            listOf(color.copy(alpha = 0.24f), color.copy(alpha = 0.02f)),
            startY = baseY - size.height * 0.03f, endY = baseY + thick + size.height * 0.03f
        )
    )
}

private fun DrawScope.drawSnowBackdrop(t: Float) {
    // Deeper dusk-ice gradient than v2.6: the top is a real blue now, so
    // the aurora, icicles and white cards all have something to sit on.
    // Still light enough for the navy text everywhere.
    drawRect(
        Brush.verticalGradient(
            listOf(Color(0xFF9CC4EC), Color(0xFFCFE6F8), Color(0xFFF2F9FF)),
            startY = 0f, endY = size.height
        )
    )
    // Aurora ribbons drifting across the top of the sky.
    drawAuroraBand(t, 0.045f, 0.10f, Color(0xFF3FE8B0), 0f)
    drawAuroraBand(t, 0.10f, 0.085f, Color(0xFF4FD8E8), 2.1f)
    drawAuroraBand(t, 0.155f, 0.07f, Color(0xFFB79CED), 4.3f)
    // Twinkling stars in the upper sky.
    for (i in 0 until 36) {
        val tw = 0.25f + 0.75f * (0.5f + 0.5f * sin(t * (1.2f + hash01(i, 201)) + i * 2.7f))
        drawCircle(
            Color.White.copy(alpha = 0.75f * tw),
            1.2f + hash01(i, 202) * 1.8f,
            Offset(hash01(i, 203) * size.width, hash01(i, 204) * size.height * 0.34f)
        )
    }
    for (i in 0 until 5) {
        val tw = 0.3f + 0.7f * (0.5f + 0.5f * sin(t * 1.8f + i * 1.9f))
        drawSparkle(
            Offset(hash01(i, 205) * size.width, 0.04f * size.height + hash01(i, 206) * size.height * 0.22f),
            size.width * 0.016f, Color.White.copy(alpha = 0.85f * tw)
        )
    }
    // Icicles hanging from the top edge, tips glinting now and then.
    for (i in 0 until 11) {
        val x = (i + 0.25f + hash01(i, 207) * 0.5f) / 11f * size.width
        val len = size.height * (0.018f + hash01(i, 208) * 0.038f)
        drawIcicle(x, -2f, len, size.width * (0.016f + hash01(i, 209) * 0.012f))
        val glint = (sin(t * 1.5f + i * 2.9f) - 0.86f) / 0.14f
        if (glint > 0f) {
            drawSparkle(Offset(x, len), size.width * 0.014f * glint, Color.White.copy(alpha = 0.9f * glint))
        }
    }
    // A few big faint flakes drifting slowly.
    val flakeColor = Color(0xFF7FB2E5).copy(alpha = 0.40f)
    drawSnowflake(Offset(size.width * 0.88f, size.height * (0.10f + 0.012f * sin(t * 0.4f))), size.width * 0.055f, flakeColor, 2.5f)
    drawSnowflake(Offset(size.width * 0.10f, size.height * (0.32f + 0.012f * sin(t * 0.33f + 2f))), size.width * 0.040f, flakeColor, 2f)
    drawSnowflake(Offset(size.width * 0.84f, size.height * (0.60f + 0.012f * sin(t * 0.37f + 4f))), size.width * 0.045f, flakeColor, 2f)
    // Falling snow in three depth layers: far (tiny, slow, faint),
    // mid, and near (big soft flakes + a few drawn flakes tumbling).
    for (layer in 0 until 3) {
        val count = intArrayOf(55, 42, 20)[layer]
        val speedBase = floatArrayOf(0.016f, 0.030f, 0.052f)[layer]
        val rBase = floatArrayOf(1.1f, 2.0f, 3.4f)[layer]
        val alphaBase = floatArrayOf(0.40f, 0.62f, 0.92f)[layer]
        for (i in 0 until count) {
            val seed = layer * 100 + i
            val xFrac = hash01(seed, 21)
            val speed = speedBase * (0.7f + hash01(seed, 22) * 0.7f)
            val yFrac = (t * speed + hash01(seed, 23)) % 1f
            val sway = sin(t * (0.7f + hash01(seed, 24) * 0.8f) + seed * 2.1f) *
                size.width * (0.006f + layer * 0.007f)
            val r = rBase * (0.7f + hash01(seed, 25) * 0.7f)
            drawCircle(
                Color.White.copy(alpha = alphaBase * (0.7f + hash01(seed, 26) * 0.3f)),
                r, Offset(xFrac * size.width + sway, yFrac * size.height)
            )
        }
    }
    // Near drawn flakes, tumbling as they fall.
    for (i in 0 until 6) {
        val speed = 0.035f + hash01(i, 211) * 0.03f
        val yFrac = (t * speed + hash01(i, 212)) % 1f
        val sway = sin(t * 0.9f + i * 2.4f) * size.width * 0.02f
        val c = Offset(hash01(i, 213) * size.width + sway, yFrac * size.height)
        rotate(t * (14f + i * 5f) + i * 40f, c) {
            drawSnowflake(c, size.width * (0.016f + hash01(i, 214) * 0.012f),
                Color.White.copy(alpha = 0.85f), strokeWidth = 1.8f)
        }
    }
    // Pine forest along the bottom: pale back row, deeper front row,
    // translucent so list text over it stays readable.
    val forestBase = size.height * 1.005f
    for (i in 0 until 9) {
        val x = (i + hash01(i, 221) * 0.7f) / 8.4f * size.width
        val h = size.height * (0.13f + hash01(i, 222) * 0.07f)
        drawPine(x, forestBase, h, Color(0xFF6E9BB8).copy(alpha = 0.42f), snowAlpha = 0.55f)
    }
    for (i in 0 until 7) {
        val x = (i + 0.35f + hash01(i, 223) * 0.6f) / 6.8f * size.width
        val h = size.height * (0.10f + hash01(i, 224) * 0.055f)
        drawPine(x, forestBase, h, Color(0xFF35657F).copy(alpha = 0.52f), snowAlpha = 0.8f)
    }
    // Snowdrifts in front of the trees, glinting.
    val driftBack = Path().apply {
        moveTo(0f, size.height)
        quadraticBezierTo(size.width * 0.28f, size.height * 0.945f, size.width * 0.52f, size.height * 0.972f)
        quadraticBezierTo(size.width * 0.78f, size.height * 0.995f, size.width, size.height * 0.958f)
        lineTo(size.width, size.height)
        close()
    }
    drawPath(driftBack, Color(0xFFEAF4FD).copy(alpha = 0.9f))
    val driftFront = Path().apply {
        moveTo(0f, size.height)
        quadraticBezierTo(size.width * 0.22f, size.height * 0.972f, size.width * 0.48f, size.height * 0.99f)
        quadraticBezierTo(size.width * 0.74f, size.height * 1.005f, size.width, size.height * 0.982f)
        lineTo(size.width, size.height)
        close()
    }
    drawPath(driftFront, Color.White.copy(alpha = 0.95f))
    for (i in 0 until 10) {
        val tw = (sin(t * 2.2f + i * 3.1f) - 0.75f) / 0.25f
        if (tw > 0f) {
            drawSparkle(
                Offset(hash01(i, 231) * size.width, size.height * (0.965f + hash01(i, 232) * 0.028f)),
                size.width * 0.013f * tw, Color(0xFFBFE0FF).copy(alpha = 0.95f * tw)
            )
        }
    }
}

// ---------- Nature ----------

private fun DrawScope.drawNatureBackdrop(t: Float) {
    drawRect(
        Brush.verticalGradient(
            listOf(Color(0xFF2A6138), Color(0xFF1E4D2E), Color(0xFF143620)),
            startY = 0f, endY = size.height
        )
    )
    // Soft canopy light from the top.
    drawCircle(
        Brush.radialGradient(
            listOf(Color(0xFFF3E9CF).copy(alpha = 0.20f), Color(0xFFF3E9CF).copy(alpha = 0f)),
            center = Offset(size.width * 0.5f, -size.height * 0.1f),
            radius = size.width * 0.9f
        ),
        radius = size.width * 0.9f,
        center = Offset(size.width * 0.5f, -size.height * 0.1f)
    )
    // Leaf sprigs framing the top corners (mockup).
    drawLeafSprig(Offset(size.width * 0.02f, -size.height * 0.01f), size.width * 0.30f, mirror = false)
    drawLeafSprig(Offset(size.width * 0.98f, -size.height * 0.01f), size.width * 0.30f, mirror = true)
    // A few leaves drifting down.
    for (i in 0 until 8) {
        val xFrac = hash01(i, 31)
        val speed = 0.012f + hash01(i, 32) * 0.02f
        val yFrac = (t * speed + hash01(i, 33)) % 1f
        val sway = sin(t * 0.9f + i * 1.7f) * size.width * 0.03f
        val len = size.width * (0.035f + hash01(i, 34) * 0.03f)
        val angle = sin(t * 1.1f + i * 2.3f) * 55f + 140f
        drawLeaf(
            Offset(xFrac * size.width + sway, yFrac * size.height),
            len, angle,
            Color(0xFF6FB85E).copy(alpha = 0.45f + hash01(i, 35) * 0.3f)
        )
    }
}

/** A curved stem with alternating leaves, hanging from a top corner. */
fun DrawScope.drawLeafSprig(origin: Offset, length: Float, mirror: Boolean) {
    val dir = if (mirror) -1f else 1f
    val stemColor = Color(0xFF8BD17C).copy(alpha = 0.55f)
    val leafColors = listOf(
        Color(0xFFA8C686).copy(alpha = 0.75f),
        Color(0xFF7FB069).copy(alpha = 0.75f),
        Color(0xFF5C9466).copy(alpha = 0.75f)
    )
    // Stem: quadratic curve sweeping down and inward.
    val end = Offset(origin.x + dir * length * 0.85f, origin.y + length * 0.55f)
    val ctrl = Offset(origin.x + dir * length * 0.25f, origin.y + length * 0.42f)
    val stem = Path().apply {
        moveTo(origin.x, origin.y)
        quadraticBezierTo(ctrl.x, ctrl.y, end.x, end.y)
    }
    drawPath(stem, stemColor, style = Stroke(width = 3f, cap = StrokeCap.Round))
    // Leaves along the curve (quadratic Bezier points).
    for (i in 0 until 7) {
        val u = 0.12f + i * 0.13f
        val px = (1 - u) * (1 - u) * origin.x + 2 * (1 - u) * u * ctrl.x + u * u * end.x
        val py = (1 - u) * (1 - u) * origin.y + 2 * (1 - u) * u * ctrl.y + u * u * end.y
        val leafLen = length * (0.30f - u * 0.13f)
        val side = if (i % 2 == 0) 1f else -1f
        drawLeaf(
            Offset(px, py), leafLen,
            angleDeg = dir * (55f + side * 38f),
            color = leafColors[i % leafColors.size]
        )
    }
}

// ---------- Cloud ----------

private fun DrawScope.drawCloudBackdrop(t: Float) {
    drawRect(
        Brush.verticalGradient(
            listOf(Color(0xFFA8D8F8), Color(0xFFD9EEFB), Color(0xFFF9DCEC)),
            startY = 0f, endY = size.height
        )
    )
    // Sun glow behind disc + soft rainbow.
    val sunC = Offset(size.width * 0.82f, size.height * 0.14f)
    drawCircle(Brush.radialGradient(listOf(Color(0xFFFFE9A8).copy(alpha = 0.55f), Color(0xFFFFE9A8).copy(alpha = 0f)), center = sunC, radius = size.width * 0.34f), size.width * 0.34f, sunC)
    drawCircle(Color(0xFFFFF3C2), size.minDimension * 0.062f, sunC)
    val rainbowCols = listOf(Color(0xFFF7B8D0), Color(0xFFFBD9A8), Color(0xFFF9F3B8), Color(0xFFB8E6C9), Color(0xFFA8D8F8))
    for ((i, col) in rainbowCols.withIndex()) {
        val r = size.width * (0.42f - i * 0.028f)
        drawArc(col.copy(alpha = 0.42f), startAngle = 180f, sweepAngle = 180f, useCenter = false,
            topLeft = Offset(size.width * 0.18f - r, size.height * 0.42f - r), size = Size(r * 2, r * 2),
            style = Stroke(width = size.width * 0.026f, cap = StrokeCap.Round))
    }
    // Drifting clouds at a few depths.
    for (i in 0 until 8) {
        val speed = 0.004f + hash01(i, 41) * 0.008f
        val xFrac = ((hash01(i, 42) + t * speed) % 1.3f) - 0.15f
        val yFrac = 0.06f + hash01(i, 43) * 0.8f
        val w = size.width * (0.28f + hash01(i, 44) * 0.34f)
        val alpha = 0.62f + hash01(i, 45) * 0.34f
        drawCloudBlob(Offset(xFrac * size.width, yFrac * size.height), w, Color.White.copy(alpha = alpha))
    }
    // Twinkling sparkles.
    for (i in 0 until 12) {
        val tw = 0.35f + 0.65f * (0.5f + 0.5f * sin(t * 2f + i * 1.9f))
        drawSparkle(
            Offset(hash01(i, 46) * size.width, hash01(i, 47) * size.height * 0.7f),
            size.width * 0.014f,
            Color.White.copy(alpha = 0.7f * tw)
        )
    }
}

// ---------- Frutiger Aero (app backdrop; the player has its own tank) ----------

private fun DrawScope.drawFrutigerBackdrop(t: Float) {
    drawRect(
        Brush.verticalGradient(
            listOf(Color(0xFF9FE3F7), Color(0xFFCDEFF7), Color(0xFFE6FBFF)),
            startY = 0f, endY = size.height
        )
    )
    val sunC = Offset(size.width * 0.84f, size.height * 0.13f)
    drawCircle(Brush.radialGradient(listOf(Color(0xFFFFF3C2).copy(alpha = 0.60f), Color(0xFFFFF3C2).copy(alpha = 0f)), center = sunC, radius = size.width * 0.36f), size.width * 0.36f, sunC)
    drawCircle(Color(0xFFFFF8D6), size.minDimension * 0.060f, sunC)
    for (i in 0 until 5) {
        val u = ((hash01(i, 4161) + t * 0.007f) % 1.3f) - 0.15f
        drawCloudBlob(Offset(u * size.width, size.height * (0.08f + hash01(i, 4162) * 0.30f)),
            size.width * (0.26f + hash01(i, 4163) * 0.18f), Color.White.copy(alpha = 0.88f))
    }
    // Diagonal light rays.
    for (i in 0 until 4) {
        val x0 = size.width * (0.08f + i * 0.26f)
        val ray = Path().apply {
            moveTo(x0, 0f)
            lineTo(x0 + size.width * 0.10f, 0f)
            lineTo(x0 - size.width * 0.16f, size.height * 0.75f)
            lineTo(x0 - size.width * 0.30f, size.height * 0.75f)
            close()
        }
        drawPath(ray, Color.White.copy(alpha = 0.10f))
    }
    // Glossy bubbles floating up.
    for (i in 0 until 20) {
        val xFrac = hash01(i, 51)
        val speed = 0.014f + hash01(i, 52) * 0.03f
        val yFrac = 1f - ((t * speed + hash01(i, 53)) % 1f)
        val wobble = sin(t * 1.4f + i * 1.1f) * size.width * 0.008f
        val r = size.width * (0.010f + hash01(i, 54) * 0.026f)
        drawBubble(Offset(xFrac * size.width + wobble, yFrac * size.height), r, alpha = 0.6f)
    }
    // A couple of tiny fish drifting through the home screen.
    val fish = listOf(
        FishSpec(Color(0xFFFF8A3D), Color(0xFFFFE3C2), Color(0xFFFF8A3D), Color.White, 0.30f, 0.020f, 0.15f, 0.9f),
        FishSpec(Color(0xFF3D7BFF), Color(0xFFBFE0FF), Color(0xFFFFD93D), null, 0.55f, 0.015f, 0.65f, 0.8f),
        FishSpec(Color(0xFFFFD93D), Color(0xFFFFF3B0), Color(0xFFFFD93D), null, 0.72f, 0.024f, 0.40f, 0.7f)
    )
    for (spec in fish) {
        val xFrac = ((t * spec.speed + spec.phase) % 1.25f) - 0.12f
        val bob = sin(t * 2f + spec.phase * 9f) * size.height * 0.006f
        drawFish(
            Offset(xFrac * size.width, spec.yFrac * size.height + bob),
            length = size.width * 0.11f * spec.scale, spec = spec, t = t
        )
    }
    // Grass along the bottom, swaying.
    drawGrassBand(t, baseY = size.height, height = size.height * 0.055f)
    // Sparkles.
    for (i in 0 until 8) {
        val tw = 0.3f + 0.7f * (0.5f + 0.5f * sin(t * 2.4f + i * 2.2f))
        drawSparkle(
            Offset(hash01(i, 55) * size.width, hash01(i, 56) * size.height * 0.5f),
            size.width * 0.016f,
            Color.White.copy(alpha = 0.8f * tw)
        )
    }
}

/** Swaying grass blades across the full width, rooted at [baseY]. */
fun DrawScope.drawGrassBand(t: Float, baseY: Float, height: Float) {
    val greens = listOf(Color(0xFF5FBF4D), Color(0xFF7ED957), Color(0xFF3E9B35), Color(0xFF9BE15D))
    val blades = 46
    for (i in 0 until blades) {
        val x = (i + hash01(i, 61) * 0.8f) / blades * size.width
        val h = height * (0.55f + hash01(i, 62) * 0.7f)
        val sway = sin(t * 1.5f + i * 0.7f) * height * 0.16f
        val w = size.width * 0.008f + 2f
        val blade = Path().apply {
            moveTo(x - w, baseY)
            quadraticBezierTo(x - w * 0.4f, baseY - h * 0.6f, x + sway, baseY - h)
            quadraticBezierTo(x + w * 0.4f, baseY - h * 0.6f, x + w, baseY)
            close()
        }
        drawPath(blade, greens[i % greens.size].copy(alpha = 0.9f))
    }
}

// ---------- Fish (shared by backdrop + aquarium player) ----------

/** One drawn fish: colours + swim lane. [speed] is screen-widths/sec,
 *  [phase] offsets its position so fish do not swim in lockstep. */
data class FishSpec(
    val body: Color,
    val belly: Color,
    val fin: Color,
    val stripe: Color?,
    val yFrac: Float,
    val speed: Float,
    val phase: Float,
    val scale: Float
)

/** Draws a fish facing right, centred at [center], nose-to-tail [length].
 *  Tail wags with [t]; stripes/belly are clipped to the body silhouette. */
fun DrawScope.drawFish(center: Offset, length: Float, spec: FishSpec, t: Float) {
    val h = length * 0.44f
    val nose = Offset(center.x + length * 0.5f, center.y)
    val tailBase = Offset(center.x - length * 0.30f, center.y)
    val wag = sin(t * 9f + spec.phase * 17f) * length * 0.07f

    // Tail fin (behind body), wagging.
    val tail = Path().apply {
        moveTo(tailBase.x + length * 0.04f, center.y - h * 0.16f)
        quadraticBezierTo(
            center.x - length * 0.44f, center.y - h * 0.42f + wag,
            center.x - length * 0.52f, center.y - h * 0.48f + wag
        )
        quadraticBezierTo(
            center.x - length * 0.40f, center.y + wag * 0.6f,
            center.x - length * 0.52f, center.y + h * 0.48f + wag
        )
        quadraticBezierTo(
            center.x - length * 0.44f, center.y + h * 0.42f + wag,
            tailBase.x + length * 0.04f, center.y + h * 0.16f
        )
        close()
    }
    drawPath(tail, spec.fin)

    // Body silhouette.
    val body = Path().apply {
        moveTo(nose.x, nose.y)
        quadraticBezierTo(center.x + length * 0.18f, center.y - h * 0.62f, tailBase.x, center.y - h * 0.30f)
        quadraticBezierTo(center.x - length * 0.38f, center.y, tailBase.x, center.y + h * 0.30f)
        quadraticBezierTo(center.x + length * 0.18f, center.y + h * 0.62f, nose.x, nose.y)
        close()
    }
    drawPath(body, spec.body)
    clipPath(body) {
        // Pale belly.
        drawOval(
            spec.belly.copy(alpha = 0.85f),
            topLeft = Offset(center.x - length * 0.34f, center.y + h * 0.05f),
            size = Size(length * 0.78f, h * 0.62f)
        )
        // Stripes (clownfish-style bands).
        if (spec.stripe != null) {
            for ((fx, fw) in listOf(0.20f to 0.11f, -0.06f to 0.13f, -0.28f to 0.09f)) {
                rotate(12f, Offset(center.x + length * fx, center.y)) {
                    drawRect(
                        spec.stripe,
                        topLeft = Offset(center.x + length * (fx - fw / 2), center.y - h * 0.7f),
                        size = Size(length * fw, h * 1.4f)
                    )
                }
            }
        }
        // Glossy top highlight — the Frutiger shine.
        drawOval(
            Color.White.copy(alpha = 0.35f),
            topLeft = Offset(center.x - length * 0.18f, center.y - h * 0.52f),
            size = Size(length * 0.52f, h * 0.30f)
        )
    }
    // Dorsal fin.
    val dorsal = Path().apply {
        moveTo(center.x + length * 0.10f, center.y - h * 0.40f)
        quadraticBezierTo(center.x - length * 0.06f, center.y - h * 0.78f, center.x - length * 0.24f, center.y - h * 0.34f)
        quadraticBezierTo(center.x - length * 0.05f, center.y - h * 0.28f, center.x + length * 0.10f, center.y - h * 0.40f)
        close()
    }
    drawPath(dorsal, spec.fin.copy(alpha = 0.9f))
    // Pectoral fin, flapping gently.
    val flap = sin(t * 7f + spec.phase * 13f) * 14f
    rotate(-24f + flap, Offset(center.x + length * 0.08f, center.y + h * 0.12f)) {
        drawOval(
            spec.fin.copy(alpha = 0.85f),
            topLeft = Offset(center.x - length * 0.02f, center.y + h * 0.02f),
            size = Size(length * 0.24f, h * 0.30f)
        )
    }
    // Gill curve + eye.
    drawArc(
        Color.Black.copy(alpha = 0.18f),
        startAngle = -55f, sweepAngle = 110f, useCenter = false,
        topLeft = Offset(center.x + length * 0.10f, center.y - h * 0.34f),
        size = Size(length * 0.26f, h * 0.68f),
        style = Stroke(width = length * 0.018f + 1f, cap = StrokeCap.Round)
    )
    val eye = Offset(center.x + length * 0.33f, center.y - h * 0.12f)
    drawCircle(Color.White, length * 0.055f, eye)
    drawCircle(Color(0xFF10222E), length * 0.032f, Offset(eye.x + length * 0.012f, eye.y))
    drawCircle(Color.White, length * 0.012f, Offset(eye.x + length * 0.022f, eye.y - length * 0.014f))
}

/** Swaying seaweed blades rooted at [baseY] around [centerX]. */
fun DrawScope.drawSeaweed(centerX: Float, baseY: Float, height: Float, t: Float, seed: Int) {
    val greens = listOf(Color(0xFF2E9E5B), Color(0xFF3FBF72), Color(0xFF1F7A4D), Color(0xFF57D98D))
    for (i in 0 until 6) {
        val x = centerX + (hash01(seed + i, 71) - 0.5f) * height * 0.55f
        val h = height * (0.55f + hash01(seed + i, 72) * 0.65f)
        val sway = sin(t * 1.2f + seed + i * 0.9f) * height * 0.09f
        val w = height * 0.045f + 2f
        val blade = Path().apply {
            moveTo(x - w, baseY)
            quadraticBezierTo(x - w + sway * 0.4f, baseY - h * 0.55f, x + sway, baseY - h)
            quadraticBezierTo(x + w + sway * 0.4f, baseY - h * 0.55f, x + w, baseY)
            close()
        }
        drawPath(blade, greens[(seed + i) % greens.size].copy(alpha = 0.92f))
    }
}

/** Branching coral: recursive tapered limbs from a base point. */
fun DrawScope.drawCoral(base: Offset, height: Float, color: Color, seed: Int) {
    fun branch(from: Offset, angleDeg: Float, len: Float, width: Float, depth: Int, salt: Int) {
        val rad = angleDeg * PI / 180.0
        val to = Offset(
            from.x + cos(rad).toFloat() * len,
            from.y + sin(rad).toFloat() * len
        )
        drawLine(color, from, to, width, StrokeCap.Round)
        drawCircle(color.copy(alpha = 0.9f), width * 0.62f, to)
        if (depth <= 0) return
        val spread = 24f + hash01(salt, 81) * 22f
        branch(to, angleDeg - spread, len * 0.72f, width * 0.72f, depth - 1, salt * 2 + 1)
        branch(to, angleDeg + spread * 0.85f, len * 0.68f, width * 0.70f, depth - 1, salt * 2 + 2)
        if (depth == 3) {
            branch(to, angleDeg + (hash01(salt, 82) - 0.5f) * 16f, len * 0.8f, width * 0.78f, depth - 1, salt * 2 + 3)
        }
    }
    branch(base, -90f, height * 0.42f, height * 0.075f + 2f, 3, seed + 1)
}

/** Small theme motif for the Home header (wave / flake / leaf / cloud /
 *  droplet), echoing the TVA clock emblem's role for its theme. */
@Composable
fun ThemeMotifIcon(themeId: AppThemeId, modifier: Modifier = Modifier) {
    if (themeId !in DECOR_THEMES) return
    val p = paletteFor(themeId)
    Canvas(modifier) {
        val c = center
        val r = size.minDimension / 2
        when (themeId) {
            AppThemeId.OCEAN -> {
                // Curling wave.
                val wave = Path().apply {
                    moveTo(c.x - r * 0.9f, c.y + r * 0.55f)
                    quadraticBezierTo(c.x - r * 0.2f, c.y - r * 0.85f, c.x + r * 0.55f, c.y - r * 0.55f)
                    quadraticBezierTo(c.x + r * 0.95f, c.y - r * 0.35f, c.x + r * 0.72f, c.y + r * 0.05f)
                    quadraticBezierTo(c.x + r * 0.45f, c.y - r * 0.28f, c.x + r * 0.30f, c.y + r * 0.02f)
                    quadraticBezierTo(c.x + r * 0.05f, c.y + r * 0.55f, c.x - r * 0.35f, c.y + r * 0.62f)
                    close()
                }
                drawPath(wave, p.accent)
                drawBubble(Offset(c.x + r * 0.72f, c.y - r * 0.62f), r * 0.20f, 0.8f)
                drawBubble(Offset(c.x - r * 0.72f, c.y - r * 0.30f), r * 0.13f, 0.7f)
            }
            AppThemeId.SNOW -> drawSnowflake(c, r * 0.92f, p.accent, strokeWidth = r * 0.11f)
            AppThemeId.NATURE -> {
                drawLeaf(Offset(c.x, c.y + r * 0.85f), r * 1.7f, 18f, Color(0xFF7FB069))
                drawLeaf(Offset(c.x - r * 0.18f, c.y + r * 0.85f), r * 1.35f, -32f, Color(0xFFA8C686))
            }
            AppThemeId.CLOUD -> {
                drawCloudBlob(Offset(c.x, c.y + r * 0.08f), r * 1.9f, Color.White)
                drawCloudBlob(Offset(c.x, c.y + r * 0.02f), r * 1.9f, p.accent.copy(alpha = 0.18f))
                // Sleepy face, like the mockup's cloud.
                drawCircle(p.text, r * 0.07f, Offset(c.x - r * 0.28f, c.y + r * 0.05f))
                drawCircle(p.text, r * 0.07f, Offset(c.x + r * 0.28f, c.y + r * 0.05f))
                drawArc(
                    p.text, startAngle = 15f, sweepAngle = 150f, useCenter = false,
                    topLeft = Offset(c.x - r * 0.22f, c.y - r * 0.10f),
                    size = Size(r * 0.44f, r * 0.40f),
                    style = Stroke(width = r * 0.07f, cap = StrokeCap.Round)
                )
                drawCircle(Color(0xFFF7B8D0).copy(alpha = 0.8f), r * 0.13f, Offset(c.x - r * 0.52f, c.y + r * 0.22f))
                drawCircle(Color(0xFFF7B8D0).copy(alpha = 0.8f), r * 0.13f, Offset(c.x + r * 0.52f, c.y + r * 0.22f))
            }
            AppThemeId.FRUTIGER_AERO -> {
                // Water droplet with a tiny fish inside.
                val drop = Path().apply {
                    moveTo(c.x, c.y - r * 0.95f)
                    quadraticBezierTo(c.x + r * 0.78f, c.y + r * 0.05f, c.x + r * 0.62f, c.y + r * 0.55f)
                    quadraticBezierTo(c.x + r * 0.40f, c.y + r * 0.95f, c.x, c.y + r * 0.95f)
                    quadraticBezierTo(c.x - r * 0.40f, c.y + r * 0.95f, c.x - r * 0.62f, c.y + r * 0.55f)
                    quadraticBezierTo(c.x - r * 0.78f, c.y + r * 0.05f, c.x, c.y - r * 0.95f)
                    close()
                }
                drawPath(
                    drop,
                    Brush.verticalGradient(
                        listOf(Color(0xFFBDEBF5).copy(alpha = 0.65f), Color(0xFF0FA3C8).copy(alpha = 0.75f)),
                        startY = c.y - r, endY = c.y + r
                    )
                )
                drawPath(drop, Color.White.copy(alpha = 0.8f), style = Stroke(width = r * 0.06f))
                drawFish(
                    Offset(c.x, c.y + r * 0.42f), r * 0.85f,
                    FishSpec(Color(0xFFFF8A3D), Color(0xFFFFE3C2), Color(0xFFFF8A3D), Color.White, 0f, 0f, 0.3f, 1f),
                    t = 0.8f
                )
                drawBubble(Offset(c.x + r * 0.78f, c.y - r * 0.55f), r * 0.18f, 0.8f)
            }
            AppThemeId.GALAXY -> {
                // Ringed planet.
                rotate(-18f, c) {
                    drawOval(
                        Color(0xFFF2C879),
                        topLeft = Offset(c.x - r * 0.98f, c.y - r * 0.24f),
                        size = Size(r * 1.96f, r * 0.48f),
                        style = Stroke(width = r * 0.13f)
                    )
                }
                drawCircle(
                    Brush.radialGradient(
                        listOf(Color(0xFFE6DCFF), Color(0xFF8B5CF6), Color(0xFF3B2A7A)),
                        center = Offset(c.x - r * 0.2f, c.y - r * 0.2f), radius = r * 0.95f
                    ), r * 0.58f, c
                )
                drawSparkle(Offset(c.x + r * 0.72f, c.y - r * 0.68f), r * 0.20f, Color(0xFFFFE9B8))
            }
            AppThemeId.SAKURA -> drawBlossom(c, r * 0.95f, Color(0xFFF7C8D8), seed = 3)
            AppThemeId.VAPORWAVE -> {
                // Striped sun over grid lines.
                drawStripedSun(Offset(c.x, c.y - r * 0.18f), r * 0.62f)
                for (i in 0 until 3) {
                    val y = c.y + r * (0.52f + i * 0.20f)
                    drawLine(
                        Color(0xFF00E5FF).copy(alpha = 0.85f - i * 0.2f),
                        Offset(c.x - r * (0.55f + i * 0.22f), y),
                        Offset(c.x + r * (0.55f + i * 0.22f), y),
                        r * 0.07f, StrokeCap.Round
                    )
                }
            }
            AppThemeId.RAINY_DAY -> {
                // Rain cloud with amber-lit drops.
                drawCloudBlob(Offset(c.x, c.y - r * 0.28f), r * 1.7f, Color(0xFF9FB6C9))
                for (i in -1..1) {
                    val x = c.x + i * r * 0.48f
                    drawLine(
                        Color(0xFFF2B25C), Offset(x, c.y + r * 0.22f),
                        Offset(x - r * 0.10f, c.y + r * 0.62f), r * 0.10f, StrokeCap.Round
                    )
                    drawDroplet(Offset(x - r * 0.13f, c.y + r * 0.80f), r * 0.13f, alpha = 0.95f)
                }
            }
            AppThemeId.COZY_CAFE -> drawCoffeeCup(c, r * 1.15f, 0.8f, steamAlpha = 0.8f)
            AppThemeId.PIXEL_ARCADE -> {
                drawPixelHeart(Offset(c.x - r * 0.42f, c.y + r * 0.10f), r * 0.34f, Color(0xFFFF4FA3))
                drawPixelStar(Offset(c.x + r * 0.48f, c.y - r * 0.42f), r * 0.36f, Color(0xFFFFE14D))
                drawPixelGrass(0f, c.y + r * 0.92f, size.width, r * 0.30f, 0.8f)
            }
            AppThemeId.V8_ENGINE -> drawTachDial(c, r * 0.95f, rev = 0.62f, t = 0.8f)
            AppThemeId.COMMAND_CENTER -> drawRadar(c, r * 0.95f, 0.8f)
            AppThemeId.AQUA -> drawGelOrb(c, r * 0.92f, 0.8f)
            AppThemeId.METRO -> {
                drawRect(Color(0xFF00A8E8), topLeft = Offset(c.x - r * 0.92f, c.y - r * 0.92f), size = Size(r * 0.86f, r * 0.86f))
                drawRect(Color(0xFFE83E8C), topLeft = Offset(c.x + r * 0.06f, c.y - r * 0.92f), size = Size(r * 0.86f, r * 0.86f))
                drawRect(Color(0xFF8BD12E), topLeft = Offset(c.x - r * 0.92f, c.y + r * 0.06f), size = Size(r * 0.86f, r * 0.86f))
                drawRect(Color(0xFFF2A93B), topLeft = Offset(c.x + r * 0.06f, c.y + r * 0.06f), size = Size(r * 0.86f, r * 0.86f))
            }
            AppThemeId.AURORA -> {
                drawAuroraRibbons(0.8f, topFrac = 0.05f, heightFrac = 0.9f)
                drawCircle(Color.White.copy(alpha = 0.9f), r * 0.07f, Offset(c.x + r * 0.6f, c.y + r * 0.55f))
            }
            AppThemeId.MOUNTAIN_RIVER -> drawMountainPeak(c, r * 1.05f, 0.8f)
            AppThemeId.ON_THE_MOON -> drawEarthSphere(c, r * 0.92f, 0.8f)
            AppThemeId.MOONLIGHT -> drawFullMoon(c, r * 0.92f, 0.8f)
            AppThemeId.CHIIKAWA -> drawPalsMotifIcon(PalsKind.CHIIKAWA, c, r)
            AppThemeId.HACHIWARE -> drawPalsMotifIcon(PalsKind.HACHIWARE, c, r)
            AppThemeId.USAGI -> drawPalsMotifIcon(PalsKind.USAGI, c, r)
            AppThemeId.MOMONGA -> drawPalsMotifIcon(PalsKind.MOMONGA, c, r)
            AppThemeId.CINNAMOROLL -> drawPalsMotifIcon(PalsKind.CINNAMOROLL, c, r)
            AppThemeId.TOTORO_FOREST -> drawGhibliMotif(GhibliKind.TOTORO, c, r)
            AppThemeId.SPIRITED_BATHHOUSE -> drawGhibliMotif(GhibliKind.BATHHOUSE, c, r)
            AppThemeId.HOWL_CASTLE -> drawGhibliMotif(GhibliKind.HOWL, c, r)
            AppThemeId.KIKI_DELIVERY -> drawGhibliMotif(GhibliKind.KIKI, c, r)
            AppThemeId.PONYO_OCEAN -> drawGhibliMotif(GhibliKind.PONYO, c, r)
            AppThemeId.LAPUTA_SKY -> drawGhibliMotif(GhibliKind.LAPUTA, c, r)
            AppThemeId.MONONOKE_FOREST -> drawGhibliMotif(GhibliKind.MONONOKE, c, r)
            AppThemeId.ARRIETTY_GARDEN -> drawGhibliMotif(GhibliKind.ARRIETTY, c, r)
            AppThemeId.WHISPER_HEART -> drawGhibliMotif(GhibliKind.WHISPER, c, r)
            AppThemeId.WIND_RISES -> drawGhibliMotif(GhibliKind.WIND, c, r)
            else -> {}
        }
    }
}

// ---------- Themed mini-player "song bar" (v2.7) ----------

/**
 * Background + progress for the mini player, one living identity per
 * theme. the owner loved the Frutiger glass bar and the Ocean bar and asked
 * for the same treatment everywhere — "I really love the animations" —
 * so every bar has animated accents (rising bubbles, falling snow, a
 * fish swimming through, fireflies, a shooting star, the TVA ECG line
 * as the progress track). Drawn behind the bar's content (art / title /
 * buttons); [progress] is 0..1. Animation time comes from
 * rememberAnimatedSeconds — RESUMED-only, ~30 fps, draw-phase only,
 * nothing moves while backgrounded.
 */
fun DrawScope.drawMiniBarDecor(themeId: AppThemeId, p: Palette, t: Float, progress: Float) {
    val prog = progress.coerceIn(0f, 1f)
    when (themeId) {
        AppThemeId.PASTEL_DREAM -> drawPastelBar(t, prog)
        AppThemeId.COTTON_CANDY -> drawCottonCandyBar(t, prog)
        AppThemeId.MIDNIGHT -> drawMidnightBar(t, prog)
        AppThemeId.MATCHA -> drawMatchaBar(t, prog)
        AppThemeId.SUNSET -> drawSunsetBar(t, prog)
        AppThemeId.TVA -> drawTvaBar(t, prog)
        AppThemeId.OCEAN -> drawOceanBar(t, prog)
        AppThemeId.SNOW -> drawSnowBar(t, prog)
        AppThemeId.NATURE -> drawNatureBar(t, prog)
        AppThemeId.CLOUD -> drawCloudBar(t, prog)
        AppThemeId.FRUTIGER_AERO -> drawFrutigerBar(t, prog)
        AppThemeId.GALAXY -> drawGalaxyBar(t, prog)
        AppThemeId.SAKURA -> drawSakuraBar(t, prog)
        AppThemeId.VAPORWAVE -> drawVaporwaveBar(t, prog)
        AppThemeId.RAINY_DAY -> drawRainyBar(t, prog)
        AppThemeId.COZY_CAFE -> drawCafeBar(t, prog)
        AppThemeId.PIXEL_ARCADE -> drawPixelBar(t, prog)
        AppThemeId.V8_ENGINE -> drawV8Bar(t, prog)
        AppThemeId.COMMAND_CENTER -> drawCommandBar(t, prog)
        AppThemeId.AQUA -> drawAquaBar(t, prog)
        AppThemeId.METRO -> drawMetroBar(t, prog)
        AppThemeId.AURORA -> drawAuroraBar(t, prog)
        AppThemeId.MOUNTAIN_RIVER -> drawMountainBar(t, prog)
        AppThemeId.ON_THE_MOON -> drawOnMoonBar(t, prog)
        AppThemeId.MOONLIGHT -> drawMoonlightBar(t, prog)
        AppThemeId.CHIIKAWA -> drawPalsBar(PalsKind.CHIIKAWA, t, prog)
        AppThemeId.HACHIWARE -> drawPalsBar(PalsKind.HACHIWARE, t, prog)
        AppThemeId.USAGI -> drawPalsBar(PalsKind.USAGI, t, prog)
        AppThemeId.MOMONGA -> drawPalsBar(PalsKind.MOMONGA, t, prog)
        AppThemeId.CINNAMOROLL -> drawPalsBar(PalsKind.CINNAMOROLL, t, prog)
        AppThemeId.TOTORO_FOREST -> drawGhibliBar(GhibliKind.TOTORO, t, prog)
        AppThemeId.SPIRITED_BATHHOUSE -> drawGhibliBar(GhibliKind.BATHHOUSE, t, prog)
        AppThemeId.HOWL_CASTLE -> drawGhibliBar(GhibliKind.HOWL, t, prog)
        AppThemeId.KIKI_DELIVERY -> drawGhibliBar(GhibliKind.KIKI, t, prog)
        AppThemeId.PONYO_OCEAN -> drawGhibliBar(GhibliKind.PONYO, t, prog)
        AppThemeId.LAPUTA_SKY -> drawGhibliBar(GhibliKind.LAPUTA, t, prog)
        AppThemeId.MONONOKE_FOREST -> drawGhibliBar(GhibliKind.MONONOKE, t, prog)
        AppThemeId.ARRIETTY_GARDEN -> drawGhibliBar(GhibliKind.ARRIETTY, t, prog)
        AppThemeId.WHISPER_HEART -> drawGhibliBar(GhibliKind.WHISPER, t, prog)
        AppThemeId.WIND_RISES -> drawGhibliBar(GhibliKind.WIND, t, prog)
    }
    // Rim so the bar separates from the backdrop on every theme.
    val radius = if (themeId == AppThemeId.CLOUD) 26.dp.toPx() else 20.dp.toPx()
    drawRoundRect(
        color = if (p.isLight) p.accent.copy(alpha = 0.35f) else Color.White.copy(alpha = 0.20f),
        topLeft = Offset(0.75f, 0.75f),
        size = Size(size.width - 1.5f, size.height - 1.5f),
        cornerRadius = CornerRadius(radius, radius),
        style = Stroke(width = 1.5f)
    )
}

/** Standard progress line along the bar's bottom edge. */
private fun DrawScope.drawBarProgress(
    prog: Float, track: Color, fill: Brush, thumbColor: Color?, thumbRim: Color? = null
) {
    val y = size.height - 6.5.dp.toPx()
    val x0 = 16.dp.toPx()
    val x1 = size.width - 16.dp.toPx()
    val w = 3.dp.toPx()
    drawLine(track, Offset(x0, y), Offset(x1, y), w, StrokeCap.Round)
    val px = x0 + (x1 - x0) * prog
    if (prog > 0.001f) {
        drawLine(fill, Offset(x0, y), Offset(px, y), w, StrokeCap.Round)
    }
    if (thumbColor != null) {
        if (thumbRim != null) drawCircle(thumbRim, 5.dp.toPx(), Offset(px, y))
        drawCircle(thumbColor, 4.dp.toPx(), Offset(px, y))
    }
}

private fun DrawScope.barGradient(top: Color, bottom: Color) {
    drawRect(Brush.verticalGradient(listOf(top, bottom), startY = 0f, endY = size.height))
}

/** Twinkling star field inside the bar. */
private fun DrawScope.drawBarStars(t: Float, count: Int, salt: Int, maxAlpha: Float) {
    for (i in 0 until count) {
        val tw = 0.25f + 0.75f * (0.5f + 0.5f * sin(t * (1.1f + hash01(i, salt)) + i * 2.7f))
        drawCircle(
            Color.White.copy(alpha = maxAlpha * tw),
            1.1f + hash01(i, salt + 1) * 1.6f,
            Offset(hash01(i, salt + 2) * size.width, hash01(i, salt + 3) * size.height * 0.78f)
        )
    }
}

private fun DrawScope.drawPastelBar(t: Float, prog: Float) {
    barGradient(Color(0xFF3B3454), Color(0xFF272236))
    // Soft pink/lavender glow orbs drifting.
    val orbs = listOf(Color(0xFFF5A8C4), Color(0xFFC3B2F5), Color(0xFFF5A8C4), Color(0xFF9AD1F5))
    for (i in orbs.indices) {
        val cx = size.width * (0.16f + i * 0.24f) + sin(t * 0.5f + i * 1.8f) * size.width * 0.02f
        val cy = size.height * (0.38f + 0.2f * sin(t * 0.4f + i * 2.3f))
        val r = size.height * 0.55f
        drawCircle(
            Brush.radialGradient(
                listOf(orbs[i].copy(alpha = 0.26f), orbs[i].copy(alpha = 0f)),
                center = Offset(cx, cy), radius = r
            ), r, Offset(cx, cy)
        )
    }
    drawBarStars(t, 16, 301, 0.8f)
    drawBarProgress(
        prog, Color.White.copy(alpha = 0.18f),
        Brush.horizontalGradient(listOf(Color(0xFFC3B2F5), Color(0xFFF5A8C4))),
        thumbColor = Color.White, thumbRim = Color(0xFFF5A8C4)
    )
}

/** Small heart, centred at [center], roughly [s] wide. */
private fun DrawScope.drawHeart(center: Offset, s: Float, color: Color) {
    val path = Path().apply {
        moveTo(center.x, center.y + s * 0.38f)
        cubicTo(
            center.x - s * 0.95f, center.y - s * 0.08f,
            center.x - s * 0.48f, center.y - s * 0.78f,
            center.x, center.y - s * 0.26f
        )
        cubicTo(
            center.x + s * 0.48f, center.y - s * 0.78f,
            center.x + s * 0.95f, center.y - s * 0.08f,
            center.x, center.y + s * 0.38f
        )
        close()
    }
    drawPath(path, color)
}

/** Rotating lollipop swirl (candy pie slices). */
private fun DrawScope.drawCandySwirl(center: Offset, radius: Float, t: Float) {
    val colors = listOf(
        Color(0xFFE5568C).copy(alpha = 0.50f),
        Color.White.copy(alpha = 0.65f),
        Color(0xFF8FB8F5).copy(alpha = 0.50f)
    )
    rotate(t * 26f, center) {
        for (i in 0 until 6) {
            drawArc(
                colors[i % colors.size], startAngle = i * 60f, sweepAngle = 58f, useCenter = true,
                topLeft = Offset(center.x - radius, center.y - radius),
                size = Size(radius * 2, radius * 2)
            )
        }
    }
    drawCircle(Color.White.copy(alpha = 0.9f), radius * 0.30f, center)
    drawCircle(Color(0xFFE5568C).copy(alpha = 0.55f), radius * 0.30f, center, style = Stroke(width = 1.5f))
}

private fun DrawScope.drawCottonCandyBar(t: Float, prog: Float) {
    barGradient(Color(0xFFFFFFFF), Color(0xFFFDE7F0))
    // Lollipop swirls peeking from the corners, slowly turning.
    drawCandySwirl(Offset(size.width * 0.015f, size.height * 1.02f), size.height * 0.62f, t)
    drawCandySwirl(Offset(size.width * 0.985f, -size.height * 0.05f), size.height * 0.55f, -t)
    // Little hearts floating up.
    for (i in 0 until 6) {
        val speed = 0.10f + hash01(i, 311) * 0.08f
        val yFrac = 1f - ((t * speed + hash01(i, 312)) % 1f)
        val sway = sin(t * 1.6f + i * 2.2f) * size.width * 0.012f
        val fade = sin(yFrac * PI.toFloat()).coerceIn(0f, 1f)
        drawHeart(
            Offset((0.14f + hash01(i, 313) * 0.72f) * size.width + sway, yFrac * size.height),
            size.height * (0.13f + hash01(i, 314) * 0.08f),
            Color(0xFFE5568C).copy(alpha = 0.50f * fade)
        )
    }
    drawBarProgress(
        prog, Color(0xFFE5568C).copy(alpha = 0.25f),
        Brush.horizontalGradient(listOf(Color(0xFF8FB8F5), Color(0xFFE5568C))),
        thumbColor = Color.White, thumbRim = Color(0xFFE5568C)
    )
}

private fun DrawScope.drawMidnightBar(t: Float, prog: Float) {
    barGradient(Color(0xFF1A2850), Color(0xFF0B1226))
    drawBarStars(t, 30, 321, 0.95f)
    // Crescent moon, top-right (v2.8: proper crescent, see helper).
    drawCrescentMoon(
        Offset(size.width * 0.925f, size.height * 0.32f),
        size.height * 0.22f, t
    )
    // A shooting star every few seconds.
    val cycle = (t * 0.13f + 0.35f) % 1f
    if (cycle < 0.10f) {
        val u = cycle / 0.10f
        val head = Offset(size.width * (0.78f - u * 0.34f), size.height * (0.12f + u * 0.30f))
        val tail = Offset(head.x + size.width * 0.09f, head.y - size.height * 0.16f)
        drawLine(
            Brush.linearGradient(
                listOf(Color.White.copy(alpha = 0f), Color.White.copy(alpha = 0.9f * (1f - u))),
                start = tail, end = head
            ),
            tail, head, 2.2f, StrokeCap.Round
        )
        drawCircle(Color.White.copy(alpha = 0.95f * (1f - u)), 2.4f, head)
    }
    drawBarProgress(
        prog, Color.White.copy(alpha = 0.16f),
        Brush.horizontalGradient(listOf(Color(0xFF4D8DFF), Color(0xFF7DD3FC))),
        thumbColor = Color.White, thumbRim = Color(0xFF7DD3FC)
    )
}

private fun DrawScope.drawMatchaBar(t: Float, prog: Float) {
    barGradient(Color(0xFFFDFBF0), Color(0xFFEBF1DA))
    // Soft bokeh circles.
    for (i in 0 until 5) {
        val cx = size.width * (0.12f + i * 0.2f) + sin(t * 0.4f + i * 2.1f) * size.width * 0.015f
        drawCircle(
            Color(0xFFA8C686).copy(alpha = 0.16f),
            size.height * (0.30f + hash01(i, 331) * 0.25f),
            Offset(cx, size.height * (0.3f + hash01(i, 332) * 0.4f))
        )
    }
    // Leaf sprigs in the top corners + a couple of leaves drifting down.
    drawLeafSprig(Offset(size.width * 0.005f, -size.height * 0.06f), size.height * 1.05f, mirror = false)
    drawLeafSprig(Offset(size.width * 0.995f, -size.height * 0.06f), size.height * 1.05f, mirror = true)
    for (i in 0 until 3) {
        val speed = 0.07f + hash01(i, 333) * 0.05f
        val yFrac = (t * speed + hash01(i, 334)) % 1f
        val sway = sin(t * 1.3f + i * 2.6f) * size.width * 0.02f
        drawLeaf(
            Offset((0.25f + hash01(i, 335) * 0.5f) * size.width + sway, yFrac * size.height),
            size.height * 0.30f,
            angleDeg = sin(t * 1.5f + i * 2f) * 50f + 150f,
            color = Color(0xFF8FB573).copy(alpha = 0.55f)
        )
    }
    drawBarProgress(
        prog, Color(0xFF4F7D3A).copy(alpha = 0.25f),
        Brush.horizontalGradient(listOf(Color(0xFFA8C686), Color(0xFF4F7D3A))),
        thumbColor = Color.White, thumbRim = Color(0xFF4F7D3A)
    )
}

private fun DrawScope.drawSunsetBar(t: Float, prog: Float) {
    barGradient(Color(0xFF7A4023), Color(0xFF331D11))
    // Low sun with a breathing glow, right side.
    val sunC = Offset(size.width * 0.90f, size.height * 0.62f)
    val sunR = size.height * 0.30f * (1f + 0.05f * sin(t * 1.4f))
    drawCircle(
        Brush.radialGradient(
            listOf(Color(0xFFFFB37A).copy(alpha = 0.55f), Color(0xFFFF8A4C).copy(alpha = 0f)),
            center = sunC, radius = sunR * 2.6f
        ), sunR * 2.6f, sunC
    )
    drawCircle(
        Brush.verticalGradient(listOf(Color(0xFFFFD9A0), Color(0xFFFF8A4C)), startY = sunC.y - sunR, endY = sunC.y + sunR),
        sunR, sunC
    )
    // Thin cloud bands drifting across the sun.
    for (i in 0 until 3) {
        val speed = 0.010f + i * 0.006f
        val xFrac = ((hash01(i, 341) + t * speed) % 1.3f) - 0.15f
        val y = size.height * (0.24f + i * 0.24f)
        drawRoundRect(
            Color(0xFFFDF0E4).copy(alpha = 0.16f),
            topLeft = Offset(xFrac * size.width, y),
            size = Size(size.width * 0.34f, size.height * 0.10f),
            cornerRadius = CornerRadius(size.height * 0.05f, size.height * 0.05f)
        )
    }
    drawBarProgress(
        prog, Color.White.copy(alpha = 0.16f),
        Brush.horizontalGradient(listOf(Color(0xFFFFB37A), Color(0xFFFF8A4C))),
        thumbColor = Color(0xFFFFD9A0), thumbRim = Color(0xFFFF8A4C)
    )
}

/** ECG waveform offset at [xFrac] — flat baseline, tall spike, dip.
 *  Same shape language as the TVA Monitor chart. */
private fun ecgOffset(xFrac: Float, amp: Float): Float {
    val phase = (xFrac * 5f) % 1f
    return when {
        phase < 0.40f -> 0f
        phase < 0.48f -> -amp * (phase - 0.40f) / 0.08f
        phase < 0.56f -> -amp + amp * 1.7f * (phase - 0.48f) / 0.08f
        phase < 0.64f -> amp * 0.7f * (1f - (phase - 0.56f) / 0.08f)
        else -> 0f
    }
}

private fun DrawScope.drawTvaBar(t: Float, prog: Float) {
    // Brown hardware panel: pinstripe, corner screws, and the Monitor's
    // ECG line as the progress track, ball riding it like the player.
    barGradient(Color(0xFF5A3A22), Color(0xFF3B2314))
    drawLine(
        Color(0xFFF5E6C8).copy(alpha = 0.45f),
        Offset(10.dp.toPx(), 5.dp.toPx()), Offset(size.width - 10.dp.toPx(), 5.dp.toPx()),
        1.2f, StrokeCap.Round
    )
    val screwR = 3.2.dp.toPx()
    for ((sx, sy) in listOf(
        9.dp.toPx() to 11.dp.toPx(), size.width - 9.dp.toPx() to 11.dp.toPx()
    )) {
        drawCircle(Color(0xFF2B1808), screwR, Offset(sx, sy))
        drawCircle(Color(0xFFC8A882), screwR * 0.78f, Offset(sx, sy))
        rotate(35f, Offset(sx, sy)) {
            drawLine(
                Color(0xFF2B1808), Offset(sx - screwR * 0.6f, sy), Offset(sx + screwR * 0.6f, sy),
                1.4f, StrokeCap.Round
            )
        }
    }
    // ECG progress along the bottom.
    val x0 = 16.dp.toPx()
    val x1 = size.width - 16.dp.toPx()
    val baseY = size.height - 8.dp.toPx()
    val amp = 5.dp.toPx()
    fun ecgPath(): Path = Path().apply {
        var x = x0
        moveTo(x, baseY + ecgOffset(0f, amp))
        while (x <= x1) {
            lineTo(x, baseY + ecgOffset((x - x0) / (x1 - x0), amp))
            x += (x1 - x0) / 120f
        }
    }
    drawPath(ecgPath(), Color(0xFFF5E6C8).copy(alpha = 0.30f), style = Stroke(width = 2f, cap = StrokeCap.Round))
    val px = x0 + (x1 - x0) * prog
    clipRect(left = 0f, top = 0f, right = px, bottom = size.height) {
        drawPath(ecgPath(), Color(0xFFE8712A), style = Stroke(width = 2.4f, cap = StrokeCap.Round))
    }
    // The ball, glowing, riding the line (gentle pulse).
    val ball = Offset(px, baseY + ecgOffset(prog, amp))
    val pulse = 1f + 0.15f * sin(t * 3f)
    drawCircle(Color(0xFFE8712A).copy(alpha = 0.35f), 7.dp.toPx() * pulse, ball)
    drawCircle(Color(0xFFE8712A), 4.dp.toPx(), ball)
    drawCircle(Color(0xFFF5E6C8), 1.8.dp.toPx(), ball)
}

private fun DrawScope.drawOceanBar(t: Float, prog: Float) {
    barGradient(Color(0xFF0E6E8C), Color(0xFF07304A))
    // Wave layers drifting along the top.
    val waveColors = listOf(
        Color(0xFF7FE7DC).copy(alpha = 0.28f),
        Color(0xFF38BDF8).copy(alpha = 0.22f)
    )
    for (layer in 0 until 2) {
        val baseY = size.height * (0.10f + layer * 0.13f)
        val amp = size.height * 0.07f
        val phase = t * (0.7f + layer * 0.35f) + layer * 1.7f
        val path = Path().apply {
            moveTo(0f, 0f)
            lineTo(0f, baseY)
            var x = 0f
            while (x <= size.width) {
                lineTo(x, baseY + sin(x / size.width * PI.toFloat() * 2.4f + phase) * amp)
                x += size.width / 40f
            }
            lineTo(size.width, 0f)
            close()
        }
        drawPath(path, waveColors[layer])
    }
    // Bubbles rising through the bar.
    for (i in 0 until 13) {
        val speed = 0.10f + hash01(i, 351) * 0.14f
        val yFrac = 1f - ((t * speed + hash01(i, 352)) % 1f)
        val sway = sin(t * 2f + i * 1.4f) * size.width * 0.008f
        drawBubble(
            Offset(hash01(i, 353) * size.width + sway, yFrac * size.height),
            size.height * (0.05f + hash01(i, 354) * 0.09f),
            alpha = 0.45f + hash01(i, 355) * 0.35f
        )
    }
    // Wavy progress with a bubble thumb, like the Ocean player.
    val x0 = 16.dp.toPx()
    val x1 = size.width - 16.dp.toPx()
    val baseY = size.height - 7.dp.toPx()
    val amp = 2.2.dp.toPx()
    fun waveY(x: Float): Float =
        baseY + sin((x - x0) / (x1 - x0) * PI.toFloat() * 6f - t * 2.6f) * amp
    fun wavePath(): Path = Path().apply {
        var x = x0
        moveTo(x, waveY(x))
        while (x <= x1) {
            lineTo(x, waveY(x))
            x += (x1 - x0) / 90f
        }
    }
    drawPath(wavePath(), Color.White.copy(alpha = 0.22f), style = Stroke(width = 2.6f, cap = StrokeCap.Round))
    val px = x0 + (x1 - x0) * prog
    clipRect(left = 0f, top = 0f, right = px, bottom = size.height) {
        drawPath(wavePath(), Color(0xFF5EEAD4), style = Stroke(width = 3f, cap = StrokeCap.Round))
    }
    drawBubble(Offset(px, waveY(px)), 5.5.dp.toPx(), alpha = 0.95f)
}

private fun DrawScope.drawSnowBar(t: Float, prog: Float) {
    // Frosted ice glass.
    barGradient(Color(0xFFF4FAFF), Color(0xFFB9D9F4))
    // Icicles hanging from the top edge (snow pile drawn over their tops).
    for (i in 0 until 9) {
        val x = (i + 0.3f + hash01(i, 361) * 0.4f) / 9f * size.width
        drawIcicle(x, 0f, size.height * (0.16f + hash01(i, 362) * 0.20f), size.width * 0.020f)
    }
    // Snow pile along the top edge.
    for (i in 0 until 16) {
        val x = (i + hash01(i, 363) * 0.5f) / 15.5f * size.width
        val r = size.height * (0.10f + hash01(i, 364) * 0.10f)
        drawCircle(Color.White.copy(alpha = 0.92f), r, Offset(x, -r * 0.35f))
    }
    drawLine(
        Color(0xFF7FB2E5).copy(alpha = 0.35f),
        Offset(0f, size.height * 0.13f), Offset(size.width, size.height * 0.13f), 2f
    )
    // Snow falling inside the bar, two layers + tumbling mini flakes.
    for (layer in 0 until 2) {
        val count = if (layer == 0) 20 else 12
        for (i in 0 until count) {
            val seed = layer * 50 + i
            val speed = (0.10f + layer * 0.07f) * (0.7f + hash01(seed, 365) * 0.7f)
            val yFrac = (t * speed + hash01(seed, 366)) % 1f
            val sway = sin(t * 1.8f + seed * 2.3f) * size.width * 0.010f
            drawCircle(
                Color.White.copy(alpha = 0.55f + layer * 0.35f),
                (1.4f + layer * 1.3f) * (0.7f + hash01(seed, 367) * 0.7f),
                Offset(hash01(seed, 368) * size.width + sway, yFrac * size.height)
            )
        }
    }
    for (i in 0 until 3) {
        val speed = 0.09f + hash01(i, 369) * 0.05f
        val yFrac = (t * speed + hash01(i, 370)) % 1f
        val c = Offset((0.18f + hash01(i, 371) * 0.64f) * size.width, yFrac * size.height)
        rotate(t * 30f + i * 50f, c) {
            drawSnowflake(c, size.height * 0.11f, Color(0xFF7FB2E5).copy(alpha = 0.75f), strokeWidth = 1.4f)
        }
    }
    // Sparkle glints in the frost.
    for (i in 0 until 4) {
        val tw = (sin(t * 2.4f + i * 2.9f) - 0.72f) / 0.28f
        if (tw > 0f) {
            drawSparkle(
                Offset(hash01(i, 372) * size.width, size.height * (0.25f + hash01(i, 373) * 0.5f)),
                size.height * 0.13f * tw, Color.White.copy(alpha = 0.95f * tw)
            )
        }
    }
    drawBarProgress(
        prog, Color(0xFF2563C4).copy(alpha = 0.22f),
        Brush.horizontalGradient(listOf(Color(0xFF7FB2E5), Color(0xFF2563C4))),
        thumbColor = Color.White, thumbRim = Color(0xFF2563C4)
    )
}

private fun DrawScope.drawNatureBar(t: Float, prog: Float) {
    barGradient(Color(0xFF35744A), Color(0xFF1E4D2E))
    // Canopy light from above.
    drawCircle(
        Brush.radialGradient(
            listOf(Color(0xFFF3E9CF).copy(alpha = 0.22f), Color(0xFFF3E9CF).copy(alpha = 0f)),
            center = Offset(size.width * 0.5f, -size.height * 0.4f), radius = size.width * 0.55f
        ), size.width * 0.55f, Offset(size.width * 0.5f, -size.height * 0.4f)
    )
    drawLeafSprig(Offset(size.width * 0.005f, -size.height * 0.06f), size.height * 1.05f, mirror = false)
    drawLeafSprig(Offset(size.width * 0.995f, -size.height * 0.06f), size.height * 1.05f, mirror = true)
    // Fireflies wandering and pulsing.
    for (i in 0 until 9) {
        val cx = (0.08f + hash01(i, 381) * 0.84f) * size.width +
            sin(t * (0.35f + hash01(i, 382) * 0.3f) + i * 2.4f) * size.width * 0.03f
        val cy = size.height * (0.30f + hash01(i, 383) * 0.45f) +
            sin(t * (0.5f + hash01(i, 384) * 0.4f) + i * 1.7f) * size.height * 0.14f
        val pulse = 0.35f + 0.65f * (0.5f + 0.5f * sin(t * (1.6f + hash01(i, 385)) + i * 3.1f))
        drawCircle(Color(0xFFFFF2A8).copy(alpha = 0.28f * pulse), 6.dp.toPx(), Offset(cx, cy))
        drawCircle(Color(0xFFFFF7C4).copy(alpha = 0.95f * pulse), 2.dp.toPx(), Offset(cx, cy))
    }
    // A leaf drifting through now and then.
    for (i in 0 until 2) {
        val speed = 0.05f + hash01(i, 386) * 0.03f
        val yFrac = (t * speed + hash01(i, 387)) % 1f
        val sway = sin(t * 1.2f + i * 3f) * size.width * 0.025f
        drawLeaf(
            Offset((0.3f + hash01(i, 388) * 0.4f) * size.width + sway, yFrac * size.height),
            size.height * 0.34f,
            angleDeg = sin(t * 1.4f + i * 2f) * 55f + 150f,
            color = Color(0xFF8BD17C).copy(alpha = 0.6f)
        )
    }
    drawBarProgress(
        prog, Color.White.copy(alpha = 0.18f),
        Brush.horizontalGradient(listOf(Color(0xFF8BD17C), Color(0xFFF3E9CF))),
        thumbColor = Color(0xFFF3E9CF), thumbRim = Color(0xFF8BD17C)
    )
}

private fun DrawScope.drawCloudBar(t: Float, prog: Float) {
    barGradient(Color(0xFFFFFFFF), Color(0xFFF6E9F5))
    // A mini cloud drifting through behind the text.
    for (i in 0 until 2) {
        val speed = 0.016f + i * 0.010f
        val xFrac = ((hash01(i, 391) + t * speed) % 1.3f) - 0.15f
        drawCloudBlob(
            Offset(xFrac * size.width, size.height * (0.42f + i * 0.3f)),
            size.width * 0.30f, Color(0xFFD9EEFB).copy(alpha = 0.55f)
        )
    }
    // Little rainbow, top-right.
    val rainbowC = Offset(size.width * 0.94f, size.height * 0.52f)
    val rainbowColors = listOf(Color(0xFFF7B8D0), Color(0xFFFFE3A3), Color(0xFFA8D8F8))
    for (i in rainbowColors.indices) {
        val r = size.height * (0.42f - i * 0.11f)
        drawArc(
            rainbowColors[i].copy(alpha = 0.85f),
            startAngle = 180f, sweepAngle = 180f, useCenter = false,
            topLeft = Offset(rainbowC.x - r, rainbowC.y - r),
            size = Size(r * 2, r * 2),
            style = Stroke(width = size.height * 0.10f, cap = StrokeCap.Round)
        )
    }
    // Fluffy cloud bumps along the top edge.
    for (i in 0 until 14) {
        val x = (i + hash01(i, 392) * 0.5f) / 13.5f * size.width
        val r = size.height * (0.13f + hash01(i, 393) * 0.11f)
        drawCircle(Color(0xFFD9EEFB).copy(alpha = 0.8f), r, Offset(x, -r * 0.30f + 2.5f))
        drawCircle(Color.White, r, Offset(x, -r * 0.38f))
    }
    // Twinkling sparkles.
    for (i in 0 until 6) {
        val tw = 0.3f + 0.7f * (0.5f + 0.5f * sin(t * 2.2f + i * 2.1f))
        drawSparkle(
            Offset(hash01(i, 394) * size.width, size.height * (0.3f + hash01(i, 395) * 0.45f)),
            size.height * 0.11f, Color(0xFFF7B8D0).copy(alpha = 0.8f * tw)
        )
    }
    drawBarProgress(
        prog, Color(0xFF7FB2E5).copy(alpha = 0.28f),
        Brush.horizontalGradient(listOf(Color(0xFFF7B8D0), Color(0xFF4A86C8))),
        thumbColor = Color.White, thumbRim = Color(0xFFF7B8D0)
    )
}

private fun DrawScope.drawFrutigerBar(t: Float, prog: Float) {
    // Glossy aqua glass — the bar the owner loves, now with fish in it.
    barGradient(Color(0xFFE2F8FE), Color(0xFF8FDDF2))
    // Diagonal light rays.
    for (i in 0 until 3) {
        val x0 = size.width * (0.15f + i * 0.32f)
        val ray = Path().apply {
            moveTo(x0, 0f)
            lineTo(x0 + size.width * 0.07f, 0f)
            lineTo(x0 - size.width * 0.05f, size.height)
            lineTo(x0 - size.width * 0.14f, size.height)
            close()
        }
        drawPath(ray, Color.White.copy(alpha = 0.16f))
    }
    // Fish swimming through the lower half, left to right, wrapping.
    val fish = listOf(
        FishSpec(Color(0xFFFF8A3D), Color(0xFFFFE3C2), Color(0xFFFF8A3D), Color.White, 0.68f, 0.045f, 0.10f, 1f),
        FishSpec(Color(0xFF3D7BFF), Color(0xFFBFE0FF), Color(0xFFFFD93D), null, 0.80f, 0.034f, 0.62f, 0.8f)
    )
    for (spec in fish) {
        val xFrac = ((t * spec.speed + spec.phase) % 1.24f) - 0.12f
        val bob = sin(t * 2.2f + spec.phase * 9f) * size.height * 0.05f
        drawFish(
            Offset(xFrac * size.width, spec.yFrac * size.height + bob),
            length = size.height * 0.52f * spec.scale, spec = spec, t = t
        )
    }
    // Bubbles rising + droplets sitting on the glass.
    for (i in 0 until 11) {
        val speed = 0.12f + hash01(i, 401) * 0.16f
        val yFrac = 1f - ((t * speed + hash01(i, 402)) % 1f)
        val sway = sin(t * 2f + i * 1.3f) * size.width * 0.008f
        drawBubble(
            Offset(hash01(i, 403) * size.width + sway, yFrac * size.height),
            size.height * (0.06f + hash01(i, 404) * 0.10f),
            alpha = 0.55f + hash01(i, 405) * 0.3f
        )
    }
    for (i in 0 until 6) {
        drawBubble(
            Offset(hash01(i, 406) * size.width, size.height * (0.16f + hash01(i, 407) * 0.3f)),
            size.height * (0.05f + hash01(i, 408) * 0.05f), alpha = 0.8f
        )
    }
    // Grass tufts in the bottom corners.
    clipRect(left = 0f, top = 0f, right = size.width * 0.16f, bottom = size.height) {
        drawGrassBand(t, baseY = size.height + 2f, height = size.height * 0.30f)
    }
    clipRect(left = size.width * 0.84f, top = 0f, right = size.width, bottom = size.height) {
        drawGrassBand(t + 1.3f, baseY = size.height + 2f, height = size.height * 0.30f)
    }
    // Gloss band across the top — the Frutiger shine.
    drawRoundRect(
        Color.White.copy(alpha = 0.30f),
        topLeft = Offset(6.dp.toPx(), 3.dp.toPx()),
        size = Size(size.width - 12.dp.toPx(), size.height * 0.34f),
        cornerRadius = CornerRadius(size.height * 0.17f, size.height * 0.17f)
    )
    drawBarProgress(
        prog, Color(0xFF0A7FA8).copy(alpha = 0.25f),
        Brush.horizontalGradient(listOf(Color(0xFF5FD4F2), Color(0xFF0A7FA8))),
        thumbColor = null
    )
    // Bubble thumb on the progress line.
    val x0 = 16.dp.toPx()
    val x1 = size.width - 16.dp.toPx()
    drawBubble(Offset(x0 + (x1 - x0) * prog, size.height - 6.5.dp.toPx()), 6.dp.toPx(), alpha = 0.95f)
}

// ---------- v2.7 themes: Galaxy / Sakura / Vaporwave / Rainy Day ----------

/** Quadratic Bezier coordinate at [u]. */
private fun quad(a: Float, c: Float, b: Float, u: Float): Float =
    (1 - u) * (1 - u) * a + 2 * (1 - u) * u * c + u * u * b

/** One sakura petal (notched tip), centred at [center], tip up at 0°. */
fun DrawScope.drawPetal(center: Offset, length: Float, angleDeg: Float, color: Color) {
    rotate(angleDeg, center) {
        val w = length * 0.42f
        val path = Path().apply {
            moveTo(center.x, center.y + length * 0.5f)
            quadraticBezierTo(
                center.x - w, center.y + length * 0.1f,
                center.x - w * 0.55f, center.y - length * 0.42f
            )
            quadraticBezierTo(
                center.x - w * 0.18f, center.y - length * 0.28f,
                center.x, center.y - length * 0.36f
            )
            quadraticBezierTo(
                center.x + w * 0.18f, center.y - length * 0.28f,
                center.x + w * 0.55f, center.y - length * 0.42f
            )
            quadraticBezierTo(
                center.x + w, center.y + length * 0.1f,
                center.x, center.y + length * 0.5f
            )
            close()
        }
        drawPath(path, color)
    }
}

/** A five-petal cherry blossom with a golden heart. */
fun DrawScope.drawBlossom(center: Offset, radius: Float, petalColor: Color, seed: Int = 0) {
    for (i in 0 until 5) {
        val a = i * 72f + seed * 13f
        val rad = a * PI / 180.0
        val pc = Offset(
            center.x + cos(rad).toFloat() * radius * 0.52f,
            center.y + sin(rad).toFloat() * radius * 0.52f
        )
        drawPetal(pc, radius * 1.05f, a + 90f, petalColor)
    }
    drawCircle(Color(0xFFFFE9A8), radius * 0.20f, center)
    for (i in 0 until 6) {
        val a = i * 60f * PI / 180.0
        drawCircle(
            Color(0xFFD96C85), radius * 0.055f,
            Offset(center.x + cos(a).toFloat() * radius * 0.30f, center.y + sin(a).toFloat() * radius * 0.30f)
        )
    }
}

/** A curving blossom branch from [origin], reaching [length] in the
 *  direction [angleDeg] (0 = right), blossoms and buds along it. */
fun DrawScope.drawBlossomBranch(
    origin: Offset, length: Float, angleDeg: Float, seed: Int, blossomScale: Float = 1f
) {
    rotate(angleDeg, origin) {
        val end = Offset(origin.x + length, origin.y + length * 0.28f)
        val ctrl = Offset(origin.x + length * 0.45f, origin.y - length * 0.06f)
        val limb = Path().apply {
            moveTo(origin.x, origin.y)
            quadraticBezierTo(ctrl.x, ctrl.y, end.x, end.y)
        }
        drawPath(
            limb, Color(0xFF6B4A3F),
            style = Stroke(width = length * 0.022f + 1.5f, cap = StrokeCap.Round)
        )
        for (i in 0 until 9) {
            val u = 0.10f + i * 0.105f
            val px = quad(origin.x, ctrl.x, end.x, u)
            val py = quad(origin.y, ctrl.y, end.y, u)
            val twigLen = length * (0.16f - u * 0.07f) * (0.7f + hash01(seed + i, 501) * 0.6f)
            val dir = if (i % 2 == 0) -1f else 1f
            val tx = px + twigLen * 0.55f
            val ty = py + dir * twigLen
            drawLine(
                Color(0xFF6B4A3F), Offset(px, py), Offset(tx, ty),
                length * 0.010f + 1f, StrokeCap.Round
            )
            val br = length * 0.055f * blossomScale * (0.75f + hash01(seed + i, 502) * 0.55f)
            drawBlossom(Offset(tx, ty), br, Color(0xFFF7C8D8).copy(alpha = 0.95f), seed + i)
            if (i % 3 == 0) drawBlossom(Offset(px, py), br * 0.8f, Color(0xFFFBDCE8), seed + i + 40)
            drawCircle(Color(0xFFE88CA0), br * 0.32f, Offset(tx + br * 0.7f, ty - br * 0.4f))
        }
    }
}

/** The vaporwave striped sun: gradient disc, stripe gaps widening down. */
fun DrawScope.drawStripedSun(center: Offset, radius: Float) {
    drawCircle(
        Brush.radialGradient(
            listOf(Color(0xFFFF2E9A).copy(alpha = 0.40f), Color(0xFFFF2E9A).copy(alpha = 0f)),
            center = center, radius = radius * 1.9f
        ), radius * 1.9f, center
    )
    val sun = Path().apply {
        fillType = PathFillType.EvenOdd
        addOval(Rect(center.x - radius, center.y - radius, center.x + radius, center.y + radius))
        var y = center.y + radius * 0.08f
        var gap = radius * 0.045f
        while (y < center.y + radius) {
            addRect(Rect(center.x - radius, y, center.x + radius, y + gap))
            y += gap + radius * 0.11f
            gap *= 1.45f
        }
    }
    drawPath(
        sun,
        Brush.verticalGradient(
            listOf(Color(0xFFFFE259), Color(0xFFFF7518), Color(0xFFFF2E9A), Color(0xFFB537F2)),
            startY = center.y - radius, endY = center.y + radius
        )
    )
}

/** Chrome palm silhouette with a neon rim-light pass. [lean] -1..1. */
fun DrawScope.drawPalm(base: Offset, height: Float, lean: Float, color: Color, rim: Color) {
    for ((dx, col) in listOf(2.2f to rim, 0f to color)) {
        val top = Offset(base.x + lean * height * 0.35f + dx, base.y - height)
        val ctrl = Offset(base.x + lean * height * 0.05f + dx, base.y - height * 0.55f)
        val trunk = Path().apply {
            moveTo(base.x + dx, base.y)
            quadraticBezierTo(ctrl.x, ctrl.y, top.x, top.y)
        }
        drawPath(trunk, col, style = Stroke(width = height * 0.035f + 1.5f, cap = StrokeCap.Round))
        for (i in 0 until 7) {
            val a = (-165f + i * 27f) * PI / 180.0
            val len = height * (0.34f + hash01(i, 511) * 0.10f)
            val tip = Offset(
                top.x + cos(a).toFloat() * len,
                top.y + sin(a).toFloat() * len * 0.55f + len * 0.38f
            )
            val fctrl = Offset(
                top.x + cos(a).toFloat() * len * 0.55f,
                top.y + sin(a).toFloat() * len * 0.55f - len * 0.12f
            )
            val frond = Path().apply {
                moveTo(top.x, top.y)
                quadraticBezierTo(fctrl.x, fctrl.y, tip.x, tip.y)
            }
            drawPath(frond, col, style = Stroke(width = height * 0.020f + 1.2f, cap = StrokeCap.Round))
        }
        drawCircle(col, height * 0.035f, Offset(top.x - height * 0.04f, top.y + height * 0.03f))
        drawCircle(col, height * 0.030f, Offset(top.x + height * 0.045f, top.y + height * 0.035f))
    }
}

/** Perspective neon grid floor from [horizonY] to the bottom edge,
 *  horizontal lines scrolling toward the viewer. */
fun DrawScope.drawNeonGrid(horizonY: Float, t: Float, speed: Float, lineColor: Color, glowColor: Color) {
    val bottom = size.height
    val cx = size.width / 2
    for (i in -8..8) {
        drawLine(
            lineColor.copy(alpha = 0.55f),
            Offset(cx + i * size.width * 0.016f, horizonY),
            Offset(cx + i * size.width * 0.16f, bottom),
            1.6f
        )
    }
    val rows = 9
    for (i in 0 until rows) {
        val u = ((i.toFloat() / rows) + (t * speed % 1f)) % 1f
        val y = horizonY + u * u * (bottom - horizonY)
        drawLine(
            lineColor.copy(alpha = 0.15f + u * 0.6f),
            Offset(0f, y), Offset(size.width, y), 1f + u * 2f
        )
    }
    drawRect(
        Brush.verticalGradient(
            listOf(glowColor.copy(alpha = 0.20f), glowColor.copy(alpha = 0f)),
            startY = horizonY, endY = horizonY + (bottom - horizonY) * 0.35f
        ),
        topLeft = Offset(0f, horizonY),
        size = Size(size.width, (bottom - horizonY) * 0.35f)
    )
    drawLine(
        glowColor.copy(alpha = 0.85f),
        Offset(0f, horizonY), Offset(size.width, horizonY), 2.4f, StrokeCap.Round
    )
}

/** A rain bead on glass: translucent body, bright lower rim, specular dot. */
fun DrawScope.drawDroplet(center: Offset, radius: Float, alpha: Float = 0.8f) {
    drawCircle(Color.White.copy(alpha = 0.10f * alpha), radius, center)
    drawArc(
        Color.White.copy(alpha = 0.55f * alpha),
        startAngle = 20f, sweepAngle = 140f, useCenter = false,
        topLeft = Offset(center.x - radius, center.y - radius),
        size = Size(radius * 2, radius * 2),
        style = Stroke(width = radius * 0.16f + 0.8f, cap = StrokeCap.Round)
    )
    drawCircle(
        Color.White.copy(alpha = 0.85f * alpha), radius * 0.26f,
        Offset(center.x - radius * 0.36f, center.y - radius * 0.40f)
    )
}

/** An occasional shooting star streaking down-left. */
private fun DrawScope.drawShootingStar(t: Float, cycleSpeed: Float, phase: Float, yBase: Float) {
    val cycle = (t * cycleSpeed + phase) % 1f
    if (cycle >= 0.09f) return
    val u = cycle / 0.09f
    val head = Offset(size.width * (0.82f - u * 0.38f), size.height * (yBase + u * 0.16f))
    val tail = Offset(head.x + size.width * 0.10f, head.y - size.height * 0.07f)
    drawLine(
        Brush.linearGradient(
            listOf(Color.White.copy(alpha = 0f), Color.White.copy(alpha = 0.9f * (1f - u))),
            start = tail, end = head
        ),
        tail, head, 2.2f, StrokeCap.Round
    )
    drawCircle(Color.White.copy(alpha = 0.95f * (1f - u)), 2.4f, head)
}

// ---------- Galaxy ----------

private fun DrawScope.drawGalaxyBackdrop(t: Float) {
    drawRect(
        Brush.verticalGradient(
            listOf(Color(0xFF1B1440), Color(0xFF14102E), Color(0xFF0D0A24)),
            startY = 0f, endY = size.height
        )
    )
    // Drifting nebula clouds.
    val nebula = listOf(
        Color(0xFFE5568C), Color(0xFF8B5CF6), Color(0xFF4D8DFF),
        Color(0xFFB537F2), Color(0xFFF2C879), Color(0xFF5EEAD4)
    )
    for (i in nebula.indices) {
        val cx = size.width * (0.12f + hash01(i, 521) * 0.76f) +
            sin(t * 0.05f + i * 1.9f) * size.width * 0.03f
        val cy = size.height * (0.08f + hash01(i, 522) * 0.8f) +
            sin(t * 0.04f + i * 2.6f) * size.height * 0.02f
        val r = size.width * (0.34f + hash01(i, 523) * 0.30f)
        drawCircle(
            Brush.radialGradient(
                listOf(nebula[i].copy(alpha = 0.20f), nebula[i].copy(alpha = 0f)),
                center = Offset(cx, cy), radius = r
            ), r, Offset(cx, cy)
        )
    }
    // Stars, two depths, all twinkling.
    for (layer in 0 until 2) {
        val count = if (layer == 0) 80 else 34
        for (i in 0 until count) {
            val seed = layer * 100 + i
            val tw = 0.3f + 0.7f * (0.5f + 0.5f * sin(t * (0.9f + hash01(seed, 524) * 1.6f) + seed * 2.7f))
            drawCircle(
                Color.White.copy(alpha = (0.45f + layer * 0.4f) * tw),
                (1.0f + layer * 0.9f) * (0.7f + hash01(seed, 525) * 0.8f),
                Offset(hash01(seed, 526) * size.width, hash01(seed, 527) * size.height)
            )
        }
    }
    for (i in 0 until 7) {
        val tw = 0.3f + 0.7f * (0.5f + 0.5f * sin(t * 1.7f + i * 2.2f))
        drawSparkle(
            Offset(hash01(i, 528) * size.width, hash01(i, 529) * size.height * 0.85f),
            size.width * 0.016f, Color(0xFFFFE9B8).copy(alpha = 0.9f * tw)
        )
    }
    drawShootingStar(t, 0.11f, 0.2f, 0.10f)
    drawShootingStar(t, 0.07f, 0.65f, 0.30f)
    // A little ringed planet keeping watch, top-right.
    val pc = Offset(size.width * 0.86f, size.height * 0.13f + sin(t * 0.5f) * size.height * 0.006f)
    val pr = size.width * 0.045f
    drawCircle(
        Brush.radialGradient(
            listOf(Color(0xFFB79CED).copy(alpha = 0.5f), Color(0xFFB79CED).copy(alpha = 0f)),
            center = pc, radius = pr * 2.6f
        ), pr * 2.6f, pc
    )
    rotate(-18f, pc) {
        drawOval(
            Color(0xFFF2C879).copy(alpha = 0.75f),
            topLeft = Offset(pc.x - pr * 1.9f, pc.y - pr * 0.42f),
            size = Size(pr * 3.8f, pr * 0.84f),
            style = Stroke(width = pr * 0.16f)
        )
    }
    drawCircle(
        Brush.radialGradient(
            listOf(Color(0xFFE6DCFF), Color(0xFF8B5CF6), Color(0xFF3B2A7A)),
            center = Offset(pc.x - pr * 0.35f, pc.y - pr * 0.35f), radius = pr * 1.5f
        ), pr, pc
    )
}

// ---------- Sakura ----------

private fun DrawScope.drawSakuraBackdrop(t: Float) {
    drawRect(
        Brush.verticalGradient(
            listOf(Color(0xFFFDF6F2), Color(0xFFFBEAE6), Color(0xFFF7DCE2)),
            startY = 0f, endY = size.height
        )
    )
    // Warm spring glow.
    drawCircle(
        Brush.radialGradient(
            listOf(Color(0xFFFFE9D6).copy(alpha = 0.55f), Color(0xFFFFE9D6).copy(alpha = 0f)),
            center = Offset(size.width * 0.72f, size.height * 0.10f), radius = size.width * 0.75f
        ), size.width * 0.75f, Offset(size.width * 0.72f, size.height * 0.10f)
    )
    // Blossom branches framing the corners.
    drawBlossomBranch(Offset(-size.width * 0.04f, size.height * 0.015f), size.width * 0.62f, 14f, seed = 601)
    drawBlossomBranch(Offset(size.width * 1.04f, size.height * 0.05f), size.width * 0.48f, 168f, seed = 621)
    drawBlossomBranch(Offset(size.width * 1.03f, size.height * 0.97f), size.width * 0.52f, 196f, seed = 641)
    // Petals falling and swirling everywhere, two depths.
    for (layer in 0 until 2) {
        val count = if (layer == 0) 20 else 13
        for (i in 0 until count) {
            val seed = layer * 60 + i
            val speed = (0.020f + layer * 0.016f) * (0.7f + hash01(seed, 661) * 0.7f)
            val yFrac = (t * speed + hash01(seed, 662)) % 1f
            val sway = sin(t * (0.8f + hash01(seed, 663) * 0.7f) + seed * 2.3f) *
                size.width * (0.02f + layer * 0.018f)
            val drift = sin(t * 0.22f + seed) * size.width * 0.03f
            val len = size.width * (0.022f + layer * 0.014f) * (0.75f + hash01(seed, 664) * 0.6f)
            drawPetal(
                Offset(hash01(seed, 665) * size.width + sway + drift, yFrac * size.height),
                len,
                angleDeg = t * (26f + hash01(seed, 666) * 40f) * (if (seed % 2 == 0) 1f else -1f) + seed * 37f,
                color = (if (seed % 3 == 0) Color(0xFFF4A9C0) else Color(0xFFF8C9D8))
                    .copy(alpha = 0.55f + layer * 0.3f)
            )
        }
    }
}

// ---------- Vaporwave ----------

private fun DrawScope.drawVaporwaveBackdrop(t: Float) {
    drawRect(
        Brush.verticalGradient(
            colorStops = arrayOf(
                0f to Color(0xFF3B0F66),
                0.42f to Color(0xFF8E2A7A),
                0.66f to Color(0xFF4A1160),
                1f to Color(0xFF16042B)
            ),
            startY = 0f, endY = size.height
        )
    )
    // Sparse stars up top.
    for (i in 0 until 42) {
        val tw = 0.3f + 0.7f * (0.5f + 0.5f * sin(t * (1f + hash01(i, 701)) + i * 2.9f))
        drawCircle(
            Color.White.copy(alpha = 0.8f * tw),
            1.1f + hash01(i, 702) * 1.5f,
            Offset(hash01(i, 703) * size.width, hash01(i, 704) * size.height * 0.34f)
        )
    }
    // The striped sun, slowly breathing.
    val sunR = size.width * 0.20f * (1f + 0.015f * sin(t * 0.8f))
    drawStripedSun(Offset(size.width * 0.5f, size.height * 0.215f), sunR)
    // Chrome palms at the edges.
    drawPalm(
        Offset(size.width * 0.015f, size.height * 0.72f), size.height * 0.30f,
        lean = 0.55f, color = Color(0xFF1B0533), rim = Color(0xFF00E5FF).copy(alpha = 0.65f)
    )
    drawPalm(
        Offset(size.width * 0.985f, size.height * 0.72f), size.height * 0.30f,
        lean = -0.55f, color = Color(0xFF1B0533), rim = Color(0xFFFF2E9A).copy(alpha = 0.65f)
    )
    // Neon grid floor scrolling toward the viewer.
    drawNeonGrid(
        horizonY = size.height * 0.70f, t = t, speed = 0.16f,
        lineColor = Color(0xFF00E5FF), glowColor = Color(0xFFFF2E9A)
    )
}

// ---------- Rainy Day ----------

private fun DrawScope.drawRainyBackdrop(t: Float) {
    drawRect(
        Brush.verticalGradient(
            listOf(Color(0xFF3A4A5C), Color(0xFF26313D), Color(0xFF1C242E)),
            startY = 0f, endY = size.height
        )
    )
    // Warm amber bokeh from lamps across the street, gently flickering.
    for (i in 0 until 15) {
        val flicker = 0.75f + 0.25f * sin(t * (0.7f + hash01(i, 801) * 0.9f) + i * 2.4f)
        val c = Offset(
            hash01(i, 802) * size.width,
            size.height * (0.30f + hash01(i, 803) * 0.68f)
        )
        val r = size.width * (0.03f + hash01(i, 804) * 0.075f)
        drawCircle(
            Brush.radialGradient(
                listOf(Color(0xFFF2B25C).copy(alpha = 0.30f * flicker), Color(0xFFF2B25C).copy(alpha = 0f)),
                center = c, radius = r
            ), r, c
        )
        drawCircle(Color(0xFFFFD9A0).copy(alpha = 0.35f * flicker), r * 0.22f, c)
    }
    // Dark rooftops/trees along the bottom.
    val hills = Path().apply {
        moveTo(0f, size.height)
        lineTo(0f, size.height * 0.94f)
        quadraticBezierTo(size.width * 0.22f, size.height * 0.90f, size.width * 0.42f, size.height * 0.945f)
        quadraticBezierTo(size.width * 0.64f, size.height * 0.985f, size.width * 0.82f, size.height * 0.93f)
        quadraticBezierTo(size.width * 0.93f, size.height * 0.905f, size.width, size.height * 0.94f)
        lineTo(size.width, size.height)
        close()
    }
    drawPath(hills, Color(0xFF141C24).copy(alpha = 0.75f))
    // Rain streaks falling past the window.
    for (i in 0 until 46) {
        val speed = 0.55f + hash01(i, 811) * 0.5f
        val yFrac = (t * speed + hash01(i, 812)) % 1f
        val x = hash01(i, 813) * size.width
        val len = size.height * (0.028f + hash01(i, 814) * 0.035f)
        val y = yFrac * size.height
        drawLine(
            Color(0xFFCFE2F2).copy(alpha = 0.16f + hash01(i, 815) * 0.20f),
            Offset(x, y), Offset(x - len * 0.16f, y + len), 1.4f, StrokeCap.Round
        )
    }
    // Droplets beaded on the glass.
    for (i in 0 until 42) {
        drawDroplet(
            Offset(hash01(i, 821) * size.width, hash01(i, 822) * size.height),
            size.width * (0.006f + hash01(i, 823) * 0.013f),
            alpha = 0.45f + hash01(i, 824) * 0.45f
        )
    }
    // A few droplets running down the glass, leaving a wet trail.
    for (i in 0 until 7) {
        val cycle = 0.05f + hash01(i, 831) * 0.045f
        val u = (t * cycle + hash01(i, 832)) % 1f
        val y = (u * u * 0.7f + u * 0.3f) * size.height
        val x = hash01(i, 833) * size.width + sin(u * 22f + i * 3f) * size.width * 0.004f
        val r = size.width * (0.010f + hash01(i, 834) * 0.008f)
        // Trail of shrinking beads above.
        for (k in 1..6) {
            val ty = y - k * r * 2.6f
            if (ty < 0f) break
            drawDroplet(Offset(x + sin(u * 22f - k + i * 3f) * size.width * 0.003f, ty), r * (1f - k * 0.13f), alpha = 0.55f - k * 0.07f)
        }
        drawDroplet(Offset(x, y), r, alpha = 0.95f)
    }
    // Window vignette.
    drawRect(
        Brush.radialGradient(
            listOf(Color.Transparent, Color.Black.copy(alpha = 0.30f)),
            center = center, radius = size.maxDimension * 0.72f
        )
    )
}

// ---------- v2.7 song bars ----------

private fun DrawScope.drawGalaxyBar(t: Float, prog: Float) {
    barGradient(Color(0xFF241B52), Color(0xFF14102E))
    val nebula = listOf(Color(0xFFE5568C), Color(0xFF8B5CF6), Color(0xFF4D8DFF))
    for (i in nebula.indices) {
        val cx = size.width * (0.18f + i * 0.32f) + sin(t * 0.3f + i * 2f) * size.width * 0.02f
        val cy = size.height * (0.4f + 0.2f * sin(t * 0.25f + i * 2.7f))
        val r = size.height * 0.85f
        drawCircle(
            Brush.radialGradient(
                listOf(nebula[i].copy(alpha = 0.30f), nebula[i].copy(alpha = 0f)),
                center = Offset(cx, cy), radius = r
            ), r, Offset(cx, cy)
        )
    }
    drawBarStars(t, 26, 901, 0.95f)
    drawShootingStar(t, 0.16f, 0.4f, 0.18f)
    drawBarProgress(
        prog, Color.White.copy(alpha = 0.16f),
        Brush.horizontalGradient(listOf(Color(0xFFB79CED), Color(0xFFF2C879))),
        thumbColor = null
    )
    // Glowing star thumb.
    val x0 = 16.dp.toPx()
    val x1 = size.width - 16.dp.toPx()
    val thumb = Offset(x0 + (x1 - x0) * prog, size.height - 6.5.dp.toPx())
    val pulse = 0.8f + 0.2f * sin(t * 3.2f)
    drawCircle(Color(0xFFF2C879).copy(alpha = 0.35f), 9.dp.toPx() * pulse, thumb)
    drawSparkle(thumb, 7.dp.toPx() * pulse, Color(0xFFFFE9B8))
    drawCircle(Color.White, 2.dp.toPx(), thumb)
}

private fun DrawScope.drawSakuraBar(t: Float, prog: Float) {
    barGradient(Color(0xFFFFFBF8), Color(0xFFFBE3E8))
    drawBlossomBranch(
        Offset(size.width * 1.01f, -size.height * 0.10f), size.width * 0.34f, 172f,
        seed = 911, blossomScale = 0.8f
    )
    // Petals drifting through the bar.
    for (i in 0 until 9) {
        val speed = 0.09f + hash01(i, 921) * 0.07f
        val yFrac = (t * speed + hash01(i, 922)) % 1f
        val sway = sin(t * 1.7f + i * 2.4f) * size.width * 0.018f
        drawPetal(
            Offset(hash01(i, 923) * size.width + sway, yFrac * size.height),
            size.height * (0.20f + hash01(i, 924) * 0.12f),
            angleDeg = t * 40f * (if (i % 2 == 0) 1f else -1f) + i * 47f,
            color = Color(0xFFF4A9C0).copy(alpha = 0.75f)
        )
    }
    drawBarProgress(
        prog, Color(0xFFC44A68).copy(alpha = 0.25f),
        Brush.horizontalGradient(listOf(Color(0xFFF4C6D4), Color(0xFFC44A68))),
        thumbColor = null
    )
    // Petal thumb, gently tumbling.
    val x0 = 16.dp.toPx()
    val x1 = size.width - 16.dp.toPx()
    val thumb = Offset(x0 + (x1 - x0) * prog, size.height - 6.5.dp.toPx())
    drawPetal(thumb, 13.dp.toPx(), angleDeg = sin(t * 2f) * 35f + 90f, color = Color(0xFFE88CA0))
    drawCircle(Color.White.copy(alpha = 0.9f), 1.8.dp.toPx(), thumb)
}

private fun DrawScope.drawVaporwaveBar(t: Float, prog: Float) {
    barGradient(Color(0xFF3B0F66), Color(0xFF1B0533))
    // Mini striped sun, right side.
    drawStripedSun(Offset(size.width * 0.93f, size.height * 0.44f), size.height * 0.34f)
    // Palm silhouette, left.
    drawPalm(
        Offset(size.width * 0.02f, size.height * 1.02f), size.height * 0.95f,
        lean = 0.5f, color = Color(0xFF12031F), rim = Color(0xFF00E5FF).copy(alpha = 0.7f)
    )
    // Grid floor scrolling along the bottom.
    drawNeonGrid(
        horizonY = size.height * 0.58f, t = t, speed = 0.5f,
        lineColor = Color(0xFF00E5FF), glowColor = Color(0xFFFF2E9A)
    )
    // Neon progress with a light-trail thumb.
    val y = size.height - 6.5.dp.toPx()
    val x0 = 16.dp.toPx()
    val x1 = size.width - 16.dp.toPx()
    val px = x0 + (x1 - x0) * prog
    drawLine(Color.White.copy(alpha = 0.16f), Offset(x0, y), Offset(x1, y), 3.dp.toPx(), StrokeCap.Round)
    if (prog > 0.001f) {
        drawLine(
            Color(0xFFFF2E9A).copy(alpha = 0.35f), Offset(x0, y), Offset(px, y),
            7.dp.toPx(), StrokeCap.Round
        )
        drawLine(Color(0xFFFF2E9A), Offset(x0, y), Offset(px, y), 3.dp.toPx(), StrokeCap.Round)
    }
    drawCircle(Color(0xFF00E5FF).copy(alpha = 0.4f), 8.dp.toPx(), Offset(px, y))
    drawCircle(Color.White, 3.6.dp.toPx(), Offset(px, y))
    drawCircle(Color(0xFF00E5FF), 3.6.dp.toPx(), Offset(px, y), style = Stroke(width = 1.6f))
}

private fun DrawScope.drawRainyBar(t: Float, prog: Float) {
    barGradient(Color(0xFF3A4A5C), Color(0xFF232E3A))
    // Amber bokeh behind the glass.
    for (i in 0 until 7) {
        val flicker = 0.75f + 0.25f * sin(t * (0.8f + hash01(i, 931)) + i * 2.2f)
        val c = Offset(hash01(i, 932) * size.width, size.height * (0.25f + hash01(i, 933) * 0.6f))
        val r = size.height * (0.22f + hash01(i, 934) * 0.3f)
        drawCircle(
            Brush.radialGradient(
                listOf(Color(0xFFF2B25C).copy(alpha = 0.32f * flicker), Color(0xFFF2B25C).copy(alpha = 0f)),
                center = c, radius = r
            ), r, c
        )
    }
    // Rain streaks + beaded droplets.
    for (i in 0 until 16) {
        val speed = 0.7f + hash01(i, 941) * 0.5f
        val yFrac = (t * speed + hash01(i, 942)) % 1f
        val x = hash01(i, 943) * size.width
        val len = size.height * 0.30f
        val y = yFrac * size.height
        drawLine(
            Color(0xFFCFE2F2).copy(alpha = 0.22f),
            Offset(x, y), Offset(x - len * 0.16f, y + len), 1.3f, StrokeCap.Round
        )
    }
    for (i in 0 until 14) {
        drawDroplet(
            Offset(hash01(i, 951) * size.width, hash01(i, 952) * size.height),
            size.height * (0.05f + hash01(i, 953) * 0.07f),
            alpha = 0.55f + hash01(i, 954) * 0.4f
        )
    }
    // One droplet running down the bar.
    val u = (t * 0.14f + 0.3f) % 1f
    val dy = (u * u * 0.7f + u * 0.3f) * size.height
    val dx = size.width * 0.78f + sin(u * 20f) * size.width * 0.004f
    for (k in 1..4) {
        val ty = dy - k * 7.dp.toPx()
        if (ty < 0f) break
        drawDroplet(Offset(dx, ty), (4.5f - k * 0.7f).dp.toPx(), alpha = 0.6f - k * 0.1f)
    }
    drawDroplet(Offset(dx, dy), 5.dp.toPx(), alpha = 0.95f)
    // Amber progress, droplet thumb.
    drawBarProgress(
        prog, Color.White.copy(alpha = 0.16f),
        Brush.horizontalGradient(listOf(Color(0xFFFFD9A0), Color(0xFFF2B25C))),
        thumbColor = null
    )
    val x0 = 16.dp.toPx()
    val x1 = size.width - 16.dp.toPx()
    drawDroplet(Offset(x0 + (x1 - x0) * prog, size.height - 6.5.dp.toPx()), 6.dp.toPx(), alpha = 1f)
}

// ---------- Themed animated seek bars (v2.7) ----------

/**
 * The player progress line, themed and animated for every theme —
 * the owner: "I also love for the line where it shows the progress of the
 * song to be animated and themed." Drawn inside ThemedSeekBar's canvas
 * (full width, ~36 dp tall); [shown] is 0..1 (scrub position while
 * dragging). The thumb travels between 12 dp insets; ThemedSeekBar's
 * touch mapping matches. Animation time is RESUMED-gated draw-phase,
 * same rules as everything else.
 */
fun DrawScope.drawThemedSeek(themeId: AppThemeId, p: Palette, t: Float, shown: Float) {
    val prog = shown.coerceIn(0f, 1f)
    val inset = 12.dp.toPx()
    val x0 = inset
    val x1 = size.width - inset
    val cy = size.height / 2
    val px = x0 + (x1 - x0) * prog

    fun track(color: Color, width: Float = 4.dp.toPx()) {
        drawLine(color, Offset(x0, cy), Offset(x1, cy), width, StrokeCap.Round)
    }
    fun played(brush: Brush, width: Float = 4.5.dp.toPx()) {
        if (prog > 0.001f) drawLine(brush, Offset(x0, cy), Offset(px, cy), width, StrokeCap.Round)
    }
    fun grad(a: Color, b: Color): Brush =
        Brush.horizontalGradient(listOf(a, b), startX = x0, endX = x1)

    when (themeId) {
        AppThemeId.PASTEL_DREAM -> {
            track(Color.White.copy(alpha = 0.15f))
            played(grad(Color(0xFFC3B2F5), Color(0xFFF5A8C4)))
            // Glow dust twinkling along the played part.
            for (i in 0 until 14) {
                val fx = hash01(i, 1001)
                if (fx > prog) continue
                val tw = 0.3f + 0.7f * (0.5f + 0.5f * sin(t * 2.4f + i * 2.1f))
                drawCircle(
                    Color(0xFFF5A8C4).copy(alpha = 0.7f * tw), 2.dp.toPx(),
                    Offset(x0 + (x1 - x0) * fx, cy + sin(t * 1.8f + i * 1.7f) * size.height * 0.16f)
                )
            }
            val pulse = 0.85f + 0.15f * sin(t * 3f)
            drawCircle(Color(0xFFF5A8C4).copy(alpha = 0.35f), 11.dp.toPx() * pulse, Offset(px, cy))
            drawSparkle(Offset(px, cy), 9.dp.toPx() * pulse, Color(0xFFFFE3F0))
            drawCircle(Color.White, 2.4.dp.toPx(), Offset(px, cy))
        }
        AppThemeId.COTTON_CANDY -> {
            track(Color(0xFFE5568C).copy(alpha = 0.25f))
            played(grad(Color(0xFF8FB8F5), Color(0xFFE5568C)))
            // Hearts rising off the thumb.
            for (i in 0 until 3) {
                val u = (t * 0.45f + i / 3f) % 1f
                drawHeart(
                    Offset(px + sin(u * 9f + i * 2f) * 7.dp.toPx(), cy - u * size.height * 0.42f),
                    9.dp.toPx() * (1f - u * 0.4f),
                    Color(0xFFE5568C).copy(alpha = 0.75f * (1f - u))
                )
            }
            drawHeart(Offset(px, cy), 15.dp.toPx(), Color(0xFFE5568C))
            drawHeart(Offset(px - 2.dp.toPx(), cy - 2.dp.toPx()), 6.dp.toPx(), Color.White.copy(alpha = 0.75f))
        }
        AppThemeId.MIDNIGHT -> {
            track(Color.White.copy(alpha = 0.14f))
            played(grad(Color(0xFF4D8DFF), Color(0xFF7DD3FC)))
            for (i in 0 until 16) {
                val fx = hash01(i, 1011)
                if (fx > prog) continue
                val tw = 0.3f + 0.7f * (0.5f + 0.5f * sin(t * 2f + i * 2.6f))
                drawCircle(
                    Color.White.copy(alpha = 0.85f * tw), 1.6.dp.toPx(),
                    Offset(x0 + (x1 - x0) * fx, cy + (hash01(i, 1012) - 0.5f) * size.height * 0.55f)
                )
            }
            // Crescent moon thumb (v2.8: proper crescent, see helper).
            drawCrescentMoon(Offset(px, cy), 9.5.dp.toPx(), t)
        }
        AppThemeId.MATCHA, AppThemeId.NATURE -> {
            val nature = themeId == AppThemeId.NATURE
            val vine = if (nature) Color(0xFF8BD17C) else Color(0xFF4F7D3A)
            val leafA = if (nature) Color(0xFF7FB069) else Color(0xFF8FB573)
            val leafB = if (nature) Color(0xFFA8C686) else Color(0xFFA8C686)
            track(vine.copy(alpha = 0.30f))
            // The vine grows with the song: wavy stem + sprouting leaves.
            fun vineY(x: Float): Float =
                cy + sin((x - x0) / (x1 - x0) * PI.toFloat() * 7f - t * 1.2f) * size.height * 0.07f
            if (prog > 0.001f) {
                val stem = Path().apply {
                    var x = x0
                    moveTo(x, vineY(x))
                    while (x <= px) {
                        lineTo(x, vineY(x))
                        x += (x1 - x0) / 80f
                    }
                }
                drawPath(stem, vine, style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round))
                val sprouts = (prog * 12).toInt()
                for (i in 0 until sprouts) {
                    val fx = (i + 0.5f) / 12f
                    val sx = x0 + (x1 - x0) * fx
                    val grow = ((prog - fx) * 12f).coerceIn(0.25f, 1f)
                    drawLeaf(
                        Offset(sx, vineY(sx)), 11.dp.toPx() * grow,
                        angleDeg = (if (i % 2 == 0) -38f else 38f) + sin(t * 1.6f + i * 1.9f) * 9f,
                        color = if (i % 2 == 0) leafA else leafB
                    )
                }
            }
            if (nature) {
                // Fireflies hovering around the thumb.
                for (i in 0 until 4) {
                    val fx = px + sin(t * (0.9f + i * 0.23f) + i * 2.4f) * 16.dp.toPx()
                    val fy = cy + sin(t * (1.3f + i * 0.31f) + i * 1.7f) * size.height * 0.30f
                    val pulse = 0.4f + 0.6f * (0.5f + 0.5f * sin(t * 2.2f + i * 3f))
                    drawCircle(Color(0xFFFFF2A8).copy(alpha = 0.30f * pulse), 6.dp.toPx(), Offset(fx, fy))
                    drawCircle(Color(0xFFFFF7C4).copy(alpha = 0.95f * pulse), 2.dp.toPx(), Offset(fx, fy))
                }
            }
            drawLeaf(Offset(px, cy + 5.dp.toPx()), 17.dp.toPx(), angleDeg = 24f + sin(t * 1.8f) * 8f, color = leafA)
            drawCircle(Color.White.copy(alpha = 0.9f), 2.2.dp.toPx(), Offset(px, cy))
        }
        AppThemeId.SUNSET -> {
            track(Color.White.copy(alpha = 0.15f))
            played(grad(Color(0xFFFFB37A), Color(0xFFFF8A4C)))
            // Heat shimmer rising off the played part.
            for (i in 0 until 8) {
                val fx = hash01(i, 1021)
                if (fx > prog) continue
                val u = (t * 0.5f + hash01(i, 1022)) % 1f
                drawCircle(
                    Color(0xFFFFB37A).copy(alpha = 0.55f * (1f - u)), 2.2.dp.toPx(),
                    Offset(
                        x0 + (x1 - x0) * fx + sin(u * 8f + i * 2f) * 4.dp.toPx(),
                        cy - u * size.height * 0.40f
                    )
                )
            }
            val r = 8.5.dp.toPx() * (1f + 0.06f * sin(t * 2.6f))
            drawCircle(Color(0xFFFF8A4C).copy(alpha = 0.40f), r * 2f, Offset(px, cy))
            drawCircle(
                Brush.verticalGradient(listOf(Color(0xFFFFD9A0), Color(0xFFFF8A4C)), startY = cy - r, endY = cy + r),
                r, Offset(px, cy)
            )
        }
        AppThemeId.TVA -> {
            // The Monitor's ECG line is the seek track; the ball rides it.
            val amp = size.height * 0.34f
            fun ecgPath(): Path = Path().apply {
                var x = x0
                moveTo(x, cy + ecgOffset(0f, amp))
                while (x <= x1) {
                    lineTo(x, cy + ecgOffset((x - x0) / (x1 - x0), amp))
                    x += (x1 - x0) / 140f
                }
            }
            drawPath(ecgPath(), Color(0xFFF5E6C8).copy(alpha = 0.30f), style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round))
            clipRect(left = 0f, top = 0f, right = px, bottom = size.height) {
                drawPath(ecgPath(), Color(0xFFE8712A), style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))
            }
            val ball = Offset(px, cy + ecgOffset(prog, amp))
            val pulse = 1f + 0.15f * sin(t * 3f)
            drawCircle(Color(0xFFE8712A).copy(alpha = 0.35f), 10.dp.toPx() * pulse, ball)
            drawCircle(Color(0xFFE8712A), 5.5.dp.toPx(), ball)
            drawCircle(Color(0xFFF5E6C8), 2.4.dp.toPx(), ball)
        }
        AppThemeId.OCEAN -> {
            fun waveY(x: Float): Float =
                cy + sin((x - x0) / (x1 - x0) * PI.toFloat() * 5f - t * 2.2f) * size.height * 0.20f
            fun wavePath(): Path = Path().apply {
                var x = x0
                moveTo(x, waveY(x))
                while (x <= x1) {
                    lineTo(x, waveY(x))
                    x += (x1 - x0) / 90f
                }
            }
            drawPath(wavePath(), Color.White.copy(alpha = 0.22f), style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round))
            clipRect(left = 0f, top = 0f, right = px, bottom = size.height) {
                drawPath(wavePath(), Color(0xFF5EEAD4), style = Stroke(width = 4.5.dp.toPx(), cap = StrokeCap.Round))
            }
            // Mini bubbles rising off the played wave.
            for (i in 0 until 6) {
                val fx = hash01(i, 1031)
                if (fx > prog) continue
                val u = (t * 0.55f + hash01(i, 1032)) % 1f
                val bx = x0 + (x1 - x0) * fx
                drawBubble(
                    Offset(bx + sin(u * 7f + i * 2f) * 3.dp.toPx(), waveY(bx) - u * size.height * 0.38f),
                    (2.5f + hash01(i, 1033) * 2.5f).dp.toPx(), alpha = 0.8f * (1f - u)
                )
            }
            val thumb = Offset(px, waveY(px))
            drawBubble(thumb, 10.dp.toPx(), alpha = 0.95f)
            drawCircle(Color(0xFF5EEAD4), 4.dp.toPx(), thumb)
        }
        AppThemeId.SNOW -> {
            track(Color(0xFF7FB2E5).copy(alpha = 0.35f))
            played(grad(Color(0xFFBFE0FF), Color(0xFF2563C4)))
            // Snow piling along the played part.
            val piles = (prog * 16).toInt()
            for (i in 0 until piles) {
                val fx = (i + 0.5f) / 16f
                drawCircle(
                    Color.White.copy(alpha = 0.9f), 3.4.dp.toPx(),
                    Offset(x0 + (x1 - x0) * fx, cy - 3.6.dp.toPx() + sin(i * 2.4f) * 1.2.dp.toPx())
                )
            }
            // Snow specks falling around the bar.
            for (i in 0 until 12) {
                val u = (t * (0.35f + hash01(i, 1041) * 0.3f) + hash01(i, 1042)) % 1f
                drawCircle(
                    Color.White.copy(alpha = 0.85f), 1.7.dp.toPx(),
                    Offset(
                        hash01(i, 1043) * size.width + sin(t * 2f + i * 2.2f) * 5.dp.toPx(),
                        u * size.height
                    )
                )
            }
            // Rolling snowball thumb (marks rotate with distance travelled).
            val r = 8.5.dp.toPx()
            drawCircle(Color(0xFFBFE0FF).copy(alpha = 0.55f), r * 1.35f, Offset(px, cy))
            drawCircle(Color.White, r, Offset(px, cy))
            drawCircle(Color(0xFF7FB2E5), r, Offset(px, cy), style = Stroke(width = 1.6.dp.toPx()))
            val roll = prog * (x1 - x0) / r
            for (i in 0 until 3) {
                val a = roll + i * 2.1f
                drawCircle(
                    Color(0xFFBFE0FF), 1.9.dp.toPx(),
                    Offset(px + cos(a.toDouble()).toFloat() * r * 0.55f, cy + sin(a.toDouble()).toFloat() * r * 0.55f)
                )
            }
            drawSparkle(
                Offset(px - r * 0.4f, cy - r * 0.45f),
                4.dp.toPx() * (0.7f + 0.3f * sin(t * 3.4f)), Color.White
            )
        }
        AppThemeId.CLOUD -> {
            track(Color(0xFF7FB2E5).copy(alpha = 0.30f))
            played(grad(Color(0xFFF7B8D0), Color(0xFF7FB2E5)))
            // Sparkle trail behind the gliding cloud.
            for (i in 0 until 6) {
                val back = i / 6f
                val tx = px - back * 34.dp.toPx()
                if (tx < x0) continue
                val tw = 0.3f + 0.7f * (0.5f + 0.5f * sin(t * 3f - i * 1.1f))
                drawSparkle(
                    Offset(tx, cy + sin(t * 2f - i) * 4.dp.toPx()),
                    4.5.dp.toPx() * (1f - back * 0.6f),
                    Color(0xFFF7B8D0).copy(alpha = 0.8f * tw * (1f - back))
                )
            }
            val bob = sin(t * 2.2f) * 2.5.dp.toPx()
            drawCloudBlob(Offset(px, cy + bob), 30.dp.toPx(), Color(0xFFD9EEFB))
            drawCloudBlob(Offset(px, cy + bob - 1.5.dp.toPx()), 30.dp.toPx(), Color.White)
            drawCircle(Color(0xFF7FB2E5), 2.4.dp.toPx(), Offset(px, cy + bob))
        }
        AppThemeId.FRUTIGER_AERO -> {
            // Glossy glass bar, bubble thumb, mini bubbles escaping.
            val barH = size.height * 0.34f
            drawRoundRect(
                Color.White.copy(alpha = 0.30f),
                topLeft = Offset(x0, cy - barH / 2),
                size = Size(x1 - x0, barH),
                cornerRadius = CornerRadius(barH / 2, barH / 2)
            )
            if (prog > 0.001f) {
                drawRoundRect(
                    grad(Color(0xFF35D0F5), Color(0xFF0A7FA8)),
                    topLeft = Offset(x0, cy - barH / 2),
                    size = Size((x1 - x0) * prog, barH),
                    cornerRadius = CornerRadius(barH / 2, barH / 2)
                )
            }
            drawRoundRect(
                Color.White.copy(alpha = 0.60f),
                topLeft = Offset(x0, cy - barH / 2),
                size = Size(x1 - x0, barH),
                cornerRadius = CornerRadius(barH / 2, barH / 2),
                style = Stroke(width = 1.5f)
            )
            for (i in 0 until 6) {
                val fx = hash01(i, 1051)
                if (fx > prog) continue
                val u = (t * 0.6f + hash01(i, 1052)) % 1f
                drawBubble(
                    Offset(x0 + (x1 - x0) * fx + sin(u * 8f + i * 2f) * 3.dp.toPx(), cy - u * size.height * 0.42f),
                    (2.5f + hash01(i, 1053) * 3f).dp.toPx(), alpha = 0.85f * (1f - u)
                )
            }
            drawBubble(Offset(px, cy), 11.dp.toPx(), alpha = 0.95f)
        }
        AppThemeId.GALAXY -> {
            track(Color(0xFFB79CED).copy(alpha = 0.30f))
            played(grad(Color(0xFFB79CED), Color(0xFFF2C879)))
            // Star trail: sparkles twinkling along the played part.
            for (i in 0 until 16) {
                val fx = hash01(i, 1061)
                if (fx > prog) continue
                val tw = 0.25f + 0.75f * (0.5f + 0.5f * sin(t * 2.6f + i * 2.3f))
                val sx = x0 + (x1 - x0) * fx
                val sy = cy + (hash01(i, 1062) - 0.5f) * size.height * 0.6f
                if (i % 3 == 0) {
                    drawSparkle(Offset(sx, sy), 4.5.dp.toPx() * tw, Color(0xFFFFE9B8).copy(alpha = 0.9f * tw))
                } else {
                    drawCircle(Color.White.copy(alpha = 0.85f * tw), 1.7.dp.toPx(), Offset(sx, sy))
                }
            }
            val pulse = 0.85f + 0.15f * sin(t * 3.2f)
            drawCircle(Color(0xFFF2C879).copy(alpha = 0.38f), 12.dp.toPx() * pulse, Offset(px, cy))
            drawSparkle(Offset(px, cy), 10.dp.toPx() * pulse, Color(0xFFFFE9B8))
            drawCircle(Color.White, 2.6.dp.toPx(), Offset(px, cy))
        }
        AppThemeId.SAKURA -> {
            track(Color(0xFFD96C85).copy(alpha = 0.28f))
            played(grad(Color(0xFFF4C6D4), Color(0xFFC44A68)))
            // Petals drifting off the thumb, trailing behind.
            for (i in 0 until 4) {
                val u = (t * 0.4f + i / 4f) % 1f
                val tx = px - u * 40.dp.toPx()
                if (tx < x0) continue
                drawPetal(
                    Offset(tx, cy - sin(u * PI.toFloat()) * size.height * 0.30f),
                    10.dp.toPx() * (1f - u * 0.35f),
                    angleDeg = t * 60f + i * 80f,
                    color = Color(0xFFF4A9C0).copy(alpha = 0.8f * (1f - u))
                )
            }
            drawPetal(
                Offset(px, cy), 16.dp.toPx(),
                angleDeg = sin(t * 2f) * 32f + 90f, color = Color(0xFFE88CA0)
            )
            drawCircle(Color.White.copy(alpha = 0.9f), 2.4.dp.toPx(), Offset(px, cy))
        }
        AppThemeId.VAPORWAVE -> {
            // Grid ticks under the track.
            for (i in 0..16) {
                val gx = x0 + (x1 - x0) * i / 16f
                drawLine(
                    Color(0xFF00E5FF).copy(alpha = 0.35f),
                    Offset(gx, cy + 6.dp.toPx()), Offset(gx, cy + 11.dp.toPx()), 1.6f, StrokeCap.Round
                )
            }
            track(Color.White.copy(alpha = 0.16f))
            if (prog > 0.001f) {
                // Neon glow underlay + core line + light trail.
                drawLine(Color(0xFFFF2E9A).copy(alpha = 0.35f), Offset(x0, cy), Offset(px, cy), 9.dp.toPx(), StrokeCap.Round)
                drawLine(grad(Color(0xFFB537F2), Color(0xFFFF2E9A)), Offset(x0, cy), Offset(px, cy), 4.dp.toPx(), StrokeCap.Round)
                val trailStart = (px - 46.dp.toPx()).coerceAtLeast(x0)
                drawLine(
                    Brush.horizontalGradient(
                        listOf(Color(0xFF00E5FF).copy(alpha = 0f), Color(0xFF00E5FF).copy(alpha = 0.85f)),
                        startX = trailStart, endX = px
                    ),
                    Offset(trailStart, cy), Offset(px, cy), 2.2.dp.toPx(), StrokeCap.Round
                )
            }
            val pulse = 0.85f + 0.15f * sin(t * 4f)
            drawCircle(Color(0xFF00E5FF).copy(alpha = 0.40f), 10.dp.toPx() * pulse, Offset(px, cy))
            drawCircle(Color.White, 4.2.dp.toPx(), Offset(px, cy))
            drawCircle(Color(0xFF00E5FF), 4.2.dp.toPx(), Offset(px, cy), style = Stroke(width = 1.8.dp.toPx()))
        }
        AppThemeId.RAINY_DAY -> {
            track(Color(0xFF9FB6C9).copy(alpha = 0.28f))
            played(grad(Color(0xFFFFD9A0), Color(0xFFF2B25C)))
            // Wet sheen: droplets beaded along the played part.
            for (i in 0 until 10) {
                val fx = hash01(i, 1071)
                if (fx > prog) continue
                drawDroplet(
                    Offset(x0 + (x1 - x0) * fx, cy + (hash01(i, 1072) - 0.5f) * 5.dp.toPx()),
                    (2.2f + hash01(i, 1073) * 2.2f).dp.toPx(), alpha = 0.8f
                )
            }
            // Ripple rings expanding from the droplet thumb.
            for (i in 0 until 2) {
                val u = (t * 0.55f + i * 0.5f) % 1f
                drawCircle(
                    Color(0xFFCFE2F2).copy(alpha = 0.55f * (1f - u)),
                    (5f + u * 11f).dp.toPx(), Offset(px, cy),
                    style = Stroke(width = 1.6.dp.toPx())
                )
            }
            // Drip trail behind the thumb.
            for (k in 1..4) {
                val tx = px - k * 8.dp.toPx()
                if (tx < x0) break
                drawDroplet(Offset(tx, cy), (4.6f - k * 0.8f).dp.toPx(), alpha = 0.65f - k * 0.12f)
            }
            drawDroplet(Offset(px, cy), 8.dp.toPx(), alpha = 1f)
            drawCircle(Color(0xFFF2B25C).copy(alpha = 0.85f), 2.2.dp.toPx(), Offset(px, cy))
        }
        AppThemeId.COZY_CAFE -> {
            track(Color(0xFF96602F).copy(alpha = 0.30f))
            played(grad(Color(0xFFD9A05B), Color(0xFF96602F)))
            // Foam dots along the played part.
            for (i in 0 until 12) {
                val fx = hash01(i, 2101)
                if (fx > prog) continue
                drawCircle(
                    Color(0xFFF3E4D0).copy(alpha = 0.85f),
                    (1.6f + hash01(i, 2102) * 1.8f).dp.toPx(),
                    Offset(x0 + (x1 - x0) * fx, cy + (hash01(i, 2103) - 0.5f) * 5.dp.toPx())
                )
            }
            // Mini steaming cup thumb.
            drawCoffeeCup(Offset(px, cy + 3.dp.toPx()), 17.dp.toPx(), t, steamAlpha = 0.9f)
        }
        AppThemeId.PIXEL_ARCADE -> {
            // Blocky segmented bar, square by square.
            val segs = 28
            val segW = (x1 - x0) / segs
            for (i in 0 until segs) {
                val filled = (i + 0.5f) / segs <= prog
                val col = when {
                    !filled -> Color.White.copy(alpha = 0.16f)
                    i >= segs - 4 -> Color(0xFFFF4FA3)
                    i >= segs - 9 -> Color(0xFF2EE6E6)
                    else -> Color(0xFFFFE14D)
                }
                drawRect(
                    col,
                    topLeft = Offset(x0 + i * segW + 1f, cy - 5.dp.toPx()),
                    size = Size(segW - 2f, 10.dp.toPx())
                )
            }
            // Hopping pixel heart thumb + popping sparkles.
            val hop = kotlin.math.abs(sin(t * 3.4f)) * 4.dp.toPx()
            drawPixelHeart(Offset(px, cy - 12.dp.toPx() - hop), 3.dp.toPx(), Color(0xFFFF4FA3))
            for (i in 0 until 3) {
                val u = (t * 0.5f + i / 3f) % 1f
                val tx = px - u * 42.dp.toPx()
                if (tx < x0) continue
                drawPixelStar(
                    Offset(tx, cy - 10.dp.toPx() - sin(u * PI.toFloat()) * 8.dp.toPx()),
                    1.8.dp.toPx() * (1f - u * 0.4f),
                    Color(0xFFFFE14D).copy(alpha = 0.9f * (1f - u))
                )
            }
        }
        AppThemeId.V8_ENGINE -> {
            // Tach ticks above the track, redline at the end.
            for (i in 0..16) {
                val gx = x0 + (x1 - x0) * i / 16f
                drawLine(
                    if (i >= 13) Color(0xFFE63B2E).copy(alpha = 0.85f) else Color.White.copy(alpha = 0.35f),
                    Offset(gx, cy - 10.dp.toPx()), Offset(gx, cy - 5.dp.toPx()), 1.8f, StrokeCap.Round
                )
            }
            track(Color.White.copy(alpha = 0.16f), width = 5.dp.toPx())
            if (prog > 0.001f) {
                drawLine(
                    Color(0xFFE63B2E).copy(alpha = 0.35f), Offset(x0, cy), Offset(px, cy),
                    10.dp.toPx(), StrokeCap.Round
                )
                played(grad(Color(0xFFF2A93B), Color(0xFFE63B2E)), width = 5.dp.toPx())
            }
            // Flame thumb licking backward.
            drawExhaustFlame(Offset(px, cy), 30.dp.toPx(), t, dir = -1f, seed = 5)
            drawCircle(Color.White, 4.2.dp.toPx(), Offset(px, cy))
            drawCircle(Color(0xFFE63B2E), 4.2.dp.toPx(), Offset(px, cy), style = Stroke(width = 1.8.dp.toPx()))
        }
        AppThemeId.COMMAND_CENTER -> {
            // Scan ticks under the track.
            for (i in 0..20) {
                val gx = x0 + (x1 - x0) * i / 20f
                drawLine(
                    Color(0xFF35D0F5).copy(alpha = 0.35f),
                    Offset(gx, cy + 6.dp.toPx()), Offset(gx, cy + 11.dp.toPx()), 1.6f, StrokeCap.Round
                )
            }
            track(Color(0xFF35D0F5).copy(alpha = 0.22f))
            played(grad(Color(0xFF3DDC84), Color(0xFF35D0F5)))
            // Data blips along the played part.
            for (i in 0 until 12) {
                val fx = hash01(i, 2111)
                if (fx > prog) continue
                val tw = 0.3f + 0.7f * (0.5f + 0.5f * sin(t * 3f + i * 2.2f))
                drawCircle(
                    Color(0xFF3DDC84).copy(alpha = 0.9f * tw), 2.dp.toPx(),
                    Offset(x0 + (x1 - x0) * fx, cy - 7.dp.toPx() - hash01(i, 2112) * 5.dp.toPx())
                )
            }
            // Radar-ping thumb.
            for (i in 0 until 2) {
                val u = (t * 0.7f + i * 0.5f) % 1f
                drawCircle(
                    Color(0xFF35D0F5).copy(alpha = 0.65f * (1f - u)),
                    (5f + u * 12f).dp.toPx(), Offset(px, cy),
                    style = Stroke(width = 1.6.dp.toPx())
                )
            }
            drawCircle(Color.White, 4.dp.toPx(), Offset(px, cy))
            drawCircle(Color(0xFF35D0F5), 4.dp.toPx(), Offset(px, cy), style = Stroke(width = 1.8.dp.toPx()))
        }
        AppThemeId.AQUA -> {
            // Full gel progress bar: metal trough, gel fill, gel orb thumb.
            val pillH = 15.dp.toPx()
            drawRoundRect(
                Brush.verticalGradient(
                    listOf(Color(0xFF9AA6B5), Color(0xFFD8DEE6), Color(0xFF8A95A5)),
                    startY = cy - pillH / 2, endY = cy + pillH / 2
                ),
                topLeft = Offset(x0, cy - pillH / 2), size = Size(x1 - x0, pillH),
                cornerRadius = CornerRadius(pillH / 2, pillH / 2)
            )
            if (prog > 0.012f) {
                drawGelPill(Offset(x0, cy - pillH / 2), Size((x1 - x0) * prog, pillH), t)
            }
            drawGelOrb(Offset(px, cy), 12.dp.toPx(), t)
        }
        AppThemeId.METRO -> {
            // Flat bold blocks, square ends, tile thumb.
            val barH = 12.dp.toPx()
            drawRect(Color.White.copy(alpha = 0.16f), topLeft = Offset(x0, cy - barH / 2), size = Size(x1 - x0, barH))
            val segs = 20
            val segW = (x1 - x0) / segs
            val tileColors = listOf(Color(0xFF00A8E8), Color(0xFFE83E8C), Color(0xFF8BD12E), Color(0xFFF2A93B))
            for (i in 0 until segs) {
                if ((i + 0.5f) / segs > prog) continue
                drawRect(
                    tileColors[i % tileColors.size],
                    topLeft = Offset(x0 + i * segW + 1f, cy - barH / 2),
                    size = Size(segW - 2f, barH)
                )
            }
            // Flipping tile thumb.
            val cycle = (t * 0.5f) % 1f
            val flip = if (cycle < 0.3f) kotlin.math.abs(cos(cycle / 0.3f * PI.toFloat())) else 1f
            val tw = 16.dp.toPx() * flip.coerceAtLeast(0.08f)
            drawRect(Color(0xFFE83E8C), topLeft = Offset(px - tw / 2, cy - 8.dp.toPx()), size = Size(tw, 16.dp.toPx()))
            if (flip > 0.55f) {
                drawRect(Color.White, topLeft = Offset(px - 2.dp.toPx(), cy - 5.dp.toPx()), size = Size(4.dp.toPx(), 10.dp.toPx()))
            }
        }
        AppThemeId.AURORA -> {
            track(Color.White.copy(alpha = 0.14f))
            // Aurora ribbon flowing along the played part.
            if (prog > 0.001f) {
                val path = Path()
                val steps = 48
                for (i in 0..steps) {
                    val u = i / steps.toFloat() * prog
                    val x = x0 + (x1 - x0) * u
                    val y = cy + sin(u * 14f - t * 2.2f) * 4.5.dp.toPx()
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(
                    path,
                    Brush.horizontalGradient(
                        listOf(Color(0xFF3DDC9E), Color(0xFF35D0F5), Color(0xFF9B6BFF)),
                        startX = x0, endX = x1
                    ),
                    style = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round)
                )
                drawPath(
                    path, Color.White.copy(alpha = 0.75f),
                    style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                )
            }
            for (i in 0 until 10) {
                val fx = hash01(i, 2701)
                if (fx > prog) continue
                val tw = 0.3f + 0.7f * (0.5f + 0.5f * sin(t * 2.6f + i * 2.4f))
                drawSparkle(
                    Offset(x0 + (x1 - x0) * fx, cy + (hash01(i, 2702) - 0.5f) * size.height * 0.6f),
                    4.dp.toPx() * tw, Color.White.copy(alpha = 0.9f * tw)
                )
            }
            val pulse = 0.85f + 0.15f * sin(t * 2.8f)
            drawCircle(Color(0xFF3DDC9E).copy(alpha = 0.40f), 11.dp.toPx() * pulse, Offset(px, cy))
            drawSparkle(Offset(px, cy), 9.dp.toPx() * pulse, Color(0xFFD8FFF0))
            drawCircle(Color.White, 2.6.dp.toPx(), Offset(px, cy))
        }
        AppThemeId.MOUNTAIN_RIVER -> {
            // Flowing river progress: wavy turquoise channel, caustics
            // dancing on the played part, droplet thumb with a leaf.
            val riverH = 11.dp.toPx()
            drawRoundRect(
                Color(0xFF0A7D8C).copy(alpha = 0.22f),
                topLeft = Offset(x0, cy - riverH / 2), size = Size(x1 - x0, riverH),
                cornerRadius = CornerRadius(riverH / 2, riverH / 2)
            )
            if (prog > 0.001f) {
                val flow = Path()
                val steps = 56
                for (i in 0..steps) {
                    val u = i / steps.toFloat() * prog
                    val x = x0 + (x1 - x0) * u
                    val y = cy + sin(u * 26f - t * 5f) * 2.6.dp.toPx()
                    if (i == 0) flow.moveTo(x, y) else flow.lineTo(x, y)
                }
                drawPath(
                    flow,
                    Brush.horizontalGradient(
                        listOf(Color(0xFF7FE3DC), Color(0xFF1FB6C4), Color(0xFF0E8FA8)),
                        startX = x0, endX = x1
                    ),
                    style = Stroke(width = riverH * 0.82f, cap = StrokeCap.Round)
                )
                drawCaustics(x0, cy - riverH / 2, (x1 - x0) * prog, riverH, t, seed = 2871)
                // Current streaks racing downstream.
                for (i in 0 until 5) {
                    val u = (t * 0.35f + i / 5f) % 1f * prog
                    val sx = x0 + (x1 - x0) * u
                    drawLine(
                        Color.White.copy(alpha = 0.75f),
                        Offset(sx, cy + sin(u * 26f - t * 5f) * 2.6.dp.toPx()),
                        Offset(sx + 12.dp.toPx(), cy + sin((u + 0.02f) * 26f - t * 5f) * 2.6.dp.toPx()),
                        2f, StrokeCap.Round
                    )
                }
            }
            drawDroplet(Offset(px, cy), 8.5.dp.toPx(), alpha = 1f)
            drawLeaf(Offset(px + 3.dp.toPx(), cy - 4.dp.toPx()), 9.dp.toPx(), angleDeg = 55f + sin(t * 2.4f) * 12f, color = Color(0xFF2E7D5B))
        }
        AppThemeId.ON_THE_MOON -> {
            track(Color.White.copy(alpha = 0.16f))
            played(grad(Color(0xFF9FD8FF), Color(0xFF2E7FD8)))
            // Star trail + footprints along the played part.
            for (i in 0 until 14) {
                val fx = hash01(i, 4101)
                if (fx > prog) continue
                val tw = 0.3f + 0.7f * (0.5f + 0.5f * sin(t * 2.4f + i * 2.3f))
                drawCircle(
                    Color.White.copy(alpha = 0.9f * tw), 1.7.dp.toPx(),
                    Offset(x0 + (x1 - x0) * fx, cy + (hash01(i, 4102) - 0.5f) * size.height * 0.6f)
                )
            }
            // Earth thumb, slowly turning.
            drawEarthSphere(Offset(px, cy), 11.dp.toPx(), t)
        }
        AppThemeId.MOONLIGHT -> {
            track(Color.White.copy(alpha = 0.14f))
            // Moon phases along the track: crescent -> full as it plays.
            val phases = 11
            for (i in 0 until phases) {
                val fx = (i + 0.5f) / phases
                val lit = fx <= prog
                drawMoonPhase(
                    Offset(x0 + (x1 - x0) * fx, cy), 7.dp.toPx(),
                    phase = if (lit) fx else fx * 0.35f
                )
                if (lit) {
                    val tw = 0.7f + 0.3f * sin(t * 2.2f + i * 1.9f)
                    drawCircle(
                        Color(0xFFF2D98C).copy(alpha = 0.28f * tw), 10.5.dp.toPx(),
                        Offset(x0 + (x1 - x0) * fx, cy)
                    )
                }
            }
            // Cloud wisp drifting over the track.
            val u = (t * 0.07f) % 1.25f - 0.12f
            drawCloudBlob(
                Offset(x0 + (x1 - x0) * u, cy - 9.dp.toPx()),
                44.dp.toPx(), Color(0xFF454B85).copy(alpha = 0.65f)
            )
            // Phase thumb grows with progress.
            drawMoonPhase(Offset(px, cy), 11.dp.toPx(), phase = prog)
        }
        AppThemeId.CHIIKAWA -> drawPalsSeek(PalsKind.CHIIKAWA, t, prog, x0, x1, cy, px)
        AppThemeId.HACHIWARE -> drawPalsSeek(PalsKind.HACHIWARE, t, prog, x0, x1, cy, px)
        AppThemeId.USAGI -> drawPalsSeek(PalsKind.USAGI, t, prog, x0, x1, cy, px)
        AppThemeId.MOMONGA -> drawPalsSeek(PalsKind.MOMONGA, t, prog, x0, x1, cy, px)
        AppThemeId.CINNAMOROLL -> drawPalsSeek(PalsKind.CINNAMOROLL, t, prog, x0, x1, cy, px)
        // NB: `px` above is the playhead X. The Ghibli seek painters
        // take a scale unit (1dp in px) instead — passing px was the
        // v4.2 giant-shapes-covering-the-player bug.
        AppThemeId.TOTORO_FOREST -> drawGhibliSeek(GhibliKind.TOTORO, t, prog, x0, x1, cy, GhibliGeometry.seekUnitPx(density))
        AppThemeId.SPIRITED_BATHHOUSE -> drawGhibliSeek(GhibliKind.BATHHOUSE, t, prog, x0, x1, cy, GhibliGeometry.seekUnitPx(density))
        AppThemeId.HOWL_CASTLE -> drawGhibliSeek(GhibliKind.HOWL, t, prog, x0, x1, cy, GhibliGeometry.seekUnitPx(density))
        AppThemeId.KIKI_DELIVERY -> drawGhibliSeek(GhibliKind.KIKI, t, prog, x0, x1, cy, GhibliGeometry.seekUnitPx(density))
        AppThemeId.PONYO_OCEAN -> drawGhibliSeek(GhibliKind.PONYO, t, prog, x0, x1, cy, GhibliGeometry.seekUnitPx(density))
        AppThemeId.LAPUTA_SKY -> drawGhibliSeek(GhibliKind.LAPUTA, t, prog, x0, x1, cy, GhibliGeometry.seekUnitPx(density))
        AppThemeId.MONONOKE_FOREST -> drawGhibliSeek(GhibliKind.MONONOKE, t, prog, x0, x1, cy, GhibliGeometry.seekUnitPx(density))
        AppThemeId.ARRIETTY_GARDEN -> drawGhibliSeek(GhibliKind.ARRIETTY, t, prog, x0, x1, cy, GhibliGeometry.seekUnitPx(density))
        AppThemeId.WHISPER_HEART -> drawGhibliSeek(GhibliKind.WHISPER, t, prog, x0, x1, cy, GhibliGeometry.seekUnitPx(density))
        AppThemeId.WIND_RISES -> drawGhibliSeek(GhibliKind.WIND, t, prog, x0, x1, cy, GhibliGeometry.seekUnitPx(density))
    }
}

// ---------- v2.8 themes: Cozy Café / Pixel Arcade / V8 / Command ----------

/** Steaming coffee cup with latte-art heart. [s] = cup width. */
fun DrawScope.drawCoffeeCup(center: Offset, s: Float, t: Float, steamAlpha: Float = 1f) {
    // Steam curls rising and swaying.
    for (i in -1..1) {
        val phase = t * 1.1f + i * 2.1f
        val steam = Path().apply {
            val x0 = center.x + i * s * 0.20f
            val y0 = center.y - s * 0.34f
            moveTo(x0, y0)
            quadraticBezierTo(
                x0 + sin(phase) * s * 0.16f, y0 - s * 0.22f,
                x0 + sin(phase + 1.4f) * s * 0.10f, y0 - s * 0.44f
            )
            quadraticBezierTo(
                x0 + sin(phase + 2.8f) * s * 0.16f, y0 - s * 0.62f,
                x0 + sin(phase + 4.2f) * s * 0.06f, y0 - s * 0.80f
            )
        }
        drawPath(
            steam, Color(0xFF7A4A22).copy(alpha = 0.62f * steamAlpha),
            style = Stroke(width = s * 0.045f, cap = StrokeCap.Round)
        )
    }
    // Saucer.
    drawOval(
        Color(0xFFD9A05B),
        topLeft = Offset(center.x - s * 0.62f, center.y + s * 0.34f),
        size = Size(s * 1.24f, s * 0.20f)
    )
    // Handle.
    drawArc(
        Color(0xFF8A5A30), startAngle = -70f, sweepAngle = 140f, useCenter = false,
        topLeft = Offset(center.x + s * 0.30f, center.y - s * 0.20f),
        size = Size(s * 0.42f, s * 0.46f),
        style = Stroke(width = s * 0.09f, cap = StrokeCap.Round)
    )
    // Cup body.
    val body = Path().apply {
        moveTo(center.x - s * 0.46f, center.y - s * 0.30f)
        lineTo(center.x + s * 0.46f, center.y - s * 0.30f)
        quadraticBezierTo(center.x + s * 0.42f, center.y + s * 0.34f, center.x, center.y + s * 0.38f)
        quadraticBezierTo(center.x - s * 0.42f, center.y + s * 0.34f, center.x - s * 0.46f, center.y - s * 0.30f)
        close()
    }
    drawPath(body, Color(0xFFFFFAF2))
    drawPath(body, Color(0xFF96602F), style = Stroke(width = s * 0.035f))
    // Coffee surface + latte heart.
    drawOval(
        Color(0xFF8A5A30),
        topLeft = Offset(center.x - s * 0.46f, center.y - s * 0.40f),
        size = Size(s * 0.92f, s * 0.22f)
    )
    drawOval(
        Color(0xFFC68B4E),
        topLeft = Offset(center.x - s * 0.36f, center.y - s * 0.36f),
        size = Size(s * 0.72f, s * 0.15f)
    )
    drawHeart(Offset(center.x, center.y - s * 0.30f), s * 0.16f, Color(0xFFF3E4D0))
    // Saucer + coffee beans.
    drawOval(Color(0xFFF3E4D0), topLeft = Offset(center.x - s * 0.58f, center.y + s * 0.34f), size = Size(s * 1.16f, s * 0.18f))
    drawOval(Color(0xFF96602F).copy(alpha = 0.55f), topLeft = Offset(center.x - s * 0.58f, center.y + s * 0.34f), size = Size(s * 1.16f, s * 0.18f), style = Stroke(width = s * 0.025f))
    for ((dx, rot) in listOf(-0.42f to -24f, 0.40f to 28f)) {
        val bc = Offset(center.x + dx * s, center.y + s * 0.43f)
        rotate(rot, bc) {
            drawOval(Color(0xFF6B4238), topLeft = Offset(bc.x - s * 0.07f, bc.y - s * 0.045f), size = Size(s * 0.14f, s * 0.09f))
            drawLine(Color(0xFF3A2412), Offset(bc.x - s * 0.055f, bc.y), Offset(bc.x + s * 0.055f, bc.y), s * 0.018f, StrokeCap.Round)
        }
    }
}

/** One swag of Edison string lights across the width at [yBase]. */
fun DrawScope.drawStringLights(yBase: Float, t: Float, sag: Float, bulbs: Int, seed: Int) {
    val wire = Path().apply {
        moveTo(-size.width * 0.02f, yBase)
        quadraticBezierTo(size.width * 0.25f, yBase + sag * 2f, size.width * 0.5f, yBase)
        quadraticBezierTo(size.width * 0.75f, yBase + sag * 2f, size.width * 1.02f, yBase)
    }
    drawPath(wire, Color(0xFF6B4A2A).copy(alpha = 0.55f), style = Stroke(width = 1.6f))
    for (i in 0 until bulbs) {
        val u = (i + 0.5f) / bulbs
        // Point on the two quadratic swags.
        val local = if (u < 0.5f) u * 2f else (u - 0.5f) * 2f
        val y = yBase + sag * 2f * 2f * local * (1f - local)
        val x = u * size.width
        val glow = 0.72f + 0.28f * sin(t * (1.2f + hash01(i, seed) * 1.1f) + i * 2.3f)
        drawLine(Color(0xFF6B4A2A).copy(alpha = 0.7f), Offset(x, y), Offset(x, y + sag * 0.22f), 1.6f)
        val bulbC = Offset(x, y + sag * 0.22f + sag * 0.16f)
        val r = sag * 0.17f
        drawCircle(
            Brush.radialGradient(
                listOf(Color(0xFFFFC978).copy(alpha = 0.55f * glow), Color(0xFFFFC978).copy(alpha = 0f)),
                center = bulbC, radius = r * 3.2f
            ), r * 3.2f, bulbC
        )
        drawCircle(Color(0xFFFFD9A0).copy(alpha = 0.95f * glow), r, bulbC)
        drawCircle(Color(0xFF96602F), r * 0.42f, Offset(x, y + sag * 0.22f))
    }
}

private fun DrawScope.drawCafeBackdrop(t: Float) {
    drawRect(
        Brush.verticalGradient(
            listOf(Color(0xFFFBF3E4), Color(0xFFF7EFE3), Color(0xFFF0DFC6)),
            startY = 0f, endY = size.height
        )
    )
    // Warm bokeh.
    for (i in 0 until 12) {
        val flicker = 0.7f + 0.3f * sin(t * (0.6f + hash01(i, 1501)) + i * 2.1f)
        val c = Offset(hash01(i, 1502) * size.width, size.height * (0.15f + hash01(i, 1503) * 0.7f))
        val r = size.width * (0.035f + hash01(i, 1504) * 0.07f)
        drawCircle(
            Brush.radialGradient(
                listOf(Color(0xFFD9A05B).copy(alpha = 0.20f * flicker), Color(0xFFD9A05B).copy(alpha = 0f)),
                center = c, radius = r
            ), r, c
        )
    }
    drawStringLights(size.height * 0.015f, t, size.height * 0.035f, bulbs = 9, seed = 1511)
    drawStringLights(size.height * 0.085f, t + 1.7f, size.height * 0.030f, bulbs = 11, seed = 1521)
    // Steam wisps drifting up the sides.
    for (i in 0 until 5) {
        val u = (t * (0.05f + hash01(i, 1531) * 0.04f) + hash01(i, 1532)) % 1f
        val x = size.width * (0.08f + hash01(i, 1533) * 0.84f) + sin(t * 0.9f + i * 2.4f) * size.width * 0.015f
        val y = size.height * (1f - u * 0.85f)
        drawCircle(
            Color.White.copy(alpha = 0.16f * sin(u * PI.toFloat())),
            size.width * (0.03f + u * 0.05f), Offset(x, y)
        )
    }
    // Arched glowing café window + hanging plant + sill.
    val winW = size.width * 0.46f; val winH = size.height * 0.34f
    val winX = size.width * 0.5f - winW / 2; val winY = size.height * 0.16f
    val win = Path().apply {
        moveTo(winX, winY + winH); lineTo(winX, winY + winW / 2)
        quadraticBezierTo(winX, winY, winX + winW / 2, winY)
        quadraticBezierTo(winX + winW, winY, winX + winW, winY + winW / 2)
        lineTo(winX + winW, winY + winH); close()
    }
    drawPath(win, Brush.verticalGradient(listOf(Color(0xFFFFE9C4), Color(0xFFF7CFA0)), startY = winY, endY = winY + winH))
    clipPath(win) {
        drawCircle(Color(0xFFFFF3C2).copy(alpha = 0.85f), winW * 0.16f, Offset(winX + winW * 0.72f, winY + winH * 0.30f))
        drawCloudBlob(Offset(winX + winW * 0.30f + sin(t * 0.3f) * 6f, winY + winH * 0.42f), winW * 0.52f, Color.White.copy(alpha = 0.75f))
        drawLine(Color(0xFF96602F).copy(alpha = 0.55f), Offset(winX + winW / 2, winY), Offset(winX + winW / 2, winY + winH), 4f)
        drawLine(Color(0xFF96602F).copy(alpha = 0.45f), Offset(winX, winY + winH * 0.55f), Offset(winX + winW, winY + winH * 0.55f), 3.5f)
    }
    drawPath(win, Color(0xFF96602F), style = Stroke(width = 5f))
    drawRoundRect(Color(0xFF8A5A30), topLeft = Offset(winX - 10f, winY + winH), size = Size(winW + 20f, 10f), cornerRadius = CornerRadius(5f, 5f))
    drawLeafSprig(Offset(size.width * 0.08f, size.height * 0.10f), size.width * 0.30f, mirror = false)
    // Wooden counter along the bottom.
    val counterY = size.height * 0.965f
    drawRect(Color(0xFF96602F), topLeft = Offset(0f, counterY), size = Size(size.width, size.height - counterY))
    drawRect(Color(0xFF8A5A30), topLeft = Offset(0f, counterY), size = Size(size.width, 3f))
    for (i in 0 until 6) {
        val y = counterY + (size.height - counterY) * (0.25f + i * 0.14f)
        drawLine(Color(0xFF8A5A30).copy(alpha = 0.35f), Offset(0f, y), Offset(size.width, y), 1.4f)
    }
    for (i in 0 until 8) {
        val tw = 0.3f + 0.7f * (0.5f + 0.5f * sin(t * 2f + i * 2.6f))
        drawSparkle(
            Offset(hash01(i, 1541) * size.width, size.height * (0.2f + hash01(i, 1542) * 0.65f)),
            size.width * 0.012f * tw, Color(0xFFD9A05B).copy(alpha = 0.7f * tw)
        )
    }
}

/** Blocky pixel heart; [px] = one pixel unit. */
fun DrawScope.drawPixelHeart(center: Offset, px: Float, color: Color) {
    val rows = listOf(
        ".XX.XX.",
        "XXXXXXX",
        "XXXXXXX",
        ".XXXXX.",
        "..XXX..",
        "...X..."
    )
    for (r in rows.indices) for (c in rows[r].indices) {
        if (rows[r][c] == 'X') drawRect(
            color,
            topLeft = Offset(center.x + (c - 3.5f) * px, center.y + (r - 3f) * px),
            size = Size(px * 1.02f, px * 1.02f)
        )
    }
}

/** Blocky 4-point pixel star; [px] = one pixel unit. */
fun DrawScope.drawPixelStar(center: Offset, px: Float, color: Color) {
    val rows = listOf("...X...", "...X...", ".XXXXX.", "XXXXXXX", ".XXXXX.", "...X...", "...X...")
    for (r in rows.indices) for (c in rows[r].indices) {
        if (rows[r][c] == 'X') drawRect(
            color,
            topLeft = Offset(center.x + (c - 3.5f) * px, center.y + (r - 3.5f) * px),
            size = Size(px * 1.02f, px * 1.02f)
        )
    }
}

/** Blocky pixel cloud; [px] = one pixel unit. */
fun DrawScope.drawPixelCloud(center: Offset, px: Float, color: Color) {
    val rows = listOf(
        "....XXXX....",
        "..XXXXXXXX..",
        ".XXXXXXXXXX.",
        "XXXXXXXXXXXX"
    )
    for (r in rows.indices) for (c in rows[r].indices) {
        if (rows[r][c] == 'X') drawRect(
            color,
            topLeft = Offset(center.x + (c - 6f) * px, center.y + (r - 2f) * px),
            size = Size(px * 1.02f, px * 1.02f)
        )
    }
}

/** Pixel grass strip along [yBase]. */
fun DrawScope.drawPixelGrass(x0: Float, yBase: Float, width: Float, height: Float, t: Float) {
    val px = height / 3f
    drawRect(Color(0xFF2E9E4F), topLeft = Offset(x0, yBase - px), size = Size(width, px * 2f))
    var x = x0
    var i = 0
    while (x < x0 + width) {
        val sway = if (sin(t * 2.2f + i * 1.3f) > 0.4f) px * 0.5f else 0f
        val bladeH = px * (1.2f + hash01(i, 1601) * 1.1f)
        drawRect(Color(0xFF3DDC84), topLeft = Offset(x + sway, yBase - px - bladeH), size = Size(px * 0.8f, bladeH))
        x += px * 1.6f
        i++
    }
}

/**
 * Generic pixel hero (blue hood, orange scarf, backpack — nobody
 * recognizable), hopping in place. [px] = one pixel unit; feet at
 * [groundY].
 */
fun DrawScope.drawPixelHero(cx: Float, groundY: Float, px: Float, t: Float) {
    val hop = kotlin.math.abs(sin(t * 3.4f)) * px * 2.2f
    val rows = listOf(
        "...BBBB...",
        "..BBBBBB..",
        ".BBBBBBBB.",
        ".BSSSSSSB.",
        ".SESSSSES.",
        "..SSSSSS..",
        ".OOOOOOOO.",
        "TTGGGGGGTT",
        "TTGGGGGGTT",
        ".GGGGGGGG.",
        "..PP..PP..",
        "..PP..PP..",
        ".KKK..KKK."
    )
    val colors = mapOf(
        'B' to Color(0xFF2563C4), 'S' to Color(0xFFF2C79B), 'E' to Color(0xFF1B1B2E),
        'O' to Color(0xFFFF8A3D), 'T' to Color(0xFFF2C79B), 'G' to Color(0xFF2E9E4F),
        'P' to Color(0xFF4A4A7A), 'K' to Color(0xFF6B4A2A)
    )
    // Shadow shrinks as he hops.
    drawOval(
        Color.Black.copy(alpha = 0.35f - hop / (px * 14f)),
        topLeft = Offset(cx - px * 4f, groundY - px * 0.5f),
        size = Size(px * 8f, px * 1.1f)
    )
    for (r in rows.indices) for (c in rows[r].indices) {
        val col = colors[rows[r][c]] ?: continue
        drawRect(
            col,
            topLeft = Offset(cx + (c - 5f) * px, groundY - hop - (rows.size - r) * px),
            size = Size(px * 1.02f, px * 1.02f)
        )
    }
}

private fun DrawScope.drawPixelBackdrop(t: Float) {
    drawRect(
        Brush.verticalGradient(
            listOf(Color(0xFF12123E), Color(0xFF0A0A2E), Color(0xFF07071F)),
            startY = 0f, endY = size.height
        )
    )
    val px = size.width * 0.011f
    // Twinkling pixel stars (stepped blink, 8-bit style).
    for (i in 0 until 34) {
        val on = sin(t * (1.4f + hash01(i, 1611) * 2f) + i * 2.9f) > -0.25f
        if (!on) continue
        val c = Offset(hash01(i, 1612) * size.width, hash01(i, 1613) * size.height * 0.8f)
        val col = when (i % 4) {
            0 -> Color(0xFFFFE14D); 1 -> Color(0xFF2EE6E6)
            2 -> Color(0xFFFF4FA3); else -> Color.White
        }
        if (i % 5 == 0) drawPixelStar(c, px * 1.15f, col.copy(alpha = 0.95f))
        else drawRect(col.copy(alpha = 0.9f), topLeft = Offset(c.x - px / 2, c.y - px / 2), size = Size(px, px))
    }
    // Pixel clouds drifting in stepped jumps.
    for (i in 0 until 4) {
        val speed = 0.008f + hash01(i, 1621) * 0.010f
        val u = (t * speed + hash01(i, 1622)) % 1.25f - 0.12f
        val stepped = (u * 60f).toInt() / 60f
        drawPixelCloud(
            Offset(stepped * size.width, size.height * (0.08f + hash01(i, 1623) * 0.30f)),
            px * (1.5f + hash01(i, 1624)), Color(0xFFBFE3FF).copy(alpha = 0.85f)
        )
    }
    // Hearts popping in and out.
    for (i in 0 until 5) {
        val cycle = (t * 0.22f + hash01(i, 1631)) % 1f
        if (cycle > 0.45f) continue
        val pop = sin(cycle / 0.45f * PI.toFloat())
        drawPixelHeart(
            Offset(hash01(i, 1632) * size.width, size.height * (0.18f + hash01(i, 1633) * 0.55f)),
            px * 1.5f * pop, Color(0xFFFF4FA3).copy(alpha = 0.9f * pop)
        )
    }
    // Distant pixel hills.
    val hillPx = size.width * 0.02f
    var hx = 0f
    var hi = 0
    while (hx < size.width) {
        val hh = size.height * (0.05f + 0.05f * (0.5f + 0.5f * sin(hi * 0.55f)))
        drawRect(Color(0xFF16265C), topLeft = Offset(hx, size.height - hh), size = Size(hillPx * 1.02f, hh))
        hx += hillPx
        hi++
    }
    drawPixelGrass(0f, size.height * 0.985f, size.width, size.height * 0.035f, t)
}

/** Tachometer dial; [rev] 0..1 needle position with a live wobble. */
fun DrawScope.drawTachDial(center: Offset, r: Float, rev: Float, t: Float) {
    // Chrome bezel + dark face.
    drawCircle(
        Brush.linearGradient(
            listOf(Color(0xFFE8ECF2), Color(0xFF8A93A3), Color(0xFFD6DBE4), Color(0xFF6E7684)),
            start = Offset(center.x - r, center.y - r), end = Offset(center.x + r, center.y + r)
        ), r, center
    )
    drawCircle(Color(0xFF141519), r * 0.88f, center)
    // Redline arc (last quarter of the sweep).
    drawArc(
        Color(0xFFE63B2E), startAngle = 34.5f, sweepAngle = 67.5f, useCenter = false,
        topLeft = Offset(center.x - r * 0.76f, center.y - r * 0.76f),
        size = Size(r * 1.52f, r * 1.52f),
        style = Stroke(width = r * 0.10f)
    )
    // Ticks 0..8 across a 270° sweep starting at 135°.
    for (i in 0..32) {
        val a = (135f + i * (270f / 32f)) * PI.toFloat() / 180f
        val major = i % 4 == 0
        val r0 = r * (if (major) 0.64f else 0.70f)
        val r1 = r * 0.78f
        drawLine(
            if (i >= 24) Color(0xFFE63B2E) else Color(0xFFF2F3F5),
            Offset(center.x + cos(a) * r0, center.y + sin(a) * r0),
            Offset(center.x + cos(a) * r1, center.y + sin(a) * r1),
            if (major) r * 0.035f else r * 0.018f, StrokeCap.Round
        )
    }
    // Needle with engine wobble.
    val wobble = sin(t * 23f) * 0.006f + sin(t * 7.3f) * 0.010f
    val na = (135f + (rev + wobble).coerceIn(0f, 1f) * 270f) * PI.toFloat() / 180f
    drawLine(
        Color(0xFFE63B2E),
        Offset(center.x - cos(na) * r * 0.18f, center.y - sin(na) * r * 0.18f),
        Offset(center.x + cos(na) * r * 0.72f, center.y + sin(na) * r * 0.72f),
        r * 0.045f, StrokeCap.Round
    )
    drawCircle(Color(0xFF2A2C33), r * 0.13f, center)
    drawCircle(Color(0xFFE8ECF2), r * 0.13f, center, style = Stroke(width = r * 0.03f))
}

/** Exhaust flame plume flickering from [base] toward +x or -x. */
fun DrawScope.drawExhaustFlame(base: Offset, len: Float, t: Float, dir: Float, seed: Int) {
    val flick = 0.75f + 0.25f * sin(t * 17f + seed * 3.1f) + 0.12f * sin(t * 29f + seed)
    val layers = listOf(
        Color(0xFFE63B2E).copy(alpha = 0.75f) to 1f,
        Color(0xFFFF8A3D).copy(alpha = 0.85f) to 0.72f,
        Color(0xFFFFD93D).copy(alpha = 0.95f) to 0.45f
    )
    for ((color, scale) in layers) {
        val l = len * scale * flick
        val h = len * 0.30f * scale
        val flame = Path().apply {
            moveTo(base.x, base.y - h / 2)
            quadraticBezierTo(base.x + dir * l * 0.55f, base.y - h * 0.42f, base.x + dir * l, base.y)
            quadraticBezierTo(base.x + dir * l * 0.55f, base.y + h * 0.42f, base.x, base.y + h / 2)
            close()
        }
        drawPath(flame, color)
    }
}

private fun DrawScope.drawV8Backdrop(t: Float) {
    drawRect(
        Brush.verticalGradient(
            listOf(Color(0xFF23242A), Color(0xFF17181C), Color(0xFF101114)),
            startY = 0f, endY = size.height
        )
    )
    // Brushed-metal diagonal stripes.
    for (i in -4 until 14) {
        val x = i * size.width * 0.11f
        drawLine(
            Color.White.copy(alpha = if (i % 2 == 0) 0.035f else 0.015f),
            Offset(x, size.height), Offset(x + size.height * 0.45f, 0f),
            size.width * 0.045f
        )
    }
    // Chrome pinstripe + red glow low.
    drawLine(Color(0xFFE8ECF2).copy(alpha = 0.5f), Offset(0f, size.height * 0.06f), Offset(size.width, size.height * 0.06f), 2f)
    drawLine(Color(0xFFE63B2E).copy(alpha = 0.8f), Offset(0f, size.height * 0.065f), Offset(size.width, size.height * 0.065f), 2.5f)
    drawRect(
        Brush.verticalGradient(
            listOf(Color.Transparent, Color(0xFFE63B2E).copy(alpha = 0.14f)),
            startY = size.height * 0.7f, endY = size.height
        )
    )
    // Large ghost tachometer behind content.
    drawTachDial(Offset(size.width * 0.5f, size.height * 0.42f), size.minDimension * 0.42f,
        rev = 0.42f + 0.28f * (0.5f + 0.5f * sin(t * 0.7f)), t = t)
    drawCircle(Color(0xFF17181C).copy(alpha = 0.55f), size.minDimension * 0.42f, Offset(size.width * 0.5f, size.height * 0.42f))
    // Ember particles rising.
    for (i in 0 until 26) {
        val speed = 0.06f + hash01(i, 1701) * 0.10f
        val u = (t * speed + hash01(i, 1702)) % 1f
        val x = hash01(i, 1703) * size.width + sin(t * 2f + i * 2.2f) * size.width * 0.012f
        val y = size.height * (1f - u)
        drawCircle(
            (if (i % 3 == 0) Color(0xFFFFD93D) else Color(0xFFFF8A3D))
                .copy(alpha = 0.75f * sin(u * PI.toFloat())),
            1.4f + hash01(i, 1704) * 2.2f, Offset(x, y)
        )
    }
    // Exhaust flames licking in from the bottom corners.
    drawExhaustFlame(Offset(-size.width * 0.02f, size.height * 0.955f), size.width * 0.30f, t, dir = 1f, seed = 1)
    drawExhaustFlame(Offset(size.width * 1.02f, size.height * 0.955f), size.width * 0.30f, t, dir = -1f, seed = 2)
}

/** Rotating radar scope with fading blips. */
fun DrawScope.drawRadar(center: Offset, r: Float, t: Float) {
    val green = Color(0xFF3DDC84)
    drawCircle(Color(0xFF0A1F16), r, center)
    for (i in 1..3) {
        drawCircle(green.copy(alpha = 0.45f), r * i / 3f, center, style = Stroke(width = 1.4f))
    }
    drawLine(green.copy(alpha = 0.4f), Offset(center.x - r, center.y), Offset(center.x + r, center.y), 1.2f)
    drawLine(green.copy(alpha = 0.4f), Offset(center.x, center.y - r), Offset(center.x, center.y + r), 1.2f)
    val sweep = (t * 0.55f) % 1f * 360f
    // Sweep wedge with a fading tail.
    for (k in 0 until 14) {
        drawArc(
            green.copy(alpha = 0.16f * (1f - k / 14f)),
            startAngle = sweep - k * 4.5f, sweepAngle = 4.5f, useCenter = true,
            topLeft = Offset(center.x - r, center.y - r), size = Size(r * 2, r * 2)
        )
    }
    val sa = sweep * PI.toFloat() / 180f
    drawLine(
        green.copy(alpha = 0.95f), center,
        Offset(center.x + cos(sa) * r, center.y + sin(sa) * r), 2f, StrokeCap.Round
    )
    // Blips light up as the sweep passes, then fade.
    for (i in 0 until 7) {
        val ba = hash01(i, 1801) * 360f
        val br = r * (0.25f + hash01(i, 1802) * 0.65f)
        var since = (sweep - ba) % 360f
        if (since < 0f) since += 360f
        val fade = (1f - since / 300f).coerceIn(0f, 1f)
        val a = ba * PI.toFloat() / 180f
        val p = Offset(center.x + cos(a) * br, center.y + sin(a) * br)
        drawCircle(green.copy(alpha = 0.35f * fade), r * 0.09f, p)
        drawCircle(Color.White.copy(alpha = 0.9f * fade), r * 0.035f, p)
    }
    drawCircle(green.copy(alpha = 0.8f), r, center, style = Stroke(width = 1.8f))
}

/** Dancing EQ bars in a box. */
fun DrawScope.drawEqBars(x: Float, yBase: Float, width: Float, height: Float, t: Float, bars: Int, seed: Int) {
    val bw = width / bars
    val segH = height / 9f
    for (i in 0 until bars) {
        val level = 0.25f + 0.75f * (0.5f + 0.5f * sin(t * (2.2f + hash01(i, seed) * 3.4f) + i * 1.9f))
        val litSegs = (level * 9f).toInt().coerceIn(1, 9)
        for (seg in 0 until litSegs) {
            val frac = (seg + 1) / 9f
            val color = when {
                frac > 0.85f -> Color(0xFFF2A93B)
                frac > 0.6f -> Color(0xFF35D0F5)
                else -> Color(0xFF3DDC84)
            }
            drawRect(color.copy(alpha = 0.92f),
                topLeft = Offset(x + i * bw + bw * 0.16f, yBase - (seg + 1) * segH + segH * 0.16f),
                size = Size(bw * 0.68f, segH * 0.68f))
        }
    }
}

/** Scrolling waveform line in a box. */
fun DrawScope.drawWaveform(x: Float, yMid: Float, width: Float, amp: Float, t: Float, color: Color) {
    val path = Path()
    val steps = 60
    for (i in 0..steps) {
        val u = i / steps.toFloat()
        val y = yMid + (sin(u * 22f - t * 6f) * 0.55f + sin(u * 47f - t * 11f) * 0.30f +
            sin(u * 9f - t * 3f) * 0.45f) * amp * (0.35f + 0.65f * sin(u * PI.toFloat()))
        if (i == 0) path.moveTo(x + u * width, y) else path.lineTo(x + u * width, y)
    }
    drawPath(path, color, style = Stroke(width = 2f, cap = StrokeCap.Round))
}

private fun DrawScope.drawCommandBackdrop(t: Float) {
    drawRect(
        Brush.verticalGradient(
            listOf(Color(0xFF122027), Color(0xFF0C1418), Color(0xFF081014)),
            startY = 0f, endY = size.height
        )
    )
    // HUD grid.
    val grid = size.width / 12f
    var gx = grid
    while (gx < size.width) {
        drawLine(Color(0xFF35D0F5).copy(alpha = 0.05f), Offset(gx, 0f), Offset(gx, size.height), 1f)
        gx += grid
    }
    var gy = grid
    while (gy < size.height) {
        drawLine(Color(0xFF35D0F5).copy(alpha = 0.05f), Offset(0f, gy), Offset(size.width, gy), 1f)
        gy += grid
    }
    // Dotted world-map suggestion: dot clusters in continent-ish blobs.
    val blobs = listOf(
        Triple(0.20f, 0.30f, 0.13f), Triple(0.30f, 0.52f, 0.08f),
        Triple(0.52f, 0.26f, 0.10f), Triple(0.55f, 0.48f, 0.11f),
        Triple(0.74f, 0.32f, 0.15f), Triple(0.82f, 0.58f, 0.07f)
    )
    for ((bi, blob) in blobs.withIndex()) {
        val (bx, by, br) = blob
        for (i in 0 until 46) {
            val a = hash01(i + bi * 100, 1901) * 2f * PI.toFloat()
            val d = kotlin.math.sqrt(hash01(i + bi * 100, 1902)) * br
            val x = size.width * (bx + cos(a) * d * 1.5f)
            val y = size.height * (by + sin(a) * d * 0.62f)
            val tw = 0.35f + 0.65f * (0.5f + 0.5f * sin(t * 1.6f + i * 1.7f + bi))
            drawCircle(Color(0xFF35D0F5).copy(alpha = 0.40f * tw), 1.8f, Offset(x, y))
        }
    }
    // Faint monitor panels with scrolling readout bars.
    for (side in intArrayOf(-1, 1)) {
        val px = if (side < 0) size.width * 0.045f else size.width * 0.735f
        val pw = size.width * 0.22f; val py = size.height * 0.30f; val ph = size.height * 0.34f
        drawRoundRect(Color(0xFF35D0F5).copy(alpha = 0.06f), topLeft = Offset(px, py), size = Size(pw, ph), cornerRadius = CornerRadius(10f, 10f))
        drawRoundRect(Color(0xFF35D0F5).copy(alpha = 0.28f), topLeft = Offset(px, py), size = Size(pw, ph), cornerRadius = CornerRadius(10f, 10f), style = Stroke(width = 1.4f))
        for (row in 0 until 9) {
            val u = ((t * 0.10f + row / 9f + if (side < 0) 0f else 0.37f) % 1f)
            val bw = pw * (0.28f + hash01(row, 4171 + side) * 0.58f)
            drawRoundRect((if (row % 3 == 0) Color(0xFF3DDC84) else Color(0xFF35D0F5)).copy(alpha = 0.34f * sin(u * PI.toFloat())),
                topLeft = Offset(px + pw * 0.10f, py + ph * u), size = Size(bw, 5f), cornerRadius = CornerRadius(2.5f, 2.5f))
        }
    }
    // Radar scope, top-right.
    drawRadar(Offset(size.width * 0.86f, size.height * 0.115f), size.width * 0.105f, t)
    // Status lights blinking down the left edge.
    for (i in 0 until 6) {
        val on = sin(t * (1.1f + hash01(i, 1911) * 1.6f) + i * 2.4f) > 0.1f
        val color = when (i % 3) {
            0 -> Color(0xFF3DDC84); 1 -> Color(0xFF35D0F5); else -> Color(0xFFF2A93B)
        }
        drawCircle(color.copy(alpha = if (on) 0.95f else 0.18f), 3.2f,
            Offset(size.width * 0.035f, size.height * (0.16f + i * 0.055f)))
    }
    // Waveform + EQ along the bottom.
    drawWaveform(size.width * 0.06f, size.height * 0.905f, size.width * 0.52f, size.height * 0.020f, t, Color(0xFF3DDC84).copy(alpha = 0.8f))
    drawEqBars(size.width * 0.64f, size.height * 0.935f, size.width * 0.30f, size.height * 0.045f, t, bars = 14, seed = 1921)
}

// ---------- v2.8 song bars ----------

private fun DrawScope.drawCafeBar(t: Float, prog: Float) {
    barGradient(Color(0xFFFFFAF2), Color(0xFFF3E4D0))
    drawStringLights(-size.height * 0.06f, t, size.height * 0.16f, bulbs = 7, seed = 2001)
    drawCoffeeCup(Offset(size.width * 0.945f, size.height * 0.52f), size.height * 0.52f, t, steamAlpha = 0.9f)
    drawBarProgress(
        prog, Color(0xFF96602F).copy(alpha = 0.28f),
        Brush.horizontalGradient(listOf(Color(0xFFD9A05B), Color(0xFF96602F))),
        thumbColor = null
    )
    val x0 = 16.dp.toPx()
    val x1 = size.width - 16.dp.toPx()
    val thumb = Offset(x0 + (x1 - x0) * prog, size.height - 6.5.dp.toPx())
    drawCircle(Color(0xFF96602F), 5.5.dp.toPx(), thumb)
    drawHeart(thumb, 5.dp.toPx(), Color(0xFFF3E4D0))
}

private fun DrawScope.drawPixelBar(t: Float, prog: Float) {
    barGradient(Color(0xFF14143C), Color(0xFF0A0A2E))
    val px = size.height * 0.055f
    for (i in 0 until 16) {
        if (sin(t * (1.4f + hash01(i, 2011) * 2f) + i * 2.9f) <= -0.25f) continue
        val c = Offset(hash01(i, 2012) * size.width, hash01(i, 2013) * size.height * 0.7f)
        val col = when (i % 4) {
            0 -> Color(0xFFFFE14D); 1 -> Color(0xFF2EE6E6)
            2 -> Color(0xFFFF4FA3); else -> Color.White
        }
        drawRect(col.copy(alpha = 0.9f), topLeft = Offset(c.x - px / 2, c.y - px / 2), size = Size(px, px))
    }
    drawPixelCloud(
        Offset(size.width * (0.88f + 0.02f * sin(t * 0.7f)), size.height * 0.30f),
        px * 1.1f, Color(0xFFBFE3FF).copy(alpha = 0.9f)
    )
    drawPixelGrass(0f, size.height * 1.0f, size.width, size.height * 0.16f, t)
    // Blocky segmented progress.
    val y = size.height - 6.5.dp.toPx()
    val x0 = 16.dp.toPx()
    val x1 = size.width - 16.dp.toPx()
    val segs = 24
    val segW = (x1 - x0) / segs
    for (i in 0 until segs) {
        val filled = (i + 0.5f) / segs <= prog
        drawRect(
            if (filled) Color(0xFFFFE14D) else Color.White.copy(alpha = 0.18f),
            topLeft = Offset(x0 + i * segW + 1f, y - 3.5.dp.toPx()),
            size = Size(segW - 2f, 7.dp.toPx())
        )
    }
    val hop = kotlin.math.abs(sin(t * 3.4f)) * 3.dp.toPx()
    drawPixelHeart(Offset(x0 + (x1 - x0) * prog, y - 10.dp.toPx() - hop), 2.6.dp.toPx(), Color(0xFFFF4FA3))
}

private fun DrawScope.drawV8Bar(t: Float, prog: Float) {
    barGradient(Color(0xFF2A2C33), Color(0xFF141519))
    drawLine(Color(0xFFE8ECF2).copy(alpha = 0.45f), Offset(0f, 2f), Offset(size.width, 2f), 1.6f)
    // Mini tach, right side; needle follows progress.
    drawTachDial(Offset(size.width * 0.94f, size.height * 0.44f), size.height * 0.36f, rev = 0.15f + prog * 0.8f, t = t)
    // Exhaust flame licking from the left.
    drawExhaustFlame(Offset(-2f, size.height * 0.78f), size.width * 0.16f, t, dir = 1f, seed = 3)
    // Redline progress with tick marks.
    val y = size.height - 6.5.dp.toPx()
    val x0 = 16.dp.toPx()
    val x1 = size.width - 16.dp.toPx()
    for (i in 0..16) {
        val gx = x0 + (x1 - x0) * i / 16f
        drawLine(
            if (i >= 13) Color(0xFFE63B2E).copy(alpha = 0.8f) else Color.White.copy(alpha = 0.35f),
            Offset(gx, y - 7.dp.toPx()), Offset(gx, y - 3.dp.toPx()), 1.6f, StrokeCap.Round
        )
    }
    drawLine(Color.White.copy(alpha = 0.16f), Offset(x0, y), Offset(x1, y), 4.dp.toPx(), StrokeCap.Round)
    if (prog > 0.001f) {
        drawLine(
            Brush.horizontalGradient(listOf(Color(0xFFF2A93B), Color(0xFFE63B2E)), startX = x0, endX = x1),
            Offset(x0, y), Offset(x0 + (x1 - x0) * prog, y), 4.dp.toPx(), StrokeCap.Round
        )
    }
    val px = x0 + (x1 - x0) * prog
    drawCircle(Color(0xFFE63B2E).copy(alpha = 0.4f), 8.dp.toPx(), Offset(px, y))
    drawCircle(Color.White, 3.8.dp.toPx(), Offset(px, y))
    drawCircle(Color(0xFFE63B2E), 3.8.dp.toPx(), Offset(px, y), style = Stroke(width = 1.8.dp.toPx()))
}

private fun DrawScope.drawCommandBar(t: Float, prog: Float) {
    barGradient(Color(0xFF182A33), Color(0xFF0C1418))
    drawRadar(Offset(size.width * 0.945f, size.height * 0.42f), size.height * 0.34f, t)
    drawWaveform(size.width * 0.30f, size.height * 0.30f, size.width * 0.34f, size.height * 0.13f, t, Color(0xFF3DDC84).copy(alpha = 0.55f))
    for (i in 0 until 3) {
        val on = sin(t * (1.3f + i * 0.7f) + i * 2.4f) > 0.1f
        val color = when (i) {
            0 -> Color(0xFF3DDC84); 1 -> Color(0xFF35D0F5); else -> Color(0xFFF2A93B)
        }
        drawCircle(color.copy(alpha = if (on) 0.95f else 0.18f), 3f,
            Offset(size.width * (0.70f + i * 0.035f), size.height * 0.24f))
    }
    drawBarProgress(
        prog, Color(0xFF35D0F5).copy(alpha = 0.25f),
        Brush.horizontalGradient(listOf(Color(0xFF3DDC84), Color(0xFF35D0F5))),
        thumbColor = null
    )
    val x0 = 16.dp.toPx()
    val x1 = size.width - 16.dp.toPx()
    val thumb = Offset(x0 + (x1 - x0) * prog, size.height - 6.5.dp.toPx())
    val pulse = (t * 0.8f) % 1f
    drawCircle(Color(0xFF35D0F5).copy(alpha = 0.6f * (1f - pulse)), (4f + pulse * 9f).dp.toPx(), thumb, style = Stroke(width = 1.6.dp.toPx()))
    drawCircle(Color.White, 3.4.dp.toPx(), thumb)
    drawCircle(Color(0xFF35D0F5), 3.4.dp.toPx(), thumb, style = Stroke(width = 1.6.dp.toPx()))
}

// ---------- v2.8 Frutiger sisters: Aqua (extra) / Metro / Aurora ----------

/**
 * A glossy gel orb: candy gradient, big specular highlight, rim light,
 * bubbles rising inside, and a shimmer band travelling across. The
 * heart of the Aqua tribute (the owner: "i want more in depth for Aqua").
 */
fun DrawScope.drawGelOrb(center: Offset, r: Float, t: Float) {
    drawCircle(
        Brush.radialGradient(
            listOf(Color(0xFFBDEBFF), Color(0xFF4FB8F0), Color(0xFF1479C9)),
            center = Offset(center.x - r * 0.35f, center.y - r * 0.45f), radius = r * 1.9f
        ), r, center
    )
    // Bubbles rising inside the gel.
    for (i in 0 until 7) {
        val u = (t * (0.16f + hash01(i, 2201) * 0.14f) + hash01(i, 2202)) % 1f
        val bx = center.x + (hash01(i, 2203) - 0.5f) * r * 1.1f + sin(t * 2f + i * 2.2f) * r * 0.05f
        val by = center.y + r * 0.75f - u * r * 1.5f
        val dist = kotlin.math.sqrt((bx - center.x) * (bx - center.x) + (by - center.y) * (by - center.y))
        if (dist > r * 0.92f) continue
        drawCircle(Color.White.copy(alpha = 0.35f * sin(u * PI.toFloat())), r * (0.05f + hash01(i, 2204) * 0.06f), Offset(bx, by))
    }
    // Travelling shimmer band, clipped to the orb.
    val orb = Path().apply { addOval(Rect(center.x - r, center.y - r, center.x + r, center.y + r)) }
    clipPath(orb) {
        val sx = center.x - r * 1.6f + ((t * 0.22f) % 1f) * r * 3.2f
        drawLine(
            Brush.linearGradient(
                listOf(Color.White.copy(alpha = 0f), Color.White.copy(alpha = 0.38f), Color.White.copy(alpha = 0f)),
                start = Offset(sx - r * 0.5f, center.y), end = Offset(sx + r * 0.5f, center.y)
            ),
            Offset(sx - r * 0.35f, center.y + r), Offset(sx + r * 0.35f, center.y - r),
            r * 0.55f, StrokeCap.Round
        )
        // Candy specular highlight, top-left.
        drawOval(
            Brush.radialGradient(
                listOf(Color.White.copy(alpha = 0.95f), Color.White.copy(alpha = 0f)),
                center = Offset(center.x - r * 0.38f, center.y - r * 0.52f), radius = r * 0.62f
            ),
            topLeft = Offset(center.x - r * 0.85f, center.y - r * 0.95f),
            size = Size(r * 0.95f, r * 0.62f)
        )
        // Bottom bounce light.
        drawOval(
            Color(0xFF9FE0FF).copy(alpha = 0.45f),
            topLeft = Offset(center.x - r * 0.55f, center.y + r * 0.62f),
            size = Size(r * 1.1f, r * 0.30f)
        )
    }
    drawCircle(Color(0xFF0E5E9E).copy(alpha = 0.55f), r, center, style = Stroke(width = r * 0.035f + 1f))
}

/** Gel pill surface: glossy gradient, top highlight, travelling shimmer. */
fun DrawScope.drawGelPill(topLeft: Offset, pillSize: Size, t: Float, base: Color = Color(0xFF35A8E8)) {
    val radius = pillSize.height / 2
    val pill = Path().apply {
        addRoundRect(androidx.compose.ui.geometry.RoundRect(
            Rect(topLeft.x, topLeft.y, topLeft.x + pillSize.width, topLeft.y + pillSize.height),
            CornerRadius(radius, radius)
        ))
    }
    drawPath(
        pill,
        Brush.verticalGradient(
            listOf(Color(0xFFBDEBFF), base, Color(0xFF1479C9)),
            startY = topLeft.y, endY = topLeft.y + pillSize.height
        )
    )
    clipPath(pill) {
        // Glossy top half.
        drawRect(
            Brush.verticalGradient(
                listOf(Color.White.copy(alpha = 0.75f), Color.White.copy(alpha = 0.05f)),
                startY = topLeft.y, endY = topLeft.y + pillSize.height * 0.55f
            ),
            topLeft = topLeft, size = Size(pillSize.width, pillSize.height * 0.55f)
        )
        // Bubbles rising inside the gel.
        for (i in 0 until 9) {
            val u = (t * (0.20f + hash01(i, 2211) * 0.16f) + hash01(i, 2212)) % 1f
            val bx = topLeft.x + hash01(i, 2213) * pillSize.width
            val by = topLeft.y + pillSize.height * (1f - u)
            drawCircle(
                Color.White.copy(alpha = 0.40f * sin(u * PI.toFloat())),
                pillSize.height * (0.05f + hash01(i, 2214) * 0.06f), Offset(bx, by)
            )
        }
        // Travelling shimmer.
        val sx = topLeft.x - pillSize.width * 0.3f + ((t * 0.20f) % 1f) * pillSize.width * 1.6f
        drawLine(
            Brush.linearGradient(
                listOf(Color.White.copy(alpha = 0f), Color.White.copy(alpha = 0.42f), Color.White.copy(alpha = 0f)),
                start = Offset(sx - pillSize.height, topLeft.y), end = Offset(sx + pillSize.height, topLeft.y)
            ),
            Offset(sx - pillSize.height * 0.5f, topLeft.y + pillSize.height),
            Offset(sx + pillSize.height * 0.5f, topLeft.y),
            pillSize.height * 0.8f, StrokeCap.Round
        )
    }
    drawPath(pill, Color(0xFF0E5E9E).copy(alpha = 0.6f), style = Stroke(width = 1.6f))
}

/** Brushed-metal panel fill (fine horizontal streaks). */
fun DrawScope.drawBrushedMetal(topLeft: Offset, panelSize: Size) {
    drawRect(
        Brush.verticalGradient(
            listOf(Color(0xFFD8DEE6), Color(0xFFB9C2CE), Color(0xFFCBD3DD)),
            startY = topLeft.y, endY = topLeft.y + panelSize.height
        ),
        topLeft = topLeft, size = panelSize
    )
    var y = topLeft.y + 2f
    var i = 0
    while (y < topLeft.y + panelSize.height) {
        drawLine(
            if (i % 2 == 0) Color.White.copy(alpha = 0.20f) else Color(0xFF8A95A5).copy(alpha = 0.18f),
            Offset(topLeft.x, y), Offset(topLeft.x + panelSize.width, y), 1f
        )
        y += 3.5f
        i++
    }
}

private fun DrawScope.drawAquaBackdrop(t: Float) {
    // Pinstripe: alternating white / pale blue bands.
    val band = size.height / 44f
    var y = 0f
    var i = 0
    while (y < size.height) {
        drawRect(
            if (i % 2 == 0) Color(0xFFF2F7FC) else Color(0xFFDCE9F5),
            topLeft = Offset(0f, y), size = Size(size.width, band + 1f)
        )
        y += band
        i++
    }
    // Soft aqua glow pools drifting.
    for (k in 0 until 4) {
        val c = Offset(
            size.width * (0.2f + k * 0.22f) + sin(t * 0.35f + k * 2.1f) * size.width * 0.03f,
            size.height * (0.25f + 0.18f * k)
        )
        val r = size.width * 0.30f
        drawCircle(
            Brush.radialGradient(
                listOf(Color(0xFF7ED3F7).copy(alpha = 0.20f), Color(0xFF7ED3F7).copy(alpha = 0f)),
                center = c, radius = r
            ), r, c
        )
    }
    // Bubbles rising through the whole backdrop.
    for (k in 0 until 22) {
        val u = (t * (0.045f + hash01(k, 2221) * 0.05f) + hash01(k, 2222)) % 1f
        val bx = hash01(k, 2223) * size.width + sin(t * 1.4f + k * 2.3f) * size.width * 0.008f
        val by = size.height * (1f - u)
        drawBubble(Offset(bx, by), size.width * (0.006f + hash01(k, 2224) * 0.014f), alpha = 0.55f * sin(u * PI.toFloat()))
    }
    // Brushed-metal dock shelf along the bottom.
    val dockY = size.height * 0.955f
    drawBrushedMetal(Offset(0f, dockY), Size(size.width, size.height - dockY))
    drawLine(Color.White.copy(alpha = 0.8f), Offset(0f, dockY), Offset(size.width, dockY), 1.6f)
    // Gel orbs resting on the dock.
    for (k in 0 until 5) {
        val cx = size.width * (0.14f + k * 0.18f)
        val bob = sin(t * 1.8f + k * 1.9f) * size.height * 0.004f
        drawGelOrb(Offset(cx, dockY - size.width * 0.028f + bob), size.width * 0.030f, t + k * 0.7f)
    }
}

private fun DrawScope.drawMetroBackdrop(t: Float) {
    drawRect(Color(0xFF101014))
    val colors = listOf(Color(0xFF00A8E8), Color(0xFFE83E8C), Color(0xFF8BD12E), Color(0xFFF2A93B), Color(0xFF7B4DE8), Color(0xFF00B8A8))
    val tile = size.width / 4f
    val gap = tile * 0.045f
    var row = 0
    var y = gap
    while (y < size.height) {
        for (col in 0 until 4) {
            val idx = row * 4 + col
            if (hash01(idx, 4181) < 0.42f) continue
            val x = col * tile + gap
            val cycle = (t * 0.10f + idx * 0.17f) % 1f
            val flip = if (cycle < 0.14f) 0.18f + 0.82f * kotlin.math.abs(cos(cycle / 0.14f * PI.toFloat())) else 1f
            val w = (tile - gap * 2) * flip
            val xx = x + ((tile - gap * 2) - w) / 2
            drawRect(colors[idx % colors.size].copy(alpha = 0.30f), topLeft = Offset(xx, y), size = Size(w, tile - gap * 2))
            if (flip > 0.55f && idx % 5 == 0) {
                drawEqBars(xx + w * 0.16f, y + tile * 0.80f, w * 0.68f, tile * 0.42f, t, bars = 5, seed = 2301 + idx)
            }
        }
        y += tile; row++
    }
}

/** Flowing aurora ribbons across a band of the canvas. */
fun DrawScope.drawAuroraRibbons(t: Float, topFrac: Float, heightFrac: Float) {
    val ribbons = listOf(
        Color(0xFF3DDC9E) to 0.30f,
        Color(0xFF35D0F5) to 0.22f,
        Color(0xFF9B6BFF) to 0.20f,
        Color(0xFFFF7AC2) to 0.12f
    )
    for ((idx, ribbon) in ribbons.withIndex()) {
        val (color, alpha) = ribbon
        val baseY = size.height * (topFrac + idx * heightFrac * 0.16f)
        val amp = size.height * heightFrac * 0.16f
        val path = Path()
        val steps = 48
        for (i in 0..steps) {
            val u = i / steps.toFloat()
            val y = baseY + sin(u * 5.2f + t * (0.45f + idx * 0.13f) + idx * 1.8f) * amp +
                sin(u * 11f - t * 0.7f + idx) * amp * 0.35f
            if (i == 0) path.moveTo(u * size.width, y) else path.lineTo(u * size.width, y)
        }
        // Soft curtain glow under the bright core line.
        drawPath(
            path, color.copy(alpha = alpha * 0.72f),
            style = Stroke(width = size.height * heightFrac * 0.16f, cap = StrokeCap.Round)
        )
        drawPath(
            path, Color.White.copy(alpha = alpha * 0.45f),
            style = Stroke(width = 2.2f, cap = StrokeCap.Round)
        )
    }
}

private fun DrawScope.drawAuroraBackdrop(t: Float) {
    drawRect(
        Brush.verticalGradient(
            listOf(Color(0xFF0D2033), Color(0xFF0A1622), Color(0xFF060E16)),
            startY = 0f, endY = size.height
        )
    )
    // Twinkling stars.
    for (i in 0 until 70) {
        val tw = 0.25f + 0.75f * (0.5f + 0.5f * sin(t * (1f + hash01(i, 2401) * 2.2f) + i * 2.7f))
        val c = Offset(hash01(i, 2402) * size.width, hash01(i, 2403) * size.height * 0.85f)
        if (i % 9 == 0) drawSparkle(c, size.width * 0.012f * tw, Color.White.copy(alpha = 0.9f * tw))
        else drawCircle(Color.White.copy(alpha = 0.85f * tw), 1.1f + hash01(i, 2404) * 1.5f, c)
    }
    drawAuroraRibbons(t, topFrac = 0.10f, heightFrac = 0.55f)
    drawShootingStar(t, 0.11f, 0.6f, 0.16f)
    // Snowy ridge + pine silhouettes along the bottom.
    val ridge = Path().apply {
        moveTo(0f, size.height)
        lineTo(0f, size.height * 0.94f)
        quadraticBezierTo(size.width * 0.3f, size.height * 0.905f, size.width * 0.55f, size.height * 0.945f)
        quadraticBezierTo(size.width * 0.8f, size.height * 0.98f, size.width, size.height * 0.935f)
        lineTo(size.width, size.height)
        close()
    }
    drawPath(ridge, Color(0xFF0E2A33).copy(alpha = 0.9f))
    for (i in 0 until 9) {
        val x = size.width * (0.04f + i * 0.115f + hash01(i, 2411) * 0.04f)
        drawPine(x, size.height * 0.985f, size.height * (0.05f + hash01(i, 2412) * 0.045f), Color(0xFF081C24), snowAlpha = 0.5f)
    }
}

private fun DrawScope.drawAquaBar(t: Float, prog: Float) {
    // Brushed-metal mini bar with a gel progress pill.
    drawBrushedMetal(Offset(0f, 0f), size)
    // Pinstripe sheen band across the top.
    drawRect(Color.White.copy(alpha = 0.35f), topLeft = Offset(0f, 0f), size = Size(size.width, size.height * 0.16f))
    drawGelOrb(Offset(size.width * 0.945f, size.height * 0.40f), size.height * 0.30f, t)
    // Gel progress pill along the bottom.
    val pillH = 11.dp.toPx()
    val x0 = 14.dp.toPx()
    val x1 = size.width - 14.dp.toPx()
    val top = size.height - pillH - 4.dp.toPx()
    drawRoundRect(
        Color(0xFF8A95A5).copy(alpha = 0.55f),
        topLeft = Offset(x0, top), size = Size(x1 - x0, pillH),
        cornerRadius = CornerRadius(pillH / 2, pillH / 2)
    )
    if (prog > 0.01f) {
        drawGelPill(Offset(x0, top), Size((x1 - x0) * prog, pillH), t)
    }
    drawGelOrb(Offset(x0 + (x1 - x0) * prog, top + pillH / 2), 8.5.dp.toPx(), t)
}

private fun DrawScope.drawMetroBar(t: Float, prog: Float) {
    drawRect(Color(0xFF1A1A20))
    // Bold tile blocks on the right, one flipping.
    val colors = listOf(Color(0xFF00A8E8), Color(0xFFE83E8C), Color(0xFF8BD12E))
    for (i in 0 until 3) {
        val s = size.height * 0.34f
        val cycle = (t * 0.16f + i * 0.31f) % 1f
        val flip = if (cycle < 0.18f) kotlin.math.abs(cos(cycle / 0.18f * PI.toFloat())) else 1f
        val w = s * flip.coerceAtLeast(0.18f)
        val x = size.width * (0.80f + i * 0.065f) + (s - w) / 2
        drawRect(colors[i], topLeft = Offset(x, size.height * 0.10f), size = Size(w, s))
    }
    drawEqBars(size.width * 0.62f, size.height * 0.52f, size.width * 0.15f, size.height * 0.34f, t, bars = 7, seed = 2501)
    // Flat segmented progress, square ends.
    val y = size.height - 9.dp.toPx()
    val x0 = 14.dp.toPx()
    val x1 = size.width - 14.dp.toPx()
    drawRect(Color.White.copy(alpha = 0.18f), topLeft = Offset(x0, y), size = Size(x1 - x0, 6.dp.toPx()))
    if (prog > 0.001f) {
        drawRect(
            Brush.horizontalGradient(listOf(Color(0xFF00A8E8), Color(0xFFE83E8C)), startX = x0, endX = x1),
            topLeft = Offset(x0, y), size = Size((x1 - x0) * prog, 6.dp.toPx())
        )
    }
    drawRect(Color.White, topLeft = Offset(x0 + (x1 - x0) * prog - 4.dp.toPx(), y - 3.dp.toPx()), size = Size(8.dp.toPx(), 12.dp.toPx()))
}

private fun DrawScope.drawAuroraBar(t: Float, prog: Float) {
    barGradient(Color(0xFF16303F), Color(0xFF0A1622))
    drawAuroraRibbons(t, topFrac = 0.02f, heightFrac = 0.85f)
    for (i in 0 until 18) {
        val tw = 0.3f + 0.7f * (0.5f + 0.5f * sin(t * 2f + i * 2.6f))
        drawCircle(
            Color.White.copy(alpha = 0.85f * tw), 1.3f,
            Offset(hash01(i, 2601) * size.width, hash01(i, 2602) * size.height * 0.75f)
        )
    }
    drawBarProgress(
        prog, Color.White.copy(alpha = 0.16f),
        Brush.horizontalGradient(listOf(Color(0xFF3DDC9E), Color(0xFF35D0F5), Color(0xFF9B6BFF))),
        thumbColor = null
    )
    val x0 = 16.dp.toPx()
    val x1 = size.width - 16.dp.toPx()
    val thumb = Offset(x0 + (x1 - x0) * prog, size.height - 6.5.dp.toPx())
    val pulse = 0.8f + 0.2f * sin(t * 2.6f)
    drawCircle(Color(0xFF3DDC9E).copy(alpha = 0.38f), 9.dp.toPx() * pulse, thumb)
    drawSparkle(thumb, 7.dp.toPx() * pulse, Color(0xFFD8FFF0))
    drawCircle(Color.White, 2.2.dp.toPx(), thumb)
}

// ---------- v2.8 Mountain River (the owner's inspo: crystal alpine water
// with caustics on submerged rocks + snowy sunset canyon) ----------

/** Snow-capped peak centered at [center]; [s] = half-width. */
fun DrawScope.drawMountainPeak(center: Offset, s: Float, t: Float) {
    val peak = Path().apply {
        moveTo(center.x - s, center.y + s * 0.85f)
        lineTo(center.x - s * 0.34f, center.y - s * 0.18f)
        lineTo(center.x - s * 0.10f, center.y - s * 0.52f)
        lineTo(center.x, center.y - s * 0.92f)
        lineTo(center.x + s * 0.22f, center.y - s * 0.40f)
        lineTo(center.x + s * 0.48f, center.y - s * 0.05f)
        lineTo(center.x + s, center.y + s * 0.85f)
        close()
    }
    drawPath(
        peak,
        Brush.verticalGradient(
            listOf(Color(0xFF7FA8BC), Color(0xFF3E6E7E), Color(0xFF2E5B4A)),
            startY = center.y - s, endY = center.y + s
        )
    )
    // Snow cap with a jagged lower edge.
    val cap = Path().apply {
        moveTo(center.x - s * 0.30f, center.y - s * 0.34f)
        lineTo(center.x - s * 0.10f, center.y - s * 0.52f)
        lineTo(center.x, center.y - s * 0.92f)
        lineTo(center.x + s * 0.22f, center.y - s * 0.40f)
        lineTo(center.x + s * 0.30f, center.y - s * 0.26f)
        lineTo(center.x + s * 0.14f, center.y - s * 0.36f)
        lineTo(center.x + s * 0.02f, center.y - s * 0.24f)
        lineTo(center.x - s * 0.12f, center.y - s * 0.38f)
        close()
    }
    drawPath(cap, Color.White)
    // Sunlit face highlight.
    val face = Path().apply {
        moveTo(center.x, center.y - s * 0.92f)
        lineTo(center.x + s * 0.22f, center.y - s * 0.40f)
        lineTo(center.x + s * 0.48f, center.y - s * 0.05f)
        lineTo(center.x + s, center.y + s * 0.85f)
        lineTo(center.x + s * 0.30f, center.y + s * 0.85f)
        close()
    }
    drawPath(face, Color.White.copy(alpha = 0.14f))
}

/**
 * Animated sunlight caustics: a dancing web of light arcs, like sun
 * through crystal-clear alpine water onto submerged rocks.
 */
fun DrawScope.drawCaustics(x: Float, y: Float, width: Float, height: Float, t: Float, seed: Int) {
    for (i in 0 until 26) {
        val cx = x + hash01(i, seed) * width
        val cy = y + hash01(i, seed + 1) * height
        val r = width * (0.02f + hash01(i, seed + 2) * 0.035f)
        val wob = sin(t * (1.6f + hash01(i, seed + 3)) + i * 2.3f)
        drawArc(
            Color.White.copy(alpha = 0.20f + 0.25f * (0.5f + 0.5f * wob)),
            startAngle = hash01(i, seed + 4) * 360f + t * 14f * (if (i % 2 == 0) 1f else -1f),
            sweepAngle = 130f, useCenter = false,
            topLeft = Offset(cx - r, cy - r * 0.55f),
            size = Size(r * 2, r * 1.1f),
            style = Stroke(width = 1.8f, cap = StrokeCap.Round)
        )
    }
}

private fun DrawScope.drawMountainBackdrop(t: Float) {
    // Alpine sky warming toward a sunset band at the horizon (inspo 2).
    drawRect(
        Brush.verticalGradient(
            listOf(Color(0xFFBFE6F5), Color(0xFFDFF2F7), Color(0xFFF7DCC8), Color(0xFFF2B8C6)),
            startY = 0f, endY = size.height * 0.55f
        )
    )
    // Clouds drifting past the peaks.
    for (i in 0 until 4) {
        val u = (t * (0.008f + hash01(i, 2801) * 0.008f) + hash01(i, 2802)) % 1.3f - 0.15f
        drawCloudBlob(
            Offset(u * size.width, size.height * (0.07f + hash01(i, 2803) * 0.16f)),
            size.width * (0.22f + hash01(i, 2804) * 0.14f),
            Color.White.copy(alpha = 0.85f)
        )
    }
    // Peaks.
    drawMountainPeak(Offset(size.width * 0.16f, size.height * 0.33f), size.width * 0.26f, t)
    drawMountainPeak(Offset(size.width * 0.86f, size.height * 0.30f), size.width * 0.29f, t)
    drawMountainPeak(Offset(size.width * 0.52f, size.height * 0.36f), size.width * 0.22f, t)
    // Pine valley banks.
    drawRect(
        Brush.verticalGradient(
            listOf(Color(0xFF2E7D5B), Color(0xFF1E5B40)),
            startY = size.height * 0.42f, endY = size.height * 0.72f
        ),
        topLeft = Offset(0f, size.height * 0.42f),
        size = Size(size.width, size.height * 0.30f)
    )
    for (i in 0 until 16) {
        val x = size.width * (0.02f + i * 0.062f + hash01(i, 2811) * 0.03f)
        if (x > size.width * 0.36f && x < size.width * 0.64f) continue // river gap
        drawPine(
            x, size.height * (0.55f + hash01(i, 2812) * 0.16f),
            size.height * (0.055f + hash01(i, 2813) * 0.045f),
            Color(0xFF17452F), snowAlpha = 0.35f
        )
    }
    // Winding turquoise river from the valley to the foreground.
    val river = Path().apply {
        moveTo(size.width * 0.455f, size.height * 0.44f)
        quadraticBezierTo(size.width * 0.40f, size.height * 0.62f, size.width * 0.50f, size.height * 0.78f)
        quadraticBezierTo(size.width * 0.58f, size.height * 0.90f, size.width * 0.44f, size.height)
        lineTo(size.width * 0.78f, size.height)
        quadraticBezierTo(size.width * 0.72f, size.height * 0.88f, size.width * 0.63f, size.height * 0.76f)
        quadraticBezierTo(size.width * 0.56f, size.height * 0.60f, size.width * 0.545f, size.height * 0.44f)
        close()
    }
    drawPath(
        river,
        Brush.verticalGradient(
            listOf(Color(0xFF7FE3DC), Color(0xFF1FB6C4), Color(0xFF0E8FA8)),
            startY = size.height * 0.44f, endY = size.height
        )
    )
    // Current streaks flowing downstream.
    for (i in 0 until 12) {
        val u = (t * (0.10f + hash01(i, 2821) * 0.08f) + hash01(i, 2822)) % 1f
        val y = size.height * (0.46f + u * 0.52f)
        val cx = size.width * (0.50f + sin(u * 6.5f) * 0.045f) + (hash01(i, 2823) - 0.5f) * size.width * (0.05f + u * 0.14f)
        drawLine(
            Color.White.copy(alpha = 0.5f * sin(u * PI.toFloat())),
            Offset(cx, y), Offset(cx + size.width * 0.012f, y + size.height * 0.035f),
            2.2f, StrokeCap.Round
        )
    }
    // Caustics dancing on the riverbed.
    drawCaustics(size.width * 0.36f, size.height * 0.62f, size.width * 0.34f, size.height * 0.36f, t, seed = 2831)
    // Drifting mist over the water.
    for (i in 0 until 4) {
        val u = (t * 0.02f + hash01(i, 2841)) % 1.2f - 0.1f
        drawOval(
            Color.White.copy(alpha = 0.10f),
            topLeft = Offset(u * size.width, size.height * (0.48f + hash01(i, 2842) * 0.30f)),
            size = Size(size.width * 0.42f, size.height * 0.035f)
        )
    }
    // Rocky shore foreground corners.
    for (side in intArrayOf(-1, 1)) {
        for (i in 0 until 7) {
            val rx = if (side < 0) size.width * hash01(i, 2851) * 0.30f
                     else size.width * (0.70f + hash01(i, 2851) * 0.30f)
            val ry = size.height * (0.93f + hash01(i, 2852) * 0.06f)
            val rw = size.width * (0.05f + hash01(i, 2853) * 0.07f)
            drawOval(Color(0xFF8A97A3), topLeft = Offset(rx, ry), size = Size(rw, rw * 0.55f))
            drawOval(Color.White.copy(alpha = 0.35f), topLeft = Offset(rx + rw * 0.12f, ry + rw * 0.06f), size = Size(rw * 0.55f, rw * 0.22f))
        }
    }
}

private fun DrawScope.drawMountainBar(t: Float, prog: Float) {
    barGradient(Color(0xFFDFF2F7), Color(0xFFBFE6DC))
    drawMountainPeak(Offset(size.width * 0.90f, size.height * 0.34f), size.height * 0.42f, t)
    drawPine(size.width * 0.78f, size.height * 0.78f, size.height * 0.42f, Color(0xFF1E5B40), snowAlpha = 0.4f)
    drawPine(size.width * 0.985f, size.height * 0.82f, size.height * 0.36f, Color(0xFF17452F), snowAlpha = 0.4f)
    // River progress with caustics + current.
    val y = size.height - 7.dp.toPx()
    val x0 = 14.dp.toPx()
    val x1 = size.width - 14.dp.toPx()
    drawLine(Color(0xFF0A7D8C).copy(alpha = 0.25f), Offset(x0, y), Offset(x1, y), 7.dp.toPx(), StrokeCap.Round)
    if (prog > 0.001f) {
        drawLine(
            Brush.horizontalGradient(listOf(Color(0xFF7FE3DC), Color(0xFF0E8FA8)), startX = x0, endX = x1),
            Offset(x0, y), Offset(x0 + (x1 - x0) * prog, y), 7.dp.toPx(), StrokeCap.Round
        )
        drawCaustics(x0, y - 5.dp.toPx(), (x1 - x0) * prog, 10.dp.toPx(), t, seed = 2861)
    }
    val thumb = Offset(x0 + (x1 - x0) * prog, y)
    drawDroplet(thumb, 6.5.dp.toPx(), alpha = 1f)
}

// ---------- v2.8 moon themes (animated is good — the owner) ----------

/** Glowing Earth: blue marble, drifting continents + cloud swirls. */
fun DrawScope.drawEarthSphere(center: Offset, r: Float, t: Float) {
    drawCircle(
        Brush.radialGradient(
            listOf(Color(0xFF4FA8E8).copy(alpha = 0.45f), Color(0xFF4FA8E8).copy(alpha = 0f)),
            center = center, radius = r * 1.7f
        ), r * 1.7f, center
    )
    drawCircle(
        Brush.radialGradient(
            listOf(Color(0xFF9FD8FF), Color(0xFF2E7FD8), Color(0xFF123E7A)),
            center = Offset(center.x - r * 0.35f, center.y - r * 0.4f), radius = r * 1.9f
        ), r, center
    )
    val globe = Path().apply { addOval(Rect(center.x - r, center.y - r, center.x + r, center.y + r)) }
    clipPath(globe) {
        // Continents slowly turning (wrap around the disc).
        for (i in 0 until 6) {
            val u = ((hash01(i, 3701) + t * 0.008f) % 1.3f) - 0.15f
            val cx = center.x + (u - 0.5f) * r * 2.2f
            val cy = center.y + (hash01(i, 3702) - 0.5f) * r * 1.2f
            val s = r * (0.22f + hash01(i, 3703) * 0.30f)
            drawOval(Color(0xFF3FAE6A).copy(alpha = 0.9f), topLeft = Offset(cx - s, cy - s * 0.6f), size = Size(s * 2, s * 1.2f))
            drawOval(Color(0xFF7ED3A0).copy(alpha = 0.7f), topLeft = Offset(cx - s * 0.6f, cy - s * 0.5f), size = Size(s * 1.1f, s * 0.7f))
        }
        // Cloud swirls.
        for (i in 0 until 8) {
            val u = ((hash01(i, 3711) + t * 0.014f) % 1.3f) - 0.15f
            val cx = center.x + (u - 0.5f) * r * 2.2f
            val cy = center.y + (hash01(i, 3712) - 0.5f) * r * 1.5f
            drawOval(
                Color.White.copy(alpha = 0.55f),
                topLeft = Offset(cx - r * 0.30f, cy - r * 0.07f),
                size = Size(r * 0.60f, r * 0.14f)
            )
        }
        // Terminator shading on the night side.
        drawCircle(
            Brush.horizontalGradient(
                listOf(Color.Transparent, Color.Black.copy(alpha = 0.45f)),
                startX = center.x + r * 0.1f, endX = center.x + r
            ), r, center
        )
        // Specular highlight.
        drawOval(
            Brush.radialGradient(
                listOf(Color.White.copy(alpha = 0.55f), Color.White.copy(alpha = 0f)),
                center = Offset(center.x - r * 0.42f, center.y - r * 0.52f), radius = r * 0.6f
            ),
            topLeft = Offset(center.x - r * 0.9f, center.y - r * 0.95f),
            size = Size(r * 0.95f, r * 0.6f)
        )
    }
    drawCircle(Color(0xFF9FD8FF).copy(alpha = 0.8f), r, center, style = Stroke(width = r * 0.03f + 1f))
}

/** Cratered full moon with a breathing glow. */
fun DrawScope.drawFullMoon(center: Offset, r: Float, t: Float) {
    val breathe = 0.85f + 0.15f * sin(t * 0.9f)
    drawCircle(
        Brush.radialGradient(
            listOf(Color(0xFFF2D98C).copy(alpha = 0.40f * breathe), Color(0xFFF2D98C).copy(alpha = 0f)),
            center = center, radius = r * 1.8f
        ), r * 1.8f, center
    )
    drawCircle(
        Brush.radialGradient(
            listOf(Color(0xFFFFF6DC), Color(0xFFF2D98C), Color(0xFFD9B96A)),
            center = Offset(center.x - r * 0.3f, center.y - r * 0.35f), radius = r * 1.8f
        ), r, center
    )
    // Craters.
    val craters = listOf(
        Triple(-0.38f, -0.30f, 0.20f), Triple(0.30f, -0.48f, 0.14f),
        Triple(0.48f, 0.18f, 0.24f), Triple(-0.15f, 0.38f, 0.16f),
        Triple(0.05f, -0.05f, 0.11f), Triple(-0.58f, 0.28f, 0.12f),
        Triple(0.62f, -0.30f, 0.10f), Triple(-0.05f, 0.68f, 0.13f)
    )
    for ((fx, fy, fr) in craters) {
        val c = Offset(center.x + fx * r, center.y + fy * r)
        drawCircle(Color(0xFFD9B96A).copy(alpha = 0.55f), fr * r, c)
        drawCircle(Color(0xFFB8934A).copy(alpha = 0.45f), fr * r, c, style = Stroke(width = r * 0.025f))
        drawCircle(Color.White.copy(alpha = 0.35f), fr * r * 0.5f, Offset(c.x - fr * r * 0.3f, c.y - fr * r * 0.3f))
    }
}

/**
 * Moon at a phase: [phase] 0 = thin crescent, 1 = full. Shadow disc
 * slides away as the phase grows.
 */
fun DrawScope.drawMoonPhase(center: Offset, r: Float, phase: Float) {
    val p = phase.coerceIn(0f, 1f)
    drawCircle(Color(0xFFF2D98C).copy(alpha = 0.16f), r, center)
    val disc = Path().apply { addOval(Rect(center.x - r, center.y - r, center.x + r, center.y + r)) }
    val shadowC = Offset(center.x + r * (0.45f + p * 1.55f), center.y - r * 0.12f)
    val shadow = Path().apply {
        addOval(Rect(shadowC.x - r * 0.92f, shadowC.y - r * 0.92f, shadowC.x + r * 0.92f, shadowC.y + r * 0.92f))
    }
    val lit = Path().apply { op(disc, shadow, PathOperation.Difference) }
    drawPath(lit, Color(0xFFF7E3A8))
    drawCircle(Color(0xFFF2D98C).copy(alpha = 0.5f), r, center, style = Stroke(width = 1.4f))
}

private fun DrawScope.drawOnMoonBackdrop(t: Float) {
    drawRect(Color(0xFF050508))
    for (i in 0 until 90) {
        val tw = 0.3f + 0.7f * (0.5f + 0.5f * sin(t * (0.8f + hash01(i, 3801) * 2f) + i * 2.7f))
        drawCircle(
            Color.White.copy(alpha = 0.9f * tw), 0.8f + hash01(i, 3802) * 1.6f,
            Offset(hash01(i, 3803) * size.width, hash01(i, 3804) * size.height * 0.72f)
        )
    }
    drawShootingStar(t, 0.09f, 0.25f, 0.14f)
    // Earth glowing over the horizon.
    drawEarthSphere(Offset(size.width * 0.80f, size.height * 0.16f), size.width * 0.115f, t)
    // Cratered lunar surface.
    val surface = Path().apply {
        moveTo(0f, size.height)
        lineTo(0f, size.height * 0.80f)
        quadraticBezierTo(size.width * 0.3f, size.height * 0.74f, size.width * 0.55f, size.height * 0.81f)
        quadraticBezierTo(size.width * 0.8f, size.height * 0.87f, size.width, size.height * 0.82f)
        lineTo(size.width, size.height)
        close()
    }
    drawPath(
        surface,
        Brush.verticalGradient(
            listOf(Color(0xFF9AA0AE), Color(0xFF5E646E), Color(0xFF3A3E46)),
            startY = size.height * 0.74f, endY = size.height
        )
    )
    for (i in 0 until 14) {
        val cx = hash01(i, 3811) * size.width
        val cy = size.height * (0.83f + hash01(i, 3812) * 0.15f)
        val rw = size.width * (0.03f + hash01(i, 3813) * 0.07f)
        drawOval(Color(0xFF2E3238).copy(alpha = 0.65f), topLeft = Offset(cx - rw / 2, cy), size = Size(rw, rw * 0.32f))
        drawArc(
            Color.White.copy(alpha = 0.35f), startAngle = 180f, sweepAngle = 180f, useCenter = false,
            topLeft = Offset(cx - rw / 2, cy), size = Size(rw, rw * 0.32f),
            style = Stroke(width = 1.8f)
        )
    }
    // Footprint trail wandering across the regolith.
    for (i in 0 until 9) {
        val u = i / 8f
        val x = size.width * (0.12f + u * 0.55f)
        val y = size.height * (0.96f - u * 0.10f) + if (i % 2 == 0) -size.height * 0.008f else size.height * 0.008f
        drawOval(
            Color(0xFF2E3238).copy(alpha = 0.8f),
            topLeft = Offset(x, y), size = Size(size.width * 0.022f, size.height * 0.012f)
        )
    }
    // Low-gravity dust motes drifting.
    for (i in 0 until 20) {
        val u = (t * (0.02f + hash01(i, 3821) * 0.03f) + hash01(i, 3822)) % 1f
        val x = hash01(i, 3823) * size.width + sin(t * 0.7f + i * 2.2f) * size.width * 0.02f
        val y = size.height * (0.95f - u * 0.45f)
        drawCircle(Color(0xFFC9CDD6).copy(alpha = 0.5f * sin(u * PI.toFloat())), 1.6f, Offset(x, y))
    }
}

private fun DrawScope.drawMoonlightBackdrop(t: Float) {
    drawRect(
        Brush.verticalGradient(
            listOf(Color(0xFF1D2147), Color(0xFF141733), Color(0xFF0D0F26)),
            startY = 0f, endY = size.height
        )
    )
    for (i in 0 until 70) {
        val tw = 0.25f + 0.75f * (0.5f + 0.5f * sin(t * (0.9f + hash01(i, 3901) * 2f) + i * 2.7f))
        drawCircle(
            Color.White.copy(alpha = 0.85f * tw), 0.9f + hash01(i, 3902) * 1.5f,
            Offset(hash01(i, 3903) * size.width, hash01(i, 3904) * size.height * 0.8f)
        )
    }
    // Huge moon, clouds crossing it.
    val moonC = Offset(size.width * 0.72f, size.height * 0.20f)
    drawFullMoon(moonC, size.width * 0.24f, t)
    for (i in 0 until 4) {
        val u = (t * (0.012f + hash01(i, 3911) * 0.012f) + hash01(i, 3912)) % 1.4f - 0.2f
        drawCloudBlob(
            Offset(u * size.width, size.height * (0.10f + hash01(i, 3913) * 0.22f)),
            size.width * (0.34f + hash01(i, 3914) * 0.20f),
            Color(0xFF454B85).copy(alpha = 0.72f)
        )
    }
    drawShootingStar(t, 0.10f, 0.7f, 0.30f)
    // Rooftop + pine silhouette along the bottom.
    drawRect(Color(0xFF0A0C20), topLeft = Offset(0f, size.height * 0.94f), size = Size(size.width, size.height * 0.06f))
    for (i in 0 until 10) {
        val x = size.width * (0.03f + i * 0.105f + hash01(i, 3921) * 0.04f)
        drawPine(x, size.height * 0.99f, size.height * (0.06f + hash01(i, 3922) * 0.05f), Color(0xFF0A0C20), snowAlpha = 0.25f)
    }
    // A few warm windows.
    for (i in 0 until 8) {
        val flicker = 0.7f + 0.3f * sin(t * 1.4f + i * 2.6f)
        drawRect(
            Color(0xFFF2D98C).copy(alpha = 0.85f * flicker),
            topLeft = Offset(hash01(i, 3931) * size.width, size.height * (0.95f + hash01(i, 3932) * 0.03f)),
            size = Size(4.dp.toPx(), 5.dp.toPx())
        )
    }
}

private fun DrawScope.drawOnMoonBar(t: Float, prog: Float) {
    barGradient(Color(0xFF202028), Color(0xFF0A0A0E))
    drawBarStars(t, 22, 4001, 0.9f)
    drawEarthSphere(Offset(size.width * 0.935f, size.height * 0.38f), size.height * 0.30f, t)
    // Lunar surface strip + footprints.
    drawRect(Color(0xFF5E646E), topLeft = Offset(0f, size.height * 0.86f), size = Size(size.width, size.height * 0.14f))
    for (i in 0 until 6) {
        drawOval(
            Color(0xFF2E3238).copy(alpha = 0.8f),
            topLeft = Offset(size.width * (0.10f + i * 0.11f), size.height * (0.90f + (i % 2) * 0.03f)),
            size = Size(size.width * 0.018f, size.height * 0.045f)
        )
    }
    drawBarProgress(
        prog, Color.White.copy(alpha = 0.16f),
        Brush.horizontalGradient(listOf(Color(0xFF9FD8FF), Color(0xFF2E7FD8))),
        thumbColor = null
    )
    val x0 = 16.dp.toPx()
    val x1 = size.width - 16.dp.toPx()
    drawEarthSphere(Offset(x0 + (x1 - x0) * prog, size.height - 6.5.dp.toPx()), 7.5.dp.toPx(), t)
}

private fun DrawScope.drawMoonlightBar(t: Float, prog: Float) {
    barGradient(Color(0xFF272C59), Color(0xFF141733))
    drawBarStars(t, 20, 4011, 0.9f)
    drawFullMoon(Offset(size.width * 0.93f, size.height * 0.36f), size.height * 0.32f, t)
    // Cloud drifting across the bar moon.
    val u = (t * 0.05f) % 1.3f - 0.15f
    drawCloudBlob(
        Offset(u * size.width, size.height * 0.30f),
        size.width * 0.20f, Color(0xFF454B85).copy(alpha = 0.75f)
    )
    // Moon-phases progress: little moons filling along the track.
    val y = size.height - 7.dp.toPx()
    val x0 = 16.dp.toPx()
    val x1 = size.width - 16.dp.toPx()
    drawLine(Color.White.copy(alpha = 0.14f), Offset(x0, y), Offset(x1, y), 3.dp.toPx(), StrokeCap.Round)
    val phases = 9
    for (i in 0 until phases) {
        val fx = (i + 0.5f) / phases
        drawMoonPhase(Offset(x0 + (x1 - x0) * fx, y), 5.5.dp.toPx(), phase = fx)
        if (fx <= prog) {
            drawCircle(Color(0xFFF2D98C).copy(alpha = 0.30f), 8.5.dp.toPx(), Offset(x0 + (x1 - x0) * fx, y))
        }
    }
    drawMoonPhase(Offset(x0 + (x1 - x0) * prog, y), 8.dp.toPx(), phase = prog)
}

// ---------- v3.9 pals themes: Chiikawa / Hachiware / Usagi /
// Momonga / Cinnamoroll (Web v8 parity) ----------
//
// Original colors, ears and motifs drawn in code — no copied artwork
// or logos. Geometry lives in PalsGeometry (pure, harness-tested);
// this section only paints it. Calm alphas so text stays readable,
// same RESUMED-only ~30 fps clock as every other theme.

enum class PalsKind { CHIIKAWA, HACHIWARE, USAGI, MOMONGA, CINNAMOROLL }

class PalsCfg(
    val earKind: EarKind,
    val ear: Color,
    val inner: Color,
    val accent: Color,
    val trailDim: Color,
    val blush: Color,
    val gradient: List<Color>,
    val hills: List<Color>,
    val barTop: Color,
    val barBottom: Color
)

fun palsCfg(kind: PalsKind): PalsCfg = when (kind) {
    PalsKind.CHIIKAWA -> PalsCfg(
        EarKind.ROUND, Color.White, Color(0xFFF7C3D4), Color(0xFFD64A80),
        Color(0xFFE8D8DC), Color(0xFFF7A8C4),
        listOf(Color(0xFFFFF9F0), Color(0xFFFFF3E8), Color(0xFFFFE9EE)),
        listOf(Color(0xFFA8DDC2), Color(0xFF8FD0C5)),
        Color(0xFFFFFDF9), Color(0xFFFFE9EE)
    )
    PalsKind.HACHIWARE -> PalsCfg(
        EarKind.POINTY, Color(0xFF7AA8E8), Color(0xFFDCEBFB), Color(0xFF3A6CC2),
        Color(0xFFD8E2F0), Color(0xFFF2B8C8),
        listOf(Color(0xFFDCEBFB), Color(0xFFEEF4FD), Color(0xFFFDF6E3)),
        listOf(Color(0xFF8FB8F5), Color(0xFF7AA8E8)),
        Color(0xFFFFFFFF), Color(0xFFDCEBFB)
    )
    PalsKind.USAGI -> PalsCfg(
        EarKind.LONG, Color(0xFFFFF6C8), Color(0xFFF7C3A8), Color(0xFFC47A08),
        Color(0xFFEADFC4), Color(0xFFF2A86B),
        listOf(Color(0xFFFFFDF0), Color(0xFFFFF6DA), Color(0xFFFFE9C4)),
        listOf(Color(0xFFF2C84B), Color(0xFFD98E14)),
        Color(0xFFFFFDF4), Color(0xFFFFEFC4)
    )
    PalsKind.MOMONGA -> PalsCfg(
        EarKind.ROUND, Color.White, Color(0xFFC9B8F2), Color(0xFF7556C4),
        Color(0xFFE2D8F2), Color(0xFFF2A8C4),
        listOf(Color(0xFFE6DCF7), Color(0xFFF3EEFC), Color(0xFFFDEEF3)),
        listOf(Color(0xFFB79CED), Color(0xFF7556C4)),
        Color(0xFFFDFAFF), Color(0xFFE6DCF7)
    )
    PalsKind.CINNAMOROLL -> PalsCfg(
        EarKind.FLOPPY, Color.White, Color(0xFFD8ECFB), Color(0xFF2F7FC4),
        Color(0xFFD8E6F0), Color(0xFFF7B8D0),
        listOf(Color(0xFFBFE3FB), Color(0xFFE8F4FD), Color(0xFFFFF6EA)),
        listOf(Color.White, Color(0xFFD8ECFB)),
        Color(0xFFFFFFFF), Color(0xFFD8ECFB)
    )
}

/** A pair of code-drawn ears standing on [topY]. [size] is the frame
 *  scale the ears belong to (see PalsGeometry.earPair). */
fun DrawScope.drawEarPair(
    cx: Float,
    topY: Float,
    size: Float,
    kind: EarKind,
    earColor: Color,
    innerColor: Color,
    tilt: Float = 0f,
    bounce: Float = 0f,
    alpha: Float = 1f
) {
    for (ear in PalsGeometry.earPair(cx, topY, size, kind, tilt, bounce)) {
        fun earPath(scale: Float): Path {
            // Shrink toward the base centre for the inner ear.
            fun lerp(v: Float, base: Float) = base + (v - base) * scale
            val left = Offset(lerp(ear.baseX - ear.halfWidth, ear.baseX), lerp(ear.baseY, ear.baseY))
            val right = Offset(lerp(ear.baseX + ear.halfWidth, ear.baseX), lerp(ear.baseY, ear.baseY))
            val tip = Offset(lerp(ear.tipX, ear.baseX), lerp(ear.tipY, ear.baseY))
            val ctrlL = Offset(
                left.x + (tip.x - left.x) * 0.25f,
                left.y + (tip.y - left.y) * 0.72f
            )
            val ctrlR = Offset(
                right.x + (tip.x - right.x) * 0.25f,
                right.y + (tip.y - right.y) * 0.72f
            )
            return Path().apply {
                moveTo(left.x, left.y)
                quadraticBezierTo(ctrlL.x, ctrlL.y, tip.x, tip.y)
                quadraticBezierTo(ctrlR.x, ctrlR.y, right.x, right.y)
                quadraticBezierTo(ear.baseX, ear.baseY + ear.halfWidth * 0.22f * scale, left.x, left.y)
                close()
            }
        }
        drawPath(earPath(1f), earColor.copy(alpha = alpha))
        drawPath(
            earPath(1f), Color(0xFF604254).copy(alpha = 0.38f * alpha),
            style = Stroke(width = size * 0.012f + 1f)
        )
        drawPath(earPath(ear.innerScale), innerColor.copy(alpha = alpha))
    }
}

/** Paw print: pad ellipse + four toes (PalsGeometry.pawToes). */
fun DrawScope.drawPawPrint(center: Offset, s: Float, color: Color, alpha: Float, rotation: Float = 0f) {
    val c = color.copy(alpha = alpha)
    for ((tx, ty) in PalsGeometry.pawToes(center.x, center.y, s, rotation)) {
        drawCircle(c, s * 0.42f, Offset(tx, ty))
    }
    drawOval(
        c,
        topLeft = Offset(center.x - s * 0.95f, center.y - s * 0.72f),
        size = Size(s * 1.9f, s * 1.44f)
    )
}

/** Five-point star. */
fun DrawScope.drawStar5(center: Offset, r: Float, color: Color, alpha: Float, rotation: Float = 0f) {
    val pts = PalsGeometry.starPoints(center.x, center.y, r, rotation)
    val path = Path().apply {
        pts.forEachIndexed { i, (x, y) -> if (i == 0) moveTo(x, y) else lineTo(x, y) }
        close()
    }
    drawPath(path, color.copy(alpha = alpha))
}

/** A little carrot: orange tapered body + green tops. */
fun DrawScope.drawCarrot(center: Offset, s: Float, alpha: Float, rotation: Float = 0f) {
    rotate(rotation * 57.2958f, center) {
        // Tops.
        for (i in -1..1) {
            drawLine(
                Color(0xFF5FA85C).copy(alpha = alpha),
                Offset(center.x, center.y - s * 0.72f),
                Offset(center.x + i * s * 0.42f, center.y - s * 1.45f),
                strokeWidth = s * 0.22f, cap = StrokeCap.Round
            )
        }
        val body = Path().apply {
            moveTo(center.x - s * 0.62f, center.y - s * 0.78f)
            quadraticBezierTo(center.x, center.y - s * 1.02f, center.x + s * 0.62f, center.y - s * 0.78f)
            quadraticBezierTo(center.x + s * 0.30f, center.y + s * 0.55f, center.x, center.y + s * 1.35f)
            quadraticBezierTo(center.x - s * 0.30f, center.y + s * 0.55f, center.x - s * 0.62f, center.y - s * 0.78f)
            close()
        }
        drawPath(body, Color(0xFFF28B3C).copy(alpha = alpha))
        drawLine(
            Color(0xFFD96C1E).copy(alpha = alpha * 0.8f),
            Offset(center.x - s * 0.34f, center.y - s * 0.18f),
            Offset(center.x + s * 0.10f, center.y - s * 0.18f),
            strokeWidth = s * 0.14f, cap = StrokeCap.Round
        )
        drawLine(
            Color(0xFFD96C1E).copy(alpha = alpha * 0.8f),
            Offset(center.x - s * 0.10f, center.y + s * 0.34f),
            Offset(center.x + s * 0.26f, center.y + s * 0.34f),
            strokeWidth = s * 0.14f, cap = StrokeCap.Round
        )
    }
}

/** An acorn: cap + nut body + stem. */
fun DrawScope.drawAcorn(center: Offset, s: Float, alpha: Float, rotation: Float = 0f) {
    rotate(rotation * 57.2958f, center) {
        val body = Path().apply {
            moveTo(center.x - s * 0.66f, center.y - s * 0.28f)
            quadraticBezierTo(center.x - s * 0.72f, center.y + s * 0.72f, center.x, center.y + s * 1.22f)
            quadraticBezierTo(center.x + s * 0.72f, center.y + s * 0.72f, center.x + s * 0.66f, center.y - s * 0.28f)
            close()
        }
        drawPath(body, Color(0xFFC98D54).copy(alpha = alpha))
        drawArc(
            Color(0xFF8A5A33).copy(alpha = alpha),
            startAngle = 180f, sweepAngle = 180f, useCenter = true,
            topLeft = Offset(center.x - s * 0.78f, center.y - s * 0.92f),
            size = Size(s * 1.56f, s * 1.28f)
        )
        drawLine(
            Color(0xFF8A5A33).copy(alpha = alpha),
            Offset(center.x, center.y - s * 0.92f),
            Offset(center.x + s * 0.24f, center.y - s * 1.38f),
            strokeWidth = s * 0.18f, cap = StrokeCap.Round
        )
    }
}

/** Cinnamon-roll spiral. */
fun DrawScope.drawSpiral(center: Offset, r: Float, color: Color, alpha: Float, rotation: Float = 0f) {
    val pts = PalsGeometry.spiralPoints(center.x, center.y, r, 2.6f, rotation)
    val path = Path().apply {
        pts.forEachIndexed { i, (x, y) -> if (i == 0) moveTo(x, y) else lineTo(x, y) }
    }
    drawPath(
        path, color.copy(alpha = alpha),
        style = Stroke(width = r * 0.30f + 1f, cap = StrokeCap.Round)
    )
}

/** One theme motif at [center], scale [s] (roughly its radius). */
fun DrawScope.drawPalsMotif(
    kind: PalsKind,
    center: Offset,
    s: Float,
    t: Float,
    alpha: Float,
    seed: Int = 0,
    lit: Boolean = true
) {
    val cfg = palsCfg(kind)
    val main = if (lit) cfg.accent else cfg.trailDim
    when (kind) {
        PalsKind.CHIIKAWA -> drawPawPrint(
            center, s * 0.62f,
            if (seed % 2 == 0) Color(0xFFF28BB4) else Color(0xFF6FBFB2),
            alpha, rotation = sin(t * 0.6f + seed) * 0.35f
        )
        PalsKind.HACHIWARE -> if (seed % 2 == 0) {
            drawStar5(center, s, Color(0xFFF2C879), alpha, rotation = t * 0.35f + seed)
        } else {
            drawSparkle(center, s * 0.9f, Color(0xFF5B8DEF).copy(alpha = alpha))
        }
        PalsKind.USAGI -> drawCarrot(center, s * 0.72f, alpha, rotation = sin(t * 0.9f + seed * 2f) * 0.45f)
        PalsKind.MOMONGA -> if (seed % 2 == 0) {
            drawAcorn(center, s * 0.72f, alpha, rotation = sin(t * 0.7f + seed) * 0.4f)
        } else {
            drawSparkle(center, s * 0.9f, Color(0xFF9B7FE0).copy(alpha = alpha))
        }
        PalsKind.CINNAMOROLL -> if (seed % 2 == 0) {
            drawSpiral(center, s * 0.92f, Color(0xFFC47A2E), alpha, rotation = t * 0.4f + seed)
        } else {
            drawCloudBlob(center, s * 2.1f, Color.White.copy(alpha = alpha))
        }
    }
    // Keep the accent referenced for trail callers that pass lit=false
    // with motif kinds whose colors are fixed (paw/carrot/acorn):
    // dim them by overlaying the dim color at low alpha.
    if (!lit) drawCircle(main.copy(alpha = 0.35f), s * 0.9f, center)
}

/** Soft meadow/cloud hills along the bottom. */
private fun DrawScope.drawPalsHills(kind: PalsKind, t: Float) {
    val cfg = palsCfg(kind)
    val crests = listOf(0.905f, 0.945f)
    cfg.hills.forEachIndexed { layer, color ->
        val alpha = if (kind == PalsKind.CINNAMOROLL) 0.92f else 0.68f + layer * 0.14f
        val path = Path().apply {
            moveTo(0f, size.height)
            val steps = 28
            for (i in 0..steps) {
                val fx = i.toFloat() / steps
                lineTo(
                    fx * size.width,
                    PalsGeometry.hillY(fx, crests[layer], size.height, t, layer * 1.7f)
                )
            }
            lineTo(size.width, size.height)
            close()
        }
        drawPath(path, color.copy(alpha = alpha))
    }
}

private fun DrawScope.drawPalsBackdrop(kind: PalsKind, t: Float) {
    val cfg = palsCfg(kind)
    val w = size.width
    val h = size.height
    val minDim = size.minDimension
    drawRect(
        Brush.verticalGradient(cfg.gradient, startY = 0f, endY = h)
    )
    // Sun / moon glow, per theme (web positions).
    when (kind) {
        PalsKind.CHIIKAWA, PalsKind.USAGI -> {
            val cx = if (kind == PalsKind.CHIIKAWA) w * 0.82f else w * 0.16f
            val cy = h * 0.13f
            drawCircle(
                Brush.radialGradient(
                    listOf(Color(0xFFFFD9A0).copy(alpha = 0.45f), Color.Transparent),
                    center = Offset(cx, cy), radius = minDim * 0.32f
                ),
                minDim * 0.32f, Offset(cx, cy)
            )
            drawCircle(Color(0xFFFFF0C0), minDim * 0.07f, Offset(cx, cy))
        }
        PalsKind.HACHIWARE -> drawCrescentMoon(Offset(w * 0.84f, h * 0.13f), minDim * 0.06f, t)
        PalsKind.MOMONGA -> drawCrescentMoon(Offset(w * 0.15f, h * 0.13f), minDim * 0.058f, t)
        PalsKind.CINNAMOROLL -> Unit
    }
    // Drifting clouds for the sky themes.
    if (kind == PalsKind.HACHIWARE || kind == PalsKind.CINNAMOROLL) {
        val count = if (kind == PalsKind.CINNAMOROLL) 7 else 5
        for (i in 0 until count) {
            val (x, y) = PalsGeometry.driftPos(900 + i * 13, t, w, h)
            drawCloudBlob(
                Offset(x, y * 0.85f),
                minDim * (0.20f + hash01(i, 921) * 0.18f),
                Color.White.copy(alpha = 0.82f)
            )
        }
    }
    // Momonga's gliding membrane arc sweeping slowly across the top.
    if (kind == PalsKind.MOMONGA) {
        val gx = (((t * 0.018f) % 1.4f) - 0.2f) * w
        val gy = h * 0.20f + sin(t * 0.8f) * h * 0.03f
        val arc = Path().apply {
            moveTo(gx - 70f, gy + 16f)
            quadraticBezierTo(gx, gy - 34f, gx + 70f, gy + 16f)
            quadraticBezierTo(gx + 34f, gy + 2f, gx, gy + 12f)
            quadraticBezierTo(gx - 34f, gy + 2f, gx - 70f, gy + 16f)
            close()
        }
        drawPath(arc, Color(0xFFB79CED).copy(alpha = 0.48f))
    }
    // Drifting motifs + gentle falling accents.
    for (i in 0 until 9) {
        val (x, y) = PalsGeometry.driftPos(600 + kind.ordinal * 40 + i * 7, t, w, h)
        drawPalsMotif(
            kind, Offset(x, y), minDim * (0.034f + hash01(i, 931) * 0.024f),
            t, alpha = 0.52f, seed = i
        )
    }
    for (i in 0 until 12) {
        val (x, y) = PalsGeometry.fallPos(640 + kind.ordinal * 40 + i * 11, t, w, h)
        val s = minDim * (0.014f + hash01(i, 941) * 0.014f)
        when (kind) {
            PalsKind.CHIIKAWA -> drawHeart(
                Offset(x, y), s * 2.2f,
                (if (i % 2 == 0) Color(0xFFF28BB4) else Color(0xFF7FCDBE)).copy(alpha = 0.55f)
            )
            else -> drawSparkle(
                Offset(x, y), s * 1.6f,
                cfg.accent.copy(alpha = 0.52f)
            )
        }
    }
    // Ears peeking over the meadow, then the hills cover their bases.
    val bounce = if (kind == PalsKind.USAGI) {
        kotlin.math.abs(sin(t * 2.4f)) * h * 0.012f
    } else 0f
    val earCx = when (kind) {
        PalsKind.CHIIKAWA -> w * 0.12f
        PalsKind.HACHIWARE -> w * 0.14f
        PalsKind.USAGI -> w * 0.50f
        PalsKind.MOMONGA -> w * 0.86f
        PalsKind.CINNAMOROLL -> w * 0.50f
    }
    drawEarPair(
        earCx, h * 0.995f, minDim * 0.52f, cfg.earKind, cfg.ear, cfg.inner,
        tilt = sin(t * 1.3f) * 0.045f, bounce = bounce, alpha = 0.95f
    )
    if (kind == PalsKind.CHIIKAWA) {
        drawEarPair(
            w * 0.88f, h * 1.0f, minDim * 0.42f, cfg.earKind, cfg.ear, cfg.inner,
            tilt = cos(t * 1.2f) * 0.045f, alpha = 0.95f
        )
    }
    drawPalsHills(kind, t)
}

/** Home-header motif: ears + one signature motif. */
fun DrawScope.drawPalsMotifIcon(kind: PalsKind, c: Offset, r: Float) {
    val cfg = palsCfg(kind)
    drawEarPair(
        c.x, c.y - r * 0.18f, r * 1.55f, cfg.earKind, cfg.ear, cfg.inner,
        tilt = 0.04f
    )
    drawPalsMotif(kind, Offset(c.x, c.y + r * 0.42f), r * 0.52f, t = 0.8f, alpha = 0.95f, seed = 0)
    // Blush cheeks.
    drawCircle(cfg.blush.copy(alpha = 0.75f), r * 0.16f, Offset(c.x - r * 0.62f, c.y + r * 0.38f))
    drawCircle(cfg.blush.copy(alpha = 0.75f), r * 0.16f, Offset(c.x + r * 0.62f, c.y + r * 0.38f))
}

/** Mini-player song bar: soft gradient, drifting motifs, ears
 *  peeking at the top, and a motif trail as the progress line. */
private fun DrawScope.drawPalsBar(kind: PalsKind, t: Float, prog: Float) {
    val cfg = palsCfg(kind)
    barGradient(cfg.barTop, cfg.barBottom)
    // Drifting motifs, kept faint behind the title/buttons.
    for (i in 0 until 7) {
        val (x, y) = PalsGeometry.driftPos(1500 + kind.ordinal * 30 + i * 9, t, size.width, size.height)
        drawPalsMotif(
            kind, Offset(x, y * 0.72f), 9.dp.toPx(),
            t, alpha = 0.30f, seed = i
        )
    }
    // Ears peeking over the top edge, right of centre.
    val bounce = if (kind == PalsKind.USAGI) {
        kotlin.math.abs(sin(t * 2.4f)) * 3.dp.toPx()
    } else 0f
    drawEarPair(
        size.width * 0.72f, 10.dp.toPx(), 74.dp.toPx(), cfg.earKind,
        cfg.ear, cfg.inner, tilt = sin(t * 1.6f) * 0.05f, bounce = bounce,
        alpha = 0.9f
    )
    // Progress trail along the bottom edge.
    val y = size.height - 7.dp.toPx()
    val x0 = 16.dp.toPx()
    val x1 = size.width - 16.dp.toPx()
    drawLine(
        cfg.trailDim.copy(alpha = 0.8f), Offset(x0, y), Offset(x1, y),
        3.dp.toPx(), StrokeCap.Round
    )
    if (prog > 0.001f) {
        drawLine(
            Brush.horizontalGradient(listOf(cfg.accent, cfg.accent.copy(alpha = 0.65f))),
            Offset(x0, y), Offset(x0 + (x1 - x0) * prog, y),
            3.5.dp.toPx(), StrokeCap.Round
        )
    }
    val count = 13
    val lit = PalsGeometry.trailLitCount(count, prog)
    for (i in 0 until count) {
        val x = PalsGeometry.trailX(i, count, x0, x1)
        drawPalsMotif(
            kind, Offset(x, y), 5.5.dp.toPx(), t,
            alpha = if (i < lit) 0.95f else 0.45f, seed = i, lit = i < lit
        )
    }
    // Thumb motif riding the trail.
    val px = x0 + (x1 - x0) * prog
    drawCircle(cfg.accent.copy(alpha = 0.22f), 11.dp.toPx(), Offset(px, y))
    drawPalsMotif(kind, Offset(px, y), 8.dp.toPx(), t, alpha = 1f, seed = 1)
}

/** Seek bar: motif trail + thumb with tiny ears. */
fun DrawScope.drawPalsSeek(
    kind: PalsKind,
    t: Float,
    prog: Float,
    x0: Float,
    x1: Float,
    cy: Float,
    px: Float
) {
    val cfg = palsCfg(kind)
    drawLine(
        cfg.trailDim.copy(alpha = 0.85f), Offset(x0, cy), Offset(x1, cy),
        4.dp.toPx(), StrokeCap.Round
    )
    if (prog > 0.001f) {
        drawLine(
            Brush.horizontalGradient(
                listOf(cfg.accent.copy(alpha = 0.75f), cfg.accent), startX = x0, endX = x1
            ),
            Offset(x0, cy), Offset(px, cy), 4.5.dp.toPx(), StrokeCap.Round
        )
    }
    val count = 13
    val lit = PalsGeometry.trailLitCount(count, prog)
    for (i in 0 until count) {
        val x = PalsGeometry.trailX(i, count, x0, x1)
        val bob = sin(t * 2f + i * 1.3f) * 1.6.dp.toPx()
        drawPalsMotif(
            kind, Offset(x, cy + bob), 6.5.dp.toPx(), t,
            alpha = if (i < lit) 0.95f else 0.45f, seed = i, lit = i < lit
        )
    }
    // Thumb: glow, motif, tiny ears on top.
    val pulse = 0.9f + 0.1f * sin(t * 3f)
    drawCircle(cfg.accent.copy(alpha = 0.25f), 13.dp.toPx() * pulse, Offset(px, cy))
    drawEarPair(
        px, cy - 5.dp.toPx(), 36.dp.toPx(), cfg.earKind, cfg.ear, cfg.inner,
        tilt = sin(t * 2f) * 0.06f
    )
    drawPalsMotif(kind, Offset(px, cy), 9.5.dp.toPx(), t, alpha = 1f, seed = 0)
    drawSparkle(
        Offset(px + 13.dp.toPx(), cy - 11.dp.toPx()),
        5.dp.toPx() * pulse, cfg.accent.copy(alpha = 0.8f)
    )
}
