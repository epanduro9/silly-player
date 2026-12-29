package com.sillyplayer.app.playback

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.sillyplayer.app.data.Mood
import java.io.ByteArrayOutputStream
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.cos
import kotlin.math.sin

/**
 * v3.0 Moods tile artwork for Android Auto: bold gradient + a drawn
 * symbol + the mood name, generated in code (no emoji, no bundled
 * images). Bytes are cached per mood; each tile is a 320px JPEG
 * (~20 KB) so the 8-tile grid stays well inside binder limits when
 * Auto fetches the browse list.
 */
object MoodTileArt {
    private const val SIZE = 320
    private val cache = ConcurrentHashMap<Mood, ByteArray>()

    fun bytes(mood: Mood): ByteArray = cache.getOrPut(mood) { render(mood) }

    private var smartCache: ByteArray? = null

    /** v4.1 Smart Radio tile for Android Auto: radio rings + label. */
    fun smartBytes(): ByteArray {
        smartCache?.let { return it }
        val bmp = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, SIZE.toFloat(), SIZE.toFloat(),
                0xFF7B2FF7.toInt(), 0xFFF107A3.toInt(),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, SIZE.toFloat(), SIZE.toFloat(), bg)
        val ring = whiteStroke(13f)
        for (r in listOf(34f, 64f, 94f)) {
            canvas.drawCircle(SIZE / 2f, SIZE * 0.40f, r, ring)
        }
        canvas.drawCircle(SIZE / 2f, SIZE * 0.40f, 15f, whiteFill())
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFFFFF.toInt()
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = 44f
            setShadowLayer(6f, 0f, 3f, 0x66000000)
        }
        canvas.drawText("Smart", SIZE / 2f, SIZE * 0.80f, text)
        canvas.drawText("Radio", SIZE / 2f, SIZE * 0.93f, text)
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 82, out)
        bmp.recycle()
        return out.toByteArray().also { smartCache = it }
    }

    private fun render(mood: Mood): ByteArray {
        val bmp = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, SIZE.toFloat(), SIZE.toFloat(),
                mood.colorA.toInt(), mood.colorB.toInt(),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, SIZE.toFloat(), SIZE.toFloat(), bg)

        // Soft highlight circles for depth (deterministic per mood).
        val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x33FFFFFF
            style = Paint.Style.FILL
        }
        canvas.drawCircle(SIZE * 0.82f, SIZE * 0.16f, SIZE * 0.30f, glow)
        canvas.drawCircle(SIZE * 0.10f, SIZE * 0.88f, SIZE * 0.22f, glow)

        drawSymbol(canvas, mood)

        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFFFFF.toInt()
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = if (mood.title.length > 9) 40f else 48f
            setShadowLayer(6f, 0f, 3f, 0x66000000)
        }
        canvas.drawText(mood.title, SIZE / 2f, SIZE * 0.88f, text)

        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 82, out)
        bmp.recycle()
        return out.toByteArray()
    }

    private fun whiteFill() = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        style = Paint.Style.FILL
        setShadowLayer(8f, 0f, 4f, 0x55000000)
    }

    private fun whiteStroke(width: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        style = Paint.Style.STROKE
        strokeWidth = width
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        setShadowLayer(8f, 0f, 4f, 0x55000000)
    }

    /** One simple, bold, emoji-free symbol per mood, centred upper-area. */
    private fun drawSymbol(canvas: Canvas, mood: Mood) {
        val cx = SIZE / 2f
        val cy = SIZE * 0.40f
        val r = SIZE * 0.20f
        when (mood) {
            Mood.ENERGETIC -> { // lightning bolt
                val p = Path().apply {
                    moveTo(cx + r * 0.25f, cy - r * 1.25f)
                    lineTo(cx - r * 0.75f, cy + r * 0.15f)
                    lineTo(cx - r * 0.05f, cy + r * 0.15f)
                    lineTo(cx - r * 0.25f, cy + r * 1.25f)
                    lineTo(cx + r * 0.75f, cy - r * 0.15f)
                    lineTo(cx + r * 0.05f, cy - r * 0.15f)
                    close()
                }
                canvas.drawPath(p, whiteFill())
            }
            Mood.CALM -> { // gentle waves
                val paint = whiteStroke(11f)
                for (row in 0..2) {
                    val y = cy - r * 0.6f + row * r * 0.6f
                    val p = Path()
                    var x = cx - r * 1.3f
                    p.moveTo(x, y)
                    while (x < cx + r * 1.3f) {
                        p.quadTo(x + r * 0.325f, y - r * 0.35f, x + r * 0.65f, y)
                        p.quadTo(x + r * 0.975f, y + r * 0.35f, x + r * 1.3f, y)
                        x += r * 1.3f
                    }
                    canvas.drawPath(p, paint)
                }
            }
            Mood.HAPPY -> { // sun with rays
                canvas.drawCircle(cx, cy, r * 0.62f, whiteFill())
                val paint = whiteStroke(11f)
                for (i in 0 until 8) {
                    val a = Math.toRadians(i * 45.0)
                    canvas.drawLine(
                        cx + (cos(a) * r * 0.85f).toFloat(),
                        cy + (sin(a) * r * 0.85f).toFloat(),
                        cx + (cos(a) * r * 1.25f).toFloat(),
                        cy + (sin(a) * r * 1.25f).toFloat(),
                        paint
                    )
                }
            }
            Mood.MELANCHOLY -> { // crescent moon + raindrops
                val moon = Path().apply {
                    addCircle(cx, cy, r, Path.Direction.CW)
                }
                val cut = Path().apply {
                    addCircle(cx + r * 0.45f, cy - r * 0.25f, r * 0.85f, Path.Direction.CW)
                }
                moon.op(cut, Path.Op.DIFFERENCE)
                canvas.drawPath(moon, whiteFill())
                val rain = whiteStroke(8f)
                for (dx in listOf(-0.7f, 0f, 0.7f)) {
                    canvas.drawLine(
                        cx + dx * r, cy + r * 1.25f,
                        cx + dx * r - r * 0.12f, cy + r * 1.6f, rain
                    )
                }
            }
            Mood.FOCUS -> { // target rings + centre dot
                canvas.drawCircle(cx, cy, r * 1.15f, whiteStroke(10f))
                canvas.drawCircle(cx, cy, r * 0.7f, whiteStroke(10f))
                canvas.drawCircle(cx, cy, r * 0.28f, whiteFill())
            }
            Mood.WORKOUT -> { // dumbbell
                val paint = whiteFill()
                canvas.drawRect(cx - r * 1.35f, cy - r * 0.16f, cx + r * 1.35f, cy + r * 0.16f, paint)
                canvas.drawRoundRect(
                    RectF(cx - r * 1.35f, cy - r * 0.85f, cx - r * 0.95f, cy + r * 0.85f),
                    14f, 14f, paint
                )
                canvas.drawRoundRect(
                    RectF(cx + r * 0.95f, cy - r * 0.85f, cx + r * 1.35f, cy + r * 0.85f),
                    14f, 14f, paint
                )
                canvas.drawRoundRect(
                    RectF(cx - r * 0.85f, cy - r * 0.6f, cx - r * 0.55f, cy + r * 0.6f),
                    12f, 12f, paint
                )
                canvas.drawRoundRect(
                    RectF(cx + r * 0.55f, cy - r * 0.6f, cx + r * 0.85f, cy + r * 0.6f),
                    12f, 12f, paint
                )
            }
            Mood.NIGHT_DRIVE -> { // road converging to a moon
                canvas.drawCircle(cx + r * 0.75f, cy - r * 0.85f, r * 0.38f, whiteFill())
                val road = whiteStroke(11f)
                canvas.drawLine(cx - r * 1.3f, cy + r * 1.2f, cx - r * 0.18f, cy - r * 0.1f, road)
                canvas.drawLine(cx + r * 1.3f, cy + r * 1.2f, cx + r * 0.18f, cy - r * 0.1f, road)
                val dash = whiteStroke(9f)
                canvas.drawLine(cx, cy + r * 1.2f, cx, cy + r * 0.75f, dash)
                canvas.drawLine(cx, cy + r * 0.45f, cx, cy + r * 0.15f, dash)
            }
            Mood.PARTY -> { // confetti dots + streamers
                val paint = whiteFill()
                val dots = listOf(
                    -1.0f to -0.9f, -0.35f to -1.15f, 0.35f to -0.95f, 1.0f to -1.1f,
                    -1.15f to -0.1f, 1.15f to -0.2f, -0.7f to 0.55f, 0.75f to 0.5f,
                    0f to -0.35f
                )
                for ((dx, dy) in dots) {
                    canvas.drawCircle(cx + dx * r, cy + dy * r, r * 0.16f, paint)
                }
                val streamer = whiteStroke(9f)
                for (dx in listOf(-0.55f, 0.55f)) {
                    val p = Path().apply {
                        moveTo(cx + dx * r, cy - r * 0.5f)
                        quadTo(cx + dx * r + r * 0.4f, cy, cx + dx * r, cy + r * 0.5f)
                        quadTo(cx + dx * r - r * 0.4f, cy + r * 0.9f, cx + dx * r, cy + r * 1.25f)
                    }
                    canvas.drawPath(p, streamer)
                }
            }
        }
    }
}
