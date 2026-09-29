package org.abdat.syncboard.domain.model

/**
 * Ink is stored by meaning, never as ARGB, so each client resolves it for its own theme
 * (for example, "Black" renders light on a dark board).
 */
enum class InkColor { Black, Red, Blue, Green, Purple, Amber }

enum class StrokeWidth(val size: Float) { Hairline(1.5f), Thin(3f), Medium(5f), Bold(8f), Heavy(12f) }

enum class PenKind { Pen, Highlighter }

enum class ShapeKind { Rectangle, Ellipse, Triangle, Line, Arrow, Cube }

/** Polymorphic, serializable-by-design vector items (SRS REQ-3.2.1). All coordinates are world space. */
sealed interface CanvasItem {
    val id: ItemId
    val ink: InkColor
    val bounds: Bounds

    fun translate(dx: Float, dy: Float): CanvasItem
    fun scale(anchor: Point, factor: Float): CanvasItem
    fun withId(id: ItemId): CanvasItem
    fun recolor(ink: InkColor): CanvasItem
}

data class FreehandStroke(
    override val id: ItemId,
    val points: List<Point>,
    override val ink: InkColor,
    val width: StrokeWidth,
    val kind: PenKind = PenKind.Pen,
) : CanvasItem {
    override val bounds: Bounds = Bounds.around(points).inflate(width.size / 2f)

    override fun translate(dx: Float, dy: Float) = copy(points = points.map { Point(it.x + dx, it.y + dy) })

    override fun scale(anchor: Point, factor: Float) = copy(points = points.map { it.scaledFrom(anchor, factor) })

    override fun withId(id: ItemId) = copy(id = id)
    override fun recolor(ink: InkColor) = copy(ink = ink)
}

/** A primitive drawn from [start] to [end]; direction matters for lines and arrows. */
data class ShapeItem(
    override val id: ItemId,
    val kind: ShapeKind,
    val start: Point,
    val end: Point,
    override val ink: InkColor,
    val width: StrokeWidth,
) : CanvasItem {
    /** The drag rectangle, normalised. Rectangles, ellipses, triangles and cubes fill it. */
    val frame: Bounds get() = Bounds.around(listOf(start, end))

    override val bounds: Bounds = frame.inflate(width.size / 2f)

    override fun translate(dx: Float, dy: Float) = copy(start = Point(start.x + dx, start.y + dy), end = Point(end.x + dx, end.y + dy))

    override fun scale(anchor: Point, factor: Float) = copy(start = start.scaledFrom(anchor, factor), end = end.scaledFrom(anchor, factor))

    override fun withId(id: ItemId) = copy(id = id)
    override fun recolor(ink: InkColor) = copy(ink = ink)
}

data class TextItem(
    override val id: ItemId,
    val text: String,
    override val bounds: Bounds,
    override val ink: InkColor,
) : CanvasItem {
    override fun translate(dx: Float, dy: Float) = copy(bounds = bounds.translate(dx, dy))
    override fun scale(anchor: Point, factor: Float) = copy(bounds = bounds.scale(anchor, factor))
    override fun withId(id: ItemId) = copy(id = id)
    override fun recolor(ink: InkColor) = copy(ink = ink)
}

data class LatexFormula(
    override val id: ItemId,
    val source: String,
    override val bounds: Bounds,
    override val ink: InkColor,
) : CanvasItem {
    override fun translate(dx: Float, dy: Float) = copy(bounds = bounds.translate(dx, dy))
    override fun scale(anchor: Point, factor: Float) = copy(bounds = bounds.scale(anchor, factor))
    override fun withId(id: ItemId) = copy(id = id)
    override fun recolor(ink: InkColor) = copy(ink = ink)
}

data class GraphCurve(val source: String, val ink: InkColor)

data class GraphViewport(
    val xMin: Double = -10.0,
    val xMax: Double = 10.0,
    val yMin: Double = -10.0,
    val yMax: Double = 10.0,
) {
    fun zoom(factor: Double): GraphViewport {
        val cx = (xMin + xMax) / 2; val cy = (yMin + yMax) / 2
        val hw = (xMax - xMin) / 2 * factor; val hh = (yMax - yMin) / 2 * factor
        return GraphViewport(cx - hw, cx + hw, cy - hh, cy + hh)
    }
}

/** A function plot inserted from the grapher as one independent, scalable object (REQ-3.3.4). */
data class FunctionGraph(
    override val id: ItemId,
    val curves: List<GraphCurve>,
    val viewport: GraphViewport,
    override val bounds: Bounds,
) : CanvasItem {
    override val ink: InkColor get() = curves.firstOrNull()?.ink ?: InkColor.Black
    override fun translate(dx: Float, dy: Float) = copy(bounds = bounds.translate(dx, dy))
    override fun scale(anchor: Point, factor: Float) = copy(bounds = bounds.scale(anchor, factor))
    override fun withId(id: ItemId) = copy(id = id)

    /** Each curve keeps its own color, so a graph cannot be recolored as a whole. */
    override fun recolor(ink: InkColor) = this
}

/** Returns the top-most item whose (slightly inflated) bounds contain [point]. */
fun List<CanvasItem>.hitTest(point: Point, slop: Float): CanvasItem? =
    lastOrNull { point in it.bounds.inflate(slop) }
