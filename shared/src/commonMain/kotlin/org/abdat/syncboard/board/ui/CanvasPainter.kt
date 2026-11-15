package org.abdat.syncboard.board.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import org.abdat.syncboard.board.domain.CanvasItem
import org.abdat.syncboard.board.domain.FreehandStroke
import org.abdat.syncboard.board.domain.FunctionGraph
import org.abdat.syncboard.board.domain.ImageItem
import org.abdat.syncboard.board.domain.LatexFormula
import org.abdat.syncboard.board.domain.PenKind
import org.abdat.syncboard.board.domain.ShapeItem
import org.abdat.syncboard.board.domain.ShapeKind
import org.abdat.syncboard.board.domain.SoundItem
import org.abdat.syncboard.board.domain.TextItem
import org.abdat.syncboard.designsystem.theme.SyncBoardColors
import org.abdat.syncboard.grapher.domain.MathExpression
import org.abdat.syncboard.grapher.domain.MathExpressionParser
import org.abdat.syncboard.grapher.domain.ParseResult
import org.abdat.syncboard.grapher.ui.PlotCurve
import org.abdat.syncboard.grapher.ui.PlotStyle
import org.abdat.syncboard.grapher.ui.drawFunctionPlot
import org.abdat.syncboard.kernel.Bounds
import org.abdat.syncboard.kernel.Point
import org.abdat.syncboard.latex.ui.latexToAnnotated

/**
 * Renders domain [CanvasItem]s. All coordinates are world units; the caller applies the viewport
 * transform, so vectors stay sharp at any zoom (REQ-3.2.5).
 */
class CanvasPainter(
    private val measurer: TextMeasurer,
    private val colors: SyncBoardColors,
    private val textStyle: TextStyle,
    private val mathStyle: TextStyle,
    private val media: CanvasMedia = CanvasMedia.None,
) {
    private val expressions = HashMap<String, MathExpression?>()

    fun DrawScope.drawItem(item: CanvasItem) {
        when (item) {
            is FreehandStroke -> drawStroke(item.points, colors.ink[item.ink], item.width.size, item.kind == PenKind.Highlighter)
            is ShapeItem -> drawShape(item.kind, item.start, item.end, colors.ink[item.ink], item.width.size)
            is TextItem -> drawText(item)
            is LatexFormula -> drawFormula(item)
            is FunctionGraph -> drawGraph(item)
            is ImageItem -> drawImageItem(item)
            is SoundItem -> drawSoundCard(item)
        }
    }

    /** The picture stretched to its box, or a placeholder while it is missing. */
    private fun DrawScope.drawImageItem(item: ImageItem) {
        val image = media.image(item.asset) ?: return drawPlaceholder(item.bounds, media.status(item.asset))
        val b = item.bounds
        drawImage(
            image,
            dstOffset = IntOffset(b.left.roundToInt(), b.top.roundToInt()),
            dstSize = IntSize(b.width.roundToInt().coerceAtLeast(1), b.height.roundToInt().coerceAtLeast(1)),
            filterQuality = FilterQuality.Medium,
        )
    }

    /** A neutral box: three dots while loading, a crossed frame once the asset is unavailable. */
    private fun DrawScope.drawPlaceholder(bounds: Bounds, status: AssetStatus) {
        val area = Rect(bounds.left, bounds.top, bounds.right, bounds.bottom)
        drawRect(colors.surfaceVariant, area.topLeft, area.size)
        drawRect(colors.outlineVariant, area.topLeft, area.size, style = Stroke(1.5f))
        val unit = min(area.width, area.height) * 0.08f
        when (status) {
            AssetStatus.Failed -> {
                drawLine(colors.onSurfaceMuted, area.center - Offset(unit * 2, unit * 2), area.center + Offset(unit * 2, unit * 2), unit * 0.6f, StrokeCap.Round)
                drawLine(colors.onSurfaceMuted, area.center - Offset(unit * 2, -unit * 2), area.center + Offset(unit * 2, -unit * 2), unit * 0.6f, StrokeCap.Round)
            }
            else -> for (i in -1..1) drawCircle(colors.onSurfaceMuted, unit * 0.6f, area.center + Offset(i * unit * 2.2f, 0f))
        }
    }

    /** A card: the play/pause control in its accent ink, the title, and the elapsed time while playing. */
    private fun DrawScope.drawSoundCard(item: SoundItem) {
        val b = item.bounds
        val h = b.height
        val accent = colors.ink[item.ink]
        val corner = CornerRadius(h * 0.2f)
        drawRoundRect(colors.surface, Offset(b.left, b.top), Size(b.width, h), corner)
        drawRoundRect(colors.outlineVariant, Offset(b.left, b.top), Size(b.width, h), corner, style = Stroke(1.5f))

        val control = item.playControl
        val center = Offset(control.center.x, control.center.y)
        val radius = h * 0.32f
        drawCircle(accent, radius, center)
        val playback = media.playback(item.id)
        val glyph = radius * 0.45f
        if (playback?.playing == true) {
            val bar = glyph * 0.55f
            drawRect(colors.surface, center + Offset(-glyph * 0.8f, -glyph), Size(bar, glyph * 2))
            drawRect(colors.surface, center + Offset(glyph * 0.8f - bar, -glyph), Size(bar, glyph * 2))
        } else {
            drawPath(
                Path().apply {
                    moveTo(center.x - glyph * 0.6f, center.y - glyph)
                    lineTo(center.x + glyph, center.y)
                    lineTo(center.x - glyph * 0.6f, center.y + glyph)
                    close()
                },
                colors.surface,
            )
        }
        if (media.status(item.asset) == AssetStatus.Failed) {
            drawCircle(colors.surface.copy(alpha = 0.6f), radius, center)
        }

        val textLeft = control.right
        val textRight = b.right - h * 0.15f
        val clock = measurer.measure(cardTime(item, playback), textStyle.copy(color = colors.onSurfaceMuted, fontSize = (h * 0.2f).toSp()), softWrap = false)
        if (playback == null) {
            // Idle: title, and the clip's length under it.
            val title = titleLayout(item.title, (textRight - textLeft).coerceAtLeast(1f), h)
            val gap = h * 0.04f
            val top = b.top + (h - title.size.height - gap - clock.size.height) / 2f
            drawText(title, topLeft = Offset(textLeft, top))
            drawText(clock, topLeft = Offset(textLeft, top + title.size.height + gap))
        } else {
            // Loaded: title and time share the top row; the seek bar overlay takes the lower strip.
            val title = titleLayout(item.title, (textRight - textLeft - clock.size.width - h * 0.1f).coerceAtLeast(1f), h)
            val rowCenter = b.top + h * 0.3f
            drawText(title, topLeft = Offset(textLeft, rowCenter - title.size.height / 2f))
            drawText(clock, topLeft = Offset(textRight - clock.size.width, rowCenter - clock.size.height / 2f))
        }
    }

    private fun DrawScope.titleLayout(title: String, width: Float, cardHeight: Float) = measurer.measure(
        title,
        textStyle.copy(color = colors.onSurface, fontSize = (cardHeight * 0.26f).toSp()),
        overflow = TextOverflow.Ellipsis,
        softWrap = false,
        maxLines = 1,
        constraints = Constraints(maxWidth = width.roundToInt()),
    )

    /** `3:10` idle, `0:42 / 3:10` loaded, the elapsed time alone when the length is unknown (media-items spec). */
    private fun cardTime(item: SoundItem, playback: PlaybackUi?): String {
        val total = playback?.durationMillis ?: item.durationMillis
        if (playback == null) return formatElapsed(total ?: 0L)
        val elapsed = formatElapsed(playback.dragMillis ?: playback.positionMillis)
        return if (total == null) elapsed else "$elapsed / ${formatElapsed(total)}"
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

    /**
     * Text with a stored font size is laid out exactly as the editor laid it out, from the top-left
     * corner, and only shrunk if it would overflow. Older items fit one line into their box.
     */
    private fun DrawScope.drawText(item: TextItem) {
        val size = item.fontSize ?: return drawFittedText(textStyle, item.text, item.bounds, colors.ink[item.ink])
        val layout = measurer.measure(item.text, textStyle.forBoardText(size.toSp()).copy(color = colors.ink[item.ink]), softWrap = false)
        val factor = min(1f, min(item.bounds.width / layout.size.width, item.bounds.height / layout.size.height))
        translate(item.bounds.left, item.bounds.top) {
            scale(factor, factor, Offset.Zero) { drawText(layout) }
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
        drawRect(colors.outlineVariant, area.topLeft, Size(area.width, area.height), style = Stroke(1f))
    }

    private fun compile(source: String): MathExpression? = expressions.getOrPut(source) {
        (MathExpressionParser.parse(source) as? ParseResult.Success)?.expression
    }
}

internal val Point.offset: Offset get() = Offset(x, y)

/** `m:ss`, as on a media player. */
internal fun formatElapsed(millis: Long): String {
    val seconds = (millis / 1_000).coerceAtLeast(0)
    return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
}

/** The one text style of board text, shared by the canvas and the editor so both lay out alike. */
internal fun TextStyle.forBoardText(fontSize: TextUnit): TextStyle =
    copy(fontSize = fontSize, lineHeight = fontSize * BOARD_TEXT_LINE_HEIGHT)

private const val BOARD_TEXT_LINE_HEIGHT = 1.25f
