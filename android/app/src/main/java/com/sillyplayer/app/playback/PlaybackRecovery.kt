package com.sillyplayer.app.playback

/**
 * Pure playback-recovery decisions (v3.4), kept free of Android types so
 * a JVM harness can exercise them without a device.
 *
 * Two Dec 17 bugs live here:
 *
 * 1. Car head unit: TVA Monitor progress bar + ECG ball frozen at the
 *    start while the timer advanced and the duration read 0:00. The
 *    head unit streams over the phone hotspot (metered), so v3.0's Auto
 *    quality transcodes to MP3 — and a transcoded Navidrome stream has
 *    no known length, so ExoPlayer reports duration as C.TIME_UNSET.
 *    PlayerManager coerced that to 0 and every progress calculation
 *    (seek thumb, TVA ball, moon phase, …) divided by zero and pinned
 *    at 0. Same for ALAC→FLAC transcodes anywhere. The song's metadata
 *    duration from the server is the correct fallback.
 *
 * 2. Phone background: queue stopped after a song, PLAY-004 twice
 *    (ERROR_CODE_IO_NETWORK_CONNECTION_FAILED, cause GaiException —
 *    DNS). The v2.9 ladder (2 retries, 1.5 s + 4 s) is too short for a
 *    screen-off DNS/network hiccup at a track transition, and once it
 *    gave up the queue was dead until the owner reopened the app. The
 *    ladder is now ~72 s of backoff, then it skips to the next track
 *    and keeps trying there (bounded by a consecutive-failure cap so a
 *    genuinely dead network still surfaces PLAY-004 instead of
 *    churning through the whole queue).
 */
object PlaybackRecovery {

    /** Backoff before each IO-error retry, in order. ~72 s total. */
    val IO_RETRY_BACKOFF_MS: List<Long> =
        listOf(1_500L, 3_000L, 6_000L, 12_000L, 20_000L, 30_000L)

    /**
     * Cap on back-to-back IO failures (across track skips) with no
     * successful STATE_READY in between. One full ladder is 6 retries;
     * the cap allows roughly two tracks' worth of trying before the
     * network is declared dead and PLAY-004 surfaces.
     */
    const val MAX_CONSECUTIVE_IO_FAILURES = 14

    /**
     * The duration the UI should show: ExoPlayer's when it knows one
     * (raw files), otherwise the server metadata duration (transcoded
     * streams report C.TIME_UNSET, a huge negative). Never negative.
     */
    fun effectiveDurationMs(playerDurationMs: Long, metadataDurationMs: Long): Long =
        when {
            playerDurationMs > 0L -> playerDurationMs
            metadataDurationMs > 0L -> metadataDurationMs
            else -> 0L
        }

    sealed interface Action {
        /** Retry the same track after [delayMs]. */
        data class Retry(val delayMs: Long) : Action

        /** This track's ladder is exhausted; advance and try there. */
        data object SkipToNext : Action

        /** Surface PLAY-004 and stop. */
        data object GiveUp : Action
    }

    /**
     * Decide what an IO playback error does next.
     *
     * @param retriesUsed retries already spent on the current track
     * @param consecutiveFailures IO failures since the last STATE_READY,
     *   counting this one
     * @param hasNextTrack whether the queue has a track after this one
     * @param playIntent whether the user actually wants playback
     *   (playWhenReady before the error). Without intent there is
     *   nothing to keep alive — surface the error immediately.
     */
    fun ioErrorAction(
        retriesUsed: Int,
        consecutiveFailures: Int,
        hasNextTrack: Boolean,
        playIntent: Boolean
    ): Action {
        if (!playIntent) return Action.GiveUp
        if (consecutiveFailures > MAX_CONSECUTIVE_IO_FAILURES) return Action.GiveUp
        if (retriesUsed < IO_RETRY_BACKOFF_MS.size) {
            return Action.Retry(IO_RETRY_BACKOFF_MS[retriesUsed])
        }
        return if (hasNextTrack) Action.SkipToNext else Action.GiveUp
    }
}
