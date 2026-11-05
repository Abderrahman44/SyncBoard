package org.abdat.syncboard.board.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import kotlin.math.exp
import kotlinx.collections.immutable.ImmutableList
import org.abdat.syncboard.board.domain.CanvasItem
import org.abdat.syncboard.board.domain.PenKind
import org.abdat.syncboard.board.presentation.Tool
import org.abdat.syncboard.board.presentation.ToolOptions
import org.abdat.syncboard.designsystem.theme.SyncBoardColors
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme
import org.abdat.syncboard.kernel.ItemId
import org.abdat.syncboard.kernel.Point

/** What the current gesture does; decided at pointer-down. */
private enum class GestureMode { Draw, Laser, TapOrPan, Pan }

/** In-progress ink in world units. Read only in the draw phase, so drawing never recomposes. */
@Stable
private class InkPreview {
    val points = mutableStateListOf<Point>()
    var tool: Tool? by mutableStateOf(null)

    fun begin(tool: Tool, start: Point) {
        points.clear()
        points.add(start)
        this.tool = tool
    }

    fun clear() {
        points.clear()
        tool = null
    }
}

/** Board callbacks, bundled so the long-lived gesture coroutine always sees the latest ones. */
class CanvasCallbacks(
    val onStroke: (List<Point>) -> Unit,
    val onShape: (start: Point, end: Point) -> Unit,
    val onErase: (path: List<Point>, radius: Float) -> Unit,
    val onTap: (point: Point, slop: Float) -> Unit,
    /** A second tap near the first, within the platform's double-tap timeout; follows that tap's [onTap]. */
    val onDoubleTap: (point: Point, slop: Float) -> Unit = { _, _ -> },
    val onSecondaryClick: (screen: Offset) -> Unit,
    val onGestureStart: () -> Unit,
    val onGestureEnd: () -> Unit,
    /** Points added to the pen stroke in progress since the last call; [isStart] on its first call. */
    val onStrokeProgress: (newPoints: List<Point>, isStart: Boolean) -> Unit = { _, _ -> },
    /** The pointer moved over the board (hover or drag), in world units. */
    val onPointerMoved: (world: Point) -> Unit = {},
    /** The laser pointer moved or lifted at [world] in world units (spotlight spec). */
    val onLaser: (world: Point, down: Boolean) -> Unit = { _, _ -> },
    /** The user panned or zoomed the viewport by hand (detaches a following student). */
    val onViewportGesture: () -> Unit = {},
)

/**
 * The full-bleed drawing surface (REQ-4.1.2). One Canvas draws the grid and every item; the
 * viewport transform is applied in the draw phase. Gestures:
 * - Pen / Shapes / Eraser: one pointer draws; a second finger turns it into pinch-zoom and pan.
 * - Select / Text: tap selects or places, double-tap edits text; drag pans.
 * - Pan tool, held Space, or the middle mouse button: drag pans.
 * - Mouse wheel pans, Ctrl/⌘ + wheel zooms around the cursor, right-click opens the item menu.
 * While a stylus is down, touch pointers are ignored (palm rejection).
 */
@Composable
fun BoardCanvas(
    items: ImmutableList<CanvasItem>,
    viewport: ViewportState,
    tool: Tool,
    options: ToolOptions,
    canEdit: Boolean,
    isPanOverride: () -> Boolean,
    callbacks: CanvasCallbacks,
    modifier: Modifier = Modifier,
    /** An item the canvas must not draw: the text open in the editor, which draws it instead. */
    hiddenItemId: ItemId? = null,
    media: CanvasMedia = CanvasMedia.None,
    viewportLocked: Boolean = false,
) {
    val colors = SyncBoardTheme.colors
    val typography = SyncBoardTheme.typography
    val measurer = rememberTextMeasurer(cacheSize = 64)
    val painter = remember(measurer, colors, typography, media) {
        CanvasPainter(measurer, colors, typography.boardText, typography.boardText.copy(fontFamily = FontFamily.Serif), media)
    }
    val preview = remember { InkPreview() }

    // The gesture loop is started once; it reads current values through these states.
    val currentTool by rememberUpdatedState(tool)
    val currentOptions by rememberUpdatedState(options)
    val currentCanEdit by rememberUpdatedState(canEdit)
    val currentCallbacks by rememberUpdatedState(callbacks)
    val currentViewportLocked by rememberUpdatedState(viewportLocked)

    Canvas(
        modifier
            .pointerInput(viewport) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.type == PointerEventType.Move) {
                            event.changes.firstOrNull()?.let { currentCallbacks.onPointerMoved(viewport.toWorld(it.position)) }
                        }
                        if (event.type != PointerEventType.Scroll) continue
                        if (currentViewportLocked) continue
                        val change = event.changes.first()
                        val delta = change.scrollDelta
                        val keys = event.keyboardModifiers
                        when {
                            keys.isCtrlPressed || keys.isMetaPressed -> viewport.zoomBy(exp(-delta.y * 0.15f), change.position)
                            keys.isShiftPressed -> viewport.panBy(Offset(-delta.y * WHEEL_STEP, 0f))
                            else -> viewport.panBy(Offset(-delta.x * WHEEL_STEP, -delta.y * WHEEL_STEP))
                        }
                        currentCallbacks.onViewportGesture()
                        change.consume()
                    }
                }
            }
            .pointerInput(viewport) {
                val touchSlop = viewConfiguration.touchSlop
                val doubleTapMillis = viewConfiguration.doubleTapTimeoutMillis
                // The last tap, to recognise a second one close to it in time and space.
                var lastTapUp: Long? = null
                var lastTapAt = Offset.Zero
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = true)
                    val cb = currentCallbacks
                    val buttons = currentEvent.buttons
                    if (buttons.isSecondaryPressed) {
                        cb.onSecondaryClick(down.position)
                        down.consume()
                        return@awaitEachGesture
                    }
                    val tool = currentTool
                    val isDrawingTool = tool == Tool.Pen || tool == Tool.Shapes || tool == Tool.Eraser
                    val mode = when {
                        isPanOverride() || tool == Tool.Pan || buttons.isTertiaryPressed -> if (currentViewportLocked) GestureMode.TapOrPan else GestureMode.Pan
                        tool == Tool.Laser -> GestureMode.Laser
                        isDrawingTool && currentCanEdit -> GestureMode.Draw
                        else -> GestureMode.TapOrPan
                    }
                    val stylus = down.type == PointerType.Stylus
                    val start = viewport.toWorld(down.position)
                    var last = down.position
                    var travelled = 0f
                    var drawing = mode == GestureMode.Laser
                    var pinching = false
                    var reported = 0 // points of the pen stroke already shared live
                    if (mode == GestureMode.Laser) {
                        cb.onGestureStart()
                        cb.onLaser(start, true)
                    }

                    while (true) {
                        val event = awaitPointerEvent()
                        val fingers = event.changes.count { it.pressed && it.type == PointerType.Touch }
                        if (!stylus && fingers >= 2) {
                            if (currentViewportLocked) {
                                event.changes.forEach { it.consume() }
                                continue
                            }
                            if (drawing) {
                                if (mode == GestureMode.Laser) cb.onLaser(viewport.toWorld(last), false)
                                preview.clear()
                                cb.onGestureEnd()
                                drawing = false
                            }
                            pinching = true
                            viewport.zoomBy(event.calculateZoom(), event.calculateCentroid())
                            viewport.panBy(event.calculatePan())
                            cb.onViewportGesture()
                            event.changes.forEach { it.consume() }
                            continue
                        }
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            if (!pinching) {
                                val isTap = travelled < touchSlop
                                val gesture = FinishedGesture(mode, tool, drawing, isTap, start, preview.points.toList())
                                val slop = touchSlop / viewport.pxPerUnit
                                finish(gesture, cb, currentOptions, slop)
                                if (isTap && mode == GestureMode.TapOrPan) {
                                    val isSecond = lastTapUp.let { it != null && down.uptimeMillis - it <= doubleTapMillis } &&
                                        (down.position - lastTapAt).getDistance() <= touchSlop * 2f
                                    if (isSecond) cb.onDoubleTap(start, slop)
                                    // A third tap starts a new pair rather than double-tapping again.
                                    lastTapUp = if (isSecond) null else change.uptimeMillis
                                    lastTapAt = down.position
                                }
                            }
                            if (drawing) {
                                if (mode == GestureMode.Laser) cb.onLaser(viewport.toWorld(change.position), false)
                                cb.onGestureEnd()
                            }
                            preview.clear()
                            break
                        }
                        if (pinching) {
                            change.consume()
                            continue
                        }

                        val delta = change.position - last
                        last = change.position
                        travelled += delta.getDistance()
                        when (mode) {
                            GestureMode.Pan -> {
                                if (!currentViewportLocked) {
                                    viewport.panBy(delta)
                                    cb.onViewportGesture()
                                }
                                change.consume()
                            }
                            GestureMode.TapOrPan -> if (travelled > touchSlop) {
                                if (!currentViewportLocked) {
                                    viewport.panBy(delta)
                                    cb.onViewportGesture()
                                }
                                change.consume()
                            }
                            GestureMode.Laser -> {
                                cb.onLaser(viewport.toWorld(change.position), true)
                                change.consume()
                            }
                            GestureMode.Draw -> {
                                if (!drawing && (stylus || travelled > touchSlop / 2f)) {
                                    drawing = true
                                    preview.begin(tool, start)
                                    cb.onGestureStart()
                                }
                                if (drawing) {
                                    val world = viewport.toWorld(change.position)
                                    if (tool == Tool.Shapes && preview.points.size > 1) preview.points[1] = world
                                    else preview.points.add(world)
                                    if (tool == Tool.Pen && preview.points.size > reported) {
                                        cb.onStrokeProgress(preview.points.subList(reported, preview.points.size).toList(), reported == 0)
                                        reported = preview.points.size
                                    }
                                    change.consume()
                                }
                            }
                        }
                    }
                }
            },
    ) {
        drawGrid(viewport, colors.canvas, colors.canvasGrid)
        withTransform({
            translate(viewport.offset.x, viewport.offset.y)
            scale(viewport.pxPerUnit, viewport.pxPerUnit, Offset.Zero)
        }) {
            with(painter) { items.forEach { if (it.id != hiddenItemId) drawItem(it) } }
            drawPreview(painter, preview, options, colors)
        }
    }
}

private class FinishedGesture(
    val mode: GestureMode,
    val tool: Tool,
    val drew: Boolean,
    val isTap: Boolean,
    val start: Point,
    val points: List<Point>,
)

private fun finish(gesture: FinishedGesture, cb: CanvasCallbacks, options: ToolOptions, slop: Float) {
    when (gesture.mode) {
        GestureMode.Draw -> when {
            gesture.drew -> when (gesture.tool) {
                Tool.Pen -> cb.onStroke(gesture.points)
                Tool.Shapes -> gesture.points.getOrNull(1)?.let { cb.onShape(gesture.start, it) }
                Tool.Eraser -> cb.onErase(gesture.points, eraserRadius(options))
                else -> Unit
            }
            // A tap with the pen leaves a dot, like on paper; a tap with the eraser erases there.
            gesture.isTap && gesture.tool == Tool.Pen -> cb.onStroke(listOf(gesture.start))
            gesture.isTap && gesture.tool == Tool.Eraser -> cb.onErase(listOf(gesture.start), eraserRadius(options))
        }
        GestureMode.TapOrPan -> if (gesture.isTap) cb.onTap(gesture.start, slop)
        GestureMode.Pan, GestureMode.Laser -> Unit
    }
}

/** Eraser reach in world units, from the chosen eraser size. */
private fun eraserRadius(options: ToolOptions) = options.eraserWidth.size * 1.5f + 6f

private fun DrawScope.drawPreview(painter: CanvasPainter, preview: InkPreview, options: ToolOptions, colors: SyncBoardColors) {
    val tool = preview.tool ?: return
    val points = preview.points
    val ink = colors.ink[options.ink]
    with(painter) {
        when (tool) {
            Tool.Pen -> drawStroke(points, ink, options.width.size, options.penKind == PenKind.Highlighter)
            Tool.Shapes -> if (points.size > 1) drawShape(options.shape, points[0], points[1], ink, options.width.size)
            Tool.Eraser -> points.lastOrNull()?.let {
                drawCircle(colors.onSurfaceMuted, eraserRadius(options), it.offset, style = Stroke(1.5f))
            }
            else -> Unit
        }
    }
}

/** Screen-space grid, so lines stay 1dp crisp at every zoom level. */
private fun DrawScope.drawGrid(viewport: ViewportState, background: Color, line: Color) {
    drawRect(background)
    var step = GRID_WORLD * viewport.pxPerUnit
    // Semantic zoom: never draw a grid denser than ~12dp.
    while (step < 12.dp.toPx()) step *= 2f
    val stroke = 1.dp.toPx()
    var x = viewport.offset.x.mod(step)
    while (x < size.width) {
        drawLine(line, Offset(x, 0f), Offset(x, size.height), stroke)
        x += step
    }
    var y = viewport.offset.y.mod(step)
    while (y < size.height) {
        drawLine(line, Offset(0f, y), Offset(size.width, y), stroke)
        y += step
    }
}

private const val GRID_WORLD = 32f
private const val WHEEL_STEP = 48f
