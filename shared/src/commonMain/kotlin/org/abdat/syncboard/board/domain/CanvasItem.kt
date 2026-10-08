package org.abdat.syncboard.board.domain

import org.abdat.syncboard.kernel.AssetId
import org.abdat.syncboard.kernel.Bounds
import org.abdat.syncboard.kernel.InkColor
import org.abdat.syncboard.kernel.ItemId
import org.abdat.syncboard.kernel.Point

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

/**
 * Plain, possibly multi-line text. [fontSize] is in world units; `null` marks an item from a build
 * before in-place editing, drawn as one line sized from its box ([effectiveFontSize]).
 */
data class TextItem(
    override val id: ItemId,
    val text: String,
    override val bounds: Bounds,
    override val ink: InkColor,
    val fontSize: Float? = null,
) : CanvasItem {
    val effectiveFontSize: Float get() = fontSize ?: (bounds.height * LEGACY_FONT_RATIO)

    override fun translate(dx: Float, dy: Float) = copy(bounds = bounds.translate(dx, dy))

    /** The box may refuse to shrink below its minimum size, so the font follows the box's actual factor. */
    override fun scale(anchor: Point, factor: Float): TextItem {
        val scaled = bounds.scale(anchor, factor)
        val actual = if (bounds.width > 0f) scaled.width / bounds.width else factor
        return copy(bounds = scaled, fontSize = fontSize?.let { it * actual })
    }

    override fun withId(id: ItemId) = copy(id = id)
    override fun recolor(ink: InkColor) = copy(ink = ink)

    companion object {
        const val DEFAULT_FONT_SIZE = 24f
        private const val LEGACY_FONT_RATIO = 0.7f
    }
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

/** A picture stored as an asset (media-items spec); the item itself never holds the bytes. */
data class ImageItem(
    override val id: ItemId,
    val asset: AssetId,
    override val bounds: Bounds,
) : CanvasItem {
    /** Pictures have no ink; selection shows no color for them. */
    override val ink: InkColor get() = InkColor.Black
    override fun translate(dx: Float, dy: Float) = copy(bounds = bounds.translate(dx, dy))
    override fun scale(anchor: Point, factor: Float) = copy(bounds = bounds.scale(anchor, factor))
    override fun withId(id: ItemId) = copy(id = id)

    /** A picture keeps its own colors. */
    override fun recolor(ink: InkColor) = this
}

/**
 * A playable audio clip, drawn as a card with a play button and [title]; [ink] is its accent.
 * [durationMillis] is measured at import; null on cards made before that, or unmeasurable clips.
 */
data class SoundItem(
    override val id: ItemId,
    val asset: AssetId,
    val title: String,
    override val bounds: Bounds,
    override val ink: InkColor,
    val durationMillis: Long? = null,
) : CanvasItem {
    override fun translate(dx: Float, dy: Float) = copy(bounds = bounds.translate(dx, dy))
    override fun scale(anchor: Point, factor: Float) = copy(bounds = bounds.scale(anchor, factor))
    override fun withId(id: ItemId) = copy(id = id)
    override fun recolor(ink: InkColor) = copy(ink = ink)

    /** The play/pause control: a square at the card's left, as tall as the card. */
    val playControl: Bounds get() = Bounds(bounds.left, bounds.top, bounds.left + bounds.height, bounds.bottom)

    /** Where the seek bar lies while the clip is loaded: the lower strip right of the control. */
    val seekArea: Bounds
        get() {
            val h = bounds.height
            return Bounds(bounds.left + h, bounds.top + h * 0.55f, bounds.right - h * 0.15f, bounds.bottom - h * 0.1f)
        }

    companion object {
        const val DEFAULT_WIDTH = 260f
        const val DEFAULT_HEIGHT = 64f
    }
}

/** The asset an item shows or plays, if it is a media item. */
val CanvasItem.assetId: AssetId?
    get() = when (this) {
        is ImageItem -> asset
        is SoundItem -> asset
        else -> null
    }

/** Returns the top-most item whose (slightly inflated) bounds contain [point]. */
fun List<CanvasItem>.hitTest(point: Point, slop: Float): CanvasItem? =
    lastOrNull { point in it.bounds.inflate(slop) }
