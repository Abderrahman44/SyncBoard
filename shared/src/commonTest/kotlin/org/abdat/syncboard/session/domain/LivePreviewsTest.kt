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
}
