package org.abdat.syncboard.board.data

import kotlin.math.PI
import kotlin.math.sin
import org.abdat.syncboard.board.domain.BoardTitle
import org.abdat.syncboard.board.domain.CanvasItem
import org.abdat.syncboard.board.domain.FreehandStroke
import org.abdat.syncboard.board.domain.FunctionGraph
import org.abdat.syncboard.board.domain.GraphCurve
import org.abdat.syncboard.board.domain.GraphViewport
import org.abdat.syncboard.board.domain.LatexFormula
import org.abdat.syncboard.board.domain.ShapeItem
import org.abdat.syncboard.board.domain.ShapeKind
import org.abdat.syncboard.board.domain.StrokeWidth
import org.abdat.syncboard.board.domain.TextItem
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.Bounds
import org.abdat.syncboard.kernel.InkColor
import org.abdat.syncboard.kernel.ItemId
import org.abdat.syncboard.kernel.Point
import org.abdat.syncboard.session.data.FakeLan

/** One seeded board: the library demos, and the boards of the fake LAN sessions (hidden from the library). */
internal class DemoBoard(val id: BoardId, val title: BoardTitle, val editedAt: Long, val isLive: Boolean, val items: List<CanvasItem>)

/** Seed content so every screen has something believable to show before sync exists. */
internal object DemoContent {

    private fun id(board: String, n: Int) = ItemId("$board-$n")

    private const val HOUR = 3_600_000L
    private const val DAY = 24 * HOUR

    /** Seed titles are constants, so a typo fails at startup (design D2). */
    private fun title(raw: String) = BoardTitle.parse(raw).getOrThrow()

    /** Every seeded board, with edit times relative to [now]. */
    fun boards(now: Long): List<DemoBoard> = listOf(
        DemoBoard(BoardId("calculus"), title("Calculus — Limits"), now - 2 * HOUR, true, calculus("calculus")),
        DemoBoard(BoardId("kinematics"), title("Kinematics lab"), now - DAY, false, kinematics("kinematics")),
        DemoBoard(BoardId("vectors"), title("Vectors revision"), now - 3 * DAY, false, vectors("vectors")),
        DemoBoard(BoardId("solids"), title("Solids & volumes"), now - 7 * DAY, false, solids("solids")),
        DemoBoard(BoardId("quadratics"), title("Quadratics"), now - 14 * DAY, false, quadratics("quadratics")),
        DemoBoard(BoardId("trig"), title("Trigonometry"), now - 21 * DAY, false, trigonometry("trig")),
    ) + FakeLan.sessions.map { remote ->
        DemoBoard(remote.session.boardId, title(remote.session.name.value), now, true, kinematics(remote.session.boardId.value))
    }

    fun kinematics(board: String): List<CanvasItem> = listOf(
        ShapeItem(id(board, 1), ShapeKind.Arrow, Point(60f, 420f), Point(560f, 420f), InkColor.Black, StrokeWidth.Thin),
        ShapeItem(id(board, 2), ShapeKind.Arrow, Point(60f, 420f), Point(60f, 60f), InkColor.Black, StrokeWidth.Thin),
        FreehandStroke(
            id(board, 3),
            (0..40).map { i -> val t = i / 40f; Point(60f + 440f * t, 420f - 320f * 4f * t * (1f - t)) },
            InkColor.Blue, StrokeWidth.Medium,
        ),
        ShapeItem(id(board, 4), ShapeKind.Arrow, Point(60f, 420f), Point(130f, 330f), InkColor.Red, StrokeWidth.Medium),
        ShapeItem(id(board, 5), ShapeKind.Line, Point(280f, 100f), Point(280f, 420f), InkColor.Purple, StrokeWidth.Thin),
        TextItem(id(board, 6), "max height?", Bounds(290f, 70f, 420f, 98f), InkColor.Purple),
        LatexFormula(id(board, 7), "v = v_0 + at", Bounds(640f, 70f, 860f, 118f), InkColor.Black),
        LatexFormula(id(board, 8), "y = v_0 t - \\frac{1}{2} g t^2", Bounds(640f, 140f, 900f, 184f), InkColor.Black),
        FunctionGraph(
            id(board, 9),
            listOf(GraphCurve("x^2/4 - 2", InkColor.Blue), GraphCurve("x/2", InkColor.Red)),
            GraphViewport(), Bounds(640f, 220f, 900f, 420f),
        ),
        ShapeItem(id(board, 10), ShapeKind.Cube, Point(360f, 480f), Point(480f, 600f), InkColor.Black, StrokeWidth.Medium),
    )

    fun calculus(board: String): List<CanvasItem> = listOf(
        LatexFormula(id(board, 1), "\\lim_{x \\to 0} \\frac{\\sin x}{x} = 1", Bounds(60f, 60f, 380f, 120f), InkColor.Black),
        FreehandStroke(
            id(board, 2),
            (0..60).map { i -> val x = -3f + i / 10f; Point(80f + i * 5f, 260f - 60f * sinc(x)) },
            InkColor.Blue, StrokeWidth.Medium,
        ),
    )

    fun vectors(board: String): List<CanvasItem> = listOf(
        ShapeItem(id(board, 1), ShapeKind.Arrow, Point(80f, 300f), Point(360f, 120f), InkColor.Purple, StrokeWidth.Medium),
        ShapeItem(id(board, 2), ShapeKind.Arrow, Point(80f, 300f), Point(420f, 300f), InkColor.Blue, StrokeWidth.Medium),
        TextItem(id(board, 3), "u", Bounds(200f, 150f, 230f, 180f), InkColor.Purple),
        TextItem(id(board, 4), "v", Bounds(380f, 310f, 410f, 340f), InkColor.Blue),
    )

    fun solids(board: String): List<CanvasItem> = listOf(
        ShapeItem(id(board, 1), ShapeKind.Cube, Point(100f, 80f), Point(300f, 280f), InkColor.Black, StrokeWidth.Medium),
        LatexFormula(id(board, 2), "V = a^3", Bounds(340f, 150f, 480f, 196f), InkColor.Black),
    )

    fun quadratics(board: String): List<CanvasItem> = listOf(
        LatexFormula(id(board, 1), "ax^2 + bx + c = 0", Bounds(60f, 60f, 360f, 110f), InkColor.Black),
        LatexFormula(id(board, 2), "\\Delta = b^2 - 4ac", Bounds(60f, 130f, 300f, 176f), InkColor.Green),
    )

    fun trigonometry(board: String): List<CanvasItem> = listOf(
        FunctionGraph(id(board, 1), listOf(GraphCurve("sin(x)", InkColor.Amber)), GraphViewport(-7.0, 7.0, -2.0, 2.0), Bounds(40f, 40f, 440f, 240f)),
    )

    private fun sinc(x: Float): Float = if (x == 0f) 1f else (sin(x * PI) / (x * PI)).toFloat()
}
