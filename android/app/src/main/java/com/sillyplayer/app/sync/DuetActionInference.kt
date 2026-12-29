package com.sillyplayer.app.sync

import com.sillyplayer.app.data.DuetAction

/**
 * v4.1 Duet Stats: classify MY OWN playback change for the action
 * report, by diffing the snapshot I last sent against the new one.
 * Pure (SyncState in, action out) so the harness can drive it.
 *
 * Only ever called on locally-originated broadcasts — remote state
 * application suppresses broadcasts in PlayerManager, so a partner's
 * skip can never be reported as mine (no loops, no double credit).
 *
 * Queue-window shifts are the tricky case: the synced queue is a
 * 200-track window, so advancing far enough slides ids in/out without
 * anyone queueing or picking. Those diffs are recognised by the
 * current track already existing in the previous queue.
 */
object DuetActionInference {

    /**
     * Returns (wire action, track it acted on) or null when nothing
     * reportable changed (shuffle/repeat, drift, heartbeat).
     * [elapsedMs] is time since [prev] was sent, for seek detection.
     */
    fun infer(
        prev: SyncState?,
        next: SyncState,
        elapsedMs: Long
    ): Pair<String, SyncTrack?>? {
        if (prev == null) return null
        val prevIds = prev.queue.map { it.id }
        val nextIds = next.queue.map { it.id }
        val prevCurrent = prev.queue.getOrNull(prev.index)
        val nextCurrent = next.queue.getOrNull(next.index)

        // Queue grew with a genuinely new track: queue vs play-next
        // by where it landed relative to the playing track.
        if (nextIds.size > prevIds.size) {
            val added = next.queue.firstOrNull { it.id !in prevIds }
            if (added != null) {
                val insertAt = next.queue.indexOfFirst { it.id == added.id }
                val action = if (insertAt == next.index + 1) {
                    DuetAction.PLAY_NEXT
                } else {
                    DuetAction.QUEUE
                }
                return action to added
            }
        }

        // Current track changed.
        if (nextCurrent != null && nextCurrent.id != prevCurrent?.id) {
            // A 200-track sync window sliding forward brings a
            // brand-new id in at the end while ~all ids stay shared:
            // that's advancing/skipping, not picking a new queue.
            val overlap = nextIds.count { it in prevIds }
            val windowSlide = prevIds.size > 8 &&
                overlap >= minOf(prevIds.size, nextIds.size) - 2
            return if (nextCurrent.id in prevIds || windowSlide) {
                // Was already queued (or slid in): skipped to it.
                DuetAction.SKIP to nextCurrent
            } else {
                // Brand-new queue/track: a pick.
                DuetAction.PICK to nextCurrent
            }
        }

        // Same track: play/pause toggle.
        if (next.playing != prev.playing) {
            return (if (next.playing) DuetAction.PLAY else DuetAction.PAUSE) to nextCurrent
        }

        // Same track, same play state: position jump beyond normal
        // playback advance is a seek. Radio has no position to seek.
        if (nextCurrent != null && !nextCurrent.isRadio && nextIds == prevIds) {
            val expected = prev.positionSec +
                if (prev.playing) elapsedMs.coerceAtLeast(0L) / 1000.0 else 0.0
            if (kotlin.math.abs(next.positionSec - expected) > 2.5) {
                return DuetAction.SEEK to nextCurrent
            }
        }
        return null
    }
}
