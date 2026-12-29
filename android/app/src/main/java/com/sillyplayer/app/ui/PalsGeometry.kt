package com.sillyplayer.app.ui

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * v3.9 pals themes (Chiikawa / Hachiware / Usagi / Momonga /
 * Cinnamoroll) — pure geometry for the code-drawn ears, motifs and
 * progress trails, matching the Web v8 scenes. No Android/Compose
 * types so a JVM harness can assert every coordinate stays finite
 * and inside its frame at phone, car and mini-bar sizes. All artwork
 * is original shapes drawn in code — no copied art or logos.
 */

enum class EarKind { ROUND, POINTY, LONG, FLOPPY }

/** One ear: base centre, tip, half-width at the base, and the inner
 *  ear scale. Coordinates are in the caller's pixel space. */
data class EarShape(
    val baseX: Float,
    val baseY: Float,
    val tipX: Float,
    val tipY: Float,
    val halfWidth: Float,
    val innerScale: Float
)

object PalsGeometry {

    /**
     * A pair of ears standing on a frame whose top edge is [topY] and
     * whose centre is [cx]. [size] is the ear-pair scale (roughly the
     * frame width the ears belong to). [tilt] in radians sways both
     * ears together (the gentle bob); [bounce] lifts them (Usagi).
     * Ear proportions per kind mirror the web earPair():
     * round = short semicircles, pointy = cat triangles, long = tall
     * bunny ovals, floppy = long ears drooping sideways.
     */
    fun earPair(
        cx: Float,
        topY: Float,
        size: Float,
        kind: EarKind,
        tilt: Float = 0f,
        bounce: Float = 0f
    ): List<EarShape> {
        val spread = when (kind) {
            EarKind.ROUND -> 0.30f
            EarKind.POINTY -> 0.32f
            EarKind.LONG -> 0.20f
            EarKind.FLOPPY -> 0.38f
        } * size
        val height = when (kind) {
            EarKind.ROUND -> 0.30f
            EarKind.POINTY -> 0.42f
            EarKind.LONG -> 0.78f
            EarKind.FLOPPY -> 0.62f
        } * size
        val halfWidth = when (kind) {
            EarKind.ROUND -> 0.17f
            EarKind.POINTY -> 0.16f
            EarKind.LONG -> 0.13f
            EarKind.FLOPPY -> 0.15f
        } * size
        val droop = if (kind == EarKind.FLOPPY) 0.55f else 0.12f
        return listOf(-1f, 1f).map { side ->
            val baseX = cx + side * spread
            val baseY = topY - bounce
            // Tip leans outward by droop and sways with tilt.
            val tipX = baseX + side * height * droop + sin(tilt) * height
            val tipY = baseY - height * cos(tilt) +
                if (kind == EarKind.FLOPPY) height * 0.38f else 0f
            EarShape(baseX, baseY, tipX, tipY, halfWidth, innerScale = 0.55f)
        }
    }

    /** X positions of [count] trail motifs evenly spaced in [x0, x1],
     *  and how many are "lit" at [progress] (0..1). */
    fun trailLitCount(count: Int, progress: Float): Int {
        if (count <= 0) return 0
        val p = progress.coerceIn(0f, 1f)
        return (p * count).toInt().coerceIn(0, count)
    }

    fun trailX(index: Int, count: Int, x0: Float, x1: Float): Float {
        if (count <= 1) return (x0 + x1) / 2f
        val f = index.toFloat() / (count - 1).toFloat()
        return x0 + (x1 - x0) * f
    }

    /**
     * Deterministic drifting motif position: wraps across the width
     * with a gentle vertical bob, like the web driftMotifs(). Returns
     * (x, y) in pixels for a [w]x[h] canvas. [seed] separates motifs;
     * [t] is animation seconds. Speeds are slow (calm/readable).
     */
    fun driftPos(seed: Int, t: Float, w: Float, h: Float): Pair<Float, Float> {
        val fx0 = hash01(seed, 701)
        val fy0 = 0.08f + hash01(seed, 702) * 0.72f
        val speed = 0.006f + hash01(seed, 703) * 0.010f
        val fx = ((fx0 + t * speed) % 1.24f) - 0.12f
        val bob = sin(t * (0.5f + hash01(seed, 704) * 0.6f) + seed * 1.7f) * h * 0.012f
        return (fx * w) to (fy0 * h + bob)
    }

    /** Falling motif position (hearts/sparkles), wraps vertically. */
    fun fallPos(seed: Int, t: Float, w: Float, h: Float): Pair<Float, Float> {
        val fx0 = hash01(seed, 711)
        val speed = 0.014f + hash01(seed, 712) * 0.020f
        val fy = ((hash01(seed, 713) + t * speed) % 1.16f) - 0.08f
        val sway = sin(t * 0.9f + seed * 2.3f) * w * 0.012f
        return (fx0 * w + sway) to (fy * h)
    }

    /** Meadow hill silhouette Y at [xFrac] for a hill whose crest sits
     *  at [crestFrac] of the height — two soft sine humps, phase
     *  drifting very slowly so the meadow breathes. */
    fun hillY(xFrac: Float, crestFrac: Float, h: Float, t: Float, phase: Float): Float {
        val wave = sin((xFrac * 2.1f + phase + t * 0.015f) * PI.toFloat()) * 0.018f +
            sin((xFrac * 5.3f + phase * 2f) * PI.toFloat()) * 0.007f
        return (crestFrac + wave) * h
    }

    /** Paw print toe offsets around a pad centre, scaled by [s]
     *  (pad radius). Four toes in an arc above the pad. */
    fun pawToes(cx: Float, cy: Float, s: Float, rotation: Float): List<Pair<Float, Float>> {
        val angles = floatArrayOf(-0.95f, -0.32f, 0.32f, 0.95f)
        return angles.map { a ->
            val ang = a + rotation
            val dist = s * 1.55f
            (cx + sin(ang) * dist) to (cy - cos(ang) * dist * 0.92f)
        }
    }

    /** Five-point star vertices around (cx, cy). */
    fun starPoints(cx: Float, cy: Float, r: Float, rotation: Float): List<Pair<Float, Float>> =
        (0 until 10).map { i ->
            val ang = rotation + i * PI.toFloat() / 5f - PI.toFloat() / 2f
            val rad = if (i % 2 == 0) r else r * 0.45f
            (cx + cos(ang) * rad) to (cy + sin(ang) * rad)
        }

    /** Cinnamon spiral points (Archimedean), [turns] revolutions. */
    fun spiralPoints(
        cx: Float,
        cy: Float,
        r: Float,
        turns: Float,
        rotation: Float,
        steps: Int = 42
    ): List<Pair<Float, Float>> = (0..steps).map { i ->
        val f = i.toFloat() / steps.toFloat()
        val ang = rotation + f * turns * 2f * PI.toFloat()
        val rad = r * f
        (cx + cos(ang) * rad) to (cy + sin(ang) * rad)
    }
}
