package org.abdat.syncboard.assistant.domain

import kotlin.math.roundToInt
import org.abdat.syncboard.board.domain.BoardContent
import org.abdat.syncboard.board.domain.CanvasItem
import org.abdat.syncboard.board.domain.FreehandStroke
import org.abdat.syncboard.board.domain.FunctionGraph
import org.abdat.syncboard.board.domain.ImageItem
import org.abdat.syncboard.board.domain.LatexFormula
import org.abdat.syncboard.board.domain.ShapeItem
import org.abdat.syncboard.board.domain.ShapeKind
import org.abdat.syncboard.board.domain.SoundItem
import org.abdat.syncboard.board.domain.TextItem
import org.abdat.syncboard.kernel.Bounds
import org.abdat.syncboard.kernel.InkColor
import org.abdat.syncboard.kernel.Point

/** A box in whole world units, `[left, top, right, bottom]`. */
data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    companion object {
        fun of(bounds: Bounds) = Box(bounds.left.roundToInt(), bounds.top.roundToInt(), bounds.right.roundToInt(), bounds.bottom.roundToInt())
    }
}

data class Spot(val x: Int, val y: Int) {
    companion object {
        fun of(point: Point) = Spot(point.x.roundToInt(), point.y.roundToInt())
    }
}

/** One non-ink item as an agent sees it. */
sealed interface ViewItem {
    val id: String
    val box: Box

    data class Text(override val id: String, override val box: Box, val text: String, val color: InkColor) : ViewItem
    data class Latex(override val id: String, override val box: Box, val source: String, val color: InkColor) : ViewItem
    data class Graph(override val id: String, override val box: Box, val curves: List<String>) : ViewItem
    data class Shape(override val id: String, override val box: Box, val kind: ShapeKind, val from: Spot, val to: Spot, val color: InkColor) : ViewItem
    data class Image(override val id: String, override val box: Box) : ViewItem
    data class Sound(override val id: String, override val box: Box, val title: String) : ViewItem
}

/** All freehand strokes as one entry: points are useless to a model and can be huge. */
data class InkSummary(val strokes: Int, val box: Box)

/**
 * What `get_board` returns (board-tools spec "Board summary", design D10): items back to front,
 * at most [AiPolicy.maxSummaryItems] of the front-most, strings cut to [AiPolicy.maxSummaryString].
 */
data class BoardView(
    val title: String,
    val live: Boolean,
    /** Everyone in the session, this device included; null when the board is not live. */
    val participants: Int?,
    /** The world rectangle on this device's Board screen; null when the board is not on screen. */
    val visibleArea: Box?,
    val items: List<ViewItem>,
    val ink: InkSummary?,
    /** Non-ink items left out because of [AiPolicy.maxSummaryItems]. */
    val omitted: Int,
) {
    companion object {
        fun of(
            content: BoardContent,
            visibleArea: Bounds?,
            live: Boolean,
            participants: Int?,
            policy: AiPolicy = AiPolicy(),
        ): BoardView {
            val strokes = content.items.filterIsInstance<FreehandStroke>()
            val others = content.items.filterNot { it is FreehandStroke }
            val kept = others.takeLast(policy.maxSummaryItems)
            val cut = { s: String -> s.take(policy.maxSummaryString) }
            return BoardView(
                title = cut(content.title.value),
                live = live,
                participants = participants.takeIf { live },
                visibleArea = visibleArea?.let(Box::of),
                items = kept.map { it.view(cut) },
                ink = strokes.takeIf { it.isNotEmpty() }?.let { InkSummary(it.size, Box.of(it.union())) },
                omitted = others.size - kept.size,
            )
        }

        private fun CanvasItem.view(cut: (String) -> String): ViewItem {
            val id = id.value
            val box = Box.of(bounds)
            return when (this) {
                is TextItem -> ViewItem.Text(id, box, cut(text), ink)
                is LatexFormula -> ViewItem.Latex(id, box, cut(source), ink)
                is FunctionGraph -> ViewItem.Graph(id, box, curves.map { cut(it.source) })
                is ShapeItem -> ViewItem.Shape(id, box, kind, Spot.of(start), Spot.of(end), ink)
                is ImageItem -> ViewItem.Image(id, box)
                is SoundItem -> ViewItem.Sound(id, box, cut(title))
                is FreehandStroke -> error("Strokes are summarised, never listed")
            }
        }

        private fun List<CanvasItem>.union(): Bounds = Bounds(
            minOf { it.bounds.left }, minOf { it.bounds.top }, maxOf { it.bounds.right }, maxOf { it.bounds.bottom },
        )
    }
}
