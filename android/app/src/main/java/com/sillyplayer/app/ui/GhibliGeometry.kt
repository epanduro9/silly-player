package com.sillyplayer.app.ui

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * v4.0 Ghibli-inspired themes — pure geometry for the code-drawn
 * scenes, matching the Web v10 painters. No Android/Compose types so
 * a JVM harness can assert every coordinate stays finite and inside
 * its frame at phone, car and mini-bar sizes. All artwork is
 * original shapes drawn in code — no copied art or logos.
 */
object GhibliGeometry {

    /** How many of [count] trail motifs are lit at [progress] (0..1).
     *  The first motif lights as soon as the song starts. */
    fun litCount(count: Int, progress: Float): Int {
        if (count <= 0) return 0
        val p = progress.coerceIn(0f, 1f)
        if (p <= 0f) return 0
        return (p * (count - 1)).toInt() + 1
    }

    /** Is trail motif [index] of [count] lit at [progress]? Matches
     *  the web gTrail(): lit when its fraction <= progress. */
    fun isLit(index: Int, count: Int, progress: Float): Boolean {
        if (count <= 1) return progress > 0f
        val f = index.toFloat() / (count - 1).toFloat()
        return f <= progress.coerceIn(0f, 1f) + 0.001f
    }

    /** X of trail motif [index] evenly spaced in [x0, x1]. */
    fun trailX(index: Int, count: Int, x0: Float, x1: Float): Float {
        if (count <= 1) return (x0 + x1) / 2f
        val f = index.toFloat() / (count - 1).toFloat()
        return x0 + (x1 - x0) * f
    }

    /** Point on the progress arc (Laputa crystal ring / Wind
     *  contrail): starts at the top, sweeps clockwise. */
    fun arcPoint(cx: Float, cy: Float, r: Float, progress: Float): Pair<Float, Float> {
        val a = -PI.toFloat() / 2f + progress.coerceIn(0f, 1f) * 2f * PI.toFloat()
        return (cx + cos(a) * r) to (cy + sin(a) * r)
    }

    /** Sweep angle in degrees for the progress arc. */
    fun arcSweep(progress: Float): Float = progress.coerceIn(0f, 1f) * 360f

    /** Ponyo wave-crest Y at fraction [f] of the trail, animated. */
    fun crestY(f: Float, baseY: Float, amp: Float, t: Float, playing: Boolean): Float {
        val speed = if (playing) 2.6f else 1.3f
        return baseY + sin(f * 2f * PI.toFloat() * 2.2f - t * speed) * amp
    }

    /** Kiki delivery-route Y: a shallow arc peaking mid-route. */
    fun routeY(f: Float, baseY: Float, lift: Float): Float =
        baseY - sin(f.coerceIn(0f, 1f) * PI.toFloat()) * lift

    /** Wind Rises backdrop flight path (wide looping ellipse). */
    fun flightPos(u: Float, w: Float, h: Float): Pair<Float, Float> {
        val a = u * 2f * PI.toFloat()
        return (w * (0.5f + 0.38f * sin(a))) to
            (h * (0.30f + 0.085f * sin(a * 2f + 1.2f)))
    }

    /** Heading (radians) along the flight path at [u]. */
    fun flightHeading(u: Float, w: Float, h: Float): Float {
        val a = flightPos(u, w, h)
        val b = flightPos(u + 0.004f, w, h)
        return kotlin.math.atan2(b.second - a.second, b.first - a.first)
    }

    /** Laputa island crystal position: [index] of [count] embedded
     *  across the rock underside, deepest in the middle. */
    fun crystalPos(
        index: Int, count: Int, cx: Float, topY: Float, islandW: Float
    ): Pair<Float, Float> {
        val f = if (count <= 1) 0.5f else index.toFloat() / (count - 1).toFloat()
        val x = cx - islandW * 0.36f + islandW * 0.72f * f
        val y = topY + islandW * (0.12f + 0.15f * sin(f * PI.toFloat()))
        return x to y
    }

    /** Deterministic wandering position (soot sprites, spores):
     *  a slow Lissajous drift around a seeded home point. */
    fun wanderPos(
        seed: Int, t: Float, w: Float, h: Float
    ): Pair<Float, Float> {
        val hx = 0.08f + hash01(seed, 705) * 0.84f
        val hy = 0.30f + hash01(seed, 706) * 0.58f
        val x = hx * w + sin(t * (0.24f + hash01(seed, 707) * 0.2f) + seed * 2.6f) * w * 0.045f
        val y = hy * h + cos(t * (0.34f + hash01(seed, 708) * 0.25f) + seed * 1.8f) * h * 0.018f
        return x to y
    }

    /** Lantern-string Y at fraction [f]: a sagging catenary-ish arc. */
    fun lanternStringY(f: Float, topY: Float, sag: Float): Float =
        topY + sin(f.coerceIn(0f, 1f) * PI.toFloat()) * sag

    /** Flower openness at [progress] for bloom-trail flower [index]:
     *  buds before its turn, opens quickly as progress passes it. */
    fun bloomOpen(index: Int, count: Int, progress: Float): Float {
        val f = if (count <= 1) 0f else index.toFloat() / (count - 1).toFloat()
        val p = progress.coerceIn(0f, 1f)
        return if (f <= p) (0.35f + (p - f) * 7f).coerceIn(0.35f, 1f) else 0.12f
    }

    /** Staff-line note Y (Whisper): notes sit on the five lines in a
     *  gentle melodic pattern. Returns line index 0..4. */
    fun noteLine(index: Int): Int = (index * 29) % 5

    /** Scene speed factor: full while playing, calm drift paused.
     *  The phase clock accumulates, so toggling never jumps. */
    fun speedFactor(playing: Boolean): Float = if (playing) 1f else 0.35f

    /**
     * Scale unit for drawGhibliSeek motifs: ONE dp in device pixels.
     * The seek painters size every motif as a multiple of this unit
     * (soot r = 8 units, lantern glow = ~16 units, ...), so the unit
     * must come from the display density ONLY — never from a
     * coordinate. v4.2 passed the playhead X (hundreds of px) here by
     * name collision (`px` meant playhead in drawThemedSeek but scale
     * unit in drawGhibliSeek), which drew motifs thousands of px
     * across, unclipped, over the artwork/title/controls.
     */
    fun seekUnitPx(density: Float): Float = density.coerceIn(0.5f, 4f)

    /** Farthest any seek motif reaches from the seek centre line, in
     *  [seekUnitPx] units (crystal/lantern/kodama glows). With a
     *  36dp seek canvas + 10dp clip margin, 28 units are available. */
    const val SEEK_MAX_EXTENT_UNITS = 25f
}
