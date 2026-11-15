package org.abdat.syncboard.board.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import kotlin.math.min
import kotlinx.collections.immutable.ImmutableList
import org.abdat.syncboard.board.domain.CanvasItem
import org.abdat.syncboard.board.presentation.LaserUi
import org.abdat.syncboard.board.presentation.LiveStrokeUi
import org.abdat.syncboard.board.presentation.RemoteCursorUi
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme

/**
 * Remote peers' cursors in their presence color with a name label. The cursor list is read in
 * the draw phase only, so ~10 Hz cursor updates never recompose the board.
 */
@Composable
fun RemoteCursorLayer(cursors: State<ImmutableList<RemoteCursorUi>>, viewport: ViewportState, modifier: Modifier = Modifier) {
    val colors = SyncBoardTheme.colors
    val measurer = rememberTextMeasurer()
    val label = SyncBoardTheme.typography.caption.copy(color = Color.White)
    Canvas(modifier.fillMaxSize()) {
        cursors.value.forEach { cursor ->
            val tip = viewport.toScreen(cursor.position)
            val color = colors.presence(cursor.presenceSlot)
            val s = 1.dp.toPx()
            val arrow = Path().apply {
                moveTo(tip.x, tip.y)
                lineTo(tip.x + 4 * s, tip.y + 17 * s)
                lineTo(tip.x + 8 * s, tip.y + 10 * s)
                lineTo(tip.x + 16 * s, tip.y + 8 * s)
                close()
            }
            drawPath(arrow, color)
            drawPath(arrow, colors.surface, style = Stroke(1.5f * s))
            val text = measurer.measure(cursor.name, label)
            val pill = Rect(Offset(tip.x + 12 * s, tip.y + 16 * s), Size(text.size.width + 16 * s, text.size.height + 4 * s))
            drawRoundRect(color, pill.topLeft, pill.size, CornerRadius(pill.height / 2))
            drawText(text, topLeft = Offset(pill.left + 8 * s, pill.top + 2 * s))
        }
    }
}

/**
 * Other peers' strokes in progress (live-canvas spec), in their own ink and slightly transparent
 * until committed. Read in the draw phase only, so live updates never recompose the board.
 */
@Composable
fun LiveInkLayer(strokes: State<ImmutableList<LiveStrokeUi>>, viewport: ViewportState, modifier: Modifier = Modifier) {
    val colors = SyncBoardTheme.colors
    Canvas(modifier.fillMaxSize()) {
        strokes.value.forEach { stroke ->
            val color = colors.ink[stroke.ink].copy(alpha = LIVE_INK_ALPHA)
            val width = stroke.width.size * viewport.pxPerUnit
            val points = stroke.points.map(viewport::toScreen)
            if (points.size == 1) {
                drawCircle(color, width / 2f, points[0])
            } else if (points.size > 1) {
                val path = Path().apply {
                    moveTo(points[0].x, points[0].y)
                    for (i in 1 until points.size) lineTo(points[i].x, points[i].y)
                }
                drawPath(path, color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }
}

private const val LIVE_INK_ALPHA = 0.7f

/**
 * Active laser pointers (dot and fading trail in the sender's presence color), drawn above the
 * live-ink layer and read in the draw phase only so updates never recompose the board (live-canvas spec).
 */
@Composable
fun LaserLayer(lasers: State<ImmutableList<LaserUi>>, viewport: ViewportState, modifier: Modifier = Modifier) {
    val colors = SyncBoardTheme.colors
    Canvas(modifier.fillMaxSize()) {
        val dp = 1.dp.toPx()
        lasers.value.forEach { laser ->
            val points = laser.trail.map(viewport::toScreen)
            if (points.isEmpty()) return@forEach
            val baseColor = colors.presence(laser.presenceSlot)
            val fade = if (laser.down) 1f else 0.55f
            for (i in 1 until points.size) {
                val progress = i.toFloat() / (points.size - 1).coerceAtLeast(1)
                drawLine(
                    color = baseColor.copy(alpha = 0.65f * progress * fade),
                    start = points[i - 1],
                    end = points[i],
                    strokeWidth = (2f + 4f * progress) * dp,
                    cap = StrokeCap.Round,
                )
            }
            val tip = points.last()
            drawCircle(baseColor.copy(alpha = 0.28f * fade), radius = 10f * dp, center = tip)
            drawCircle(baseColor.copy(alpha = fade), radius = 5f * dp, center = tip)
            drawCircle(Color.White.copy(alpha = fade), radius = 2f * dp, center = tip)
        }
    }
}

/** A miniature render of a board, fitted into the card thumbnail. */
@Composable
fun BoardThumbnail(items: ImmutableList<CanvasItem>, modifier: Modifier = Modifier) {
    val colors = SyncBoardTheme.colors
    val typography = SyncBoardTheme.typography
    val measurer = rememberTextMeasurer()
    val painter = remember(measurer, colors, typography) {
        CanvasPainter(measurer, colors, typography.boardText, typography.boardText.copy(fontFamily = FontFamily.Serif))
    }
    val content = remember(items) { contentBounds(items.map(CanvasItem::bounds)) }
    Canvas(modifier.fillMaxSize()) {
        val gridStep = 16.dp.toPx()
        var x = 0f
        while (x < size.width) { drawLine(colors.canvasGrid, Offset(x, 0f), Offset(x, size.height), 1f); x += gridStep }
        var y = 0f
        while (y < size.height) { drawLine(colors.canvasGrid, Offset(0f, y), Offset(size.width, y), 1f); y += gridStep }
        val bounds = content ?: return@Canvas
        val padding = 12.dp.toPx()
        val scale = min((size.width - 2 * padding) / bounds.width, (size.height - 2 * padding) / bounds.height)
        withTransform({
            translate((size.width - bounds.width * scale) / 2f, (size.height - bounds.height * scale) / 2f)
            scale(scale, scale, Offset.Zero)
            translate(-bounds.left, -bounds.top)
        }) {
            with(painter) { items.forEach { drawItem(it) } }
        }
    }
}
