package org.abdat.syncboard.session.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.abdat.syncboard.board.domain.StrokeWidth
import org.abdat.syncboard.kernel.InkColor
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.kernel.Point

class LivePreviewsTest {

    private val a = PeerId("a")
    private fun progress(key: Int, vararg xs: Float) =
        LiveEvent.StrokeProgress(key, xs.map { Point(it, 0f) }, InkColor.Blue, StrokeWidth.Thin)

    @Test
    fun `points accumulate per stroke`() {
        val previews = LivePreviews()
        previews.onEvent(TaggedLiveEvent(a, progress(1, 0f, 1f)), now = 0)
        previews.onEvent(TaggedLiveEvent(a, progress(1, 2f)), now = 10)
        assertEquals(listOf(0f, 1f, 2f), previews.strokes.single().points.map { it.x })
    }

    @Test
    fun `a committed stroke ends its preview`() {
        val previews = LivePreviews()
        previews.onEvent(TaggedLiveEvent(a, progress(1, 0f)), now = 0)
        previews.onCommitted(a)
        assertTrue(previews.strokes.isEmpty())
    }

    @Test
    fun `a silent stroke goes stale after three seconds`() {
        val previews = LivePreviews(staleMillis = 3_000)
        previews.onEvent(TaggedLiveEvent(a, progress(1, 0f)), now = 0)
        assertEquals(false, previews.prune(2_999))
        assertEquals(true, previews.prune(3_000))
        assertTrue(previews.strokes.isEmpty())
    }

    @Test
    fun `cursors keep the latest position and leave with their peer`() {
        val previews = LivePreviews()
        previews.onEvent(TaggedLiveEvent(a, LiveEvent.Cursor(Point(1f, 1f))), now = 0)
        previews.onEvent(TaggedLiveEvent(a, LiveEvent.Cursor(Point(2f, 2f))), now = 1)
        assertEquals(listOf(PeerCursor(a, Point(2f, 2f))), previews.cursors)
        previews.forget(a)
        assertTrue(previews.cursors.isEmpty())
    }

    @Test
    fun `laser trails cap at the max length and fade after down is false`() {
        val previews = LivePreviews(staleMillis = 3_000, laserFadeMillis = 1_000, trailPoints = 4)
        repeat(6) { i ->
            previews.onEvent(TaggedLiveEvent(a, LiveEvent.Laser(Point(i.toFloat(), 0f), down = true)), now = i * 10L)
        }
        val active = previews.lasers.single()
        assertEquals(true, active.down)
        assertEquals(listOf(2f, 3f, 4f, 5f), active.trail.map { it.x })

        previews.onEvent(TaggedLiveEvent(a, LiveEvent.Laser(Point(6f, 0f), down = false)), now = 100)
        val released = previews.lasers.single()
        assertEquals(false, released.down)
        assertEquals(listOf(3f, 4f, 5f, 6f), released.trail.map { it.x })

        assertEquals(false, previews.prune(1_099))
        assertEquals(1, previews.lasers.size)
        assertEquals(true, previews.prune(1_100))
        assertTrue(previews.lasers.isEmpty())
    }

    @Test
    fun `a silent laser with lost down=false expires after staleMillis or when peer leaves`() {
        val previews = LivePreviews(staleMillis = 3_000, laserFadeMillis = 1_000)
        previews.onEvent(TaggedLiveEvent(a, LiveEvent.Laser(Point(1f, 2f), down = true)), now = 0)
        assertEquals(false, previews.prune(2_999))
        assertEquals(true, previews.prune(3_000))
        assertTrue(previews.lasers.isEmpty())

        previews.onEvent(TaggedLiveEvent(a, LiveEvent.Laser(Point(3f, 4f), down = true)), now = 4_000)
        assertEquals(1, previews.lasers.size)
        previews.forget(a)
        assertTrue(previews.lasers.isEmpty())
    }
}
