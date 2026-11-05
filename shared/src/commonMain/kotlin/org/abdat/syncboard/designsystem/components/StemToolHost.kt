package org.abdat.syncboard.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.ZeroCornerSize
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import org.abdat.syncboard.designsystem.theme.BlockOutline
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.roundToInt
import org.abdat.syncboard.designsystem.adaptive.LayoutMode
import org.abdat.syncboard.designsystem.adaptive.grabPointerIcon
import org.abdat.syncboard.designsystem.icons.SbIcon
import org.abdat.syncboard.designsystem.icons.SbIcons
import org.abdat.syncboard.designsystem.theme.Elevation
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme
import androidx.compose.ui.tooling.preview.Preview
import org.abdat.syncboard.designsystem.preview.PreviewDims
import org.abdat.syncboard.designsystem.preview.SyncBoardPreview

/** How a STEM tool is shown on a phone (adaptive-layout spec). */
enum class CompactPresentation {
    /** Tall ModalBottomSheet without a half-expanded state (LaTeX). */
    Sheet,
    /** Full-screen overlay (grapher: the plot needs the room). */
    FullScreen,
}

/**
 * Presents the LaTeX editor or the grapher. Expanded: a draggable floating card, with the board
 * still visible and usable around it. Compact: a sheet or a full-screen overlay that keeps its
 * input above the on-screen keyboard.
 *
 * [primaryAction] is the Insert button; Compact shows it in the header (thumb reach),
 * Expanded shows it in the card footer next to Cancel.
 */
@Composable
fun StemToolHost(
    layoutMode: LayoutMode,
    compactPresentation: CompactPresentation,
    title: String,
    onDismiss: () -> Unit,
    expandedSize: DpSize,
    primaryAction: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    footerHint: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    when {
        layoutMode == LayoutMode.Expanded -> DraggableCard(
            title = title,
            onClose = onDismiss,
            size = expandedSize,
            modifier = modifier,
            footer = {
                footerHint()
                Spacer(Modifier.weight(1f))
                SbButton("Cancel", onDismiss, style = ButtonStyle.Ghost)
                primaryAction()
            },
            content = content,
        )
        compactPresentation == CompactPresentation.Sheet -> SbBottomSheet(onDismiss, modifier) {
            Column(Modifier.fillMaxWidth().imePadding()) {
                CompactHeader(title, onDismiss, primaryAction)
                content()
            }
        }
        else -> Column(
            modifier
                .fillMaxSize()
                .background(SyncBoardTheme.colors.surface)
                .blockPointerInput()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .imePadding(),
        ) {
            CompactHeader(title, onDismiss, primaryAction)
            content()
        }
    }
}

@Composable
private fun CompactHeader(title: String, onDismiss: () -> Unit, primaryAction: @Composable () -> Unit) {
    val spacing = SyncBoardTheme.spacing
    Row(
        Modifier.fillMaxWidth().padding(start = spacing.sm, end = spacing.lg, top = spacing.xs, bottom = spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.inlineGap),
    ) {
        SbIconButton(SbIcons.Close, "Close", onDismiss)
        Text(title, style = SyncBoardTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        primaryAction()
    }
}

/**
 * A floating card that starts docked right-centre and moves by its header. It fills its parent
 * for positioning only; pointer input outside the card reaches the canvas underneath.
 */
@Composable
fun DraggableCard(
    title: String,
    onClose: () -> Unit,
    size: DpSize,
    modifier: Modifier = Modifier,
    footer: @Composable RowScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    var drag by remember { mutableStateOf(Offset.Zero) }
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    FloatingSurface(
        modifier
            .layout { measurable, constraints ->
                val card = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                val margin = spacing.xl.roundToPx()
                val maxX = max(margin, constraints.maxWidth - card.width - margin)
                val maxY = max(margin, constraints.maxHeight - card.height - margin)
                val x = (maxX + drag.x).roundToInt().coerceIn(margin, maxX)
                val y = ((constraints.maxHeight - card.height) / 2f + drag.y).roundToInt().coerceIn(margin, maxY)
                layout(constraints.maxWidth, constraints.maxHeight) { card.place(x, y) }
            }
            .size(size),
        shape = SyncBoardTheme.shapes.xl,
        level = Elevation.Modal,
    ) {
        Column {
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .pointerHoverIcon(grabPointerIcon)
                    .pointerInput(Unit) {
                        detectDragGestures { change, amount ->
                            change.consume()
                            drag += amount
                        }
                    }
                    .padding(start = spacing.md, end = spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.inlineGap),
            ) {
                SbIcon(SbIcons.Drag, "Drag to move", tint = colors.onSurfaceMuted, size = 18.dp)
                Text(title, style = SyncBoardTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                SbIconButton(SbIcons.Close, "Close", onClose, size = 36.dp)
            }
            HorizontalRule()
            Column(Modifier.weight(1f).fillMaxWidth(), content = content)
            HorizontalRule()
            Row(
                Modifier.fillMaxWidth().padding(horizontal = spacing.lg, vertical = spacing.md),
                horizontalArrangement = Arrangement.spacedBy(spacing.inlineGap),
                verticalAlignment = Alignment.CenterVertically,
                content = footer,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SbBottomSheet(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    // Top corners only: the sheet's bottom edge is the screen edge.
    val shape = (SyncBoardTheme.shapes.sheet as? CornerBasedShape)
        ?.copy(bottomStart = ZeroCornerSize, bottomEnd = ZeroCornerSize) ?: SyncBoardTheme.shapes.sheet
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = modifier,
        // Fully expanded or hidden: no half state, so inputs are never half off-screen.
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        ),
        shape = shape,
        containerColor = colors.chrome,
        contentColor = colors.onSurface,
        scrimColor = colors.scrim,
        dragHandle = {
            // The 2dp ink edge follows the sheet's top corners; the surface clips the rest away.
            Box(
                Modifier
                    .fillMaxWidth()
                    .drawBehind {
                        val stroke = BlockOutline.toPx()
                        val radius = (shape as? CornerBasedShape)?.topStart?.toPx(Size(size.width, size.height), this) ?: 0f
                        drawRoundRect(
                            colors.outline,
                            topLeft = Offset(stroke / 2, stroke / 2),
                            size = Size(size.width - stroke, size.height + 4000f),
                            cornerRadius = CornerRadius(radius),
                            style = Stroke(stroke),
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .padding(top = spacing.sm, bottom = spacing.xs)
                        .width(38.dp).height(5.dp)
                        .clip(SyncBoardTheme.shapes.pill)
                        .background(colors.outline.copy(alpha = 0.25f)),
                )
            }
        },
        content = content,
    )
}

@Composable
fun HorizontalRule(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(SyncBoardTheme.colors.outlineVariant))
}

@Composable
private fun StemToolHostDesktopPreviewContent() {
    Box(
        Modifier
            .fillMaxSize()
            .background(SyncBoardTheme.colors.canvas),
    ) {
        DraggableCard(
            title = "Insert formula",
            onClose = {},
            size = DpSize(640.dp, 440.dp),
            footer = {
                Text("Ctrl+Enter to insert", style = SyncBoardTheme.typography.caption, color = SyncBoardTheme.colors.onSurfaceMuted)
                Spacer(Modifier.weight(1f))
                SbButton("Cancel", onClick = {}, style = ButtonStyle.Ghost)
                SbButton("Insert", onClick = {}, style = ButtonStyle.Primary)
            },
        ) {
            Column(
                Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("LaTeX Preview Area", style = SyncBoardTheme.typography.body)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(100.dp)
                        .background(SyncBoardTheme.colors.surfaceVariant, SyncBoardTheme.shapes.md)
                        .padding(12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("\\int_0^1 x^2 \\, dx = \\frac{1}{3}", style = SyncBoardTheme.typography.mono)
                }
            }
        }
    }
}

@Composable
private fun StemToolHostMobilePreviewContent() {
    Column(
        Modifier
            .fillMaxSize()
            .background(SyncBoardTheme.colors.surface)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CompactHeader(
            title = "Function grapher",
            onDismiss = {},
            primaryAction = { SbButton("Insert", onClick = {}) },
        )
        Box(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(SyncBoardTheme.colors.canvas, SyncBoardTheme.shapes.lg)
                .padding(16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text("Coordinate Plot Area", style = SyncBoardTheme.typography.label)
        }
    }
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun StemToolHostPreviewMobileLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    StemToolHostMobilePreviewContent()
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun StemToolHostPreviewMobileDark() = SyncBoardPreview(dark = true, LayoutMode.Compact) {
    StemToolHostMobilePreviewContent()
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun StemToolHostPreviewDesktopLight() = SyncBoardPreview(dark = false, LayoutMode.Expanded) {
    StemToolHostDesktopPreviewContent()
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun StemToolHostPreviewDesktopDark() = SyncBoardPreview(dark = true, LayoutMode.Expanded) {
    StemToolHostDesktopPreviewContent()
}
