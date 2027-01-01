package com.sillyplayer.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.dp
import com.sillyplayer.app.data.AppThemeId
import com.sillyplayer.app.data.PlayerStyle
import com.sillyplayer.app.data.Song
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * v4.0 Ghibli-inspired themes (Dec 29, 2026) — ten film-inspired
 * themes from the owner's approved mockups, drawn entirely in code and
 * mirroring Web v10: layered parallax backdrops, a unique player
 * composition per theme, and progress built INTO each scene (soot
 * sprites walking a branch, lanterns lighting up, a wave carrying
 * the droplet, a plane flying the contrail...). Inspired-by
 * colours/motifs only — no copied artwork, logos or characters.
 *
 * Animation runs through rememberAnimatedSeconds: RESUMED-only,
 * ~30 fps, draw-phase only. The clock speed eases down when paused
 * (backdrop/seek/mini/art all pass a playing-aware speed), so scenes
 * breathe slower instead of stopping or jumping.
 */

enum class GhibliKind {
    TOTORO, BATHHOUSE, HOWL, KIKI, PONYO,
    LAPUTA, MONONOKE, ARRIETTY, WHISPER, WIND
}

fun ghibliKindFor(themeId: AppThemeId): GhibliKind? = when (themeId) {
    AppThemeId.TOTORO_FOREST -> GhibliKind.TOTORO
    AppThemeId.SPIRITED_BATHHOUSE -> GhibliKind.BATHHOUSE
    AppThemeId.HOWL_CASTLE -> GhibliKind.HOWL
    AppThemeId.KIKI_DELIVERY -> GhibliKind.KIKI
    AppThemeId.PONYO_OCEAN -> GhibliKind.PONYO
    AppThemeId.LAPUTA_SKY -> GhibliKind.LAPUTA
    AppThemeId.MONONOKE_FOREST -> GhibliKind.MONONOKE
    AppThemeId.ARRIETTY_GARDEN -> GhibliKind.ARRIETTY
    AppThemeId.WHISPER_HEART -> GhibliKind.WHISPER
    AppThemeId.WIND_RISES -> GhibliKind.WIND
    else -> null
}

fun ghibliKindForStyle(style: PlayerStyle): GhibliKind? = when (style) {
    PlayerStyle.TOTORO_HOLLOW -> GhibliKind.TOTORO
    PlayerStyle.BATHHOUSE_LANTERNS -> GhibliKind.BATHHOUSE
    PlayerStyle.HOWL_TURRET -> GhibliKind.HOWL
    PlayerStyle.KIKI_BAKERY -> GhibliKind.KIKI
    PlayerStyle.PONYO_WAVE -> GhibliKind.PONYO
    PlayerStyle.LAPUTA_ISLAND -> GhibliKind.LAPUTA
    PlayerStyle.MONONOKE_KODAMA -> GhibliKind.MONONOKE
    PlayerStyle.ARRIETTY_CLOVER -> GhibliKind.ARRIETTY
    PlayerStyle.WHISPER_WINDOW -> GhibliKind.WHISPER
    PlayerStyle.WIND_FLIGHT -> GhibliKind.WIND
    else -> null
}

/** Circular artwork for the second mockup row. */
fun GhibliKind.circularArt(): Boolean = when (this) {
    GhibliKind.LAPUTA, GhibliKind.MONONOKE, GhibliKind.ARRIETTY,
    GhibliKind.WHISPER, GhibliKind.WIND -> true
    else -> false
}

// ---------- shared motif helpers (web g* painters, Compose edition) ----------

private fun DrawScope.gGlow(center: Offset, r: Float, color: Color, alpha: Float) {
    drawCircle(
        Brush.radialGradient(
            listOf(color.copy(alpha = alpha), color.copy(alpha = 0f)),
            center = center, radius = r
        ), r, center
    )
}

fun DrawScope.drawSoot(center: Offset, r: Float, t: Float, seed: Int, alpha: Float = 1f) {
    val ink = Color(0xFF1C1A1E).copy(alpha = alpha)
    for (i in 0 until 14) {
        val a = i / 14f * 2f * PI.toFloat() + sin(t * 2.2f + seed + i) * 0.08f
        val r1 = r * (0.82f + 0.10f * sin(t * 3f + seed * 2 + i * 1.7f))
        drawLine(
            ink,
            Offset(center.x + cos(a) * r * 0.55f, center.y + sin(a) * r * 0.55f),
            Offset(center.x + cos(a) * r1 * 1.18f, center.y + sin(a) * r1 * 1.18f),
            strokeWidth = maxOf(1.2f, r * 0.16f), cap = StrokeCap.Round
        )
    }
    drawCircle(Color(0xFF232026).copy(alpha = alpha), r * 0.82f, center)
    val blink = if (sin(t * 0.9f + seed * 7.3f) > 0.965f) 0.12f else 1f
    for (side in floatArrayOf(-1f, 1f)) {
        val eye = Offset(center.x + side * r * 0.34f, center.y - r * 0.08f)
        drawOval(
            Color(0xFFFFFDF4).copy(alpha = alpha),
            topLeft = Offset(eye.x - r * 0.30f, eye.y - r * 0.30f * blink),
            size = Size(r * 0.60f, r * 0.60f * blink)
        )
        drawCircle(ink, r * 0.14f, Offset(eye.x + side * r * 0.05f, eye.y + r * 0.02f))
        drawCircle(Color.White.copy(alpha = alpha), r * 0.045f,
            Offset(eye.x + side * r * 0.10f, eye.y - r * 0.06f))
    }
}

fun DrawScope.drawLantern(center: Offset, s: Float, lit: Float, t: Float, seed: Int) {
    if (lit > 0.02f) {
        gGlow(center, s * 2.1f, Color(0xFFFFB347),
            (0.34f + 0.10f * sin(t * 2.6f + seed * 3)) * lit)
    }
    val body = if (lit > 0.5f) {
        Brush.verticalGradient(
            listOf(Color(0xFFFFE3A3), Color(0xFFFFB347), Color(0xFFE4572E)),
            startY = center.y - s, endY = center.y + s
        )
    } else {
        Brush.verticalGradient(
            listOf(Color(0xFFE8D8C8), Color(0xFFB89A82)),
            startY = center.y - s, endY = center.y + s
        )
    }
    drawOval(
        body, topLeft = Offset(center.x - s * 0.78f, center.y - s),
        size = Size(s * 1.56f, s * 2f), alpha = 0.55f + 0.45f * lit
    )
    for (f in floatArrayOf(-0.55f, -0.28f, 0f, 0.28f, 0.55f)) {
        val rw = s * 0.78f * kotlin.math.sqrt(1f - f * f * 0.9f)
        drawArc(
            Color(0xFF8A4A22).copy(alpha = 0.35f + 0.3f * lit),
            startAngle = 0f, sweepAngle = 180f, useCenter = false,
            topLeft = Offset(center.x - rw, center.y + f * s - s * 0.16f),
            size = Size(rw * 2, s * 0.32f),
            style = Stroke(width = maxOf(1f, s * 0.07f))
        )
    }
    drawRect(Color(0xFF4A2C18),
        topLeft = Offset(center.x - s * 0.34f, center.y - s * 1.14f),
        size = Size(s * 0.68f, s * 0.20f))
    drawRect(Color(0xFF4A2C18),
        topLeft = Offset(center.x - s * 0.34f, center.y + s * 0.94f),
        size = Size(s * 0.68f, s * 0.20f))
    drawLine(
        Color(0xFF4A2C18), Offset(center.x, center.y + s * 1.14f),
        Offset(center.x + sin(t * 1.8f + seed) * s * 0.14f, center.y + s * 1.55f),
        strokeWidth = maxOf(1f, s * 0.08f), cap = StrokeCap.Round
    )
}

fun DrawScope.drawKodama(center: Offset, s: Float, t: Float, seed: Int, lit: Boolean) {
    if (lit) gGlow(Offset(center.x, center.y - s * 0.4f), s * 2f,
        Color(0xFFD8F2C8), 0.30f + 0.12f * sin(t * 3f + seed))
    val body = if (lit) Color(0xFFF4F7EA) else Color(0xFFDCE8D8).copy(alpha = 0.75f)
    drawOval(body, topLeft = Offset(center.x - s * 0.42f, center.y - s * 0.10f),
        size = Size(s * 0.84f, s * 1.04f))
    val rattleDeg = (if (lit) sin(t * 9f + seed * 4) * 0.16f
        else sin(t * 1.4f + seed * 4) * 0.05f) * 57.3f
    val head = Offset(center.x, center.y - s * 0.28f)
    rotate(rattleDeg, head) {
        drawOval(body, topLeft = Offset(head.x - s * 0.58f, head.y - s * 0.66f),
            size = Size(s * 1.16f, s * 1.32f))
        drawCircle(Color(0xFF2C3A2E), s * 0.11f, Offset(head.x - s * 0.22f, head.y - s * 0.08f))
        drawCircle(Color(0xFF2C3A2E), s * 0.11f, Offset(head.x + s * 0.22f, head.y - s * 0.08f))
        drawOval(Color(0xFF2C3A2E),
            topLeft = Offset(head.x - s * 0.13f, head.y + s * 0.09f),
            size = Size(s * 0.26f, s * 0.34f))
    }
}

fun DrawScope.drawGLeaf(center: Offset, s: Float, rotDeg: Float, color: Color, alpha: Float) {
    rotate(rotDeg, center) {
        val path = Path().apply {
            moveTo(center.x, center.y - s)
            quadraticBezierTo(center.x + s * 0.72f, center.y - s * 0.25f, center.x, center.y + s)
            quadraticBezierTo(center.x - s * 0.72f, center.y - s * 0.25f, center.x, center.y - s)
            close()
        }
        drawPath(path, color.copy(alpha = alpha))
        drawLine(Color.White.copy(alpha = 0.35f * alpha),
            Offset(center.x, center.y - s * 0.85f), Offset(center.x, center.y + s * 0.85f),
            strokeWidth = maxOf(1f, s * 0.09f), cap = StrokeCap.Round)
    }
}

fun DrawScope.drawFern(base: Offset, s: Float, lean: Float, color: Color,
                       alpha: Float, t: Float, seed: Int) {
    for (i in -2..2) {
        val sway = sin(t * 1.1f + seed + i * 1.3f) * s * 0.05f
        val tip = Offset(
            base.x + i * s * 0.42f + lean * s * 0.42f + sway,
            base.y - s * (0.92f - abs(i) * 0.13f)
        )
        val path = Path().apply {
            moveTo(base.x, base.y)
            quadraticBezierTo(base.x + i * s * 0.22f + lean * s * 0.2f, base.y - s * 0.62f,
                tip.x, tip.y)
        }
        drawPath(path, color.copy(alpha = alpha),
            style = Stroke(width = maxOf(1.4f, s * 0.045f), cap = StrokeCap.Round))
        for (k in 1..4) {
            val f = k / 5f
            val bx = base.x + (tip.x - base.x) * f
            val by = base.y + (tip.y - base.y) * f
            drawLine(color.copy(alpha = alpha), Offset(bx, by),
                Offset(bx - s * 0.16f * (1 - f * 0.5f), by - s * 0.07f),
                strokeWidth = maxOf(1f, s * 0.03f), cap = StrokeCap.Round)
            drawLine(color.copy(alpha = alpha), Offset(bx, by),
                Offset(bx + s * 0.16f * (1 - f * 0.5f), by - s * 0.07f),
                strokeWidth = maxOf(1f, s * 0.03f), cap = StrokeCap.Round)
        }
    }
}

fun DrawScope.drawGGrass(t: Float, seed: Int, n: Int, color: Color,
                         alpha: Float, baseFrac: Float, maxLen: Float) {
    for (i in 0 until n) {
        val x = hash01(i, seed) * size.width
        val len = (0.35f + hash01(i, seed + 1) * 0.65f) * maxLen
        val sway = sin(t * (0.9f + hash01(i, seed + 2) * 0.7f) + hash01(i, seed + 3) * 9f) * len * 0.16f
        val baseY = size.height * baseFrac
        val path = Path().apply {
            moveTo(x, baseY)
            quadraticBezierTo(x + sway * 0.3f, baseY - len * 0.6f, x + sway, baseY - len)
        }
        drawPath(path, color.copy(alpha = alpha),
            style = Stroke(width = 2f + hash01(i, seed + 4) * 2.4f, cap = StrokeCap.Round))
    }
}

fun DrawScope.drawGCloudLayer(t: Float, seed: Int, n: Int, yFrac: Float,
                              scale: Float, color: Color, alpha: Float, speed: Float) {
    for (i in 0 until n) {
        val fx = (hash01(i, seed) + t * speed * (0.6f + hash01(i, seed + 1) * 0.8f)) % 1.3f - 0.15f
        drawCloudBlob(
            Offset(fx * size.width, (yFrac + hash01(i, seed + 2) * 0.16f) * size.height),
            scale * (0.7f + hash01(i, seed + 3) * 0.7f) * 2.2f,
            color.copy(alpha = alpha * (0.7f + hash01(i, seed + 4) * 0.3f))
        )
    }
}

fun DrawScope.drawGHills(t: Float, layers: List<Pair<Float, Color>>) {
    layers.forEachIndexed { k, (base, color) ->
        val path = Path().apply {
            moveTo(0f, size.height)
            var x = 0f
            while (x <= size.width) {
                val y = size.height * base +
                    sin(x / size.width * (3.4f + k * 1.3f) + k * 2.2f + t * 0.03f * (k + 1)) *
                        size.height * 0.022f +
                    sin(x / size.width * 8.1f + k * 4) * size.height * 0.008f
                lineTo(x, y)
                x += 16f
            }
            lineTo(size.width, size.height)
            close()
        }
        drawPath(path, color)
    }
}

fun DrawScope.drawGRoof(cx: Float, y: Float, wd: Float, ht: Float,
                        color: Color, ridge: Color?) {
    val path = Path().apply {
        moveTo(cx - wd * 0.58f, y)
        quadraticBezierTo(cx - wd * 0.30f, y - ht * 0.72f, cx, y - ht)
        quadraticBezierTo(cx + wd * 0.30f, y - ht * 0.72f, cx + wd * 0.58f, y)
        quadraticBezierTo(cx + wd * 0.30f, y + ht * 0.16f, cx, y + ht * 0.10f)
        quadraticBezierTo(cx - wd * 0.30f, y + ht * 0.16f, cx - wd * 0.58f, y)
        close()
    }
    drawPath(path, color)
    if (ridge != null) {
        drawLine(ridge, Offset(cx - wd * 0.20f, y - ht * 0.94f),
            Offset(cx + wd * 0.20f, y - ht * 0.94f),
            strokeWidth = maxOf(2f, ht * 0.16f), cap = StrokeCap.Round)
    }
}

fun DrawScope.drawGWindows(x: Float, y: Float, wd: Float, ht: Float, t: Float,
                           seed: Int, cols: Int, rows: Int, color: Color) {
    for (i in 0 until cols) for (j in 0 until rows) {
        val idx = j * cols + i
        val flick = 0.72f + 0.28f * sin(t * (0.8f + hash01(idx, seed)) + hash01(idx, seed + 1) * 20f)
        val alpha = (if (hash01(idx, seed + 2) > 0.24f) 0.9f else 0.25f) * flick
        val ww = wd / cols * 0.46f
        val hh = ht / rows * 0.5f
        drawRect(color.copy(alpha = alpha),
            topLeft = Offset(x + wd * (i + 0.5f) / cols - ww / 2,
                y + ht * (j + 0.5f) / rows - hh / 2),
            size = Size(ww, hh))
    }
}

fun DrawScope.drawGSteam(base: Offset, s: Float, t: Float, seed: Int, alpha: Float) {
    for (i in 0 until 5) {
        val u = (t * 0.16f + i / 5f + seed * 0.37f) % 1f
        val px = base.x + sin(u * 7f + seed + i * 2) * s * 0.35f
        val py = base.y - u * s * 2.6f
        drawOval(Color.White.copy(alpha = alpha * (1 - u) * 0.22f),
            topLeft = Offset(px - s * (0.26f + u * 0.42f), py - s * (0.20f + u * 0.30f)),
            size = Size(s * (0.52f + u * 0.84f), s * (0.40f + u * 0.60f)))
    }
}

fun DrawScope.drawGBird(center: Offset, s: Float, t: Float, seed: Int, color: Color) {
    val flap = sin(t * 5.2f + seed * 6) * s * 0.42f
    val path = Path().apply {
        moveTo(center.x - s, center.y - flap)
        quadraticBezierTo(center.x - s * 0.4f, center.y + s * 0.28f, center.x, center.y)
        quadraticBezierTo(center.x + s * 0.4f, center.y + s * 0.28f, center.x + s, center.y - flap)
    }
    drawPath(path, color, style = Stroke(width = maxOf(1.6f, s * 0.13f), cap = StrokeCap.Round))
}

fun DrawScope.drawGWaveBand(t: Float, yFrac: Float, amp: Float, color: Color,
                            alpha: Float, speed: Float, phase: Float) {
    val path = Path().apply {
        moveTo(0f, size.height)
        var x = 0f
        while (x <= size.width) {
            val y = size.height * yFrac +
                sin(x / size.width * 2f * PI.toFloat() * 1.6f + t * speed + phase) * amp +
                sin(x / size.width * 2f * PI.toFloat() * 3.7f - t * speed * 1.4f + phase * 2) * amp * 0.4f
            lineTo(x, y)
            x += 12f
        }
        lineTo(size.width, size.height)
        close()
    }
    drawPath(path, color.copy(alpha = alpha))
}

fun DrawScope.drawGFish(center: Offset, len: Float, dir: Float,
                        body: Color, fin: Color, t: Float, seed: Int) {
    rotate(if (dir < 0) 180f else 0f, center) {
        drawFish(center, len,
            FishSpec(body, Color.White.copy(alpha = 0.7f), fin, null,
                0f, 0f, seed * 0.37f, 1f), t)
    }
}

fun DrawScope.drawGCastle(cx: Float, baseY: Float, s: Float,
                          color: Color, winColor: Color, t: Float, seed: Int) {
    drawRect(color, topLeft = Offset(cx - s * 0.34f, baseY - s * 0.72f),
        size = Size(s * 0.68f, s * 0.72f))
    drawRect(color, topLeft = Offset(cx - s * 0.52f, baseY - s * 0.52f),
        size = Size(s * 0.26f, s * 0.52f))
    drawRect(color, topLeft = Offset(cx + s * 0.26f, baseY - s * 0.60f),
        size = Size(s * 0.26f, s * 0.60f))
    for ((fx, fy, fw) in listOf(
        Triple(-0.39f, -0.52f, 0.20f), Triple(0f, -0.72f, 0.30f), Triple(0.39f, -0.60f, 0.20f)
    )) {
        val roof = Path().apply {
            moveTo(cx + (fx - fw) * s, baseY + fy * s)
            quadraticBezierTo(cx + (fx - fw * 0.35f) * s, baseY + (fy - 0.34f) * s, cx + fx * s, baseY + (fy - 0.44f) * s)
            quadraticBezierTo(cx + (fx + fw * 0.35f) * s, baseY + (fy - 0.34f) * s, cx + (fx + fw) * s, baseY + fy * s)
            quadraticBezierTo(cx + fx * s, baseY + (fy + 0.05f) * s, cx + (fx - fw) * s, baseY + fy * s)
            close()
        }
        drawPath(roof, Color(0xFF7A4A5C))
        drawCircle(Color(0xFFF2D98C), maxOf(1.6f, s * 0.035f), Offset(cx + fx * s, baseY + (fy - 0.46f) * s))
    }
    drawLine(color, Offset(cx, baseY - s * 1.14f), Offset(cx, baseY - s * 1.34f),
        strokeWidth = maxOf(1.4f, s * 0.035f), cap = StrokeCap.Round)
    val flag = Path().apply {
        moveTo(cx, baseY - s * 1.34f)
        quadraticBezierTo(cx + s * 0.16f, baseY - s * 1.30f + sin(t * 3f + seed) * s * 0.02f,
            cx + s * 0.30f, baseY - s * 1.24f)
        quadraticBezierTo(cx + s * 0.15f, baseY - s * 1.20f, cx, baseY - s * 1.16f)
        close()
    }
    drawPath(flag, Color(0xFFE4572E))
    drawGWindows(cx - s * 0.30f, baseY - s * 0.66f, s * 0.60f, s * 0.58f,
        t, seed, 3, 3, winColor)
}

fun DrawScope.drawGIsland(cx: Float, topY: Float, wd: Float, t: Float, seed: Int,
                          bodyColor: Color, grassColor: Color, winColor: Color,
                          withCastle: Boolean) {
    val bobY = sin(t * 0.55f + seed * 2.4f) * wd * 0.018f
    val y0 = topY + bobY
    val rock = Path().apply {
        moveTo(cx - wd / 2, y0)
        quadraticBezierTo(cx - wd * 0.34f, y0 + wd * 0.34f, cx - wd * 0.10f, y0 + wd * 0.58f)
        quadraticBezierTo(cx - wd * 0.03f, y0 + wd * 0.68f, cx, y0 + wd * 0.76f)
        quadraticBezierTo(cx + wd * 0.05f, y0 + wd * 0.66f, cx + wd * 0.14f, y0 + wd * 0.52f)
        quadraticBezierTo(cx + wd * 0.36f, y0 + wd * 0.30f, cx + wd / 2, y0)
        close()
    }
    drawPath(rock, Brush.verticalGradient(
        listOf(bodyColor, Color(0xFF101828).copy(alpha = 0.92f)),
        startY = y0, endY = y0 + wd * 0.72f))
    for (f in floatArrayOf(0.16f, 0.32f, 0.48f)) {
        val strata = Path().apply {
            moveTo(cx - wd * (0.5f - f * 0.55f), y0 + wd * f)
            quadraticBezierTo(cx, y0 + wd * (f + 0.07f), cx + wd * (0.5f - f * 0.55f), y0 + wd * f)
        }
        drawPath(strata, Color.White.copy(alpha = 0.20f),
            style = Stroke(width = 1.6f, cap = StrokeCap.Round))
    }
    drawOval(grassColor, topLeft = Offset(cx - wd / 2, y0 - wd * 0.085f),
        size = Size(wd, wd * 0.17f))
    drawOval(Color.White.copy(alpha = 0.5f),
        topLeft = Offset(cx - wd * 0.42f, y0 - wd * 0.065f),
        size = Size(wd * 0.52f, wd * 0.07f))
    if (withCastle) drawGCastle(cx - wd * 0.08f, y0 - wd * 0.02f, wd * 0.34f,
        Color(0xFF2C3E5C), winColor, t, seed)
    val tx = cx + wd * 0.30f
    val trunk = Path().apply {
        moveTo(tx, y0)
        quadraticBezierTo(tx + wd * 0.02f, y0 - wd * 0.16f, tx + wd * 0.05f, y0 - wd * 0.26f)
    }
    drawPath(trunk, Color(0xFF3A2C20),
        style = Stroke(width = maxOf(2f, wd * 0.022f), cap = StrokeCap.Round))
    drawCircle(Color(0xFF3E7D4E), wd * 0.115f, Offset(tx + wd * 0.05f, y0 - wd * 0.32f))
    drawCircle(Color(0xFF4C8A58), wd * 0.085f, Offset(tx - wd * 0.03f, y0 - wd * 0.26f))
    drawCircle(Color(0xFF356B42), wd * 0.08f, Offset(tx + wd * 0.13f, y0 - wd * 0.25f))
    for (k in 0 until 8) {
        drawGLeaf(Offset(tx + (hash01(k, seed + 31) - 0.5f) * wd * 0.30f,
            y0 - wd * (0.24f + hash01(k, seed + 32) * 0.18f)),
            wd * 0.045f, hash01(k, seed + 33) * 150f - 75f, Color(0xFF8BD17C), 0.65f)
    }
}

fun DrawScope.drawGPlane(center: Offset, s: Float, rotDeg: Float, t: Float, playing: Boolean) {
    // Proper little plane, nose +x, s = half fuselage length:
    // far wing, tail, tapered fuselage, canopy, scarf, near wing
    // with roundel, cowl + spinning propeller. (Was a fat ellipse
    // with a wing slab — Edwin: "looks like a flying sausage".)
    rotate(rotDeg, center) {
        fun px(fx: Float) = center.x + fx * s
        fun py(fy: Float) = center.y + fy * s
        val outline = Color(0xFF6B4A2A).copy(alpha = 0.45f)
        // Far wing swept up-back.
        val farWing = Path().apply {
            moveTo(px(-0.05f), py(-0.08f)); lineTo(px(-0.62f), py(-0.78f))
            quadraticBezierTo(px(-0.72f), py(-0.86f), px(-0.58f), py(-0.88f))
            lineTo(px(0.22f), py(-0.16f)); close()
        }
        drawPath(farWing, Color(0xFF7A9A72))
        drawPath(farWing, outline, style = Stroke(width = maxOf(1.2f, s * 0.045f), cap = StrokeCap.Round))
        // Tail fin + stabilizer.
        val fin = Path().apply {
            moveTo(px(-0.78f), py(-0.05f)); lineTo(px(-1.02f), py(-0.52f))
            quadraticBezierTo(px(-1.08f), py(-0.60f), px(-0.98f), py(-0.58f))
            lineTo(px(-0.62f), py(-0.12f)); close()
        }
        drawPath(fin, Color(0xFFB82E2E))
        val stab = Path().apply {
            moveTo(px(-0.72f), py(0.04f)); lineTo(px(-1.08f), py(0.34f))
            lineTo(px(-0.92f), py(0.40f)); lineTo(px(-0.55f), py(0.12f)); close()
        }
        drawPath(stab, Color(0xFF8A2E2E))
        // Tapered fuselage.
        val body = Path().apply {
            moveTo(px(-1.0f), py(-0.02f))
            quadraticBezierTo(px(-0.55f), py(-0.20f), px(-0.05f), py(-0.22f))
            quadraticBezierTo(px(0.55f), py(-0.24f), px(0.92f), py(-0.10f))
            quadraticBezierTo(px(1.04f), py(0f), px(0.92f), py(0.12f))
            quadraticBezierTo(px(0.45f), py(0.26f), px(-0.10f), py(0.20f))
            quadraticBezierTo(px(-0.62f), py(0.14f), px(-1.0f), py(0.06f))
            close()
        }
        drawPath(body, Brush.verticalGradient(
            listOf(Color(0xFFFFF6E0), Color(0xFFF2D9A0), Color(0xFFD9B878)),
            startY = py(-0.24f), endY = py(0.26f)))
        drawPath(body, outline, style = Stroke(width = maxOf(1.2f, s * 0.045f), cap = StrokeCap.Round))
        // Red cheatline.
        val cheat = Path().apply {
            moveTo(px(-0.92f), py(0.08f))
            quadraticBezierTo(px(0f), py(0.16f), px(0.88f), py(0.08f))
        }
        drawPath(cheat, Color(0xFFB82E2E), style = Stroke(width = maxOf(1.6f, s * 0.07f), cap = StrokeCap.Round))
        // Glass canopy + highlight.
        val canopy = Path().apply {
            moveTo(px(-0.28f), py(-0.18f))
            quadraticBezierTo(px(-0.05f), py(-0.48f), px(0.28f), py(-0.34f))
            quadraticBezierTo(px(0.42f), py(-0.24f), px(0.34f), py(-0.16f))
            close()
        }
        drawPath(canopy, Color(0xFF2E4A5C))
        drawLine(Color.White.copy(alpha = 0.75f), Offset(px(-0.08f), py(-0.36f)), Offset(px(0.16f), py(-0.30f)),
            maxOf(1.4f, s * 0.055f), StrokeCap.Round)
        // Fluttering scarf.
        val scarf = Path().apply {
            moveTo(px(-0.30f), py(-0.20f))
            quadraticBezierTo(px(-0.66f), py(-0.34f) + sin(t * 7f) * s * 0.07f,
                px(-1.02f), py(-0.22f) + sin(t * 7f + 1f) * s * 0.09f)
        }
        drawPath(scarf, Color(0xFFE4572E), style = Stroke(width = maxOf(2f, s * 0.10f), cap = StrokeCap.Round))
        // Near wing swept down-back with roundel.
        val nearWing = Path().apply {
            moveTo(px(0.28f), py(0.10f)); lineTo(px(-0.34f), py(0.86f))
            quadraticBezierTo(px(-0.44f), py(0.96f), px(-0.56f), py(0.88f))
            lineTo(px(-0.18f), py(0.16f)); close()
        }
        drawPath(nearWing, Color(0xFF5E8A6B))
        drawPath(nearWing, outline, style = Stroke(width = maxOf(1.2f, s * 0.045f), cap = StrokeCap.Round))
        drawCircle(Color(0xFFFFF6E0), s * 0.13f, Offset(px(-0.22f), py(0.62f)))
        drawCircle(Color(0xFFB82E2E), s * 0.075f, Offset(px(-0.22f), py(0.62f)))
        // Nose cowl + propeller disc/blade/hub.
        drawOval(Color(0xFF8A5A34), topLeft = Offset(px(0.82f), py(-0.17f)), size = Size(s * 0.26f, s * 0.34f))
        drawOval(Color(0xFFFFF6E0).copy(alpha = 0.28f), topLeft = Offset(px(1.02f), py(-0.62f)), size = Size(s * 0.16f, s * 1.24f))
        val pa = t * if (playing) 26f else 7f
        drawLine(Color(0xFF5A3A22),
            Offset(px(1.10f) + cos(pa) * s * 0.05f, py(0f) + sin(pa) * s * 0.58f),
            Offset(px(1.10f) - cos(pa) * s * 0.05f, py(0f) - sin(pa) * s * 0.58f),
            strokeWidth = maxOf(2f, s * 0.09f), cap = StrokeCap.Round)
        drawCircle(Color(0xFF6B4238), s * 0.11f, Offset(px(1.10f), py(0f)))
    }
}

fun DrawScope.drawGPaperPlane(center: Offset, s: Float, rotDeg: Float, alpha: Float) {
    rotate(rotDeg, center) {
        val body = Path().apply {
            moveTo(center.x + s, center.y)
            lineTo(center.x - s * 0.8f, center.y - s * 0.55f)
            lineTo(center.x - s * 0.35f, center.y)
            lineTo(center.x - s * 0.8f, center.y + s * 0.55f)
            close()
        }
        drawPath(body, Color(0xFFFFFDF4).copy(alpha = alpha))
        val fold = Path().apply {
            moveTo(center.x + s, center.y)
            lineTo(center.x - s * 0.35f, center.y)
            lineTo(center.x - s * 0.8f, center.y + s * 0.55f)
            close()
        }
        drawPath(fold, Color(0xFFB4A082).copy(alpha = 0.55f * alpha))
        drawPath(body, Color(0xFF8A6D4A).copy(alpha = 0.55f * alpha),
            style = Stroke(width = maxOf(1.2f, s * 0.07f), cap = StrokeCap.Round))
    }
}

fun DrawScope.drawGBow(center: Offset, s: Float, color: Color) {
    for (side in floatArrayOf(-1f, 1f)) {
        rotate(side * 28f, center) {
            drawOval(color,
                topLeft = Offset(center.x + side * s * 0.62f - s * 0.66f, center.y - s * 0.40f),
                size = Size(s * 1.32f, s * 0.80f))
        }
        val tail = Path().apply {
            moveTo(center.x, center.y + s * 0.2f)
            quadraticBezierTo(center.x + side * s * 0.5f, center.y + s * 0.75f,
                center.x + side * s * 0.34f, center.y + s * 1.25f)
            lineTo(center.x + side * s * 0.08f, center.y + s * 1.05f)
            quadraticBezierTo(center.x + side * s * 0.16f, center.y + s * 0.6f,
                center.x, center.y + s * 0.35f)
            close()
        }
        drawPath(tail, color)
    }
    drawCircle(color, s * 0.34f, center)
    drawCircle(Color.White.copy(alpha = 0.5f), s * 0.12f,
        Offset(center.x - s * 0.10f, center.y - s * 0.10f))
}

fun DrawScope.drawGParcel(center: Offset, s: Float, rotDeg: Float) {
    rotate(rotDeg, center) {
        drawRoundRect(Color(0xFFC98D54),
            topLeft = Offset(center.x - s, center.y - s * 0.72f),
            size = Size(s * 2, s * 1.44f), cornerRadius = CornerRadius(s * 0.16f))
        drawLine(Color(0xFF8A5A34), Offset(center.x - s, center.y),
            Offset(center.x + s, center.y),
            strokeWidth = maxOf(1.6f, s * 0.14f), cap = StrokeCap.Round)
        drawLine(Color(0xFF8A5A34), Offset(center.x, center.y - s * 0.72f),
            Offset(center.x, center.y + s * 0.72f),
            strokeWidth = maxOf(1.6f, s * 0.14f), cap = StrokeCap.Round)
        drawRect(Color(0xFFFFF6EA),
            topLeft = Offset(center.x + s * 0.18f, center.y - s * 0.52f),
            size = Size(s * 0.62f, s * 0.42f))
    }
}

fun DrawScope.drawGBroom(center: Offset, s: Float, rotDeg: Float, t: Float) {
    rotate(rotDeg, center) {
        drawLine(Color(0xFF8A5A34), Offset(center.x - s, center.y),
            Offset(center.x + s * 0.55f, center.y),
            strokeWidth = maxOf(2.4f, s * 0.10f), cap = StrokeCap.Round)
        for (i in -4..4) {
            val bristle = Path().apply {
                moveTo(center.x + s * 0.55f, center.y)
                quadraticBezierTo(center.x + s * 0.95f,
                    center.y + i * s * 0.14f + sin(t * 3f + i) * s * 0.03f,
                    center.x + s * 1.34f, center.y + i * s * 0.27f)
            }
            drawPath(bristle, if (i % 2 == 0) Color(0xFFD9A05B) else Color(0xFFC98D54),
                style = Stroke(width = maxOf(1.8f, s * 0.085f), cap = StrokeCap.Round))
        }
        drawLine(Color(0xFFB82E2E), Offset(center.x + s * 0.52f, center.y - s * 0.20f),
            Offset(center.x + s * 0.66f, center.y + s * 0.20f),
            strokeWidth = maxOf(2.4f, s * 0.13f), cap = StrokeCap.Round)
    }
}

fun DrawScope.drawGViolin(center: Offset, s: Float, rotDeg: Float, alpha: Float) {
    rotate(rotDeg, center) {
        val wood = Brush.horizontalGradient(
            listOf(Color(0xFF8A4A22), Color(0xFFC97A3E), Color(0xFF7A3E1C)),
            startX = center.x - s, endX = center.x + s)
        drawOval(wood, topLeft = Offset(center.x - s * 0.94f, center.y - s * 0.66f),
            size = Size(s * 1.04f, s * 1.32f), alpha = alpha)
        drawOval(wood, topLeft = Offset(center.x - s * 0.14f, center.y - s * 0.52f),
            size = Size(s * 0.84f, s * 1.04f), alpha = alpha)
        drawRect(wood, topLeft = Offset(center.x - s * 0.42f, center.y - s * 0.34f),
            size = Size(s * 0.72f, s * 0.68f), alpha = alpha)
        drawRect(Color(0xFF3A2412).copy(alpha = alpha),
            topLeft = Offset(center.x + s * 0.55f, center.y - s * 0.13f),
            size = Size(s * 0.95f, s * 0.26f))
        drawCircle(Color(0xFF3A2412).copy(alpha = alpha), s * 0.20f,
            Offset(center.x + s * 1.58f, center.y))
        for (f in floatArrayOf(-0.09f, -0.03f, 0.03f, 0.09f)) {
            drawLine(Color(0xFFFFF0D2).copy(alpha = 0.85f * alpha),
                Offset(center.x - s * 0.85f, center.y + f * s),
                Offset(center.x + s * 1.5f, center.y + f * s * 0.6f),
                strokeWidth = maxOf(1f, s * 0.045f), cap = StrokeCap.Round)
        }
        for (side in floatArrayOf(-1f, 1f)) {
            val fh = Path().apply {
                moveTo(center.x - s * 0.05f, center.y + side * s * 0.18f)
                quadraticBezierTo(center.x + s * 0.10f, center.y + side * s * 0.34f,
                    center.x - s * 0.02f, center.y + side * s * 0.46f)
            }
            drawPath(fh, Color(0xFF2C1A0C).copy(alpha = alpha),
                style = Stroke(width = maxOf(1.4f, s * 0.07f), cap = StrokeCap.Round))
        }
    }
}

fun DrawScope.drawGCat(base: Offset, s: Float, color: Color, t: Float) {
    drawOval(color, topLeft = Offset(base.x - s * 0.52f, base.y - s * 1.04f),
        size = Size(s * 1.04f, s * 1.24f))
    drawCircle(color, s * 0.44f, Offset(base.x, base.y - s * 1.22f))
    for (side in floatArrayOf(-1f, 1f)) {
        val ear = Path().apply {
            moveTo(base.x + side * s * 0.36f, base.y - s * 1.48f)
            lineTo(base.x + side * s * 0.42f, base.y - s * 1.92f)
            lineTo(base.x + side * s * 0.08f, base.y - s * 1.60f)
            close()
        }
        drawPath(ear, color)
    }
    val tail = Path().apply {
        moveTo(base.x + s * 0.44f, base.y - s * 0.16f)
        quadraticBezierTo(base.x + s * 1.05f, base.y - s * 0.30f,
            base.x + s * 1.02f, base.y - s * 0.95f + sin(t * 1.8f) * s * 0.14f)
    }
    drawPath(tail, color, style = Stroke(width = s * 0.20f, cap = StrokeCap.Round))
}

fun DrawScope.drawGFlower(center: Offset, s: Float, petal: Color, centerColor: Color,
                          open: Float, t: Float, seed: Int) {
    val sway = sin(t * 1.5f + seed * 2) * 0.10f * 57.3f
    rotate(sway, center) {
        val stem = Path().apply {
            moveTo(center.x, center.y + s * 1.5f)
            quadraticBezierTo(center.x + s * 0.2f, center.y + s * 0.7f, center.x, center.y)
        }
        drawPath(stem, Color(0xFF4C7A34),
            style = Stroke(width = maxOf(1.8f, s * 0.14f), cap = StrokeCap.Round))
        drawGLeaf(Offset(center.x + s * 0.34f, center.y + s * 0.95f),
            s * 0.42f, 66f, Color(0xFF5C8A3E), 0.9f)
        val pr = s * (0.28f + 0.55f * open)
        for (i in 0 until 6) {
            val a = i / 6f * 2f * PI.toFloat() + seed
            val px = center.x + cos(a) * pr * 0.72f
            val py = center.y + sin(a) * pr * 0.72f
            rotate(a * 57.3f, Offset(px, py)) {
                drawOval(petal.copy(alpha = 0.45f + 0.55f * open),
                    topLeft = Offset(px - pr * 0.55f, py - pr * 0.36f),
                    size = Size(pr * 1.1f, pr * 0.72f))
            }
        }
        drawCircle(centerColor, s * (0.24f + 0.16f * open), center)
    }
}

fun DrawScope.drawGNote(center: Offset, s: Float, color: Color, alpha: Float, rotDeg: Float) {
    rotate(rotDeg, center) {
        rotate(-20f, center) {
            drawOval(color.copy(alpha = alpha),
                topLeft = Offset(center.x - s * 0.62f, center.y - s * 0.46f),
                size = Size(s * 1.24f, s * 0.92f))
        }
        drawRect(color.copy(alpha = alpha),
            topLeft = Offset(center.x + s * 0.48f, center.y - s * 1.7f),
            size = Size(s * 0.16f, s * 1.7f))
        val flag = Path().apply {
            moveTo(center.x + s * 0.64f, center.y - s * 1.7f)
            quadraticBezierTo(center.x + s * 1.25f, center.y - s * 1.45f,
                center.x + s * 1.05f, center.y - s * 0.85f)
            quadraticBezierTo(center.x + s * 0.95f, center.y - s * 1.25f,
                center.x + s * 0.64f, center.y - s * 1.32f)
            close()
        }
        drawPath(flag, color.copy(alpha = alpha))
    }
}

fun DrawScope.drawGTrunk(x: Float, baseY: Float, wd: Float, ht: Float,
                         t: Float, seed: Int, lean: Float) {
    val trunk = Path().apply {
        moveTo(x - wd * 0.72f, baseY)
        quadraticBezierTo(x - wd * 0.40f, baseY - ht * 0.30f, x - wd * 0.30f, baseY - ht * 0.78f)
        quadraticBezierTo(x - wd * 0.26f, baseY - ht * 0.96f, x - wd * 0.10f + lean, baseY - ht)
        lineTo(x + wd * 0.16f + lean, baseY - ht)
        quadraticBezierTo(x + wd * 0.30f, baseY - ht * 0.80f, x + wd * 0.38f, baseY - ht * 0.34f)
        quadraticBezierTo(x + wd * 0.52f, baseY - ht * 0.10f, x + wd * 0.78f, baseY)
        quadraticBezierTo(x + wd * 0.30f, baseY - ht * 0.045f, x, baseY - ht * 0.02f)
        quadraticBezierTo(x - wd * 0.34f, baseY - ht * 0.05f, x - wd * 0.72f, baseY)
        close()
    }
    drawPath(trunk, Brush.horizontalGradient(
        listOf(Color(0xFF4A3826), Color(0xFF6B5236), Color(0xFF3D2C1E)),
        startX = x - wd / 2, endX = x + wd / 2))
    for (i in 0 until 6) {
        val fx = x - wd * 0.30f + i * wd * 0.13f
        val ridge = Path().apply {
            moveTo(fx, baseY - ht * 0.06f)
            quadraticBezierTo(fx + sin(i * 2.4f + seed) * wd * 0.05f, baseY - ht * 0.5f,
                fx + lean * 0.7f, baseY - ht * 0.94f)
        }
        drawPath(ridge, Color(0xFF2C1E12).copy(alpha = 0.30f),
            style = Stroke(width = 2f + (i * 37) % 3, cap = StrokeCap.Round))
    }
    for ((mx, my, mr) in listOf(
        Triple(-0.24f, 0.30f, 0.16f), Triple(0.20f, 0.52f, 0.13f), Triple(-0.10f, 0.72f, 0.11f)
    )) {
        rotate(23f, Offset(x + mx * wd, baseY - ht * my)) {
            drawOval(Color(0xFF4C7A3E).copy(alpha = 0.38f),
                topLeft = Offset(x + mx * wd - wd * mr, baseY - ht * my - ht * mr * 0.5f),
                size = Size(wd * mr * 2, ht * mr))
        }
    }
    rotate(6f, Offset(x + wd * 0.02f, baseY - ht * 0.34f)) {
        drawOval(Color(0xFF1E140C),
            topLeft = Offset(x + wd * 0.02f - wd * 0.12f, baseY - ht * 0.34f - ht * 0.09f),
            size = Size(wd * 0.24f, ht * 0.18f))
        drawOval(Color(0xFFE8C872).copy(alpha = 0.28f),
            topLeft = Offset(x + wd * 0.02f - wd * 0.14f, baseY - ht * 0.34f - ht * 0.105f),
            size = Size(wd * 0.28f, ht * 0.21f),
            style = Stroke(width = 2.4f))
    }
}

fun DrawScope.drawGCanopy(t: Float, seed: Int, colorA: Color, colorB: Color) {
    for (i in 0 until 18) {
        val x = hash01(i, seed) * size.width
        val y = -18f + hash01(i, seed + 1) * 58f + sin(t * 0.7f + i * 1.9f) * 4f
        val r = 30f + hash01(i, seed + 2) * 52f
        val alpha = 0.78f + hash01(i, seed + 3) * 0.22f
        for (k in 0 until 7) {
            val a = hash01(i * 10 + k, seed + 4) * 2f * PI.toFloat()
            val d = r * (0.25f + hash01(i * 10 + k, seed + 5) * 0.55f)
            drawCircle((if ((i + k) % 2 == 0) colorA else colorB).copy(alpha = alpha),
                r * (0.34f + hash01(i * 10 + k, seed + 6) * 0.28f),
                Offset(x + cos(a) * d, y + sin(a) * d * 0.55f))
        }
        for (k in 0 until 6) {
            drawGLeaf(Offset(x + (hash01(i * 10 + k, seed + 7) - 0.5f) * r * 1.5f,
                y + (hash01(i * 10 + k, seed + 8) - 0.5f) * r * 0.8f),
                r * 0.20f, hash01(i * 10 + k, seed + 9) * 160f - 80f,
                Color(0xFF8BD17C), alpha * 0.55f)
        }
    }
}

fun DrawScope.drawGRays(t: Float, color: Color, alpha: Float) {
    for (i in 0 until 5) {
        val x0 = size.width * (0.08f + i * 0.22f) + sin(t * 0.22f + i * 1.7f) * size.width * 0.02f
        val ray = Path().apply {
            moveTo(x0, 0f)
            lineTo(x0 + size.width * 0.07f, 0f)
            lineTo(x0 + size.width * 0.30f, size.height)
            lineTo(x0 + size.width * 0.13f, size.height)
            close()
        }
        drawPath(ray, color.copy(alpha = alpha))
    }
}

fun DrawScope.drawGStars(t: Float, n: Int, seed: Int, maxYFrac: Float, color: Color) {
    for (i in 0 until n) {
        val tw = 0.3f + 0.7f * abs(sin(t * (0.6f + hash01(i, seed)) + hash01(i, seed + 1) * 9f))
        drawCircle(color.copy(alpha = tw * 0.72f),
            0.7f + hash01(i, seed + 2) * 1.3f,
            Offset(hash01(i, seed + 3) * size.width, hash01(i, seed + 4) * size.height * maxYFrac))
    }
}

// ---------- backdrops: layered parallax scenes ----------

fun DrawScope.drawGhibliBackdrop(kind: GhibliKind, t: Float) {
    when (kind) {
        GhibliKind.TOTORO -> drawTotoroBackdrop(t)
        GhibliKind.BATHHOUSE -> drawBathhouseBackdrop(t)
        GhibliKind.HOWL -> drawHowlBackdrop(t)
        GhibliKind.KIKI -> drawKikiBackdrop(t)
        GhibliKind.PONYO -> drawPonyoBackdrop(t)
        GhibliKind.LAPUTA -> drawLaputaBackdrop(t)
        GhibliKind.MONONOKE -> drawMononokeBackdrop(t)
        GhibliKind.ARRIETTY -> drawArriettyBackdrop(t)
        GhibliKind.WHISPER -> drawWhisperBackdrop(t)
        GhibliKind.WIND -> drawWindBackdrop(t)
    }
}

private fun DrawScope.gGrad(stops: List<Pair<Float, Color>>) {
    drawRect(Brush.verticalGradient(
        colorStops = stops.map { it.first to it.second }.toTypedArray(),
        startY = 0f, endY = size.height))
}

private fun DrawScope.drawTotoroBackdrop(t: Float) {
    val w = size.width; val h = size.height
    gGrad(listOf(0f to Color(0xFF2C5A38), 0.5f to Color(0xFF1D3A24), 1f to Color(0xFF12261A)))
    drawGRays(t, Color(0xFFFFE9A8), 0.07f + 0.03f * sin(t * 0.6f))
    for (i in 0 until 9) {
        val x = ((hash01(i, 701) + t * 0.0016f * (i % 3 + 1)) % 1.15f - 0.07f) * w
        drawRect(Color(0xFF17301F).copy(alpha = 0.30f),
            topLeft = Offset(x - 4f, h * 0.30f), size = Size(8f, h * 0.70f))
        for (k in 0 until 5) {
            drawCircle(Color(0xFF1E4028).copy(alpha = 0.34f),
                (20f + hash01(i * 10 + k, 702) * 26f),
                Offset(x + (hash01(i * 10 + k, 703) - 0.5f) * 64f,
                    h * 0.27f + (hash01(i * 10 + k, 704) - 0.5f) * 42f))
        }
    }
    val m = minOf(w, h)
    drawGTrunk(w * 0.90f, h, m * 0.27f, h * 0.94f, t, 1, -w * 0.03f)
    drawGTrunk(w * 0.06f, h, m * 0.18f, h * 0.72f, t, 2, w * 0.02f)
    drawGCanopy(t, 703, Color(0xFF2F6B3E), Color(0xFF3E7D4E))
    for (i in 0 until 7) {
        val x = hash01(i, 704) * w
        val len = h * (0.16f + hash01(i, 705) * 0.22f)
        val sway = sin(t * 0.9f + i * 2.1f) * 12f
        val vine = Path().apply {
            moveTo(x, 0f)
            quadraticBezierTo(x + sway * 0.4f, len * 0.55f, x + sway, len)
        }
        drawPath(vine, Color(0xFF4C8A58).copy(alpha = 0.75f),
            style = Stroke(width = 2.4f, cap = StrokeCap.Round))
        for (k in 1..3) {
            drawGLeaf(Offset(x + sway * k / 3, len * k / 3),
                9f + hash01(i, 706) * 7f,
                (if (k % 2 == 0) 52f else -52f) + sin(t + i + k) * 11f,
                Color(0xFF5DA85E), 0.85f)
        }
    }
    for (i in 0 until 7) {
        val (sx, sy) = GhibliGeometry.wanderPos(i, t, w, h)
        drawSoot(Offset(sx, sy), 9f + hash01(i, 707) * 13f, t, i, 0.92f)
    }
    for (i in 0 until 16) {
        val speed = 0.02f + hash01(i, 708) * 0.05f
        val y = ((hash01(i, 709) + t * speed) % 1f) * (h + 40f) - 20f
        val x = hash01(i, 710) * w + sin(t * (0.7f + hash01(i, 711)) + hash01(i, 712) * 12f) *
            (14f + hash01(i, 713) * 26f)
        drawGLeaf(Offset(x, y), 7f + hash01(i, 714) * 8f,
            sin(t * 1.3f + hash01(i, 715) * 9f) * 92f,
            if (hash01(i, 716) > 0.5f) Color(0xFF8BD17C) else Color(0xFFE8C872), 0.55f)
    }
    for (i in 0 until 26) {
        val tw = 0.3f + 0.7f * abs(sin(t * 1.1f + i * 2.3f))
        drawCircle(Color(0xFFFFF2C8).copy(alpha = 0.5f * tw),
            1.6f + hash01(i, 717) * 2f,
            Offset((hash01(i, 718) + sin(t * 0.18f + i) * 0.012f) * w,
                hash01(i, 719) * h))
    }
    drawGGrass(t, 720, 42, Color(0xFF2F6B3E), 0.85f, 1.0f, h * 0.10f)
    drawFern(Offset(w * 0.14f, h), h * 0.13f, 0.4f, Color(0xFF3E7D4E), 0.9f, t, 1)
    drawFern(Offset(w * 0.84f, h), h * 0.11f, -0.4f, Color(0xFF356B42), 0.9f, t, 2)
}

private fun DrawScope.drawBathhouseBackdrop(t: Float) {
    val w = size.width; val h = size.height
    gGrad(listOf(0f to Color(0xFF2C1220), 0.42f to Color(0xFF6B2430),
        0.72f to Color(0xFFA03A2A), 1f to Color(0xFF431A12)))
    drawGStars(t, 44, 711, 0.34f, Color(0xFFFFE3C8))
    val m = minOf(w, h)
    gGlow(Offset(w * 0.84f, h * 0.13f), m * 0.20f, Color(0xFFF2D98C), 0.30f)
    drawCrescentMoon(Offset(w * 0.84f, h * 0.13f), m * 0.055f, t)
    for ((k, base) in listOf(0 to 0.66f, 1 to 0.74f)) {
        val path = Path().apply {
            moveTo(0f, h); lineTo(0f, h * base)
            for (i in 0 until 8) {
                val x = i / 8f * w
                val rh = h * (0.03f + hash01(i, 712 + k) * 0.05f)
                lineTo(x + w / 16, h * base - rh)
                lineTo(x + w / 8, h * base)
            }
            lineTo(w, h); close()
        }
        drawPath(path, if (k == 1) Color(0xFF2E1418).copy(alpha = 0.92f)
            else Color(0xFF4A2028).copy(alpha = 0.75f))
        drawGWindows(0f, h * (base + 0.02f), w, h * 0.10f, t, 714 + k, 16, 2, Color(0xFFFFCA7A))
    }
    val bw = minOf(w * 0.86f, 210.dp.toPx())
    val bx = w / 2 - bw / 2
    val by = h * 0.985f
    drawRect(Color(0xFF3A1C14), topLeft = Offset(bx, by - h * 0.20f), size = Size(bw, h * 0.20f))
    drawGWindows(bx + bw * 0.06f, by - h * 0.185f, bw * 0.88f, h * 0.15f, t, 716, 9, 2, Color(0xFFFFD9A0))
    drawGRoof(w / 2, by - h * 0.20f, bw * 1.06f, h * 0.055f, Color(0xFF241014), Color(0xFF5A2C22))
    drawRect(Color(0xFF46241A), topLeft = Offset(bx + bw * 0.22f, by - h * 0.315f),
        size = Size(bw * 0.56f, h * 0.115f))
    drawGWindows(bx + bw * 0.27f, by - h * 0.30f, bw * 0.46f, h * 0.085f, t, 717, 6, 1, Color(0xFFFFE3A3))
    drawGRoof(w / 2, by - h * 0.315f, bw * 0.68f, h * 0.06f, Color(0xFF2C1418), Color(0xFF6B3428))
    drawRect(Color(0xFF522A1E), topLeft = Offset(bx + bw * 0.38f, by - h * 0.405f),
        size = Size(bw * 0.24f, h * 0.09f))
    drawGRoof(w / 2, by - h * 0.405f, bw * 0.36f, h * 0.055f, Color(0xFF34181C), Color(0xFF7A3E2C))
    drawGSteam(Offset(bx + bw * 0.80f, by - h * 0.24f), h * 0.042f, t, 3, 0.8f)
    drawGSteam(Offset(bx + bw * 0.14f, by - h * 0.05f), h * 0.052f, t, 7, 0.7f)
    drawGSteam(Offset(bx + bw * 0.88f, by - h * 0.04f), h * 0.046f, t, 11, 0.7f)
    for ((row, yFrac) in listOf(0 to 0.10f, 1 to 0.20f)) {
        val sag = h * 0.055f
        val sway = sin(t * 0.8f + row * 2) * 6f
        val wire = Path().apply {
            moveTo(-10f, h * yFrac)
            quadraticBezierTo(w / 2, h * yFrac + sag * 2 + sway, w + 10f, h * yFrac)
        }
        drawPath(wire, Color(0xFF1E0E0A).copy(alpha = 0.8f),
            style = Stroke(width = 2f, cap = StrokeCap.Round))
        for (i in 0 until 9) {
            val f = (i + 0.5f) / 9f
            val y = GhibliGeometry.lanternStringY(f, h * yFrac, sag + sway * 0.5f)
            drawLantern(Offset(f * w, y + 16f), 11f + ((i + row) % 3) * 2.4f, 1f, t, i + row * 9)
        }
    }
    for (i in 0 until 20) {
        val speed = 0.015f + hash01(i, 718) * 0.045f
        val y = h - (((hash01(i, 719) + t * speed) % 1f) * (h + 40f) - 20f)
        val x = hash01(i, 720) * w + sin(t * (0.8f + hash01(i, 721)) + hash01(i, 722) * 12f) * 12f
        val tw = 0.4f + 0.6f * abs(sin(t * 2.4f + hash01(i, 723) * 12f))
        drawCircle((if (hash01(i, 724) > 0.5f) Color(0xFFFFB347) else Color(0xFFFF8A5C))
            .copy(alpha = 0.75f * tw), 1.6f + hash01(i, 725) * 2.6f, Offset(x, y))
    }
}

private fun DrawScope.drawHowlBackdrop(t: Float) {
    val w = size.width; val h = size.height
    gGrad(listOf(0f to Color(0xFFA8B8E8), 0.45f to Color(0xFFDFE4F7),
        0.78f to Color(0xFFF7DFD8), 1f to Color(0xFFCFE0C8)))
    drawGStars(t, 36, 721, 0.30f, Color.White)
    drawGCloudLayer(t, 722, 6, 0.06f, 44f, Color.White, 0.75f, 0.004f)
    drawGCloudLayer(t, 723, 5, 0.30f, 58f, Color(0xFFF2E8F7), 0.55f, 0.007f)
    drawGHills(t, listOf(
        0.72f to Color(0xFF7AA88C).copy(alpha = 0.55f),
        0.82f to Color(0xFF5C8C68).copy(alpha = 0.72f),
        0.92f to Color(0xFF5E8A6B)))
    // The walking castle, small in the distance, legs stepping.
    val cx = w * (0.5f + 0.30f * sin(t * 0.055f))
    val cy = h * 0.85f + sin(t * 1.1f) * 4f
    val s = minOf(w, h) * 0.21f
    for (i in 0 until 4) {
        val lx = cx + (i - 1.5f) * s * 0.30f
        val step = sin(t * 3.4f + i * 1.7f)
        val leg = Path().apply {
            moveTo(lx, cy - s * 0.10f)
            quadraticBezierTo(lx + step * s * 0.16f, cy + s * 0.22f,
                lx + step * s * 0.30f, cy + s * 0.46f)
        }
        drawPath(leg, Color(0xFF3A3448),
            style = Stroke(width = s * 0.095f, cap = StrokeCap.Round))
        drawLine(Color(0xFF3A3448),
            Offset(lx + step * s * 0.30f, cy + s * 0.46f),
            Offset(lx + step * s * 0.30f + s * 0.14f, cy + s * 0.50f),
            strokeWidth = s * 0.055f, cap = StrokeCap.Round)
    }
    drawRoundRect(Color(0xFF7A6478),
        topLeft = Offset(cx - s * 0.52f, cy - s * 0.78f),
        size = Size(s * 1.04f, s * 0.72f), cornerRadius = CornerRadius(s * 0.14f))
    drawRect(Color(0xFF7D6A82), topLeft = Offset(cx - s * 0.40f, cy - s * 1.12f),
        size = Size(s * 0.52f, s * 0.42f))
    drawRect(Color(0xFF5D4E66), topLeft = Offset(cx + s * 0.08f, cy - s * 0.98f),
        size = Size(s * 0.36f, s * 0.34f))
    for ((fx, fy, fw) in listOf(
        Triple(-0.14f, -1.12f, 0.34f), Triple(0.26f, -0.98f, 0.26f), Triple(-0.44f, -0.78f, 0.22f)
    )) {
        val roof = Path().apply {
            moveTo(cx + (fx - fw) * s, cy + fy * s)
            quadraticBezierTo(cx + (fx - fw * 0.35f) * s, cy + (fy - 0.32f) * s, cx + fx * s, cy + (fy - 0.42f) * s)
            quadraticBezierTo(cx + (fx + fw * 0.35f) * s, cy + (fy - 0.32f) * s, cx + (fx + fw) * s, cy + fy * s)
            quadraticBezierTo(cx + fx * s, cy + (fy + 0.05f) * s, cx + (fx - fw) * s, cy + fy * s)
            close()
        }
        drawPath(roof, Color(0xFF7A4A5C))
        drawCircle(Color(0xFFF2D98C), maxOf(1.8f, s * 0.035f), Offset(cx + fx * s, cy + (fy - 0.44f) * s))
    }
    drawRect(Color(0xFF4A4058), topLeft = Offset(cx + s * 0.34f, cy - s * 1.30f),
        size = Size(s * 0.13f, s * 0.40f))
    for (k in 0 until 5) {
        val u = (t * 0.22f + k / 5f) % 1f
        drawCircle(Color(0xFFF4F2FB).copy(alpha = 0.5f * (1 - u)),
            s * (0.10f + u * 0.20f),
            Offset(cx + s * 0.40f - u * s * 0.55f, cy - s * 1.34f - u * s * 0.62f))
    }
    drawGWindows(cx - s * 0.44f, cy - s * 0.72f, s * 0.88f, s * 0.56f,
        t, 724, 4, 3, Color(0xFFFFD9A0))
    gGlow(Offset(cx, cy - s * 0.24f), s * 0.42f, Color(0xFFFF9A4C),
        0.5f + 0.18f * sin(t * 3.2f))
    drawRoundRect(Color(0xFF3A2C20),
        topLeft = Offset(cx - s * 0.11f, cy - s * 0.44f),
        size = Size(s * 0.22f, s * 0.38f), cornerRadius = CornerRadius(s * 0.09f))
    val flowerCols = listOf(Color(0xFFF2A8C4), Color(0xFFFFE98A), Color.White, Color(0xFFC3B2F5))
    for (i in 0 until 34) {
        drawCircle(flowerCols[i % 4], 2.2f + hash01(i, 725) * 2.4f,
            Offset(hash01(i, 726) * w, h * (0.88f + hash01(i, 727) * 0.11f)))
    }
    for (i in 0 until 10) {
        val x = ((hash01(i, 728) + t * 0.008f) % 1.16f - 0.08f) * w
        val y = (0.06f + hash01(i, 729) * 0.82f) * h * 0.7f +
            sin(t * 0.8f + i * 1.9f) * 10f
        drawSparkle(Offset(x, y), 4f + hash01(i, 730) * 6f, Color.White.copy(alpha = 0.5f))
    }
    drawGGrass(t, 731, 36, Color(0xFF4C7A58), 0.8f, 1.0f, h * 0.07f)
}

private fun DrawScope.drawKikiBackdrop(t: Float) {
    val w = size.width; val h = size.height
    gGrad(listOf(0f to Color(0xFFF7C8A0), 0.42f to Color(0xFFFBEEDD),
        0.72f to Color(0xFFF7DFC8), 1f to Color(0xFFE8C8A8)))
    val m = minOf(w, h)
    gGlow(Offset(w * 0.16f, h * 0.15f), m * 0.30f, Color(0xFFFFD9A0), 0.5f)
    drawCircle(Color(0xFFFFF0C0), m * 0.065f, Offset(w * 0.16f, h * 0.15f))
    drawGCloudLayer(t, 731, 6, 0.05f, 40f, Color.White, 0.8f, 0.005f)
    drawRect(Brush.verticalGradient(listOf(Color(0xFF7FC4DC).copy(alpha = 0.72f), Color(0xFF3E8AB0).copy(alpha = 0.72f)), startY = h * 0.52f, endY = h * 0.72f),
        topLeft = Offset(0f, h * 0.52f), size = Size(w, h * 0.20f))
    drawLine(Color.White.copy(alpha = 0.65f), Offset(0f, h * 0.52f), Offset(w, h * 0.52f), 2f, StrokeCap.Round)
    for (i in 0 until 40) {
        val tw = 0.3f + 0.7f * abs(sin(t * 2f + hash01(i, 732) * 16f))
        val x = ((hash01(i, 733) + t * 0.008f) % 1.05f - 0.02f) * w
        val y = h * (0.54f + hash01(i, 734) * 0.16f)
        drawLine(Color(0xFFEAF7FF).copy(alpha = 0.65f * tw), Offset(x, y),
            Offset(x + 10f + hash01(i, 735) * 16f, y),
            strokeWidth = 2f, cap = StrokeCap.Round)
    }
    for ((i, fx) in listOf(0.24f, 0.68f, 0.86f).withIndex()) {
        val bx = fx * w + sin(t * 0.5f + i * 2.4f) * 8f
        val by = h * (0.60f + i * 0.035f) + sin(t * 1.3f + i * 2) * 3f
        val hull = Path().apply {
            moveTo(bx - 24f, by); lineTo(bx + 24f, by)
            lineTo(bx + 15f, by + 10f); lineTo(bx - 15f, by + 10f); close()
        }
        drawPath(hull, Color(0xFF6B4238))
        drawLine(Color(0xFF4A2C22), Offset(bx, by), Offset(bx, by - 30f),
            strokeWidth = 2.4f, cap = StrokeCap.Round)
        val sail = Path().apply {
            moveTo(bx + 2f, by - 29f); lineTo(bx + 2f, by - 4f); lineTo(bx + 19f, by - 4f); close()
        }
        drawPath(sail, Color(0xFFFFF6EA))
    }
    val houseCols = listOf(Color(0xFFF2DFC8), Color(0xFFE8CDB2), Color(0xFFF7E8D4), Color(0xFFE2BFA4))
    for ((k, base) in listOf(0 to 0.76f, 1 to 0.86f)) {
        for (i in 0 until 9) {
            val bw = w / 9 * (0.82f + hash01(i, 735 + k) * 0.36f)
            val x = i * (w / 9) + (w / 9 - bw) / 2
            val bh = h * (0.085f + hash01(i, 736 + k) * 0.085f + k * 0.035f)
            drawRect(houseCols[(i + k) % 4],
                topLeft = Offset(x + 2f, h * base - bh + bh * 0.3f),
                size = Size(bw - 4f, bh))
            drawGRoof(x + bw / 2, h * base - bh + bh * 0.3f, bw * 1.02f, bh * 0.34f,
                listOf(Color(0xFFB5503A), Color(0xFFC96A4A), Color(0xFF8A5A6B), Color(0xFFA85A3A))[(i + k * 2) % 4], null)
            drawGWindows(x + 6f, h * base - bh + bh * 0.42f, bw - 12f, bh * 0.5f,
                t, 738 + k * 9 + i, 2, 2, Color(0xFFFFD9A0))
        }
        drawRect(if (k == 1) Color(0xFFD8B294) else Color(0xFFE2C4A4),
            topLeft = Offset(0f, h * base + h * 0.06f), size = Size(w, h))
    }
    for (i in 0 until 6) {
        val gx = ((hash01(i, 737) + t * 0.016f) % 1.2f - 0.1f) * w
        drawGBird(Offset(gx, h * (0.14f + hash01(i, 738) * 0.26f) + sin(t * 1.4f + i * 2) * 10f),
            13f + hash01(i, 739) * 9f, t, i, Color(0xFF5A463C).copy(alpha = 0.75f))
    }
    val fu = (t * 0.045f) % 1.6f
    if (fu < 1f) {
        val fx = -0.12f * w + fu * 1.24f * w
        val fy = h * 0.30f - sin(fu * PI.toFloat()) * h * 0.10f + sin(t * 2.2f) * 6f
        for (k in 1..5) {
            drawSparkle(Offset(fx - k * 26f, fy + sin(t * 3f + k) * 7f + k * 3f),
                (7 - k).toFloat(), Color(0xFFE88BB0).copy(alpha = 0.55f - k * 0.09f))
        }
        drawGBroom(Offset(fx, fy), 52f, -6f, t)
        drawGParcel(Offset(fx + 6f, fy + 26f), 13f, sin(t * 2.2f) * 8f)
        drawGBow(Offset(fx - 8f, fy - 20f), 11f, Color(0xFFB82E2E))
    }
    val sag = h * 0.05f
    val wire = Path().apply {
        moveTo(-8f, h * 0.045f)
        quadraticBezierTo(w / 2, h * 0.045f + sag * 2, w + 8f, h * 0.045f)
    }
    drawPath(wire, Color(0xFF78503C).copy(alpha = 0.6f),
        style = Stroke(width = 2f, cap = StrokeCap.Round))
    val buntCols = listOf(Color(0xFFB82E2E), Color(0xFFF2A93B), Color(0xFF5AA9C8), Color(0xFF8BD17C))
    for (i in 0 until 11) {
        val f = (i + 0.5f) / 11f
        val bx = f * w
        val by = GhibliGeometry.lanternStringY(f, h * 0.045f, sag)
        rotate(sin(t * 1.8f + i * 1.4f) * 9f, Offset(bx, by)) {
            val flag = Path().apply {
                moveTo(bx - 9f, by); lineTo(bx + 9f, by); lineTo(bx, by + 17f); close()
            }
            drawPath(flag, buntCols[i % 4])
        }
    }
}

private fun DrawScope.drawPonyoBackdrop(t: Float) {
    val w = size.width; val h = size.height
    gGrad(listOf(0f to Color(0xFF2E86C4), 0.4f to Color(0xFF1773AD),
        0.75f to Color(0xFF0F5F96), 1f to Color(0xFF0A4D80)))
    drawGRays(t, Color(0xFFBFEFFF), 0.065f)
    gGlow(Offset(w * 0.5f, h * 0.06f), minOf(w, h) * 0.42f, Color(0xFFD8F4FF), 0.35f)
    val wx = w * 0.10f; val wy = h * 0.34f; val wr = minOf(w, h) * 0.30f
    val curlCols = listOf(Color(0xFF7DD3FC), Color(0xFF5AB8E8), Color(0xFF3D9FD8), Color(0xFFBFEFFF))
    for (i in 0 until 4) {
        val r = wr * (1f - i * 0.20f)
        drawArc(curlCols[i].copy(alpha = 0.85f),
            startAngle = 130f, sweepAngle = 240f + sin(t * 0.9f + i) * 4f,
            useCenter = false,
            topLeft = Offset(wx + sin(t * 0.7f) * 6f - r, wy - r),
            size = Size(r * 2, r * 2),
            style = Stroke(width = wr * (0.16f - i * 0.028f), cap = StrokeCap.Round))
    }
    for (i in 0 until 26) {
        val x = ((hash01(i, 741) + t * 0.012f * (0.5f + hash01(i, 742))) % 1.1f - 0.05f) * w
        val y = h * (0.20f + hash01(i, 743) * 0.20f) + sin(t * 1.6f + hash01(i, 744) * 9f) * 5f
        drawCircle(Color(0xFFEAF7FF).copy(alpha = 0.35f + hash01(i, 745) * 0.45f),
            2f + hash01(i, 746) * 5f, Offset(x, y))
    }
    val fishCols = listOf(Color(0xFFFF9A6B), Color(0xFFFFD166), Color(0xFF7DD3FC), Color(0xFFF2A8C4))
    for (i in 0 until 11) {
        val dir = if (i % 3 == 0) -1f else 1f
        val fx = ((hash01(i, 747) + t * 0.020f * dir) % 1.25f + 1.25f) % 1.25f - 0.12f
        drawGFish(Offset(fx * w, h * (0.24f + hash01(i, 748) * 0.52f) + sin(t * 1.6f + i * 2) * 9f),
            (16f + hash01(i, 749) * 17f) * 2f, dir, fishCols[i % 4], Color(0xFF1F5F8E), t, i)
    }
    for (ri in 0 until 3) {
        val ribbon = Path().apply {
            var x = 0f
            while (x <= w) {
                val y = h * (0.58f + ri * 0.035f) +
                    sin(x / w * 7.5f - t * 1.7f + ri * 1.4f) * h * 0.028f
                if (x == 0f) moveTo(x, y) else lineTo(x, y)
                x += 16f
            }
        }
        drawPath(ribbon, Color(0xFFFF6B57).copy(alpha = 0.38f),
            style = Stroke(width = 3.6f - ri * 0.9f, cap = StrokeCap.Round))
    }
    drawGWaveBand(t, 0.78f, h * 0.020f, Color(0xFF2E8AC4), 0.75f, 1.5f, 0f)
    drawGWaveBand(t, 0.86f, h * 0.024f, Color(0xFF1773AD), 0.85f, 1.9f, 2.2f)
    drawGWaveBand(t, 0.93f, h * 0.026f, Color(0xFF0F5F96), 0.95f, 2.3f, 4.1f)
    for (i in 0 until 24) {
        val speed = 0.015f + hash01(i, 750) * 0.045f
        val y = h - (((hash01(i, 751) + t * speed) % 1f) * (h + 40f) - 20f)
        val x = hash01(i, 752) * w + sin(t * (0.8f + hash01(i, 753)) + hash01(i, 754) * 12f) * 12f
        drawBubble(Offset(x, y), 2.5f + hash01(i, 755) * 7f, alpha = 0.75f)
    }
    for ((ji, fx) in listOf(0.78f, 0.90f).withIndex()) {
        val jx = fx * w + sin(t * 0.6f + ji * 3) * 16f
        val jy = h * (0.30f + ji * 0.22f) + sin(t * 0.9f + ji * 2) * 12f
        val pulse = 1f + 0.10f * sin(t * 2.4f + ji * 2)
        val bellColor = if (ji == 1) Color(0xFFF2A8C4) else Color(0xFFB7A8E8)
        drawArc(bellColor.copy(alpha = 0.55f), startAngle = 180f, sweepAngle = 180f,
            useCenter = true,
            topLeft = Offset(jx - 20f * pulse, jy - 15f / pulse),
            size = Size(40f * pulse, 30f / pulse))
        for (ti in -2..2) {
            val tentacle = Path().apply {
                moveTo(jx + ti * 7f, jy)
                quadraticBezierTo(jx + ti * 7f + sin(t * 2.2f + ti + ji) * 7f, jy + 24f,
                    jx + ti * 8f + sin(t * 2.2f + ti * 1.4f + ji) * 10f, jy + 44f)
            }
            drawPath(tentacle, bellColor.copy(alpha = 0.55f),
                style = Stroke(width = 2.4f, cap = StrokeCap.Round))
        }
    }
}

private fun DrawScope.drawLaputaBackdrop(t: Float) {
    val w = size.width; val h = size.height
    gGrad(listOf(0f to Color(0xFF0A1428), 0.5f to Color(0xFF101C30), 1f to Color(0xFF21365A)))
    drawGStars(t, 90, 751, 0.78f, Color(0xFFD8ECFF))
    val m = minOf(w, h)
    gGlow(Offset(w * 0.84f, h * 0.12f), m * 0.22f, Color(0xFFF2D98C), 0.28f)
    drawCrescentMoon(Offset(w * 0.84f, h * 0.12f), m * 0.055f, t)
    drawGIsland(w * 0.16f + sin(t * 0.3f) * 8f, h * 0.20f, m * 0.30f,
        t, 1, Color(0xFF2A3C5C), Color(0xFF3E7D4E), Color(0xFFFFD9A0), true)
    drawGIsland(w * 0.74f + sin(t * 0.4f + 2) * 7f, h * 0.34f, m * 0.22f,
        t, 2, Color(0xFF243652), Color(0xFF356B42), Color(0xFFFFD9A0), false)
    drawGIsland(w * 0.40f + sin(t * 0.35f + 4) * 6f, h * 0.52f, m * 0.17f,
        t, 3, Color(0xFF2E425F), Color(0xFF3E7D4E), Color(0xFFFFD9A0), true)
    drawGIsland(w * 0.90f + sin(t * 0.45f + 1) * 5f, h * 0.58f, m * 0.13f,
        t, 4, Color(0xFF243652), Color(0xFF356B42), Color(0xFFFFD9A0), false)
    val pulse = 0.65f + 0.35f * sin(t * 2.0f)
    gGlow(Offset(w * 0.16f, h * 0.20f + m * 0.30f * 0.78f), m * 0.14f,
        Color(0xFF64D8CB), 0.38f * pulse)
    drawSparkle(Offset(w * 0.16f, h * 0.20f + m * 0.30f * 0.78f), m * 0.05f * pulse,
        Color(0xFF64D8CB).copy(alpha = 0.9f))
    val ax = ((t * 0.012f) % 1.4f - 0.2f) * w
    val ay = h * 0.24f + sin(t * 0.9f) * 10f
    drawOval(Color(0xFF8A5A34), topLeft = Offset(ax - 38f, ay - 17f), size = Size(76f, 34f))
    drawOval(Color(0xFFC98D54), topLeft = Offset(ax - 34f, ay - 15f), size = Size(30f, 12f))
    drawRect(Color(0xFF6B4238), topLeft = Offset(ax - 15f, ay + 13f), size = Size(30f, 12f))
    drawGWindows(ax - 12f, ay + 15f, 24f, 8f, t, 752, 3, 1, Color(0xFFFFD9A0))
    drawLine(Color(0xFF6B4238), Offset(ax - 36f, ay - 8f), Offset(ax - 50f, ay - 20f),
        strokeWidth = 4f, cap = StrokeCap.Round)
    drawLine(Color(0xFF6B4238), Offset(ax - 36f, ay + 8f), Offset(ax - 50f, ay + 20f),
        strokeWidth = 4f, cap = StrokeCap.Round)
    for (i in 0 until 14) {
        val speed = 0.010f + hash01(i, 753) * 0.035f
        val y = ((hash01(i, 754) + t * speed) % 1f) * (h + 40f) - 20f
        val x = hash01(i, 755) * w + sin(t * 0.8f + hash01(i, 756) * 9f) * 16f
        rotate(sin(t * 1.6f + i * 2.2f) * 57f, Offset(x, y)) {
            val s = 5f + hash01(i, 757) * 7f
            val shard = Path().apply {
                moveTo(x, y - s); lineTo(x + s * 0.4f, y)
                lineTo(x, y + s); lineTo(x - s * 0.4f, y); close()
            }
            drawPath(shard, Color(0xFF64D8CB).copy(alpha = 0.45f + hash01(i, 758) * 0.4f))
        }
    }
    drawGCloudLayer(t, 759, 6, 0.74f, 48f, Color(0xFFBFD8F2), 0.38f, 0.005f)
    drawGCloudLayer(t, 760, 5, 0.86f, 58f, Color(0xFFDCEEFF), 0.52f, 0.008f)
    drawGCloudLayer(t, 761, 5, 0.94f, 68f, Color.White, 0.68f, 0.012f)
}

private fun DrawScope.drawMononokeBackdrop(t: Float) {
    val w = size.width; val h = size.height
    gGrad(listOf(0f to Color(0xFFEEF4E4), 0.5f to Color(0xFFDCE8D8), 1f to Color(0xFFBCD0B4)))
    drawGRays(t, Color(0xFFFFF2C8), 0.16f + 0.06f * sin(t * 0.5f))
    val layers = listOf(
        Triple(0.06f, Color(0xFF9FBF9F).copy(alpha = 0.35f), 0.002f),
        Triple(0.10f, Color(0xFF7CA37E).copy(alpha = 0.45f), 0.004f),
        Triple(0.15f, Color(0xFF5C8C68).copy(alpha = 0.55f), 0.007f))
    layers.forEachIndexed { k, (wdFrac, color, speed) ->
        for (i in 0 until 6) {
            val x = ((hash01(i, 761 + k) + t * speed) % 1.16f - 0.08f) * w
            val tw = minOf(w, h) * wdFrac * (0.7f + hash01(i, 764 + k) * 0.6f)
            val trunk = Path().apply {
                moveTo(x - tw * 0.72f, h)
                quadraticBezierTo(x - tw * 0.34f, h * 0.55f, x - tw * 0.24f, 0f)
                lineTo(x + tw * 0.24f, 0f)
                quadraticBezierTo(x + tw * 0.34f, h * 0.55f, x + tw * 0.78f, h)
                quadraticBezierTo(x, h * 0.965f, x - tw * 0.72f, h)
                close()
            }
            drawPath(trunk, color)
            for (j in 0 until 5) {
                drawCircle(color, tw * (0.42f + hash01(i * 10 + j, 765 + k) * 0.34f),
                    Offset(x + (hash01(i * 10 + j, 766 + k) - 0.5f) * tw * 1.5f,
                        h * 0.045f + (hash01(i * 10 + j, 767 + k) - 0.5f) * h * 0.05f))
            }
            for (j in 0 until 3) {
                val rx = x - tw * 0.24f + j * tw * 0.24f
                drawLine(Color(0xFF24382A).copy(alpha = 0.12f), Offset(rx, h), Offset(rx * 0.98f + x * 0.02f, 0f), 2f, StrokeCap.Round)
            }
        }
        val my = h * (0.34f + k * 0.20f) + sin(t * 0.30f + k * 2.2f) * h * 0.015f
        drawOval(Color.White.copy(alpha = 0.15f),
            topLeft = Offset(w * 0.5f - w * 0.75f, my - h * 0.045f),
            size = Size(w * 1.5f, h * 0.09f))
    }
    for (i in 0 until 6) {
        val x = hash01(i, 767) * w
        val ry = h * (0.88f + hash01(i, 768) * 0.08f)
        val rr = 24f + hash01(i, 769) * 34f
        drawOval(Color(0xFF8A9A8A), topLeft = Offset(x - rr, ry - rr * 0.5f),
            size = Size(rr * 2, rr))
        drawOval(Color(0xFF5C8C4E).copy(alpha = 0.7f),
            topLeft = Offset(x - rr * 0.8f, ry - rr * 0.62f),
            size = Size(rr * 1.6f, rr * 0.55f))
    }
    val logY = h * 0.90f
    drawRoundRect(Color(0xFF6B5236),
        topLeft = Offset(w * 0.10f, logY - 13f),
        size = Size(w * 0.80f, 26f), cornerRadius = CornerRadius(13f))
    drawRoundRect(Color(0xFF5C8C4E).copy(alpha = 0.75f),
        topLeft = Offset(w * 0.10f, logY - 16f),
        size = Size(w * 0.80f, 12f), cornerRadius = CornerRadius(6f))
    for (i in 0 until 6) {
        drawKodama(Offset(w * (0.18f + i * 0.13f), logY - 34f),
            15f + hash01(i, 770) * 6f, t, i, hash01(i, 771) > 0.35f)
    }
    drawFern(Offset(w * 0.08f, h), h * 0.14f, 0.4f, Color(0xFF2E633F), 0.9f, t, 3)
    drawFern(Offset(w * 0.93f, h), h * 0.12f, -0.4f, Color(0xFF2C5C3E), 0.9f, t, 4)
    drawGGrass(t, 772, 40, Color(0xFF5C8C4E), 0.85f, 1.0f, h * 0.08f)
    for (i in 0 until 30) {
        val x = ((hash01(i, 773) + sin(t * 0.22f + i * 1.7f) * 0.02f) % 1f) * w
        val y = ((hash01(i, 774) + t * (0.006f + hash01(i, 775) * 0.012f)) % 1f) * h
        val tw = 0.3f + 0.7f * abs(sin(t * 1.4f + hash01(i, 776) * 12f))
        drawCircle(Color(0xFFEFF7D8).copy(alpha = 0.8f * tw),
            1.8f + hash01(i, 777) * 2.8f, Offset(x, y))
    }
    for (i in 0 until 10) {
        val speed = 0.015f + hash01(i, 778) * 0.035f
        val y = ((hash01(i, 779) + t * speed) % 1f) * (h + 40f) - 20f
        val x = hash01(i, 780) * w + sin(t * 0.8f + hash01(i, 781) * 10f) * 22f
        drawGLeaf(Offset(x, y), 7f + hash01(i, 782) * 7f,
            sin(t * 1.2f + hash01(i, 783) * 9f) * 80f, Color(0xFF7CA37E), 0.6f)
    }
}

private fun DrawScope.drawArriettyBackdrop(t: Float) {
    val w = size.width; val h = size.height
    gGrad(listOf(0f to Color(0xFFFEF9DC), 0.5f to Color(0xFFF7F0D4), 1f to Color(0xFFE8DCA8)))
    gGlow(Offset(w * 0.85f, h * 0.10f), minOf(w, h) * 0.34f, Color(0xFFFFE98A), 0.5f)
    for ((ci, fx, fy) in listOf(
        Triple(0, 0.06f, 0.06f), Triple(1, 0.94f, 0.08f), Triple(2, 0.08f, 0.97f))) {
        val cx = fx * w; val cy = fy * h
        val s = minOf(w, h) * 0.17f
        val sway = sin(t * 0.8f + ci * 2.4f) * 3.4f
        val stem = Path().apply {
            moveTo(cx, cy + s * 0.9f)
            quadraticBezierTo(cx + sway, cy + s * 0.4f, cx + sway * 0.4f, cy)
        }
        drawPath(stem, Color(0xFF4C7A34),
            style = Stroke(width = 5f, cap = StrokeCap.Round))
        for (i in 0 until 3) {
            val a = -PI.toFloat() / 2 + (i - 1) * 1.15f
            val lx = cx + cos(a) * s * 0.52f + sway * 0.4f
            val ly = cy + sin(a) * s * 0.52f
            rotate(a * 57.3f + 90f + sway, Offset(lx, ly)) {
                drawOval(Color(0xFF5C9A44),
                    topLeft = Offset(lx - s * 0.42f, ly - s * 0.52f),
                    size = Size(s * 0.84f, s * 1.04f))
                drawOval(Color(0xFFA8D88A).copy(alpha = 0.65f),
                    topLeft = Offset(lx - s * 0.30f, ly - s * 0.30f),
                    size = Size(s * 0.60f, s * 0.44f))
            }
            drawDroplet(Offset(lx + s * 0.2f, ly - s * 0.2f), s * 0.13f, alpha = 0.9f)
        }
    }
    val petalCols = listOf(Color(0xFFF2A8C4), Color(0xFFF7DF6B), Color.White, Color(0xFFC3B2F5))
    val centerCols = listOf(Color(0xFFF2A93B), Color(0xFF8A5A34), Color(0xFFF2A93B), Color(0xFFF2A93B))
    for (i in 0 until 11) {
        val x = hash01(i, 781) * w
        val y = h * (0.72f + hash01(i, 782) * 0.24f)
        drawGFlower(Offset(x, y), 16f + hash01(i, 783) * 13f,
            petalCols[i % 4], centerCols[i % 4],
            0.6f + 0.4f * sin(t * 0.7f + i * 1.8f), t, i)
    }
    drawGGrass(t, 784, 52, Color(0xFF6B9A44), 0.8f, 1.0f, h * 0.105f)
    drawGGrass(t, 785, 24, Color(0xFF8ABA5A), 0.45f, 0.70f, h * 0.045f)
    val bx = w * 0.24f; val by = h * 0.86f
    drawCircle(Color(0xFFB5503A), 30f, Offset(bx, by))
    drawCircle(Color(0xFF8A3A2A), 30f, Offset(bx, by), style = Stroke(width = 3f))
    drawCircle(Color(0xFF8A3A2A), 20f, Offset(bx, by), style = Stroke(width = 2f))
    for ((dx, dy) in listOf(-8f to -8f, 8f to -8f, -8f to 8f, 8f to 8f)) {
        drawCircle(Color(0xFF5C2418), 3.6f, Offset(bx + dx, by + dy))
    }
    val tx = w * 0.78f; val ty = h * 0.88f
    val thimble = Path().apply {
        moveTo(tx - 26f, ty); lineTo(tx - 19f, ty - 46f)
        quadraticBezierTo(tx, ty - 58f, tx + 19f, ty - 46f)
        lineTo(tx + 26f, ty); close()
    }
    drawPath(thimble, Brush.horizontalGradient(
        listOf(Color(0xFF9AB4C4), Color(0xFFE8F2F7), Color(0xFF8AA4B4)),
        startX = tx - 26f, endX = tx + 26f))
    for (r in 0 until 3) for (c in -2..2) {
        drawCircle(Color(0xFF6B8494), 2.4f,
            Offset(tx + c * 10f, ty - 12f - r * 13f + abs(c) * 2f))
    }
    val ladyU = (t * 0.05f) % 1f
    val lx = w * (0.05f + ladyU * 0.16f)
    val ly = h * 0.20f - ladyU * h * 0.06f + sin(t * 2.6f) * 1.6f
    rotate(-18f, Offset(lx, ly)) {
        drawGLeaf(Offset(lx, ly + 14f), 52f, 90f, Color(0xFF5C9A44), 0.9f)
        drawCircle(Color(0xFFD93A2E), 11f, Offset(lx, ly))
        drawLine(Color(0xFF2C1A12), Offset(lx, ly - 11f), Offset(lx, ly + 11f),
            strokeWidth = 2.4f, cap = StrokeCap.Round)
        for ((dx, dy) in listOf(-5f to -4f, 5f to -4f, -6f to 4f, 6f to 4f, -3f to 8f, 3f to 8f)) {
            drawCircle(Color(0xFF2C1A12), 2.2f, Offset(lx + dx, ly + dy))
        }
        drawCircle(Color(0xFF2C1A12), 5f, Offset(lx + 11f, ly))
    }
    val (btx, bty) = GhibliGeometry.wanderPos(4, t * 1.4f, w, h)
    val wing = 0.35f + 0.65f * abs(sin(t * 9f))
    for (side in floatArrayOf(-1f, 1f)) {
        drawOval(Color(0xFFF2A93B).copy(alpha = 0.9f),
            topLeft = Offset(btx + side * 13f * wing - 13f * wing, bty - 15f),
            size = Size(26f * wing, 20f))
        drawOval(Color(0xFF8A5AD8).copy(alpha = 0.85f),
            topLeft = Offset(btx + side * 10f * wing - 10f * wing, bty + 2f),
            size = Size(20f * wing, 15f))
    }
    drawLine(Color(0xFF3A2C20), Offset(btx, bty - 11f), Offset(btx, bty + 11f),
        strokeWidth = 3.6f, cap = StrokeCap.Round)
    for (i in 0 until 26) {
        val tw = 0.3f + 0.7f * abs(sin(t * 1.2f + i * 2.1f))
        drawCircle(Color(0xFFFFE98A).copy(alpha = 0.65f * tw),
            1.6f + hash01(i, 786) * 2.2f,
            Offset((hash01(i, 787) + sin(t * 0.2f + i) * 0.015f) * w, hash01(i, 788) * h))
    }
}

private fun DrawScope.drawWhisperBackdrop(t: Float) {
    val w = size.width; val h = size.height
    gGrad(listOf(0f to Color(0xFF7A4A6A), 0.42f to Color(0xFFA85438),
        0.72f to Color(0xFFC47A34), 1f to Color(0xFF4F3520)))
    drawGStars(t, 26, 791, 0.24f, Color(0xFFFFE3C8))
    gGlow(Offset(w * 0.74f, h * 0.60f), minOf(w, h) * 0.36f, Color(0xFFFFCA7A), 0.55f)
    drawCircle(Color(0xFFFFE3A3), minOf(w, h) * 0.075f, Offset(w * 0.74f, h * 0.60f))
    drawGHills(t, listOf(
        0.72f to Color(0xFF7A5A6B).copy(alpha = 0.72f),
        0.84f to Color(0xFF5C4652).copy(alpha = 0.88f)))
    val roofCols = listOf(Color(0xFF3A2C3E), Color(0xFF453246), Color(0xFF33283A))
    val houseCols = listOf(Color(0xFF7A5A4A), Color(0xFF856452), Color(0xFF6E5244))
    for (i in 0 until 8) {
        val bw = w / 8
        val x = i * bw
        val bh = h * (0.16f + hash01(i, 792) * 0.12f)
        val base = h * 1.02f
        drawRect(houseCols[i % 3], topLeft = Offset(x + 2f, base - bh), size = Size(bw - 4f, bh))
        val roof = Path().apply {
            moveTo(x - 4f, base - bh)
            lineTo(x + bw / 2, base - bh - bh * 0.34f)
            lineTo(x + bw + 4f, base - bh)
            close()
        }
        drawPath(roof, roofCols[i % 3])
        drawGWindows(x + 6f, base - bh + 8f, bw - 12f, bh * 0.7f, t, 793 + i, 2, 3, Color(0xFFFFD9A0))
    }
    val towerX = w * 0.16f; val towerTop = h * 0.44f
    drawRect(Color(0xFF5C4238), topLeft = Offset(towerX - 22f, towerTop + 40f),
        size = Size(44f, h - towerTop))
    val spire = Path().apply {
        moveTo(towerX - 30f, towerTop + 42f); lineTo(towerX, towerTop - 34f)
        lineTo(towerX + 30f, towerTop + 42f); close()
    }
    drawPath(spire, Color(0xFF33283A))
    val clockC = Offset(towerX, towerTop + 70f)
    gGlow(clockC, 40f, Color(0xFFFFD9A0), 0.5f)
    drawCircle(Color(0xFFFFF0D2), 23f, clockC)
    drawCircle(Color(0xFF8A5A34), 23f, clockC, style = Stroke(width = 3f))
    for (i in 0 until 12) {
        val a = i / 12f * 2f * PI.toFloat()
        drawLine(Color(0xFF8A5A34),
            Offset(clockC.x + cos(a) * 18f, clockC.y + sin(a) * 18f),
            Offset(clockC.x + cos(a) * 21f, clockC.y + sin(a) * 21f),
            strokeWidth = 2f, cap = StrokeCap.Round)
    }
    val minA = -PI.toFloat() / 2 + t * 0.10f
    val hourA = -PI.toFloat() / 2 + 5.6f + t * 0.008f
    drawLine(Color(0xFF3A2412), clockC,
        Offset(clockC.x + cos(hourA) * 12f, clockC.y + sin(hourA) * 12f),
        strokeWidth = 3.6f, cap = StrokeCap.Round)
    drawLine(Color(0xFF3A2412), clockC,
        Offset(clockC.x + cos(minA) * 18f, clockC.y + sin(minA) * 18f),
        strokeWidth = 2.6f, cap = StrokeCap.Round)
    drawGCat(Offset(w * 0.56f, h * 0.875f), 24f, Color(0xFF2C1E28), t)
    for (i in 0 until 8) {
        val speed = 0.012f + hash01(i, 794) * 0.03f
        val y = h - (((hash01(i, 795) + t * speed) % 1f) * (h + 60f) - 30f)
        val x = hash01(i, 796) * w + sin(t * 0.9f + hash01(i, 797) * 12f) * 26f
        drawGNote(Offset(x, y), 8f + hash01(i, 798) * 7f,
            if (hash01(i, 799) > 0.5f) Color(0xFFFFE3A3) else Color(0xFFF2A8C4),
            0.8f, sin(t * 1.2f + i * 2) * 14f)
    }
    for (i in 0 until 5) {
        val speed = 0.010f + hash01(i, 800) * 0.026f
        val y = ((hash01(i, 801) + t * speed) % 1f) * (h + 60f) - 30f
        val x = hash01(i, 802) * w + sin(t * 0.7f + hash01(i, 803) * 10f) * 34f
        rotate(sin(t * 1.4f + i * 2.3f) * 40f, Offset(x, y)) {
            drawRoundRect(Color(0xFFFFF6EA).copy(alpha = 0.88f),
                topLeft = Offset(x - 14f, y - 18f), size = Size(28f, 36f),
                cornerRadius = CornerRadius(3f))
            for (k in 0 until 5) {
                drawLine(Color(0xFFB4A082).copy(alpha = 0.7f),
                    Offset(x - 9f, y - 10f + k * 6f), Offset(x + 9f, y - 10f + k * 6f),
                    strokeWidth = 1.6f, cap = StrokeCap.Round)
            }
        }
    }
    val sag = h * 0.05f
    val wire = Path().apply {
        moveTo(-8f, h * 0.055f)
        quadraticBezierTo(w / 2, h * 0.055f + sag * 2, w + 8f, h * 0.055f)
    }
    drawPath(wire, Color(0xFF2C1E14).copy(alpha = 0.7f),
        style = Stroke(width = 2f, cap = StrokeCap.Round))
    for (i in 0 until 11) {
        val f = (i + 0.5f) / 11f
        val bx = f * w
        val by = GhibliGeometry.lanternStringY(f, h * 0.055f, sag)
        gGlow(Offset(bx, by + 9f), 18f, Color(0xFFFFB347),
            0.4f + 0.25f * sin(t * 2.4f + i * 1.9f))
        drawLine(Color(0xFF2C1E14), Offset(bx, by), Offset(bx, by + 6f),
            strokeWidth = 2f, cap = StrokeCap.Round)
        drawCircle(Color(0xFFFFCA7A), 4.4f, Offset(bx, by + 10f))
    }
}

private fun DrawScope.drawWindBackdrop(t: Float) {
    val w = size.width; val h = size.height
    // Blue-to-gold sky (was flat cream — the plane vanished into it).
    gGrad(listOf(0f to Color(0xFFA8D4EE), 0.42f to Color(0xFFD8ECF2),
        0.74f to Color(0xFFF7E3B8), 1f to Color(0xFFF2D9A0)))
    gGlow(Offset(w * 0.80f, h * 0.14f), minOf(w, h) * 0.34f, Color(0xFFFFCA7A), 0.55f)
    drawCircle(Color(0xFFFFF0C0), minOf(w, h) * 0.07f, Offset(w * 0.80f, h * 0.14f))
    drawGCloudLayer(t, 801, 6, 0.05f, 42f, Color.White, 0.88f, 0.006f)
    drawGCloudLayer(t, 802, 5, 0.34f, 54f, Color.White, 0.62f, 0.010f)
    for (i in 0 until 6) {
        val x = ((hash01(i, 804) + t * 0.030f) % 1.3f - 0.15f) * w
        val y = h * (0.12f + hash01(i, 805) * 0.42f)
        val len = 44f + hash01(i, 806) * 60f
        val streak = Path().apply {
            moveTo(x, y)
            quadraticBezierTo(x + len * 0.5f, y - 6f + sin(t * 1.6f + i * 2) * 4f, x + len, y)
        }
        drawPath(streak, Color.White.copy(alpha = 0.42f),
            style = Stroke(width = 2.4f, cap = StrokeCap.Round))
    }
    // Gentle looping flight, heading clamped; mirrored when heading
    // left so the plane always faces travel without looping vertical.
    val pu = (t * 0.024f) % 1f
    val (fx, fy) = GhibliGeometry.flightPos(pu, w, h)
    for (k in 16 downTo 1) {
        val (tx, ty) = GhibliGeometry.flightPos(pu - k * 0.006f, w, h)
        val (nx, ny) = GhibliGeometry.flightPos(pu - (k - 1) * 0.006f, w, h)
        drawLine(Color.White.copy(alpha = 0.55f * (1f - k / 17f)),
            Offset(tx, ty + 10f), Offset(nx, ny + 10f),
            strokeWidth = 2f + k * 0.55f, cap = StrokeCap.Round)
    }
    val heading = GhibliGeometry.flightHeading(pu, w, h)
    val planeS = minOf(w, h) * 0.115f
    if (cos(heading) >= 0f) {
        drawGPlane(Offset(fx, fy), planeS,
            heading.coerceIn(-0.42f, 0.42f) * 57.3f, t, true)
    } else {
        // Mirror around the plane's x so nose points left.
        val flipped = if (heading > 0f) PI.toFloat() - heading else -PI.toFloat() - heading
        scale(scaleX = -1f, scaleY = 1f, pivot = Offset(fx, fy)) {
            drawGPlane(Offset(fx, fy), planeS,
                flipped.coerceIn(-0.42f, 0.42f) * 57.3f, t, true)
        }
    }
    for (i in 0 until 3) {
        val x = ((hash01(i, 807) + t * 0.014f) % 1.24f - 0.12f) * w
        val y = h * (0.16f + hash01(i, 808) * 0.36f) + sin(t * 1.3f + i * 2.1f) * 14f
        drawGPaperPlane(Offset(x, y), 13f + hash01(i, 809) * 9f,
            sin(t * 1.1f + i * 1.9f) * 17f, 0.92f)
    }
    for (i in 0 until 4) {
        val x = ((hash01(i, 810) + t * 0.011f) % 1.2f - 0.1f) * w
        drawGBird(Offset(x, h * (0.20f + hash01(i, 811) * 0.26f) + sin(t * 1.5f + i * 2) * 9f),
            12f + hash01(i, 812) * 8f, t, i, Color(0xFF6B543C).copy(alpha = 0.7f))
    }
    drawGHills(t, listOf(
        0.80f to Color(0xFF9AB88C).copy(alpha = 0.75f),
        0.89f to Color(0xFF5E8A6B)))
    // Field stripes on the near hill.
    for (i in 0 until 6) {
        val x0 = w * (i / 6f)
        drawLine(Color(0xFF4C7A58).copy(alpha = 0.35f),
            Offset(x0, h * 0.93f), Offset(x0 + w * 0.10f, h), 3f, StrokeCap.Round)
    }
    val flowerCols = listOf(Color(0xFFF2A8C4), Color(0xFFFFE98A), Color.White)
    for (i in 0 until 22) {
        drawCircle(flowerCols[i % 3], 2.2f + hash01(i, 813) * 2.2f,
            Offset(hash01(i, 814) * w, h * (0.91f + hash01(i, 815) * 0.08f)))
    }
    drawGGrass(t, 816, 36, Color(0xFF4C7A58), 0.8f, 1.0f, h * 0.055f)
}

// ---------- home motif icons ----------

fun DrawScope.drawGhibliMotif(kind: GhibliKind, center: Offset, r: Float) {
    val t = 2.6f
    when (kind) {
        GhibliKind.TOTORO -> {
            drawGLeaf(center, r * 1.05f, -14f, Color(0xFF3E7D4E), 1f)
            drawSoot(center, r * 0.62f, t, 3)
        }
        GhibliKind.BATHHOUSE -> {
            drawLantern(center, r * 0.66f, 1f, t, 2)
            drawGRoof(center.x, center.y - r * 0.72f, r * 2.1f, r * 0.42f,
                Color(0xFF3A1C14), Color(0xFF7A3E2C))
        }
        GhibliKind.HOWL -> {
            gGlow(center, r * 1.2f, Color(0xFFFF9A4C), 0.4f)
            drawRoundRect(Color(0xFF6B5A72),
                topLeft = Offset(center.x - r * 0.72f, center.y - r * 0.2f),
                size = Size(r * 1.44f, r * 0.95f), cornerRadius = CornerRadius(r * 0.2f))
            val roof = Path().apply {
                moveTo(center.x - r * 0.5f, center.y - r * 0.2f)
                lineTo(center.x, center.y - r * 0.95f)
                lineTo(center.x + r * 0.5f, center.y - r * 0.2f)
                close()
            }
            drawPath(roof, Color(0xFF8A4A52))
            drawSparkle(Offset(center.x + r * 0.62f, center.y - r * 0.72f),
                r * 0.34f, Color(0xFFF2D98C))
            drawSparkle(Offset(center.x - r * 0.68f, center.y + r * 0.42f),
                r * 0.26f, Color(0xFFE88BB0))
        }
        GhibliKind.KIKI -> {
            drawGBow(Offset(center.x, center.y - r * 0.28f), r * 0.62f, Color(0xFFB82E2E))
            drawGBroom(Offset(center.x, center.y + r * 0.55f), r * 0.78f, -8f, t)
        }
        GhibliKind.PONYO -> {
            for (i in 0 until 3) {
                drawArc(listOf(Color(0xFF7DD3FC), Color(0xFF5AB8E8), Color(0xFFBFEFFF))[i],
                    startAngle = 130f, sweepAngle = 245f, useCenter = false,
                    topLeft = Offset(center.x - r * (0.95f - i * 0.24f),
                        center.y - r * (0.95f - i * 0.24f)),
                    size = Size(r * 2 * (0.95f - i * 0.24f), r * 2 * (0.95f - i * 0.24f)),
                    style = Stroke(width = r * 0.30f, cap = StrokeCap.Round))
            }
            drawGFish(center, r * 1.05f, 1f, Color(0xFFFF9A6B), Color(0xFF2E6F9E), t, 1)
        }
        GhibliKind.LAPUTA -> {
            drawGIsland(center.x, center.y - r * 0.15f, r * 1.9f, t, 1,
                Color(0xFF2A3C5C), Color(0xFF3E7D4E), Color(0xFFFFD9A0), true)
            drawSparkle(Offset(center.x, center.y + r * 0.82f), r * 0.30f,
                Color(0xFF64D8CB))
        }
        GhibliKind.MONONOKE -> {
            drawRoundRect(Color(0xFF6B5236),
                topLeft = Offset(center.x - r * 0.95f, center.y + r * 0.45f),
                size = Size(r * 1.9f, r * 0.34f), cornerRadius = CornerRadius(r * 0.17f))
            drawKodama(Offset(center.x, center.y + r * 0.30f), r * 0.72f, t, 2, true)
            drawFern(Offset(center.x - r * 0.8f, center.y + r * 0.85f), r * 0.8f,
                0.4f, Color(0xFF2E633F), 0.9f, t, 1)
        }
        GhibliKind.ARRIETTY -> {
            for (i in 0 until 3) {
                val a = -PI.toFloat() / 2 + (i - 1) * 1.15f
                val lx = center.x + cos(a) * r * 0.52f
                val ly = center.y + sin(a) * r * 0.52f
                rotate(a * 57.3f + 90f, Offset(lx, ly)) {
                    drawOval(Color(0xFF5C9A44),
                        topLeft = Offset(lx - r * 0.42f, ly - r * 0.52f),
                        size = Size(r * 0.84f, r * 1.04f))
                }
            }
            drawGFlower(Offset(center.x + r * 0.55f, center.y + r * 0.5f), r * 0.42f,
                Color(0xFFF2A8C4), Color(0xFFF2A93B), 1f, t, 1)
            drawDroplet(Offset(center.x - r * 0.3f, center.y - r * 0.55f), r * 0.24f, alpha = 0.95f)
        }
        GhibliKind.WHISPER -> {
            drawCircle(Color(0xFF614228), r * 0.95f, center)
            drawCircle(Color(0xFF8A5A34), r * 0.95f, center, style = Stroke(width = r * 0.14f))
            drawLine(Color(0xFF8A5A34), Offset(center.x - r * 0.95f, center.y),
                Offset(center.x + r * 0.95f, center.y), strokeWidth = r * 0.10f)
            drawLine(Color(0xFF8A5A34), Offset(center.x, center.y - r * 0.95f),
                Offset(center.x, center.y + r * 0.95f), strokeWidth = r * 0.10f)
            drawGNote(center, r * 0.62f, Color(0xFFFFE3A3), 1f, -6f)
        }
        GhibliKind.WIND -> {
            drawGPlane(center, r * 0.78f, -14f, t, true)
            drawGPaperPlane(Offset(center.x - r * 0.55f, center.y + r * 0.62f),
                r * 0.36f, -10f, 0.95f)
        }
    }
}

// ---------- mini-player song bar ----------

private fun ghibliBarStops(kind: GhibliKind): Pair<Color, Color> = when (kind) {
    GhibliKind.TOTORO -> Color(0xFF274A2E) to Color(0xFF1D3A24)
    GhibliKind.BATHHOUSE -> Color(0xFF57241A) to Color(0xFF431A12)
    GhibliKind.HOWL -> Color(0xFFF4F2FB) to Color(0xFFDFE4F7)
    GhibliKind.KIKI -> Color(0xFFFFFAF2) to Color(0xFFFBEEDD)
    GhibliKind.PONYO -> Color(0xFF0F5F96) to Color(0xFF0A4D80)
    GhibliKind.LAPUTA -> Color(0xFF182842) to Color(0xFF101C30)
    GhibliKind.MONONOKE -> Color(0xFFF2F6EC) to Color(0xFFDCE8D8)
    GhibliKind.ARRIETTY -> Color(0xFFFFFDF0) to Color(0xFFF7F0D4)
    GhibliKind.WHISPER -> Color(0xFF4F3520) to Color(0xFF3D2817)
    GhibliKind.WIND -> Color(0xFFFFF8E6) to Color(0xFFF7E3B8)
}

fun DrawScope.drawGhibliBar(kind: GhibliKind, t: Float, progress: Float) {
    val w = size.width; val h = size.height
    val (c0, c1) = ghibliBarStops(kind)
    drawRect(Brush.verticalGradient(listOf(c0, c1), startY = 0f, endY = h))
    when (kind) {
        GhibliKind.TOTORO -> {
            for (i in 0 until 4) {
                val x = ((hash01(i, 881) + t * 0.010f) % 1.15f - 0.07f) * w
                drawGLeaf(Offset(x, h * 0.30f + sin(t + i * 2) * 5f), 9f,
                    sin(t * 1.2f + i * 2) * 60f, Color(0xFF5DA85E), 0.5f)
            }
            drawSoot(Offset(w * 0.92f, h * 0.40f), 13f, t, 5)
        }
        GhibliKind.BATHHOUSE -> {
            for (i in 0 until 6) {
                val f = (i + 0.5f) / 6f
                val y = GhibliGeometry.lanternStringY(f, h * 0.10f, h * 0.16f)
                drawLantern(Offset(f * w, y + 12f), 8f, 1f, t, i)
            }
        }
        GhibliKind.HOWL -> {
            drawCloudBlob(Offset(((t * 0.012f) % 1.3f - 0.15f) * w, h * 0.30f),
                54f, Color.White.copy(alpha = 0.7f))
            drawCloudBlob(Offset(((t * 0.008f + 0.55f) % 1.3f - 0.15f) * w, h * 0.62f),
                44f, Color(0xFFF2E8F7).copy(alpha = 0.6f))
            for (i in 0 until 5) {
                drawSparkle(Offset(hash01(i, 882) * w, hash01(i, 883) * h * 0.7f),
                    4f + hash01(i, 884) * 4f, Color(0xFFE88BB0).copy(alpha = 0.6f))
            }
        }
        GhibliKind.KIKI -> {
            val bx = ((t * 0.05f) % 1.3f - 0.15f) * w
            drawGBroom(Offset(bx, h * 0.34f), 30f, -6f, t)
            drawGBow(Offset(bx - 6f, h * 0.34f - 15f), 8f, Color(0xFFB82E2E))
            for (i in 0 until 3) {
                drawGBird(Offset(((hash01(i, 885) + t * 0.02f) % 1.2f - 0.1f) * w,
                    h * (0.18f + hash01(i, 886) * 0.3f)), 11f, t, i,
                    Color(0xFF5A463C).copy(alpha = 0.7f))
            }
        }
        GhibliKind.PONYO -> {
            drawGWaveBand(t, 0.55f, h * 0.10f, Color(0xFF2E8AC4), 0.65f, 1.8f, 0f)
            for (i in 0 until 4) {
                val dir = if (i % 2 == 0) 1f else -1f
                val fx = (((hash01(i, 887) + t * 0.03f * dir) % 1.25f + 1.25f) % 1.25f - 0.12f) * w
                drawGFish(Offset(fx, h * (0.30f + hash01(i, 888) * 0.35f)), 26f,
                    dir, listOf(Color(0xFFFF9A6B), Color(0xFFFFD166))[i % 2],
                    Color(0xFF2E6F9E), t, i)
            }
        }
        GhibliKind.LAPUTA -> {
            drawGStars(t, 22, 889, 0.8f, Color(0xFFD8ECFF))
            drawGIsland(w * 0.88f, h * 0.30f, 52f, t, 2,
                Color(0xFF2A3C5C), Color(0xFF3E7D4E), Color(0xFFFFD9A0), true)
            drawGCloudLayer(t, 890, 3, 0.72f, 34f, Color.White, 0.7f, 0.014f)
        }
        GhibliKind.MONONOKE -> {
            for (i in 0 until 3) {
                drawKodama(Offset(w * (0.80f + i * 0.075f), h * 0.62f), 11f,
                    t, i, i != 1)
            }
            drawFern(Offset(w * 0.06f, h), h * 0.72f, 0.4f,
                Color(0xFF2E633F), 0.8f, t, 1)
        }
        GhibliKind.ARRIETTY -> {
            for (i in 0 until 4) {
                drawGFlower(Offset(w * (0.72f + i * 0.075f), h * 0.55f), 10f,
                    listOf(Color(0xFFF2A8C4), Color(0xFFF7DF6B), Color.White,
                        Color(0xFFC3B2F5))[i % 4],
                    Color(0xFFF2A93B), 0.7f + 0.3f * sin(t + i * 2), t, i)
            }
            drawGGrass(t, 891, 26, Color(0xFF6B9A44), 0.7f, 1.0f, h * 0.4f)
        }
        GhibliKind.WHISPER -> {
            for (i in 0 until 4) {
                val x = ((hash01(i, 892) + t * 0.012f) % 1.16f - 0.08f) * w
                drawGNote(Offset(x, h * (0.35f + hash01(i, 893) * 0.3f) +
                    sin(t * 1.2f + i * 2) * 6f), 8f, Color(0xFFFFE3A3), 0.9f,
                    sin(t + i * 2) * 12f)
            }
            drawGCat(Offset(w * 0.93f, h * 0.92f), 15f, Color(0xFF2C1E28), t)
        }
        GhibliKind.WIND -> {
            val px = ((t * 0.05f) % 1.35f - 0.17f) * w
            val py = h * 0.40f + sin(t * 1.4f) * h * 0.12f
            for (k in 6 downTo 1) {
                drawCircle(Color.White.copy(alpha = 0.4f * (1f - k / 7f)),
                    2f + k * 0.8f,
                    Offset(px - k * 15f, py + sin((t - k * 0.4f) * 1.4f) * h * 0.12f))
            }
            drawGPlane(Offset(px, py), 24f, sin(t * 1.4f) * 10f, t, true)
            drawGPaperPlane(Offset(((t * 0.03f + 0.4f) % 1.24f - 0.12f) * w, h * 0.66f),
                13f, sin(t * 1.2f) * 14f, 0.9f)
        }
    }
    // Progress line along the bottom edge, in-scene per theme.
    val y = h - 2.5f
    drawLine(Color.Black.copy(alpha = 0.18f), Offset(0f, y), Offset(w, y),
        strokeWidth = 5f, cap = StrokeCap.Round)
    val filled = w * progress.coerceIn(0f, 1f)
    val (from, to) = when (kind) {
        GhibliKind.TOTORO -> Color(0xFF5DA85E) to Color(0xFF9ED67E)
        GhibliKind.BATHHOUSE -> Color(0xFFE4572E) to Color(0xFFF2A93B)
        GhibliKind.HOWL -> Color(0xFF4A5CC0) to Color(0xFFE88BB0)
        GhibliKind.KIKI -> Color(0xFFB82E2E) to Color(0xFFF2A93B)
        GhibliKind.PONYO -> Color(0xFF7DD3FC) to Color(0xFFFF8A5C)
        GhibliKind.LAPUTA -> Color(0xFF64D8CB) to Color(0xFFF2D98C)
        GhibliKind.MONONOKE -> Color(0xFF2E633F) to Color(0xFF8BD17C)
        GhibliKind.ARRIETTY -> Color(0xFF4F6A16) to Color(0xFFE88BB0)
        GhibliKind.WHISPER -> Color(0xFFC96F4A) to Color(0xFFE8A84C)
        GhibliKind.WIND -> Color(0xFF8A5514) to Color(0xFF5E8A6B)
    }
    if (filled > 0f) {
        drawLine(
            Brush.horizontalGradient(listOf(from, to), startX = 0f, endX = maxOf(filled, 1f)),
            Offset(0f, y), Offset(filled, y), strokeWidth = 5f, cap = StrokeCap.Round)
    }
    // Sheen drifting over the played part.
    if (filled > 24f) {
        val sx = ((t * 0.25f) % 1.3f - 0.15f) * filled
        drawLine(Color.White.copy(alpha = 0.55f), Offset(sx - 14f, y),
            Offset(sx + 14f, y), strokeWidth = 5f, cap = StrokeCap.Round)
    }
    // Playhead glyph rides the line.
    val hx = filled
    when (kind) {
        GhibliKind.TOTORO -> drawSoot(Offset(hx, y - 7f), 7f, t, 8)
        GhibliKind.BATHHOUSE -> drawLantern(Offset(hx, y - 9f), 6f, 1f, t, 8)
        GhibliKind.HOWL -> drawSparkle(Offset(hx, y - 8f), 8f, Color(0xFFFFD9A0))
        GhibliKind.KIKI -> drawGBow(Offset(hx, y - 8f), 6f, Color(0xFFB82E2E))
        GhibliKind.PONYO -> drawDroplet(Offset(hx, y - 9f), 7f, alpha = 0.95f)
        GhibliKind.LAPUTA -> drawSparkle(Offset(hx, y - 8f), 8f, Color(0xFF64D8CB))
        GhibliKind.MONONOKE -> drawKodama(Offset(hx, y - 2f), 8f, t, 8, true)
        GhibliKind.ARRIETTY -> drawGFlower(Offset(hx, y - 12f), 7f,
            Color(0xFFF2A8C4), Color(0xFFF2A93B), 1f, t, 8)
        GhibliKind.WHISPER -> drawGNote(Offset(hx, y - 8f), 7f,
            Color(0xFFFFE3A3), 1f, -6f)
        GhibliKind.WIND -> drawGPaperPlane(Offset(hx, y - 8f), 10f,
            sin(t * 1.4f) * 10f, 0.95f)
    }
}

// ---------- themed seek bar ----------

/**
 * Themed seek scene between [x0] and [x1] around centre line [cy].
 * [unit] is the motif scale unit — one dp in px, see
 * [GhibliGeometry.seekUnitPx]. It is NOT a coordinate: passing the
 * playhead X here (the v4.2 bug) scales every motif by hundreds.
 */
fun DrawScope.drawGhibliSeek(kind: GhibliKind, t: Float, progress: Float,
                             x0: Float, x1: Float, cy: Float, unit: Float) {
    val p = progress.coerceIn(0f, 1f)
    val hx = x0 + (x1 - x0) * p
    when (kind) {
        GhibliKind.TOTORO -> {
            val branch = Path().apply {
                moveTo(x0, cy + unit * 2)
                quadraticBezierTo((x0 + x1) / 2, cy + unit * 6, x1, cy + unit * 2)
            }
            drawPath(branch, Color(0xFF5C4230),
                style = Stroke(width = unit * 4.5f, cap = StrokeCap.Round))
            for (i in 0 until 7) {
                val lx = x0 + (x1 - x0) * (i + 0.5f) / 7f
                drawGLeaf(Offset(lx, cy + unit * 6), unit * 6, 128f,
                    Color(0xFF3E7D4E), 0.8f)
            }
            drawLine(Color(0xFF9ED67E), Offset(x0, cy + unit * 2),
                Offset(hx, cy + unit * 2 + sin(p * PI.toFloat()) * unit * 2),
                strokeWidth = unit * 2.4f, cap = StrokeCap.Round)
            val walk = abs(sin(t * 4.4f)) * unit * 3
            drawSoot(Offset(hx, cy - unit * 6 - walk), unit * 8, t, 3)
            drawGLeaf(Offset(x1, cy - unit * 4), unit * 6, -20f,
                Color(0xFFE8C872), 0.95f)
        }
        GhibliKind.BATHHOUSE -> {
            val sag = unit * 8
            val wire = Path().apply {
                moveTo(x0, cy - unit * 8)
                quadraticBezierTo((x0 + x1) / 2, cy - unit * 8 + sag * 2, x1, cy - unit * 8)
            }
            drawPath(wire, Color(0xFF3A2418).copy(alpha = 0.75f),
                style = Stroke(width = unit * 1.6f, cap = StrokeCap.Round))
            val n = 9
                        for (i in 0 until n) {
                val f = (i + 0.5f) / n
                val lx = x0 + (x1 - x0) * f
                val ly = GhibliGeometry.lanternStringY(f, cy - unit * 8, sag)
                drawLantern(Offset(lx, ly + unit * 8), unit * 7.5f,
                    if (GhibliGeometry.isLit(i, n, p)) 1f else 0.18f, t, i)
            }
            drawSparkle(Offset(hx, cy + unit * 6), unit * 6, Color(0xFFFFD9A0))
        }
        GhibliKind.HOWL -> {
            drawLine(Color(0xFF8A92C8).copy(alpha = 0.55f), Offset(x0, cy + unit * 4),
                Offset(x1, cy + unit * 4), strokeWidth = unit * 3, cap = StrokeCap.Round)
            drawLine(
                Brush.horizontalGradient(listOf(Color(0xFF4A5CC0), Color(0xFFE88BB0)),
                    startX = x0, endX = maxOf(hx, x0 + 1f)),
                Offset(x0, cy + unit * 4), Offset(hx, cy + unit * 4),
                strokeWidth = unit * 4, cap = StrokeCap.Round)
            val n = 8
                        for (i in 0 until n) {
                val fx = x0 + (x1 - x0) * (i + 0.5f) / n
                val on = GhibliGeometry.isLit(i, n, p)
                val flame = unit * (if (on) 7f + sin(t * 5f + i * 2.3f) * 1.6f else 3.6f)
                val path = Path().apply {
                    moveTo(fx, cy - flame)
                    quadraticBezierTo(fx + unit * 4.5f, cy + unit * 1, fx, cy + unit * 4)
                    quadraticBezierTo(fx - unit * 4.5f, cy + unit * 1, fx, cy - flame)
                    close()
                }
                drawPath(path, (if (on) Color(0xFFFF9A4C) else Color(0xFFB9C4DE))
                    .copy(alpha = if (on) 0.95f else 0.55f))
                if (on) drawCircle(Color(0xFFFFE3A3), unit * 2.6f,
                    Offset(fx, cy + unit * 1.5f))
            }
            rotate(t * 60f, Offset(hx, cy - unit * 8)) {
                drawSparkle(Offset(hx, cy - unit * 8), unit * 8, Color(0xFFFFD9A0))
            }
        }
        GhibliKind.KIKI -> {
            val route = Path().apply {
                var x = x0
                while (x <= x1) {
                    val f = (x - x0) / (x1 - x0)
                    val y = GhibliGeometry.routeY(f, cy, unit * 7)
                    if (x == x0) moveTo(x, y) else lineTo(x, y)
                    x += unit * 6
                }
            }
            drawPath(route, Color(0xFFB82E2E).copy(alpha = 0.45f),
                style = Stroke(width = unit * 2.6f, cap = StrokeCap.Round,
                    pathEffect = androidx.compose.ui.graphics.PathEffect
                        .dashPathEffect(floatArrayOf(unit * 7, unit * 7), -t * unit * 22)))
            val hy = GhibliGeometry.routeY(p, cy, unit * 7)
            for (k in 1..4) {
                val bf = maxOf(0f, p - k * 0.035f)
                drawSparkle(Offset(x0 + (x1 - x0) * bf,
                    GhibliGeometry.routeY(bf, cy, unit * 7) + sin(t * 3f + k) * unit * 3),
                    unit * (5.5f - k), Color(0xFFE88BB0).copy(alpha = 0.6f - k * 0.11f))
            }
            drawGParcel(Offset(hx, hy), unit * 8, sin(t * 2.4f) * 7f)
            drawGBow(Offset(hx - unit * 7, hy - unit * 10), unit * 5.5f, Color(0xFFB82E2E))
            drawSparkle(Offset(x1, GhibliGeometry.routeY(1f, cy, unit * 7)),
                unit * 6, Color(0xFFF2A93B))
        }
        GhibliKind.PONYO -> {
            val band = Path().apply {
                moveTo(x0, cy + unit * 12)
                var x = x0
                while (x <= x1) {
                    val f = (x - x0) / (x1 - x0)
                    lineTo(x, GhibliGeometry.crestY(f, cy, unit * 8, t, true))
                    x += unit * 6
                }
                lineTo(x1, cy + unit * 12)
                close()
            }
            drawPath(band, Brush.verticalGradient(
                listOf(Color(0xFF3D9FD8), Color(0xFF0F5F96)),
                startY = cy - unit * 10, endY = cy + unit * 12))
            val crest = Path().apply {
                var x = x0
                while (x <= hx) {
                    val f = (x - x0) / (x1 - x0)
                    val y = GhibliGeometry.crestY(f, cy, unit * 8, t, true)
                    if (x == x0) moveTo(x, y) else lineTo(x, y)
                    x += unit * 6
                }
            }
            drawPath(crest, Color(0xFFEAF7FF),
                style = Stroke(width = unit * 3.4f, cap = StrokeCap.Round))
            for (i in 0 until 6) {
                val f = hash01(i, 899) * p
                drawBubble(Offset(x0 + (x1 - x0) * f,
                    cy + unit * 3 + sin(t * 2f + i * 2.4f) * unit * 3),
                    unit * (2.5f + hash01(i, 900) * 3f), alpha = 0.85f)
            }
            val hy = GhibliGeometry.crestY(p, cy, unit * 8, t, true)
            drawGFish(Offset(hx, hy + unit * 7), unit * 15, 1f,
                Color(0xFFFF9A6B), Color(0xFF2E6F9E), t, 2)
            drawDroplet(Offset(hx, hy - unit * 6), unit * 7, alpha = 0.97f)
        }
        GhibliKind.LAPUTA -> {
            drawLine(Color(0xFF64D8CB).copy(alpha = 0.4f), Offset(x0, cy + unit * 3),
                Offset(x1, cy + unit * 3), strokeWidth = unit * 3, cap = StrokeCap.Round)
            drawLine(
                Brush.horizontalGradient(listOf(Color(0xFF64D8CB), Color(0xFFF2D98C)),
                    startX = x0, endX = maxOf(hx, x0 + 1f)),
                Offset(x0, cy + unit * 3), Offset(hx, cy + unit * 3),
                strokeWidth = unit * 3.6f, cap = StrokeCap.Round)
            val n = 9
                        for (i in 0 until n) {
                val fx = x0 + (x1 - x0) * (i + 0.5f) / n
                val on = GhibliGeometry.isLit(i, n, p)
                val s = unit * if (on) 8f else 5.5f
                val fy = cy - unit * 6 + sin(t * 1.6f + i * 1.4f) * unit * 2.4f
                if (on) gGlow(Offset(fx, fy), unit * 16, Color(0xFF64D8CB), 0.35f)
                rotate(sin(t * 1.8f + i * 2.1f) * 24f, Offset(fx, fy)) {
                    val shard = Path().apply {
                        moveTo(fx, fy - s); lineTo(fx + s * 0.42f, fy)
                        lineTo(fx, fy + s); lineTo(fx - s * 0.42f, fy); close()
                    }
                    drawPath(shard, (if (on) Color(0xFF64D8CB) else Color(0xFF7FA8B8))
                        .copy(alpha = if (on) 0.95f else 0.5f))
                }
            }
            rotate(t * 50f, Offset(hx, cy - unit * 11)) {
                drawSparkle(Offset(hx, cy - unit * 11), unit * 8, Color(0xFFF2D98C))
            }
        }
        GhibliKind.MONONOKE -> {
            drawRoundRect(Color(0xFF6B5236),
                topLeft = Offset(x0 - unit * 4, cy + unit * 3),
                size = Size(x1 - x0 + unit * 8, unit * 9),
                cornerRadius = CornerRadius(unit * 4.5f))
            drawRoundRect(Color(0xFF5C8C4E).copy(alpha = 0.8f),
                topLeft = Offset(x0 - unit * 4, cy + unit * 1),
                size = Size(x1 - x0 + unit * 8, unit * 5),
                cornerRadius = CornerRadius(unit * 2.5f))
            val n = 7
                        for (i in 0 until n) {
                val fx = x0 + (x1 - x0) * (i + 0.5f) / n
                drawKodama(Offset(fx, cy - unit * 2), unit * 9, t, i,
                    GhibliGeometry.isLit(i, n, p))
            }
            drawSparkle(Offset(hx, cy - unit * 13), unit * 6, Color(0xFFEFF7D8))
        }
        GhibliKind.ARRIETTY -> {
            val vine = Path().apply {
                var x = x0
                while (x <= x1) {
                    val f = (x - x0) / (x1 - x0)
                    val y = cy + unit * 8 + sin(f * PI.toFloat() * 4f + t * 0.8f) * unit * 2.4f
                    if (x == x0) moveTo(x, y) else lineTo(x, y)
                    x += unit * 6
                }
            }
            drawPath(vine, Color(0xFF5C8A3E),
                style = Stroke(width = unit * 2.8f, cap = StrokeCap.Round))
            val n = 7
                        val petalCols = listOf(Color(0xFFF2A8C4), Color(0xFFF7DF6B),
                Color.White, Color(0xFFC3B2F5))
            for (i in 0 until n) {
                val fx = x0 + (x1 - x0) * (i + 0.5f) / n
                drawGFlower(Offset(fx, cy - unit * 3), unit * 8.5f,
                    petalCols[i % 4], Color(0xFFF2A93B),
                    GhibliGeometry.bloomOpen(i, n, p), t, i)
            }
            drawSparkle(Offset(hx, cy - unit * 12), unit * 6, Color(0xFFF2A8C4))
        }
        GhibliKind.WHISPER -> {
            for (k in 0 until 5) {
                val y = cy - unit * 7 + k * unit * 3.6f
                drawLine(Color(0xFFFFE3A3).copy(alpha = if (k == 2) 0.75f else 0.4f),
                    Offset(x0, y), Offset(x1, y),
                    strokeWidth = unit * 1.5f, cap = StrokeCap.Round)
            }
            val n = 9
            for (i in 0 until n) {
                val f = (i + 0.5f) / n
                val fx = x0 + (x1 - x0) * f
                val line = GhibliGeometry.noteLine(i)
                val ny = cy - unit * 7 + line * unit * 3.6f
                val on = f <= p
                if (on) {
                    drawGNote(Offset(fx, ny), unit * 6.5f, Color(0xFFFFE3A3), 1f, -6f)
                } else {
                    drawCircle(Color(0xFFFFE3A3).copy(alpha = 0.30f), unit * 2.6f,
                        Offset(fx, ny))
                }
            }
            val bob = sin(t * 2.2f) * unit * 2
            gGlow(Offset(hx, cy - unit * 3 + bob), unit * 17, Color(0xFFE8A84C), 0.45f)
            drawGNote(Offset(hx, cy - unit * 3 + bob), unit * 9,
                Color(0xFFFFF0D2), 1f, sin(t * 1.8f) * 10f)
        }
        GhibliKind.WIND -> {
            val trail = Path().apply {
                var x = x0
                while (x <= x1) {
                    val f = (x - x0) / (x1 - x0)
                    val y = GhibliGeometry.routeY(f, cy, unit * 8)
                    if (x == x0) moveTo(x, y) else lineTo(x, y)
                    x += unit * 6
                }
            }
            drawPath(trail, Color(0xFF8A5514).copy(alpha = 0.4f),
                style = Stroke(width = unit * 2.8f, cap = StrokeCap.Round,
                    pathEffect = androidx.compose.ui.graphics.PathEffect
                        .dashPathEffect(floatArrayOf(unit * 8, unit * 8), -t * unit * 26)))
            for (k in 1..6) {
                val bf = maxOf(0f, p - k * 0.03f)
                drawCircle(Color.White.copy(alpha = 0.5f * (1f - k / 7f)),
                    unit * (2.4f + k * 0.8f),
                    Offset(x0 + (x1 - x0) * bf, GhibliGeometry.routeY(bf, cy, unit * 8)))
            }
            val hy = GhibliGeometry.routeY(p, cy, unit * 8)
            val slope = cos(p * PI.toFloat() * 2f) * -0.9f
            drawGPlane(Offset(hx, hy), unit * 13, slope * 26f, t, true)
            drawSparkle(Offset(x1, GhibliGeometry.routeY(1f, cy, unit * 8)),
                unit * 6, Color(0xFFF2A93B))
        }
    }
}

// ---------- player artwork compositions ----------

private fun ghibliArtBorder(kind: GhibliKind): Pair<Color, Float> = when (kind) {
    GhibliKind.TOTORO -> Color(0xFF3E7D4E) to 4f
    GhibliKind.BATHHOUSE -> Color(0xFF8A4A22) to 5f
    GhibliKind.HOWL -> Color(0xFF4A5CC0) to 4f
    GhibliKind.KIKI -> Color(0xFFB82E2E) to 4f
    GhibliKind.PONYO -> Color(0xFF7DD3FC) to 4f
    GhibliKind.LAPUTA -> Color(0xFF64D8CB) to 4f
    GhibliKind.MONONOKE -> Color(0xFF8A9A8A) to 6f
    GhibliKind.ARRIETTY -> Color(0xFF6B9A44) to 5f
    GhibliKind.WHISPER -> Color(0xFFB5762A) to 6f
    GhibliKind.WIND -> Color(0xFFB5762A) to 6f
}

/**
 * One Ghibli player composition: layered scene behind the artwork,
 * themed frame, decorations in front, and progress built into the
 * scene — a trail under the art for eight themes, a crystal/contrail
 * arc around it for Laputa and Wind Rises. Box is 340x384dp with
 * 236dp artwork; decorations stay inside the box so the title, seek
 * bar and transport below are never overlapped.
 */
@Composable
fun GhibliArt(kind: GhibliKind, artUrl: String?, song: Song?,
              isPlaying: Boolean, progress: Float) {
    val time = rememberAnimatedSeconds(
        active = true, speed = GhibliGeometry.speedFactor(isPlaying))
    val circular = kind.circularArt()
    val shape = if (circular) CircleShape else RoundedCornerShape(22.dp)
    val (borderColor, borderDp) = ghibliArtBorder(kind)
    Box(Modifier.width(340.dp).height(384.dp)) {
        // Clip both scene layers to the art box: Compose canvases do
        // not clip by default, and no decoration may spill over the
        // title/seek/transport below (the v4.2 covering bug class).
        Canvas(Modifier.width(340.dp).height(384.dp)) {
            clipRect { drawGhibliArtBehind(kind, time.value, isPlaying) }
        }
        CoverImage(
            url = artUrl,
            contentDescription = song?.title,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = 58.dp)
                .size(236.dp)
                .clip(shape)
                .border(borderDp.dp, borderColor, shape),
            decodePx = 720
        )
        Canvas(Modifier.width(340.dp).height(384.dp)) {
            clipRect { drawGhibliArtFront(kind, time.value, progress, isPlaying) }
        }
    }
}

private fun DrawScope.drawGhibliArtBehind(kind: GhibliKind, t: Float, playing: Boolean) {
    val u = size.width / 340f
    val cx = size.width / 2f
    val cy = 176f * u
    val half = 118f * u
    val top = cy - half
    val bottom = cy + half
    when (kind) {
        GhibliKind.TOTORO -> {
            drawGRays(t, Color(0xFFFFE9A8), 0.10f)
            drawGTrunk(cx - half - 40f * u, size.height, 62f * u, 336f * u, t, 1, 10f * u)
            drawGTrunk(cx + half + 40f * u, size.height, 62f * u, 336f * u, t, 2, -10f * u)
            for (i in 0 until 10) {
                val x = hash01(i, 901) * size.width
                val y = -8f * u + hash01(i, 902) * 42f * u + sin(t * 0.7f + i * 1.9f) * 3f * u
                val r = (30f + hash01(i, 903) * 26f) * u
                for (k in 0 until 6) {
                    drawCircle((if ((i + k) % 2 == 0) Color(0xFF2F6B3E) else Color(0xFF3E7D4E)).copy(alpha = 0.9f),
                        r * (0.36f + hash01(i * 10 + k, 904) * 0.26f),
                        Offset(x + (hash01(i * 10 + k, 905) - 0.5f) * r * 1.4f,
                            y + (hash01(i * 10 + k, 906) - 0.5f) * r * 0.7f))
                }
                drawGLeaf(Offset(x, y + r * 0.3f), r * 0.28f, 24f, Color(0xFF8BD17C), 0.6f)
            }
            for (i in 0 until 5) {
                val (sx, sy) = GhibliGeometry.wanderPos(i, t, size.width, size.height * 0.72f)
                drawSoot(Offset(sx, sy), (8f + hash01(i, 904) * 8f) * u, t, i, 0.9f)
            }
        }
        GhibliKind.BATHHOUSE -> {
            drawRect(Color(0xFF46241A),
                topLeft = Offset(cx - half - 30f * u, top + 26f * u),
                size = Size(34f * u, bottom - top))
            drawRect(Color(0xFF46241A),
                topLeft = Offset(cx + half - 4f * u, top + 26f * u),
                size = Size(34f * u, bottom - top))
            drawGRoof(cx, top + 10f * u, (half * 2 + 76f * u), 44f * u,
                Color(0xFF241014), Color(0xFF6B3428))
            drawGRoof(cx, top - 26f * u, half * 1.5f, 38f * u,
                Color(0xFF2C1418), Color(0xFF7A3E2C))
            drawGSteam(Offset(cx - half - 16f * u, bottom - 20f * u), 19f * u, t, 3, 0.8f)
            drawGSteam(Offset(cx + half + 16f * u, bottom - 20f * u), 19f * u, t, 7, 0.8f)
            for (side in floatArrayOf(-1f, 1f)) {
                val x0 = cx + side * (half + 52f * u)
                val x1 = cx + side * (half - 30f * u)
                val wire = Path().apply {
                    moveTo(x0, 18f * u)
                    quadraticBezierTo((x0 + x1) / 2, 52f * u, x1, 30f * u)
                }
                drawPath(wire, Color(0xFF1E0E0A).copy(alpha = 0.8f),
                    style = Stroke(width = 2f * u, cap = StrokeCap.Round))
                for (i in 0 until 4) {
                    val f = (i + 0.5f) / 4f
                    val lx = x0 + (x1 - x0) * f
                    val ly = GhibliGeometry.lanternStringY(f, 24f * u, 20f * u)
                    drawLantern(Offset(lx, ly + 14f * u), 10f * u, 1f, t, i)
                }
            }
        }
        GhibliKind.HOWL -> {
            drawCloudBlob(Offset(cx - half - 18f * u, top + 8f * u), 110f * u,
                Color.White.copy(alpha = 0.8f))
            drawCloudBlob(Offset(cx + half + 22f * u, top + 44f * u), 96f * u,
                Color(0xFFF2E8F7).copy(alpha = 0.75f))
            for ((side, tw, th) in listOf(
                Triple(-1f, 54f, 218f), Triple(1f, 46f, 188f))) {
                val tx = cx + side * (half + 28f * u)
                drawRect(if (side < 0) Color(0xFF7D6A82) else Color(0xFF5D4E66),
                    topLeft = Offset(tx - tw * u / 2, bottom - th * u),
                    size = Size(tw * u, th * u))
                val roof = Path().apply {
                    moveTo(tx - tw * 0.62f * u, bottom - th * u)
                    quadraticBezierTo(tx - tw * 0.24f * u, bottom - th * u - 40f * u, tx, bottom - th * u - 54f * u)
                    quadraticBezierTo(tx + tw * 0.24f * u, bottom - th * u - 40f * u, tx + tw * 0.62f * u, bottom - th * u)
                    quadraticBezierTo(tx, bottom - th * u + 7f * u, tx - tw * 0.62f * u, bottom - th * u)
                    close()
                }
                drawPath(roof, Color(0xFF7A4A5C))
                drawCircle(Color(0xFFF2D98C), 4f * u, Offset(tx, bottom - th * u - 56f * u))
                drawRect(Color(0xFF4A4058).copy(alpha = 0.55f),
                    topLeft = Offset(tx - tw * u / 2, bottom - th * u + 54f * u),
                    size = Size(tw * u, 6f * u))
                // Hearth-lit arched door at the turret foot.
                gGlow(Offset(tx, bottom - 16f * u), 26f * u, Color(0xFFFF9A4C), 0.45f + 0.15f * sin(t * 3.2f + side))
                val door = Path().apply {
                    moveTo(tx - 11f * u, bottom); lineTo(tx - 11f * u, bottom - 24f * u)
                    quadraticBezierTo(tx, bottom - 38f * u, tx + 11f * u, bottom - 24f * u)
                    lineTo(tx + 11f * u, bottom); close()
                }
                drawPath(door, Color(0xFF3A2C20))
                drawGWindows(tx - tw * 0.32f * u, bottom - th * u + 22f * u,
                    tw * 0.64f * u, th * 0.62f * u, t, if (side < 0) 905 else 906,
                    2, 4, Color(0xFFFFD9A0))
                for (li in 0 until 2) {
                    val lx = tx + (li - 0.5f) * 26f * u
                    val step = sin(t * 3.4f + li * 1.7f + side) * 10f * u
                    val leg = Path().apply {
                        moveTo(lx, bottom)
                        quadraticBezierTo(lx + step, bottom + 20f * u,
                            lx + step * 1.6f, bottom + 40f * u)
                    }
                    drawPath(leg, Color(0xFF3A3448),
                        style = Stroke(width = 8f * u, cap = StrokeCap.Round))
                }
            }
            drawRect(Color(0xFF4A4058),
                topLeft = Offset(cx - half - 44f * u, top - 6f * u),
                size = Size(15f * u, 52f * u))
            for (k in 0 until 5) {
                val uu = (t * 0.22f + k / 5f) % 1f
                drawCircle(Color(0xFFF4F2FB).copy(alpha = 0.55f * (1 - uu)),
                    (8f + uu * 15f) * u,
                    Offset(cx - half - 36f * u - uu * 40f * u, top - 12f * u - uu * 44f * u))
            }
        }
        GhibliKind.KIKI -> {
            for ((side, rh) in listOf(-1f to 96f, 1f to 76f)) {
                val hx = cx + side * (half + 30f * u)
                drawRect(if (side < 0) Color(0xFFF2DFC8) else Color(0xFFE8CDB2),
                    topLeft = Offset(hx - 34f * u, bottom - rh * u + 20f * u),
                    size = Size(68f * u, rh * u))
                drawGRoof(hx, bottom - rh * u + 20f * u, 78f * u, 30f * u,
                    Color(0xFFB5503A), null)
                drawGWindows(hx - 22f * u, bottom - rh * u + 36f * u, 44f * u,
                    rh * 0.55f * u, t, if (side < 0) 907 else 908, 2, 2, Color(0xFFFFD9A0))
            }
            val sag = 30f * u
            val wire = Path().apply {
                moveTo(6f * u, 16f * u)
                quadraticBezierTo(cx, 16f * u + sag * 2, size.width - 6f * u, 16f * u)
            }
            drawPath(wire, Color(0xFF78503C).copy(alpha = 0.6f),
                style = Stroke(width = 2f * u, cap = StrokeCap.Round))
            val buntCols = listOf(Color(0xFFB82E2E), Color(0xFFF2A93B),
                Color(0xFF5AA9C8), Color(0xFF8BD17C))
            for (i in 0 until 9) {
                val f = (i + 0.5f) / 9f
                val bx = 6f * u + (size.width - 12f * u) * f
                val by = GhibliGeometry.lanternStringY(f, 16f * u, sag)
                rotate(sin(t * 1.8f + i * 1.4f) * 9f, Offset(bx, by)) {
                    val flag = Path().apply {
                        moveTo(bx - 9f * u, by); lineTo(bx + 9f * u, by)
                        lineTo(bx, by + 17f * u); close()
                    }
                    drawPath(flag, buntCols[i % 4])
                }
            }
            for (i in 0 until 3) {
                val a = t * 0.35f + i * 2.1f
                drawGBird(Offset(cx + cos(a) * (half + 34f * u),
                    cy - half * 0.72f + sin(a) * 26f * u), 14f * u, t, i,
                    Color(0xFF5A463C).copy(alpha = 0.8f))
            }
        }
        GhibliKind.PONYO -> {
            val wx = cx - half * 0.55f; val wy = cy - half * 0.55f
            val wr = half * 1.18f
            val curlCols = listOf(Color(0xFF7DD3FC), Color(0xFF5AB8E8),
                Color(0xFF3D9FD8), Color(0xFFBFEFFF))
            for (i in 0 until 4) {
                val r = wr * (1f - i * 0.20f)
                drawArc(curlCols[i].copy(alpha = 0.9f),
                    startAngle = 130f, sweepAngle = 240f + sin(t * 0.9f + i) * 4f,
                    useCenter = false,
                    topLeft = Offset(wx - r, wy - r), size = Size(r * 2, r * 2),
                    style = Stroke(width = wr * (0.16f - i * 0.028f), cap = StrokeCap.Round))
            }
            drawGWaveBand(t, 0.82f, 9f * u, Color(0xFF2E8AC4), 0.8f, 1.9f, 0f)
            drawGWaveBand(t, 0.90f, 10f * u, Color(0xFF1773AD), 0.9f, 2.3f, 2.2f)
            val fishCols = listOf(Color(0xFFFF9A6B), Color(0xFFFFD166),
                Color(0xFF7DD3FC), Color(0xFFF2A8C4))
            for (i in 0 until 5) {
                val a = t * 0.28f + i * 1.26f
                val fx = cx + cos(a) * (half + 32f * u)
                val fy = cy + sin(a) * (half + 24f * u)
                drawGFish(Offset(fx, fy), 40f * u, if (cos(a) > 0) -1f else 1f,
                    fishCols[i % 4], Color(0xFF2E6F9E), t, i)
            }
        }
        GhibliKind.LAPUTA -> {
            drawGStars(t, 30, 909, 0.7f, Color(0xFFD8ECFF))
            drawGIsland(cx - half - 34f * u, top + 30f * u, 74f * u, t, 2,
                Color(0xFF243652), Color(0xFF356B42), Color(0xFFFFD9A0), false)
            drawGIsland(cx + half + 36f * u, top + 86f * u, 60f * u, t, 3,
                Color(0xFF2A3C5C), Color(0xFF3E7D4E), Color(0xFFFFD9A0), true)
            drawCloudBlob(Offset(cx - half - 10f * u, bottom + 14f * u), 96f * u,
                Color(0xFFDCEEFF).copy(alpha = 0.85f))
            drawCloudBlob(Offset(cx + half + 14f * u, bottom + 22f * u), 86f * u,
                Color.White.copy(alpha = 0.9f))
            drawCloudBlob(Offset(cx, bottom + 58f * u), 118f * u,
                Color(0xFFBFD8F2).copy(alpha = 0.65f))
        }
        GhibliKind.MONONOKE -> {
            drawGRays(t, Color(0xFFFFF2C8), 0.14f)
            for (side in floatArrayOf(-1f, 1f)) {
                val tx = cx + side * (half + 30f * u)
                drawRect(Color(0xFF5C8C68).copy(alpha = 0.85f),
                    topLeft = Offset(tx - 15f * u, 0f), size = Size(30f * u, size.height))
                drawCircle(Color(0xFF5C8C68).copy(alpha = 0.85f), 30f * u,
                    Offset(tx, 16f * u))
                for (j in 0 until 3) {
                    drawRect(Color(0xFF24382A).copy(alpha = 0.16f),
                        topLeft = Offset(tx - 11f * u + j * 10f * u, 0f),
                        size = Size(2.4f * u, size.height))
                }
            }
            drawOval(Color.White.copy(alpha = 0.25f),
                topLeft = Offset(cx - size.width * 0.6f, cy - 20f * u),
                size = Size(size.width * 1.2f, 40f * u))
            for (i in 0 until 18) {
                val x = ((hash01(i, 910) + sin(t * 0.22f + i * 1.7f) * 0.02f) % 1f) * size.width
                val y = ((hash01(i, 911) + t * 0.010f) % 1f) * size.height * 0.8f
                drawCircle(Color(0xFFEFF7D8).copy(alpha = 0.75f),
                    (1.8f + hash01(i, 912) * 2.6f) * u, Offset(x, y))
            }
        }
        GhibliKind.ARRIETTY -> {
            for ((ci, fx, fy) in listOf(Triple(0, 0.07f, 0.10f), Triple(1, 0.93f, 0.12f))) {
                val gx = fx * size.width; val gy = fy * size.height
                val s = 58f * u
                val sway = sin(t * 0.8f + ci * 2.4f) * 3f * u
                for (i in 0 until 3) {
                    val a = -PI.toFloat() / 2 + (i - 1) * 1.15f
                    val lx = gx + cos(a) * s * 0.52f + sway
                    val ly = gy + sin(a) * s * 0.52f
                    rotate(a * 57.3f + 90f, Offset(lx, ly)) {
                        drawOval(Color(0xFF5C9A44),
                            topLeft = Offset(lx - s * 0.42f, ly - s * 0.52f),
                            size = Size(s * 0.84f, s * 1.04f))
                        drawOval(Color(0xFFA8D88A).copy(alpha = 0.65f),
                            topLeft = Offset(lx - s * 0.30f, ly - s * 0.30f),
                            size = Size(s * 0.60f, s * 0.44f))
                    }
                }
            }
            drawFern(Offset(24f * u, size.height), 72f * u, 0.4f, Color(0xFF5C9A44), 0.9f, t, 5)
            drawFern(Offset(size.width - 24f * u, size.height), 66f * u, -0.4f, Color(0xFF4C7A34), 0.9f, t, 6)
            val (btx, bty) = GhibliGeometry.wanderPos(4, t * 1.4f, size.width, size.height * 0.7f)
            val wing = 0.35f + 0.65f * abs(sin(t * 9f))
            for (side in floatArrayOf(-1f, 1f)) {
                drawOval(Color(0xFFF2A93B).copy(alpha = 0.9f),
                    topLeft = Offset(btx + side * 13f * u * wing - 13f * u * wing, bty - 15f * u),
                    size = Size(26f * u * wing, 20f * u))
                drawOval(Color(0xFF8A5AD8).copy(alpha = 0.85f),
                    topLeft = Offset(btx + side * 10f * u * wing - 10f * u * wing, bty + 2f * u),
                    size = Size(20f * u * wing, 15f * u))
            }
            drawLine(Color(0xFF3A2C20), Offset(btx, bty - 11f * u),
                Offset(btx, bty + 11f * u), strokeWidth = 3.6f * u, cap = StrokeCap.Round)
        }
        GhibliKind.WHISPER -> {
            for ((side, cols) in listOf(
                -1f to listOf(Color(0xFF8A4A52), Color(0xFF4A5CC0), Color(0xFF2E633F)),
                1f to listOf(Color(0xFFC96F4A), Color(0xFF8A6D3B), Color(0xFF6B4A5C)))) {
                val sx = cx + side * (half + 26f * u)
                drawRect(Color(0xFF4A2C18),
                    topLeft = Offset(sx - 24f * u, top + 30f * u),
                    size = Size(48f * u, bottom - top - 40f * u))
                for (row in 0 until 3) {
                    val ry = top + 44f * u + row * 62f * u
                    for (b in 0 until 4) {
                        drawRect(cols[(b + row) % 3],
                            topLeft = Offset(sx - 19f * u + b * 10f * u,
                                ry + hash01(b, 914 + row) * 4f * u),
                            size = Size(8f * u, 44f * u))
                    }
                    drawRect(Color(0xFF614228),
                        topLeft = Offset(sx - 24f * u, ry + 48f * u),
                        size = Size(48f * u, 5f * u))
                }
            }
            for (i in 0 until 6) {
                val speed = 0.012f + hash01(i, 915) * 0.03f
                val y = size.height * 0.78f -
                    (((hash01(i, 916) + t * speed) % 1f) * size.height * 0.72f)
                val x = hash01(i, 917) * size.width +
                    sin(t * 0.9f + hash01(i, 918) * 12f) * 20f * u
                drawGNote(Offset(x, y), (7f + hash01(i, 919) * 6f) * u,
                    if (hash01(i, 920) > 0.5f) Color(0xFFFFE3A3) else Color(0xFFF2A8C4),
                    0.85f, sin(t * 1.2f + i * 2) * 14f)
            }
        }
        GhibliKind.WIND -> {
            drawCloudBlob(Offset(cx - half - 24f * u, top + 8f * u), 96f * u,
                Color.White.copy(alpha = 0.9f))
            drawCloudBlob(Offset(cx + half + 28f * u, top + 34f * u), 84f * u,
                Color(0xFFFFF6EA).copy(alpha = 0.85f))
            val hills = Path().apply {
                moveTo(0f, size.height)
                var x = 0f
                while (x <= size.width) {
                    val y = size.height * 0.90f +
                        sin(x / size.width * 4.7f + 1.2f) * size.height * 0.02f
                    lineTo(x, y)
                    x += 14f * u
                }
                lineTo(size.width, size.height)
                close()
            }
            drawPath(hills, Color(0xFF5E8A6B).copy(alpha = 0.9f))
            for (i in 0 until 6) {
                drawLine(Color(0xFF4C7A58).copy(alpha = 0.35f),
                    Offset(size.width * i / 6f, size.height * 0.93f),
                    Offset(size.width * i / 6f + 34f * u, size.height), 3f * u, StrokeCap.Round)
            }
            drawGPaperPlane(Offset(30f * u, cy - 30f * u + sin(t * 1.2f) * 8f * u), 16f * u,
                sin(t * 1.1f) * 14f, 0.92f)
            drawGPaperPlane(Offset(size.width - 30f * u, cy + 44f * u + cos(t * 1.1f) * 8f * u), 14f * u,
                160f + sin(t * 1.3f) * 14f, 0.92f)
        }
    }
}

private fun DrawScope.drawGhibliArtFront(kind: GhibliKind, t: Float,
                                         progress: Float, playing: Boolean) {
    val u = size.width / 340f
    val cx = size.width / 2f
    val cy = 176f * u
    val half = 118f * u
    val top = cy - half
    val bottom = cy + half
    val trailY = 328f * u
    val p = progress.coerceIn(0f, 1f)
    when (kind) {
        GhibliKind.TOTORO -> {
            drawSoot(Offset(cx - half + 6f * u, top + 8f * u), 15f * u, t, 11)
            drawSoot(Offset(cx + half - 6f * u, top + 8f * u), 13f * u, t, 12)
            drawSoot(Offset(cx + half - 4f * u, bottom - 10f * u), 11f * u, t, 13)
            for (i in 0 until 8) {
                val speed = 0.03f + hash01(i, 931) * 0.05f
                val y = ((hash01(i, 932) + t * speed) % 1f) * size.height * 0.82f
                val x = hash01(i, 933) * size.width +
                    sin(t * 0.9f + hash01(i, 934) * 12f) * 18f * u
                drawGLeaf(Offset(x, y), (6f + hash01(i, 935) * 7f) * u,
                    sin(t * 1.3f + hash01(i, 936) * 9f) * 92f,
                    if (hash01(i, 937) > 0.5f) Color(0xFF8BD17C) else Color(0xFFE8C872), 0.6f)
            }
            drawFern(Offset(26f * u, size.height), 56f * u, 0.4f,
                Color(0xFF3E7D4E), 0.9f, t, 1)
            drawFern(Offset(size.width - 26f * u, size.height), 50f * u, -0.4f,
                Color(0xFF356B42), 0.9f, t, 2)
        }
        GhibliKind.BATHHOUSE -> {
            drawLantern(Offset(cx - half - 8f * u, top + 52f * u), 13f * u, 1f, t, 21)
            drawLantern(Offset(cx + half + 8f * u, top + 52f * u), 13f * u, 1f, t, 22)
            for (i in 0 until 12) {
                val speed = 0.02f + hash01(i, 941) * 0.05f
                val y = size.height * 0.85f -
                    (((hash01(i, 942) + t * speed) % 1f) * size.height * 0.8f)
                val x = hash01(i, 943) * size.width +
                    sin(t * 0.9f + hash01(i, 944) * 12f) * 10f * u
                drawCircle(Color(0xFFFFB347).copy(alpha = 0.7f),
                    (1.6f + hash01(i, 945) * 2.4f) * u, Offset(x, y))
            }
        }
        GhibliKind.HOWL -> {
            for (i in 0 until 8) {
                val x = ((hash01(i, 951) + t * 0.010f) % 1.16f - 0.08f) * size.width
                val y = (0.06f + hash01(i, 952) * 0.7f) * size.height +
                    sin(t * 0.8f + i * 1.9f) * 8f * u
                drawSparkle(Offset(x, y), (4f + hash01(i, 953) * 6f) * u,
                    (if (i % 2 == 0) Color(0xFFFFD9A0) else Color(0xFFE88BB0))
                        .copy(alpha = 0.75f))
            }
            gGlow(Offset(cx, bottom + 6f * u), 70f * u, Color(0xFFFF9A4C),
                0.35f + 0.14f * sin(t * 3.2f))
            drawCloudBlob(Offset(cx - half + 16f * u, bottom + 14f * u), 92f * u,
                Color.White.copy(alpha = 0.85f))
            drawCloudBlob(Offset(cx + half - 10f * u, bottom + 20f * u), 84f * u,
                Color(0xFFF2E8F7).copy(alpha = 0.8f))
        }
        GhibliKind.KIKI -> {
            val aw = half * 2 + 30f * u
            val scallops = 9
            for (i in 0 until scallops) {
                val sx = cx - aw / 2 + aw * (i + 0.5f) / scallops
                drawArc(if (i % 2 == 0) Color(0xFFB82E2E) else Color(0xFFFFF6EA),
                    startAngle = 0f, sweepAngle = 180f, useCenter = true,
                    topLeft = Offset(sx - aw / scallops / 2, top - 16f * u),
                    size = Size(aw / scallops, 30f * u))
            }
            drawRect(Color(0xFF8A3A2A),
                topLeft = Offset(cx - aw / 2, top - 19f * u),
                size = Size(aw, 5f * u))
            drawGBow(Offset(cx, top - 30f * u), 15f * u, Color(0xFFB82E2E))
            drawGBroom(Offset(cx + half + 22f * u, cy + 40f * u), 62f * u, 62f, t)
            drawGParcel(Offset(cx - half - 18f * u, bottom - 16f * u), 17f * u,
                sin(t * 2.2f) * 6f)
        }
        GhibliKind.PONYO -> {
            for (i in 0 until 16) {
                val f = i / 15f
                val fx = cx - half + half * 2 * f
                val fy = top + 4f * u + sin(f * PI.toFloat() * 5f + t * 2.2f) * 5f * u
                drawCircle(Color(0xFFEAF7FF).copy(alpha = 0.9f),
                    (5f + hash01(i, 961) * 7f) * u, Offset(fx, fy))
            }
            for (i in 0 until 12) {
                val speed = 0.02f + hash01(i, 962) * 0.05f
                val y = size.height * 0.88f -
                    (((hash01(i, 963) + t * speed) % 1f) * size.height * 0.84f)
                val x = (if (i % 2 == 0) cx - half - 20f * u else cx + half + 20f * u) +
                    sin(t * 1.1f + i * 2.2f) * 8f * u
                drawBubble(Offset(x, y), (3f + hash01(i, 964) * 6f) * u, alpha = 0.85f)
            }
            drawDroplet(Offset(cx + half - 8f * u, top - 14f * u), 11f * u, alpha = 0.97f)
        }
        GhibliKind.LAPUTA -> {
            // Grassy rim over the top of the circular art.
            drawArc(Color(0xFF3E7D4E), startAngle = 195f, sweepAngle = 150f,
                useCenter = false,
                topLeft = Offset(cx - half - 5f * u, cy - half - 5f * u),
                size = Size((half + 5f * u) * 2, (half + 5f * u) * 2),
                style = Stroke(width = 13f * u, cap = StrokeCap.Round))
            drawGCastle(cx - half * 0.20f, top + 16f * u, 46f * u,
                Color(0xFF2C3E5C), Color(0xFFFFD9A0), t, 5)
            val pulse = 0.65f + 0.35f * sin(t * 2.0f)
            val hx = cx + half * 0.52f
            val hy = top - 22f * u + sin(t * 1.1f) * 5f * u
            gGlow(Offset(hx, hy), 34f * u, Color(0xFF64D8CB), 0.45f * pulse)
            rotate(sin(t * 1.6f) * 18f, Offset(hx, hy)) {
                val shard = Path().apply {
                    moveTo(hx, hy - 20f * u); lineTo(hx + 8f * u, hy)
                    lineTo(hx, hy + 20f * u); lineTo(hx - 8f * u, hy); close()
                }
                drawPath(shard, Color(0xFF64D8CB).copy(alpha = 0.95f))
            }
            // Island rock under the art, crystals light with progress.
            val rock = Path().apply {
                moveTo(cx - half * 0.86f, bottom - 8f * u)
                quadraticBezierTo(cx - half * 0.40f, bottom + 34f * u,
                    cx - half * 0.10f, bottom + 58f * u)
                quadraticBezierTo(cx, bottom + 72f * u, cx + half * 0.12f, bottom + 56f * u)
                quadraticBezierTo(cx + half * 0.42f, bottom + 32f * u,
                    cx + half * 0.86f, bottom - 8f * u)
                quadraticBezierTo(cx, bottom + 10f * u, cx - half * 0.86f, bottom - 8f * u)
                close()
            }
            drawPath(rock, Brush.verticalGradient(
                listOf(Color(0xFF2A3C5C), Color(0xFF101828)),
                startY = bottom - 8f * u, endY = bottom + 72f * u))
            val n = 7
            for (i in 0 until n) {
                val (kx, ky) = GhibliGeometry.crystalPos(i, n, cx, bottom - 6f * u, half * 1.72f)
                val on = GhibliGeometry.isLit(i, n, p)
                val s = (if (on) 10f else 7f) * u
                if (on) gGlow(Offset(kx, ky), 22f * u, Color(0xFF64D8CB), 0.4f)
                rotate(sin(t * 1.8f + i * 2.1f) * 20f, Offset(kx, ky)) {
                    val shard = Path().apply {
                        moveTo(kx, ky - s); lineTo(kx + s * 0.42f, ky)
                        lineTo(kx, ky + s); lineTo(kx - s * 0.42f, ky); close()
                    }
                    drawPath(shard, (if (on) Color(0xFF64D8CB) else Color(0xFF7FA8B8))
                        .copy(alpha = if (on) 0.95f else 0.5f))
                }
            }
            // Crystal arc around the art.
            val arcR = half + 17f * u
            drawArc(Color(0xFF64D8CB).copy(alpha = 0.35f),
                startAngle = -90f, sweepAngle = 360f, useCenter = false,
                topLeft = Offset(cx - arcR, cy - arcR), size = Size(arcR * 2, arcR * 2),
                style = Stroke(width = 4f * u, cap = StrokeCap.Round))
            if (p > 0f) {
                drawArc(
                    Brush.sweepGradient(listOf(Color(0xFF64D8CB), Color(0xFFF2D98C)),
                        center = Offset(cx, cy)),
                    startAngle = -90f, sweepAngle = GhibliGeometry.arcSweep(p),
                    useCenter = false,
                    topLeft = Offset(cx - arcR, cy - arcR), size = Size(arcR * 2, arcR * 2),
                    style = Stroke(width = 5f * u, cap = StrokeCap.Round))
            }
            val (ax, ay) = GhibliGeometry.arcPoint(cx, cy, arcR, p)
            gGlow(Offset(ax, ay), 26f * u, Color(0xFF64D8CB), 0.5f)
            rotate(t * 50f, Offset(ax, ay)) {
                drawSparkle(Offset(ax, ay), 13f * u, Color(0xFFF2D98C))
            }
        }
        GhibliKind.MONONOKE -> {
            for (i in 0 until 14) {
                val a = i / 14f * 2f * PI.toFloat()
                val rx = cx + cos(a) * (half + 6f * u)
                val ry = cy + sin(a) * (half + 6f * u)
                rotate(a * 57.3f, Offset(rx, ry)) {
                    drawOval(if (i % 2 == 0) Color(0xFF8A9A8A) else Color(0xFF7A8A7A),
                        topLeft = Offset(rx - 15f * u, ry - 10f * u),
                        size = Size(30f * u, 20f * u))
                    drawOval(Color(0xFF5C8C4E).copy(alpha = 0.65f),
                        topLeft = Offset(rx - 11f * u, ry - 13f * u),
                        size = Size(22f * u, 11f * u))
                }
            }
            drawFern(Offset(cx - half - 16f * u, bottom + 16f * u), 62f * u, 0.4f,
                Color(0xFF2E633F), 0.92f, t, 3)
            drawFern(Offset(cx + half + 16f * u, bottom + 16f * u), 56f * u, -0.4f,
                Color(0xFF2C5C3E), 0.92f, t, 4)
            drawKodama(Offset(cx - half - 22f * u, top + 46f * u), 15f * u, t, 31, true)
            drawKodama(Offset(cx + half + 24f * u, top + 30f * u), 13f * u, t, 32, false)
        }
        GhibliKind.ARRIETTY -> {
            for (i in 0 until 18) {
                val a = i / 18f * 2f * PI.toFloat() + sin(t * 0.8f + i) * 0.03f
                val rx = cx + cos(a) * (half + 7f * u)
                val ry = cy + sin(a) * (half + 7f * u)
                drawGLeaf(Offset(rx, ry), 13f * u, a * 57.3f + 90f,
                    if (i % 2 == 0) Color(0xFF5C9A44) else Color(0xFF7AB85A), 0.95f)
            }
            for ((ci, fx, fy) in listOf(
                Triple(0, -0.82f, -0.86f), Triple(1, 0.82f, -0.86f))) {
                val gx = cx + fx * half; val gy = cy + fy * half
                val s = 44f * u
                for (i in 0 until 3) {
                    val a = -PI.toFloat() / 2 + (i - 1) * 1.15f
                    val lx = gx + cos(a) * s * 0.52f
                    val ly = gy + sin(a) * s * 0.52f
                    rotate(a * 57.3f + 90f, Offset(lx, ly)) {
                        drawOval(Color(0xFF5C9A44),
                            topLeft = Offset(lx - s * 0.42f, ly - s * 0.52f),
                            size = Size(s * 0.84f, s * 1.04f))
                    }
                }
                drawDroplet(Offset(gx + 12f * u, gy - 8f * u), 7f * u, alpha = 0.92f)
            }
            drawGFlower(Offset(cx - half - 14f * u, bottom - 8f * u), 15f * u,
                Color(0xFFF2A8C4), Color(0xFFF2A93B), 1f, t, 41)
            drawGFlower(Offset(cx + half + 16f * u, bottom - 20f * u), 13f * u,
                Color(0xFFF7DF6B), Color(0xFF8A5A34), 1f, t, 42)
        }
        GhibliKind.WHISPER -> {
            // Window crossbars over the circular art.
            drawLine(Color(0xFF8A5A34), Offset(cx - half, cy), Offset(cx + half, cy),
                strokeWidth = 7f * u, cap = StrokeCap.Round)
            drawLine(Color(0xFF8A5A34), Offset(cx, cy - half), Offset(cx, cy + half),
                strokeWidth = 7f * u, cap = StrokeCap.Round)
            drawCircle(Color(0xFFB5762A), 11f * u, Offset(cx, cy))
            drawCircle(Color(0xFFFFE3A3), 5f * u, Offset(cx, cy))
            drawRoundRect(Color(0xFF614228),
                topLeft = Offset(cx - half - 14f * u, bottom - 2f * u),
                size = Size(half * 2 + 28f * u, 14f * u),
                cornerRadius = CornerRadius(6f * u))
            drawGViolin(Offset(cx - half + 26f * u, bottom - 22f * u), 26f * u, -24f, 1f)
            drawGCat(Offset(cx + half - 22f * u, bottom - 4f * u), 24f * u,
                Color(0xFF2C1E28), t)
            for (i in 0 until 4) {
                val y = bottom - 30f * u - ((t * 14f + i * 46f) % 150f) * u
                val x = cx + half - 44f * u + sin(t * 1.4f + i * 2.2f) * 14f * u
                drawGNote(Offset(x, y), 8f * u, Color(0xFFFFE3A3), 0.9f,
                    sin(t * 1.2f + i * 2) * 12f)
            }
        }
        GhibliKind.WIND -> {
            // One progress plane on a dotted route arc, contrail
            // puffs trailing along the flown arc. (Was two planes —
            // a circling one plus a playhead one — which read busy.)
            val arcR = half + 30f * u
            drawArc(Color(0xFF8A5514).copy(alpha = 0.40f),
                startAngle = -90f, sweepAngle = 360f, useCenter = false,
                topLeft = Offset(cx - arcR, cy - arcR), size = Size(arcR * 2, arcR * 2),
                style = Stroke(width = 3.5f * u, cap = StrokeCap.Round,
                    pathEffect = androidx.compose.ui.graphics.PathEffect
                        .dashPathEffect(floatArrayOf(2f * u, 10f * u), -t * 18f * u)))
            if (p > 0f) {
                drawArc(Color.White.copy(alpha = 0.75f),
                    startAngle = -90f, sweepAngle = GhibliGeometry.arcSweep(p),
                    useCenter = false,
                    topLeft = Offset(cx - arcR, cy - arcR),
                    size = Size(arcR * 2, arcR * 2),
                    style = Stroke(width = 7f * u, cap = StrokeCap.Round))
                drawArc(Color(0xFF8A5514),
                    startAngle = -90f, sweepAngle = GhibliGeometry.arcSweep(p),
                    useCenter = false,
                    topLeft = Offset(cx - arcR, cy - arcR),
                    size = Size(arcR * 2, arcR * 2),
                    style = Stroke(width = 3.5f * u, cap = StrokeCap.Round))
            }
            for (k in 1..10) {
                val fp = p - k * 0.018f
                if (fp < 0f) break
                val (tx, ty) = GhibliGeometry.arcPoint(cx, cy, arcR, fp)
                drawCircle(Color.White.copy(alpha = 0.50f * (1f - k / 11f)),
                    (3f + k * 0.9f) * u, Offset(tx, ty))
            }
            val (ax, ay) = GhibliGeometry.arcPoint(cx, cy, arcR, p)
            drawGPlane(Offset(ax, ay), 23f * u, p * 360f, t, playing)
        }
    }
    // Progress trail under the art (Laputa/Wind use their arcs instead).
    if (kind != GhibliKind.LAPUTA && kind != GhibliKind.WIND) {
        drawGhibliSeek(kind, t, p, 36f * u, size.width - 36f * u, trailY, 1.15f * u)
    }
}
