package com.sillyplayer.app.playback

/**
 * v3.8 user volume, composed with ReplayGain instead of fighting it.
 * Pure functions, no Android types, so the composition can be
 * exercised on a plain JVM harness.
 *
 * The one number ExoPlayer sees is:
 *
 *     player.volume = effective(userVolume, muted, replayGainFactor)
 *                   = (muted ? 0 : userVolume) * replayGainFactor
 *
 * ReplayGain keeps its exact pre-v3.8 meaning: with the slider at
 * 100% and mute off, effective == replayGainFactor (1.0 when the
 * setting is off or the track has no gain tags, the coerced gain
 * otherwise). Dragging the slider scales that down proportionally;
 * a track change recomputes only the ReplayGain factor and never
 * stomps the user's level back to full. (Media3's audio-focus
 * ducking is a separate internal multiplier, so calls/notifications
 * still duck under whatever this returns.)
 */
object VolumeMath {

    /** Slider level as stored/shown: always within 0..1. */
    fun clampUserVolume(v: Float): Float =
        if (v.isNaN()) 1f else v.coerceIn(0f, 1f)

    /**
     * ReplayGain factor for one track: 10^(gainDb/20), never boosting
     * past the peak, coerced to 0.1..1.0 — identical to the pre-v3.8
     * applyReplayGain math. Null gain (setting off / no tags) = 1.0.
     */
    fun replayGainFactor(gainDb: Double?, peak: Double?): Float {
        if (gainDb == null) return 1f
        var volume = Math.pow(10.0, gainDb / 20.0)
        if (peak != null && peak > 0) volume = minOf(volume, 1.0 / peak)
        return volume.coerceIn(0.1, 1.0).toFloat()
    }

    /**
     * The composed volume handed to ExoPlayer. [sleepFadeFactor]
     * (v4.1) is the sleep timer's 1 -> 0 ramp: a third multiplier, so
     * fading never writes the slider level or the ReplayGain factor —
     * when the timer fires or is cancelled the factor returns to 1
     * and the exact prior level is back.
     */
    fun effective(
        userVolume: Float,
        muted: Boolean,
        replayGainFactor: Float,
        sleepFadeFactor: Float = 1f
    ): Float {
        val user = if (muted) 0f else clampUserVolume(userVolume)
        val rg = if (replayGainFactor.isNaN()) 1f else replayGainFactor.coerceIn(0f, 1f)
        val fade = if (sleepFadeFactor.isNaN()) 1f else sleepFadeFactor.coerceIn(0f, 1f)
        return (user * rg * fade).coerceIn(0f, 1f)
    }
}
