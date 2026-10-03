package org.abdat.syncboard.session.domain

import org.abdat.syncboard.board.domain.StrokeWidth
import org.abdat.syncboard.kernel.InkColor
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.kernel.Point

/** A remote stroke still being drawn. */
data class LiveStroke(
    val from: PeerId,
    val strokeKey: Int,
    val points: List<Point>,
    val ink: InkColor,
    val width: StrokeWidth,
    val updatedAt: Long,
)

/**
 * Remote strokes in progress and cursors, built from live events (live-relay spec). A stroke ends
 * when its sender's committed stroke arrives ([onCommitted]) or after [staleMillis] of silence.
 * Never stored. Confined to one coroutine.
 */
class LivePreviews(
    private val staleMillis: Long = SessionLimits().livePreviewStaleMillis,
    private val maxPoints: Int = 20_000,
) {
    private val strokeMap = LinkedHashMap<Pair<PeerId, Int>, LiveStroke>()
    private val cursorMap = LinkedHashMap<PeerId, Point>()

    val strokes: List<LiveStroke> get() = strokeMap.values.toList()
    val cursors: List<PeerCursor> get() = cursorMap.map { (peer, at) -> PeerCursor(peer, at) }

    fun onEvent(tagged: TaggedLiveEvent, now: Long) {
        when (val event = tagged.event) {
            is LiveEvent.Cursor -> cursorMap[tagged.from] = event.position
            is LiveEvent.StrokeProgress -> {
                val key = tagged.from to event.strokeKey
                val old = strokeMap[key]?.points.orEmpty()
                val points = (old + event.newPoints).take(maxPoints)
                strokeMap[key] = LiveStroke(tagged.from, event.strokeKey, points, event.ink, event.width, now)
            }
        }
    }

    /** [from]'s finished stroke arrived as a change: its previews are no longer needed. */
    fun onCommitted(from: PeerId) {
        strokeMap.keys.removeAll { it.first == from }
    }

    /** [peer] left: drop its stroke previews and its cursor. */
    fun forget(peer: PeerId) {
        onCommitted(peer)
        cursorMap.remove(peer)
    }

    /** Drops strokes silent for [staleMillis]; true when something was dropped. */
    fun prune(now: Long): Boolean = strokeMap.values.removeAll { now - it.updatedAt >= staleMillis }
}
