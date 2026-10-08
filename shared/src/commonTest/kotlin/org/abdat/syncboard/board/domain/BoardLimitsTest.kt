package org.abdat.syncboard.board.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.abdat.syncboard.board.domain.BoardError.TooLarge.Limit
import org.abdat.syncboard.kernel.AssetId
import org.abdat.syncboard.kernel.Bounds
import org.abdat.syncboard.kernel.InkColor
import org.abdat.syncboard.kernel.ItemId
import org.abdat.syncboard.kernel.Point
import org.abdat.syncboard.kernel.TextLimits
import org.abdat.syncboard.session.domain.SessionLimits

class BoardLimitsTest {

    private val limits = BoardLimits()
    private val id = ItemId("item")
    private val box = Bounds(0f, 0f, 100f, 40f)

    private fun limitOf(item: CanvasItem): Limit? = limits.check(item)?.limit

    private fun stroke(points: List<Point>) = FreehandStroke(id, points, InkColor.Black, StrokeWidth.Medium)
    private fun stroke(count: Int) = stroke(List(count) { Point(it.toFloat(), 0f) })
    private fun shape(end: Point) = ShapeItem(id, ShapeKind.Line, Point(0f, 0f), end, InkColor.Black, StrokeWidth.Thin)
    private fun text(length: Int, bounds: Bounds = box) = TextItem(id, "a".repeat(length), bounds, InkColor.Black)
    private fun latex(length: Int) = LatexFormula(id, "x".repeat(length), box, InkColor.Black)
    private fun graph(curves: Int, sourceLength: Int = 1, bounds: Bounds = box) =
        FunctionGraph(id, List(curves) { GraphCurve("x".repeat(sourceLength), InkColor.Blue) }, GraphViewport(), bounds)

    @Test
    fun `stroke points at the limit and over it`() {
        assertNull(limitOf(stroke(20_000)))
        assertEquals(Limit.StrokePoints, limitOf(stroke(20_001)))
    }

    @Test
    fun `text length at the limit and over it`() {
        assertNull(limitOf(text(10_000)))
        assertEquals(Limit.TextLength, limitOf(text(10_001)))
    }

    @Test
    fun `text font size inside and outside its range`() {
        fun sized(size: Float?) = TextItem(id, "a", box, InkColor.Black, size)
        assertNull(limitOf(sized(null)))
        assertNull(limitOf(sized(4f)))
        assertNull(limitOf(sized(2_000f)))
        assertEquals(Limit.FontSize, limitOf(sized(0f)))
        assertEquals(Limit.FontSize, limitOf(sized(2_001f)))
        assertEquals(Limit.FontSize, limitOf(sized(Float.NaN)))
    }

    @Test
    fun `scaling text scales its font by the box's actual factor`() {
        val item = TextItem(id, "a", Bounds(0f, 0f, 100f, 40f), InkColor.Black, 24f)
        assertEquals(48f, item.scale(Point(0f, 0f), 2f).fontSize)
        // The box stops at its 8-unit minimum, so the font stops with it.
        val tiny = item.scale(Point(0f, 0f), 0.01f)
        assertEquals(24f * tiny.bounds.width / 100f, tiny.fontSize)
        assertEquals(28f, TextItem(id, "a", Bounds(0f, 0f, 100f, 40f), InkColor.Black).effectiveFontSize)
    }

    @Test
    fun `a sound duration inside and outside its range`() {
        val asset = AssetId.of(byteArrayOf(1))
        fun sound(duration: Long?) = SoundItem(id, asset, "clip", box, InkColor.Blue, duration)
        assertNull(limitOf(sound(null)))
        assertNull(limitOf(sound(0)))
        assertNull(limitOf(sound(3_600_000)))
        assertEquals(Limit.Coordinates, limitOf(sound(-5)))
        assertEquals(Limit.Coordinates, limitOf(sound(3_600_001)))
    }

    @Test
    fun `latex length at the limit and over it`() {
        assertNull(limitOf(latex(5_000)))
        assertEquals(Limit.TextLength, limitOf(latex(5_001)))
    }

    @Test
    fun `graph curves at the limit and over it`() {
        assertNull(limitOf(graph(6)))
        assertEquals(Limit.GraphCurves, limitOf(graph(7)))
    }

    @Test
    fun `graph expression length at the limit and over it`() {
        assertNull(limitOf(graph(1, sourceLength = 1_000)))
        assertEquals(Limit.TextLength, limitOf(graph(1, sourceLength = 1_001)))
    }

    @Test
    fun `coordinates at the limit and over it`() {
        assertNull(limitOf(shape(Point(1e7f, -1e7f))))
        assertEquals(Limit.Coordinates, limitOf(shape(Point(2e7f, 0f))))
        assertNull(limitOf(stroke(listOf(Point(1e7f, 1e7f)))))
        assertEquals(Limit.Coordinates, limitOf(stroke(listOf(Point(0f, -2e7f)))))
    }

    @Test
    fun `NaN coordinates are rejected`() {
        assertEquals(Limit.Coordinates, limitOf(text(1, Bounds(Float.NaN, 0f, 10f, 10f))))
        assertEquals(Limit.Coordinates, limitOf(stroke(listOf(Point(0f, 0f), Point(Float.NaN, 1f)))))
    }

    @Test
    fun `infinite coordinates are rejected`() {
        assertEquals(Limit.Coordinates, limitOf(graph(1, bounds = Bounds(0f, 0f, Float.POSITIVE_INFINITY, 10f))))
        assertEquals(Limit.Coordinates, limitOf(shape(Point(Float.NEGATIVE_INFINITY, 0f))))
    }

    @Test
    fun `board limit defaults`() {
        assertEquals(
            BoardLimits(
                maxItems = 20_000,
                maxPointsPerStroke = 20_000,
                maxTextLength = 10_000,
                maxLatexLength = 5_000,
                maxExpressionLength = 1_000,
                maxGraphCurves = 6,
                maxCoordinate = 1e7f,
                undoDepth = 100,
            ),
            BoardLimits(),
        )
    }

    @Test
    fun `text and file and session limit defaults`() {
        assertEquals(TextLimits(sessionName = 40, displayName = 32, boardTitle = 80), TextLimits())
        assertEquals(32L * 1024 * 1024, FileLimits().maxBytes)
        with(SessionLimits()) {
            assertEquals(30, capacity)
            assertEquals(1024 * 1024, maxMessageBytes)
            assertEquals(200, messagesPerSecond)
            assertEquals(32, maxJsonDepth)
            assertEquals(64, maxIdLength)
            assertEquals(50_000, logMaxChanges)
            assertEquals(32L * 1024 * 1024, logMaxBytes)
            assertEquals(10_000, outboxMaxChanges)
            assertEquals(5L * 1024 * 1024, outboxMaxBytes)
            assertEquals(5, pinMaxFailures)
            assertEquals(60_000, pinWindowMillis)
            assertEquals(60_000, pinLockoutMillis)
            assertEquals(64, maxSockets)
            assertEquals(5_000, handshakeTimeoutMillis)
        }
    }
}
