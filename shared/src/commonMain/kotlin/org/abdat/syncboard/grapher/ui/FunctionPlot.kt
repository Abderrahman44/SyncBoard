package org.abdat.syncboard.grapher.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlinx.collections.immutable.ImmutableList
import org.abdat.syncboard.board.domain.GraphViewport
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme
import org.abdat.syncboard.grapher.domain.MathExpression

@Immutable
data class PlotCurve(val expression: MathExpression, val color: Color)

/** Colors and sizes for [drawFunctionPlot], so the grapher and canvas share one renderer. */
@Immutable
data class PlotStyle(
    val grid: Color,
    val axis: Color,
    val background: Color?,
    val curveWidth: Float,
    val gridWidth: Float,
)

/**
 * Draws a calibrated Cartesian grid, axes and [curves] into [area] (REQ-3.3.3).
 * Samples one point every ~2 px and breaks the path at discontinuities (e.g. tan x).
 */
fun DrawScope.drawFunctionPlot(
    area: Rect,
    viewport: GraphViewport,
    curves: List<PlotCurve>,
    style: PlotStyle,
    labels: TextMeasurer? = null,
    labelStyle: TextStyle = TextStyle.Default,
) {
    val xRange = viewport.xMax - viewport.xMin
    val yRange = viewport.yMax - viewport.yMin
    fun sx(x: Double) = (area.left + (x - viewport.xMin) / xRange * area.width).toFloat()
    fun sy(y: Double) = (area.bottom - (y - viewport.yMin) / yRange * area.height).toFloat()

    clipRect(area.left, area.top, area.right, area.bottom) {
        style.background?.let { drawRect(it, area.topLeft, area.size) }

        val step = niceStep(maxOf(xRange, yRange) / 10.0)
        var gx = ceil(viewport.xMin / step) * step
        while (gx <= viewport.xMax) {
            drawLine(style.grid, Offset(sx(gx), area.top), Offset(sx(gx), area.bottom), style.gridWidth)
            gx += step
        }
        var gy = ceil(viewport.yMin / step) * step
        while (gy <= viewport.yMax) {
            drawLine(style.grid, Offset(area.left, sy(gy)), Offset(area.right, sy(gy)), style.gridWidth)
            gy += step
        }
        if (0.0 in viewport.xMin..viewport.xMax) drawLine(style.axis, Offset(sx(0.0), area.top), Offset(sx(0.0), area.bottom), style.gridWidth * 1.6f)
        if (0.0 in viewport.yMin..viewport.yMax) drawLine(style.axis, Offset(area.left, sy(0.0)), Offset(area.right, sy(0.0)), style.gridWidth * 1.6f)

        if (labels != null) drawTickLabels(labels, labelStyle, viewport, niceStep(maxOf(xRange, yRange) / 4.0), ::sx, ::sy, area)

        val samples = (area.width / 2f).toInt().coerceIn(64, 600)
        curves.forEach { curve ->
            val path = Path()
            var penDown = false
            var lastY = 0.0
            for (s in 0..samples) {
                val x = viewport.xMin + xRange * s / samples
                val y = curve.expression.evaluate(x)
                val jump = penDown && abs(y - lastY) > yRange * 2
                if (!y.isFinite() || abs(y) > yRange * 50 || jump) {
                    penDown = false
                } else {
                    if (penDown) path.lineTo(sx(x), sy(y)) else path.moveTo(sx(x), sy(y))
                    penDown = true
                    lastY = y
                }
            }
            drawPath(path, curve.color, style = Stroke(style.curveWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

private fun DrawScope.drawTickLabels(
    measurer: TextMeasurer,
    style: TextStyle,
    viewport: GraphViewport,
    step: Double,
    sx: (Double) -> Float,
    sy: (Double) -> Float,
    area: Rect,
) {
    val edge = 24.dp.toPx()
    val axisY = sy(0.0).coerceIn(area.top + 2f, area.bottom - edge)
    val axisX = sx(0.0).coerceIn(area.left + 2f, area.right - edge)
    var x = ceil(viewport.xMin / step) * step
    while (x <= viewport.xMax) {
        val px = sx(x)
        // Skip the origin and labels that would be cut at the plot edges.
        if (abs(x) > step / 2 && px > area.left + edge && px < area.right - edge) {
            drawText(measurer, format(x), Offset(px + 3f, axisY + 2f), style)
        }
        x += step
    }
    var y = ceil(viewport.yMin / step) * step
    while (y <= viewport.yMax) {
        val py = sy(y)
        if (abs(y) > step / 2 && py > area.top + edge && py < area.bottom - edge) {
            drawText(measurer, format(y), Offset(axisX + 4f, py - 16f), style)
        }
        y += step
    }
}

private fun format(value: Double): String {
    val rounded = (value * 100).roundToLong() / 100.0
    return if (rounded == floor(rounded)) rounded.toLong().toString() else rounded.toString()
}

/** 1, 2 or 5 times a power of ten. */
private fun niceStep(raw: Double): Double {
    if (raw <= 0.0) return 1.0
    val magnitude = 10.0.pow(floor(log10(raw)))
    val normalized = raw / magnitude
    return magnitude * when {
        normalized <= 1.0 -> 1.0
        normalized <= 2.0 -> 2.0
        normalized <= 5.0 -> 5.0
        else -> 10.0
    }
}

/** The grapher's live plot, with axis labels. */
@Composable
fun FunctionPlot(
    viewport: GraphViewport,
    curves: ImmutableList<PlotCurve>,
    modifier: Modifier = Modifier,
) {
    val colors = SyncBoardTheme.colors
    val measurer = rememberTextMeasurer()
    val labelStyle = SyncBoardTheme.typography.caption.copy(color = colors.onSurfaceMuted)
    Canvas(modifier) {
        drawFunctionPlot(
            area = Rect(Offset.Zero, size),
            viewport = viewport,
            curves = curves,
            style = PlotStyle(colors.canvasGrid, colors.onSurfaceMuted, colors.canvas, 2.5.dp.toPx(), 1.dp.toPx()),
            labels = measurer,
            labelStyle = labelStyle,
        )
    }
}
