package org.abdat.syncboard.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.tooling.preview.Preview
import org.abdat.syncboard.designsystem.adaptive.LayoutMode
import org.abdat.syncboard.designsystem.preview.PreviewDims
import org.abdat.syncboard.designsystem.preview.SyncBoardPreview
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme

/** Where a popup sits relative to its anchor. Compact popovers go [Above]; Expanded flyouts go to the [End]. */
enum class PopupPlacement { Above, Below, End }

/** Places the popup next to its anchor and keeps it inside the window with [margin]. */
class AnchoredPositionProvider(
    private val placement: PopupPlacement,
    private val gap: Int,
    private val margin: Int,
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val maxX = (windowSize.width - popupContentSize.width - margin).coerceAtLeast(margin)
        val maxY = (windowSize.height - popupContentSize.height - margin).coerceAtLeast(margin)
        return when (placement) {
            PopupPlacement.Above -> IntOffset(
                (anchorBounds.center.x - popupContentSize.width / 2).coerceIn(margin, maxX),
                (anchorBounds.top - popupContentSize.height - gap).coerceIn(margin, maxY),
            )
            PopupPlacement.Below -> IntOffset(
                (anchorBounds.center.x - popupContentSize.width / 2).coerceIn(margin, maxX),
                (anchorBounds.bottom + gap).coerceIn(margin, maxY),
            )
            PopupPlacement.End -> IntOffset(
                (anchorBounds.right + gap).coerceIn(margin, maxX),
                (anchorBounds.center.y - popupContentSize.height / 2).coerceIn(margin, maxY),
            )
        }
    }
}

/** A popup anchored to the composable that declares it. */
@Composable
fun AnchoredPopup(
    placement: PopupPlacement,
    onDismissRequest: (() -> Unit)?,
    focusable: Boolean = true,
    gap: Dp = SyncBoardTheme.spacing.sm,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val margin = SyncBoardTheme.spacing.sm
    val provider = remember(placement, density, gap, margin) {
        with(density) { AnchoredPositionProvider(placement, gap.roundToPx(), margin.roundToPx()) }
    }
    Popup(
        popupPositionProvider = provider,
        onDismissRequest = onDismissRequest,
        properties = PopupProperties(focusable = focusable),
        content = content,
    )
}

/**
 * Hover tooltip with an optional keyboard shortcut ("Formula  F"). Used in Expanded layout only;
 * on touch devices the label is exposed through semantics instead.
 */
@Composable
fun HoverTooltip(
    text: String,
    shortcut: Char?,
    placement: PopupPlacement,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(hovered, enabled) {
        visible = if (hovered && enabled) { delay(TOOLTIP_DELAY_MILLIS); true } else false
    }
    Box(modifier.hoverable(interaction)) {
        content()
        if (visible) {
            AnchoredPopup(placement, onDismissRequest = null, focusable = false, gap = SyncBoardTheme.spacing.sm) {
                TooltipBubble(text, shortcut)
            }
        }
    }
}

@Composable
private fun TooltipBubble(text: String, shortcut: Char?) {
    val colors = SyncBoardTheme.colors
    val type = SyncBoardTheme.typography
    val spacing = SyncBoardTheme.spacing
    Row(
        Modifier
            .clip(SyncBoardTheme.shapes.sm)
            .background(colors.onSurface)
            .padding(horizontal = spacing.sm, vertical = spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(spacing.inlineGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = type.label, color = colors.surface)
        if (shortcut != null) KeyCap(shortcut.toString(), inverted = true)
    }
}

/** A keyboard key hint, e.g. [Ctrl] [Enter]. */
@Composable
fun KeyCap(label: String, inverted: Boolean = false) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    val fg = if (inverted) colors.surface else colors.onSurfaceMuted
    Text(
        label,
        style = SyncBoardTheme.typography.caption.copy(fontFamily = SyncBoardTheme.typography.mono.fontFamily),
        color = fg,
        modifier = Modifier
            .border(1.dp, fg.copy(alpha = 0.6f), SyncBoardTheme.shapes.sm)
            .padding(horizontal = spacing.xs, vertical = spacing.xxs),
    )
}

private const val TOOLTIP_DELAY_MILLIS = 450L

@Composable
private fun PopupsPreviewContent() {
    Column(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            TooltipBubble("Formula", 'F')
            TooltipBubble("Grapher", 'G')
            TooltipBubble("Select", 'V')
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KeyCap("Ctrl")
            KeyCap("Enter")
            KeyCap("Esc")
        }
    }
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH)
@Composable
private fun PopupsPreviewMobileLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    PopupsPreviewContent()
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH)
@Composable
private fun PopupsPreviewMobileDark() = SyncBoardPreview(dark = true, LayoutMode.Compact) {
    PopupsPreviewContent()
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH)
@Composable
private fun PopupsPreviewDesktopLight() = SyncBoardPreview(dark = false, LayoutMode.Expanded) {
    PopupsPreviewContent()
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH)
@Composable
private fun PopupsPreviewDesktopDark() = SyncBoardPreview(dark = true, LayoutMode.Expanded) {
    PopupsPreviewContent()
}
