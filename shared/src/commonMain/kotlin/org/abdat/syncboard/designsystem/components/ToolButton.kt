package org.abdat.syncboard.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.tooling.preview.Preview
import org.abdat.syncboard.designsystem.adaptive.LayoutMode
import org.abdat.syncboard.designsystem.icons.SbIcon
import org.abdat.syncboard.designsystem.icons.SbIcons
import org.abdat.syncboard.designsystem.preview.PreviewDims
import org.abdat.syncboard.designsystem.preview.SyncBoardPreview
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme
import org.jetbrains.compose.resources.DrawableResource

/**
 * A standalone tool button (selection samples, dense bars); the board itself uses [DockButton]. Active = primaryContainer background with a primary
 * icon, identical in both layouts (design-system spec). A corner notch marks tools with options.
 *
 * @param shortcutHint shows the shortcut letter in the corner and in the tooltip (Expanded).
 */
@Composable
fun ToolButton(
    icon: DrawableResource,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    hasOptions: Boolean = false,
    shortcut: Char? = null,
    shortcutHint: Boolean = false,
    tooltipPlacement: PopupPlacement = PopupPlacement.End,
    size: Dp = 44.dp,
) {
    val colors = SyncBoardTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val background = when {
        selected -> colors.primaryContainer
        hovered && enabled -> colors.surfaceVariant
        else -> Color.Transparent
    }
    val tint = if (selected) colors.primary else colors.onSurface

    HoverTooltip(label, shortcut.takeIf { shortcutHint }, tooltipPlacement, enabled = shortcutHint, modifier = modifier) {
        Box(
            Modifier
                .size(size)
                .clip(SyncBoardTheme.shapes.md)
                .background(background)
                .hoverable(interaction)
                .selectable(selected = selected, interactionSource = interaction, indication = ripple(), enabled = enabled, role = Role.Tab, onClick = onClick)
                .semantics { contentDescription = label }
                .alpha(if (enabled) 1f else 0.35f)
                .drawBehind {
                    if (hasOptions) {
                        val s = 6.dp.toPx()
                        val inset = 5.dp.toPx()
                        val path = Path().apply {
                            moveTo(this@drawBehind.size.width - inset, this@drawBehind.size.height - inset - s)
                            lineTo(this@drawBehind.size.width - inset, this@drawBehind.size.height - inset)
                            lineTo(this@drawBehind.size.width - inset - s, this@drawBehind.size.height - inset)
                            close()
                        }
                        drawPath(path, tint.copy(alpha = 0.55f))
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            SbIcon(icon, contentDescription = null, tint = tint)
            if (shortcutHint && shortcut != null) {
                Text(
                    shortcut.toString(),
                    style = SyncBoardTheme.typography.caption.copy(fontSize = 9.sp, lineHeight = 10.sp),
                    color = colors.onSurfaceMuted,
                    modifier = Modifier.align(Alignment.TopEnd).padding(top = 2.dp, end = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun ToolButtonPreviewContent() {
    Row(
        modifier = Modifier.padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ToolButton(SbIcons.Select, "Select", selected = true, onClick = {}, shortcutHint = true, shortcut = 'V')
        ToolButton(SbIcons.Pen, "Pen", selected = false, onClick = {}, hasOptions = true, shortcutHint = true, shortcut = 'P')
        ToolButton(SbIcons.Shapes, "Shapes", selected = false, onClick = {}, hasOptions = true, shortcutHint = true, shortcut = 'R')
        ToolButton(SbIcons.Eraser, "Eraser", selected = false, onClick = {}, enabled = false, shortcutHint = true, shortcut = 'E')
    }
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH)
@Composable
private fun ToolButtonPreviewMobileLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    ToolButtonPreviewContent()
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH)
@Composable
private fun ToolButtonPreviewMobileDark() = SyncBoardPreview(dark = true, LayoutMode.Compact) {
    ToolButtonPreviewContent()
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH)
@Composable
private fun ToolButtonPreviewDesktopLight() = SyncBoardPreview(dark = false, LayoutMode.Expanded) {
    ToolButtonPreviewContent()
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH)
@Composable
private fun ToolButtonPreviewDesktopDark() = SyncBoardPreview(dark = true, LayoutMode.Expanded) {
    ToolButtonPreviewContent()
}
