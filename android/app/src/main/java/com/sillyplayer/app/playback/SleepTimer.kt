package com.sillyplayer.app.playback

/**
 * v4.1 sleep timer: pure state + math (no Android types) so the fade,
 * countdown formatting and dimming curve run on a plain JVM harness.
 *
 * The timer itself lives in [PlayerManager] (app-scoped, deadline-based,
 * so it keeps counting with the screen off while the foreground
 * playback service holds the process). This file only decides numbers:
 *
 *  - fade: volume multiplier ramps 1 -> 0 over the final window
 *    (up to 30 s, shorter when the whole timer is shorter, so setting
 *    "end of track" with 20 s left does not instantly drop the volume
 *    to 20/30). The multiplier composes with the user's slider level
 *    and ReplayGain in VolumeMath; neither stored value is touched, so
 *    cancelling or firing restores the exact prior level.
 *  - dim: optional player dimming while the timer runs — a gentle
 *    veil that deepens over the last minute.
 */
enum class SleepTimerMode { OFF, MINUTES, END_OF_TRACK }

data class SleepTimerState(
    val mode: SleepTimerMode = SleepTimerMode.OFF,
    /** Wall-clock deadline for MINUTES; estimated end for END_OF_TRACK. */
    val deadlineMs: Long = 0L,
    /** Remaining time at the last tick (drives countdown UI). */
    val remainingMs: Long = 0L,
    /** Fade window captured when the timer was set (<= 30 s). */
    val fadeWindowMs: Long = SleepTimerMath.MAX_FADE_MS,
    /** Track the END_OF_TRACK timer is armed on. */
    val trackId: String? = null,
    /** Persisted preference: dim the player while the timer runs. */
    val dimEnabled: Boolean = false,
    /** Minutes chosen for MINUTES mode (for the label). */
    val minutes: Int = 0
) {
    val active: Boolean get() = mode != SleepTimerMode.OFF

    /** "Sleep in 12:34" / "Sleep at end of track · 1:23 left". */
    val label: String
        get() = when (mode) {
            SleepTimerMode.OFF -> "Sleep timer off"
            SleepTimerMode.MINUTES ->
                "Sleep in ${SleepTimerMath.formatRemaining(remainingMs)}"
            SleepTimerMode.END_OF_TRACK ->
                "Sleep at end of track · ${SleepTimerMath.formatRemaining(remainingMs)} left"
        }
}

object SleepTimerMath {
    /** Preset choices shown in the picker. */
    val MINUTE_OPTIONS = listOf(5, 10, 15, 30, 45, 60)

    /** The fade never runs longer than this. */
    const val MAX_FADE_MS = 30_000L

    /** Fade window for a timer with [initialRemainingMs] to run. */
    fun fadeWindowFor(initialRemainingMs: Long): Long =
        initialRemainingMs.coerceIn(1_000L, MAX_FADE_MS)

    /**
     * Volume multiplier for [remainingMs] left: 1.0 until the fade
     * window, then a smooth (ease-in) ramp to 0 at the deadline.
     * Ease-in keeps the first half of the fade subtle and does most
     * of the work near the end, which reads as "drifting off" rather
     * than someone turning a knob. Exactly 0 at/past the deadline and
     * exactly 1 at/before the window start.
     */
    fun fadeFactor(remainingMs: Long, fadeWindowMs: Long): Float {
        if (remainingMs <= 0L) return 0f
        val window = fadeWindowMs.coerceAtLeast(1L)
        if (remainingMs >= window) return 1f
        val t = remainingMs.toFloat() / window.toFloat() // 1 -> 0
        return (t * t * (3f - 2f * t)).coerceIn(0f, 1f) // smoothstep
    }

    fun remainingMs(deadlineMs: Long, nowMs: Long): Long =
        (deadlineMs - nowMs).coerceAtLeast(0L)

    /** Countdown text: "12:34", "1:02:03" past an hour, "0:07" at the end. */
    fun formatRemaining(ms: Long): String {
        val totalSec = ((ms.coerceAtLeast(0L) + 999L) / 1000L).toInt()
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s)
        else "%d:%02d".format(m, s)
    }

    /**
     * Black-veil alpha for the optional dimming: 0 when disabled or
     * the timer is off, a gentle 0.30 while it runs, deepening to
     * 0.72 over the final minute. Never fully black — the countdown
     * and Cancel stay readable.
     */
    /** Short status for Settings / mini player / widget. */
    fun statusLabel(state: SleepTimerState): String = when (state.mode) {
        SleepTimerMode.OFF -> "Off"
        SleepTimerMode.MINUTES -> "Sleep in ${formatRemaining(state.remainingMs)}"
        SleepTimerMode.END_OF_TRACK ->
            "Sleep at end of track · ${formatRemaining(state.remainingMs)} left"
    }

    fun dimAlpha(state: SleepTimerState): Float {
        if (!state.active || !state.dimEnabled) return 0f
        val lastMinute = 60_000L
        if (state.remainingMs >= lastMinute) return 0.30f
        val t = 1f - (state.remainingMs.coerceAtLeast(0L).toFloat() / lastMinute)
        return 0.30f + 0.42f * t.coerceIn(0f, 1f)
    }
}
