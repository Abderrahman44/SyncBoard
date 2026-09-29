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
import androidx.compose.ui.draw.clip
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
    Row(
        Modifier.fillMaxWidth().padding(start = 8.dp, end = 16.dp, top = 4.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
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
    FloatingSurface(
        modifier
            .layout { measurable, constraints ->
                val card = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                val margin = 24.dp.roundToPx()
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
                    .padding(start = 12.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SbIcon(SbIcons.Drag, "Drag to move", tint = colors.onSurfaceMuted, size = 18.dp)
                Text(title, style = SyncBoardTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                SbIconButton(SbIcons.Close, "Close", onClose, size = 36.dp)
            }
            HorizontalRule()
            Column(Modifier.weight(1f).fillMaxWidth(), content = content)
            HorizontalRule()
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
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
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = modifier,
        // Fully expanded or hidden: no half state, so inputs are never half off-screen.
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        ),
        shape = SyncBoardTheme.shapes.xl,
        containerColor = colors.surface,
        contentColor = colors.onSurface,
        scrimColor = colors.scrim,
        dragHandle = {
            Box(Modifier.padding(top = 10.dp, bottom = 6.dp).width(36.dp).height(4.dp).clip(SyncBoardTheme.shapes.pill).background(colors.outline))
        },
        content = content,
    )
}

@Composable
fun HorizontalRule(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(SyncBoardTheme.colors.outline))
}
