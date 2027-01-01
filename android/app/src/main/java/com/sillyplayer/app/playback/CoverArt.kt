package com.sillyplayer.app.playback

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import androidx.media3.common.MediaMetadata
import java.io.ByteArrayOutputStream
import java.util.concurrent.ConcurrentHashMap

/**
 * Generated placeholder cover art (Jan 1, 2027: "some songs dont have
 * pictures" + a blank grey square in Android Auto).
 *
 * Every MediaItem handed to another process (Android Auto, the
 * notification shade) now always carries artwork: a remote http(s) URI
 * when the server/custom art can provide one, otherwise these generated
 * bytes as artworkData — a gradient whose hue comes from the album
 * label plus its initial letter, matching the web player's
 * placeholderArt. Never a null URI, never an app-private file:// or
 * content:// URI Auto cannot open.
 *
 * Bytes are cached per label (an album's tracks share one placeholder)
 * and kept small (256px JPEG) so browse lists stay inside binder
 * limits.
 */
object CoverArt {
    private const val SIZE = 256
    private val cache = ConcurrentHashMap<String, ByteArray>()

    /** Hue (0..359) for a label — same hash as the web placeholder. */
    fun hueFor(label: String): Int {
        var h = 0
        for (ch in label) h = (h * 31 + ch.code) % 360
        return h
    }

    /** First letter/digit of the label, upper-cased; "♪" when none. */
    fun initialFor(label: String): String {
        val first = label.trim().firstOrNull { it.isLetterOrDigit() }
        return first?.uppercaseChar()?.toString() ?: "♪"
    }

    fun placeholderBytes(label: String?): ByteArray {
        val key = label?.trim()?.takeIf { it.isNotEmpty() } ?: "♪"
        if (cache.size > 256) cache.clear()
        return cache.getOrPut(key) { render(key) }
    }

    fun placeholderBitmap(label: String?, size: Int = 192): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        drawInto(Canvas(bmp), label?.trim()?.takeIf { it.isNotEmpty() } ?: "♪", size)
        return bmp
    }

    private fun render(label: String): ByteArray {
        val bmp = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        drawInto(Canvas(bmp), label, SIZE)
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 82, out)
        bmp.recycle()
        return out.toByteArray()
    }

    private fun drawInto(canvas: Canvas, label: String, size: Int) {
        val hue = hueFor(label).toFloat()
        val c1 = Color.HSVToColor(floatArrayOf(hue, 0.62f, 0.62f))
        val c2 = Color.HSVToColor(floatArrayOf((hue + 55f) % 360f, 0.62f, 0.40f))
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, size.toFloat(), size.toFloat(), c1, c2, Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), bg)
        val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x29FFFFFF
        }
        canvas.drawCircle(size * 0.82f, size * 0.15f, size * 0.32f, glow)
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xEBFFFFFF.toInt()
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = size * 0.48f
            setShadowLayer(size * 0.02f, 0f, size * 0.01f, 0x66000000)
        }
        val y = size / 2f - (text.descent() + text.ascent()) / 2f
        canvas.drawText(initialFor(label), size / 2f, y, text)
    }
}

/**
 * Sets artwork on a MediaMetadata builder the Auto-safe way: remote URI
 * when there is one, generated placeholder bytes otherwise. Exactly one
 * of the two is ever set — with both present, Auto prefers the bitmap
 * and real art would never show.
 */
fun MediaMetadata.Builder.setArtwork(remoteUrl: String?, label: String?): MediaMetadata.Builder {
    if (!remoteUrl.isNullOrBlank() &&
        (remoteUrl.startsWith("http://") || remoteUrl.startsWith("https://"))
    ) {
        setArtworkUri(android.net.Uri.parse(remoteUrl))
    } else {
        setArtworkData(
            CoverArt.placeholderBytes(label),
            MediaMetadata.PICTURE_TYPE_FRONT_COVER
        )
    }
    return this
}
