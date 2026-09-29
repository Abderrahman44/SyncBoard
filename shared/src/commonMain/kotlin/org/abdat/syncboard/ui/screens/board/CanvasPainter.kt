package org.abdat.syncboard.ui.screens.board

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import org.abdat.syncboard.domain.math.MathExpression
import org.abdat.syncboard.domain.math.MathExpressionParser
import org.abdat.syncboard.domain.math.ParseResult
import org.abdat.syncboard.domain.model.Bounds
import org.abdat.syncboard.domain.model.CanvasItem
import org.abdat.syncboard.domain.model.FreehandStroke
import org.abdat.syncboard.domain.model.FunctionGraph
import org.abdat.syncboard.domain.model.LatexFormula
import org.abdat.syncboard.domain.model.PenKind
import org.abdat.syncboard.domain.model.Point
import org.abdat.syncboard.domain.model.ShapeItem
import org.abdat.syncboard.domain.model.ShapeKind
import org.abdat.syncboard.domain.model.TextItem
import org.abdat.syncboard.ui.screens.stem.PlotCurve
import org.abdat.syncboard.ui.screens.stem.PlotStyle
import org.abdat.syncboard.ui.screens.stem.drawFunctionPlot
import org.abdat.syncboard.ui.screens.stem.latexToAnnotated
import org.abdat.syncboard.ui.theme.SyncBoardColors
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Renders domain [CanvasItem]s. All coordinates are world units; the caller applies the viewport
 * transform, so vectors stay sharp at any zoom (REQ-3.2.5).
 */
class CanvasPainter(
    private val measurer: TextMeasurer,
    private val colors: SyncBoardColors,
    private val textStyle: TextStyle,
    private val mathStyle: TextStyle,
) {
    private val expressions = HashMap<String, MathExpression?>()

    fun DrawScope.drawItem(item: CanvasItem) {
        when (item) {
            is FreehandStroke -> drawStroke(item.points, colors.ink[item.ink], item.width.size, item.kind == PenKind.Highlighter)
            is ShapeItem -> drawShape(item.kind, item.start, item.end, colors.ink[item.ink], item.width.size)
            is TextItem -> drawFittedText(textStyle, item.text, item.bounds, colors.ink[item.ink])
            is LatexFormula -> drawFormula(item)
            is FunctionGraph -> drawGraph(item)
        }
    }

    /** Quadratic smoothing through segment midpoints (REQ-3.2.2). */
    fun DrawScope.drawStroke(points: List<Point>, color: Color, width: Float, highlighter: Boolean = false) {
        if (points.isEmpty()) return
        val strokeWidth = if (highlighter) width * 3f else width
        val paint = if (highlighter) color.copy(alpha = 0.35f) else color
        if (points.size == 1) {
            drawCircle(paint, strokeWidth / 2f, points[0].offset)
            return
        }
        val path = Path().apply {
            moveTo(points[0].x, points[0].y)
            for (i in 1 until points.size) {
                val previous = points[i - 1]
                val current = points[i]
                quadraticTo(previous.x, previous.y, (previous.x + current.x) / 2f, (previous.y + current.y) / 2f)
            }
            lineTo(points.last().x, points.last().y)
        }
        drawPath(path, paint, style = Stroke(strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }

    fun DrawScope.drawShape(kind: ShapeKind, start: Point, end: Point, color: Color, width: Float) {
        val stroke = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val frame = Rect(minOf(start.x, end.x), minOf(start.y, end.y), maxOf(start.x, end.x), maxOf(start.y, end.y))
        when (kind) {
            ShapeKind.Rectangle -> drawRect(color, frame.topLeft, frame.size, style = stroke)
            ShapeKind.Ellipse -> drawOval(color, frame.topLeft, frame.size, style = stroke)
            ShapeKind.Triangle -> drawPath(
                Path().apply {
                    moveTo(frame.left, frame.bottom); lineTo(frame.center.x, frame.top); lineTo(frame.right, frame.bottom); close()
                },
                color, style = stroke,
            )
            ShapeKind.Line -> drawLine(color, start.offset, end.offset, width, StrokeCap.Round)
            ShapeKind.Arrow -> {
                drawLine(color, start.offset, end.offset, width, StrokeCap.Round)
                val angle = atan2(end.y - start.y, end.x - start.x)
                val head = maxOf(10f, width * 3.5f)
                for (side in listOf(-1, 1)) {
                    val a = angle + PI.toFloat() + side * 0.45f
                    drawLine(color, end.offset, Offset(end.x + head * cos(a), end.y + head * sin(a)), width, StrokeCap.Round)
                }
            }
            ShapeKind.Cube -> drawCube(frame, color, width)
        }
    }

    /** Wireframe cube: hidden edges dashed, like the reference boards. */
    private fun DrawScope.drawCube(frame: Rect, color: Color, width: Float) {
        val depth = min(frame.width, frame.height) * 0.28f
        val front = Rect(frame.left, frame.top + depth, frame.right - depth, frame.bottom)
        val back = front.translate(depth, -depth)
        val solid = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val hidden = Stroke(width * 0.6f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(width * 2.5f, width * 2f)))
        drawRect(color, front.topLeft, front.size, style = solid)
        drawLine(color, back.topLeft, back.topRight, width, StrokeCap.Round)
        drawLine(color, back.topRight, back.bottomRight, width, StrokeCap.Round)
        drawLine(color, front.topLeft, back.topLeft, width, StrokeCap.Round)
        drawLine(color, front.topRight, back.topRight, width, StrokeCap.Round)
        drawLine(color, front.bottomRight, back.bottomRight, width, StrokeCap.Round)
        drawLine(color, back.topLeft, back.bottomLeft, hidden.width, pathEffect = hidden.pathEffect)
        drawLine(color, back.bottomLeft, back.bottomRight, hidden.width, pathEffect = hidden.pathEffect)
        drawLine(color, front.bottomLeft, back.bottomLeft, hidden.width, pathEffect = hidden.pathEffect)
    }

    private fun DrawScope.drawFormula(item: LatexFormula) {
        val style = mathStyle.copy(color = colors.ink[item.ink], fontSize = (item.bounds.height * 0.62f).toSp())
        val layout = measurer.measure(latexToAnnotated(item.source), style, softWrap = false)
        drawCentered(layout.size.width.toFloat(), layout.size.height.toFloat(), item.bounds) {
            drawText(layout)
        }
    }

    private fun DrawScope.drawFittedText(style: TextStyle, text: String, bounds: Bounds, color: Color) {
        val layout = measurer.measure(text, style.copy(color = color, fontSize = (bounds.height * 0.7f).toSp()), softWrap = false)
        drawCentered(layout.size.width.toFloat(), layout.size.height.toFloat(), bounds) { drawText(layout) }
    }

    /** Scales content down (never up) to fit [bounds], centred. */
    private inline fun DrawScope.drawCentered(width: Float, height: Float, bounds: Bounds, block: DrawScope.() -> Unit) {
        val factor = min(1f, min(bounds.width / width, bounds.height / height))
        translate(bounds.center.x - width * factor / 2f, bounds.center.y - height * factor / 2f) {
            scale(factor, factor, Offset.Zero) { block() }
        }
    }

    private fun DrawScope.drawGraph(item: FunctionGraph) {
        val area = Rect(item.bounds.left, item.bounds.top, item.bounds.right, item.bounds.bottom)
        val curves = item.curves.mapNotNull { curve -> compile(curve.source)?.let { PlotCurve(it, colors.ink[curve.ink]) } }
        drawFunctionPlot(area, item.viewport, curves, PlotStyle(colors.canvasGrid, colors.onSurfaceMuted, colors.canvas, 2f, 0.75f))
        drawRect(colors.outline, area.topLeft, Size(area.width, area.height), style = Stroke(1f))
    }

    private fun compile(source: String): MathExpression? = expressions.getOrPut(source) {
        (MathExpressionParser.parse(source) as? ParseResult.Success)?.expression
    }
}

internal val Point.offset: Offset get() = Offset(x, y)
