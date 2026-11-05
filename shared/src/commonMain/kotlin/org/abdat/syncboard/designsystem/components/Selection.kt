package org.abdat.syncboard.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import org.abdat.syncboard.designsystem.theme.block
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import androidx.compose.ui.tooling.preview.Preview
import org.abdat.syncboard.designsystem.adaptive.GizmoHandle
import org.abdat.syncboard.designsystem.adaptive.LayoutMode
import org.abdat.syncboard.designsystem.adaptive.LocalLayoutMode
import org.abdat.syncboard.designsystem.adaptive.PointerKind
import org.abdat.syncboard.designsystem.adaptive.movePointerIcon
import org.abdat.syncboard.designsystem.adaptive.resizePointerIcon
import org.abdat.syncboard.designsystem.icons.SbIcons
import org.abdat.syncboard.designsystem.preview.PreviewDims
import org.abdat.syncboard.designsystem.preview.SyncBoardPreview
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme

/**
 * Bounding box with 8 handles (REQ-3.2.4, REQ-4.4). The handles look the same size everywhere,
 * but their hit area is 48dp for touch and stylus and 24dp for a mouse, and a mouse gets
 * resize/move cursors. [bounds] is read only in the layout and draw phases, so dragging never
 * recomposes the gizmo.
 *
 * The gizmo fills its parent but only its body and handles take pointer input; taps elsewhere
 * fall through to the canvas.
 */
@Composable
fun SelectionGizmo(
    bounds: () -> Rect,
    pointerKind: PointerKind,
    enabled: Boolean,
    onMove: (delta: Offset) -> Unit,
    onScale: (anchor: Offset, factor: Float) -> Unit,
    onTransformEnd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = SyncBoardTheme.colors
    val touch = pointerKind != PointerKind.Mouse
    val hitSize = if (touch) 48.dp else 24.dp

    Layout(
        content = {
            Box(
                Modifier
                    .pointerHoverIcon(movePointerIcon)
                    .pointerInput(enabled) {
                        if (!enabled) return@pointerInput
                        detectDragGestures(onDragEnd = onTransformEnd, onDragCancel = onTransformEnd) { change, drag ->
                            change.consume()
                            onMove(drag)
                        }
                    },
            )
            GizmoHandle.entries.forEach { handle ->
                Box(
                    Modifier
                        .pointerHoverIcon(resizePointerIcon(handle))
                        .pointerInput(handle, enabled) {
                            if (!enabled) return@pointerInput
                            var pointer = Offset.Zero
                            var anchor = Offset.Zero
                            detectDragGestures(
                                onDragStart = {
                                    val r = bounds()
                                    pointer = r.pointAt(handle)
                                    anchor = r.pointAt(handle.opposite)
                                },
                                onDragEnd = onTransformEnd,
                                onDragCancel = onTransformEnd,
                            ) { change, drag ->
                                change.consume()
                                val previous = pointer
                                pointer += drag
                                scaleFactor(handle, anchor, previous, pointer)?.let { onScale(anchor, it) }
                            }
                        },
                )
            }
        },
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                val r = bounds()
                drawRect(
                    colors.primary, r.topLeft, r.size,
                    style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))),
                )
                // Square 10dp handles: a surface fill with a primary outline (screen 11).
                val half = 5.dp.toPx()
                val handleSize = androidx.compose.ui.geometry.Size(half * 2, half * 2)
                GizmoHandle.entries.forEach { handle ->
                    val topLeft = r.pointAt(handle) - Offset(half, half)
                    drawRect(colors.surface, topLeft, handleSize)
                    drawRect(colors.primary, topLeft, handleSize, style = Stroke(2.dp.toPx()))
                }
            },
    ) { measurables, constraints ->
        val r = bounds()
        val hit = hitSize.roundToPx()
        val body = measurables.first().measure(Constraints.fixed(max(r.width.roundToInt(), 1), max(r.height.roundToInt(), 1)))
        val handles = measurables.drop(1).map { it.measure(Constraints.fixed(hit, hit)) }
        layout(constraints.maxWidth, constraints.maxHeight) {
            body.place(r.left.roundToInt(), r.top.roundToInt())
            handles.forEachIndexed { index, placeable ->
                val center = r.pointAt(GizmoHandle.entries[index])
                placeable.place((center.x - hit / 2f).roundToInt(), (center.y - hit / 2f).roundToInt())
            }
        }
    }
}

private fun Rect.pointAt(handle: GizmoHandle) = Offset(left + width * handle.fx, top + height * handle.fy)

/** Uniform scale factor for one drag step; side handles use only their own axis. */
internal fun scaleFactor(handle: GizmoHandle, anchor: Offset, previous: Offset, current: Offset): Float? {
    val (before, after) = when (handle) {
        GizmoHandle.Left, GizmoHandle.Right -> abs(previous.x - anchor.x) to abs(current.x - anchor.x)
        GizmoHandle.Top, GizmoHandle.Bottom -> abs(previous.y - anchor.y) to abs(current.y - anchor.y)
        else -> (previous - anchor).getDistance() to (current - anchor).getDistance()
    }
    if (before < 1f) return null
    return (after / before).coerceIn(0.5f, 2f)
}

enum class BarPlacement { Above, Below }

/**
 * The action bar sits under the selection, and moves above it when it would reach [safeBottom]
 * (the dock); if neither fits it stays under (adaptive-layout spec).
 */
fun contextBarPlacement(
    selectionTop: Float,
    selectionBottom: Float,
    barHeight: Float,
    gap: Float,
    safeTop: Float,
    safeBottom: Float,
): BarPlacement = when {
    selectionBottom + gap + barHeight <= safeBottom -> BarPlacement.Below
    selectionTop - gap - barHeight >= safeTop -> BarPlacement.Above
    else -> BarPlacement.Below
}

/**
 * The selection's ink action bar (screen 11): an `inverseSurface` block with a violet shadow,
 * like the dock. [safeBottomInset] is the space the dock covers at the bottom, in px.
 */
@Composable
fun ContextActionBar(
    selection: () -> Rect,
    safeTop: Float,
    modifier: Modifier = Modifier,
    safeBottomInset: Float = 0f,
    content: @Composable RowScope.() -> Unit,
) {
    val spacing = SyncBoardTheme.spacing
    val colors = SyncBoardTheme.colors
    Layout(
        content = {
            Row(
                Modifier
                    .block(SyncBoardTheme.shapes.lg, fill = colors.inverseSurface, shadowColor = colors.primary)
                    .blockPointerInput()
                    .padding(horizontal = spacing.xs, vertical = spacing.xxs),
                horizontalArrangement = Arrangement.spacedBy(spacing.xxs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CompositionLocalProvider(LocalContentColor provides colors.onInverseSurface) { content() }
            }
        },
        modifier = modifier.fillMaxSize(),
    ) { measurables, constraints ->
        val bar = measurables.single().measure(constraints.copy(minWidth = 0, minHeight = 0))
        val r = selection()
        val gap = spacing.md.toPx()
        val placement = contextBarPlacement(r.top, r.bottom, bar.height.toFloat(), gap, safeTop, constraints.maxHeight - safeBottomInset)
        val y = if (placement == BarPlacement.Above) r.top - gap - bar.height else r.bottom + gap
        val x = (r.center.x - bar.width / 2f).coerceIn(8f, max(8f, constraints.maxWidth - bar.width - 8f))
        layout(constraints.maxWidth, constraints.maxHeight) { bar.place(x.roundToInt(), y.roundToInt()) }
    }
}

/** Thin vertical separator inside a ContextActionBar. */
@Composable
fun BarSeparator() {
    Box(Modifier.width(1.dp).height(24.dp).background(SyncBoardTheme.colors.onInverseMuted))
}

@Composable
private fun SelectionPreviewContent() {
    val layoutMode = LocalLayoutMode.current
    val pointerKind = if (layoutMode == LayoutMode.Expanded) PointerKind.Mouse else PointerKind.Touch
    val rect = Rect(60f, 100f, 320f, 260f)
    Box(
        Modifier
            .fillMaxSize()
            .background(SyncBoardTheme.colors.canvas),
    ) {
        SelectionGizmo(
            bounds = { rect },
            pointerKind = pointerKind,
            enabled = true,
            onMove = {},
            onScale = { _, _ -> },
            onTransformEnd = {},
        )
        ContextActionBar(
            selection = { rect },
            safeTop = 20f,
        ) {
            ToolButton(SbIcons.Copy, "Duplicate", selected = false, onClick = {})
            BarSeparator()
            ToolButton(SbIcons.Delete, "Delete", selected = false, onClick = {})
        }
    }
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = 360)
@Composable
private fun SelectionPreviewMobileLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    SelectionPreviewContent()
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = 360)
@Composable
private fun SelectionPreviewMobileDark() = SyncBoardPreview(dark = true, LayoutMode.Compact) {
    SelectionPreviewContent()
}

@Preview(widthDp = 600, heightDp = 360)
@Composable
private fun SelectionPreviewDesktopLight() = SyncBoardPreview(dark = false, LayoutMode.Expanded) {
    SelectionPreviewContent()
}

@Preview(widthDp = 600, heightDp = 360)
@Composable
private fun SelectionPreviewDesktopDark() = SyncBoardPreview(dark = true, LayoutMode.Expanded) {
    SelectionPreviewContent()
}
