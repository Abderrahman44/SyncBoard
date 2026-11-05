package org.abdat.syncboard.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import androidx.compose.ui.tooling.preview.Preview
import org.abdat.syncboard.designsystem.adaptive.LayoutMode
import org.abdat.syncboard.designsystem.preview.PreviewDims
import org.abdat.syncboard.designsystem.preview.SyncBoardPreview
import org.abdat.syncboard.designsystem.theme.Elevation
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme

/**
 * Options for the active tool, opened by tapping that tool again (progressive disclosure).
 * Above the pill on phones, as a flyout right of the rail on desktop.
 */
@Composable
fun ToolOptionsPopover(
    placement: PopupPlacement,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val spacing = SyncBoardTheme.spacing
    AnchoredPopup(placement, onDismissRequest = onDismiss, gap = spacing.md) {
        FloatingSurface(level = Elevation.Overlay) {
            // IntrinsicSize.Max lets dividers span the widest row instead of the whole window.
            Column(Modifier.width(IntrinsicSize.Max).padding(spacing.md), verticalArrangement = Arrangement.spacedBy(spacing.sm), content = content)
        }
    }
}

@Composable
fun OptionLabel(text: String) {
    Text(text.uppercase(), style = SyncBoardTheme.typography.caption, color = SyncBoardTheme.colors.onSurfaceMuted)
}

@Composable
fun OptionDivider() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(SyncBoardTheme.colors.outlineVariant))
}

@Composable
fun ColorSwatchRow(
    colors: ImmutableList<Color>,
    labels: ImmutableList<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    outlined: Boolean = false,
) {
    val ring = SyncBoardTheme.colors.primary
    val edge = SyncBoardTheme.colors.outline
    val spacing = SyncBoardTheme.spacing
    Row(modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(spacing.inlineGap), verticalAlignment = Alignment.CenterVertically) {
        colors.forEachIndexed { index, color ->
            val selected = index == selectedIndex
            Box(
                Modifier
                    .size(36.dp)
                    .semantics { contentDescription = labels.getOrElse(index) { "Color" } }
                    .selectable(selected, role = Role.RadioButton, onClick = { onSelect(index) })
                    .padding(spacing.xs)
                    .drawBehind {
                        val r = size.minDimension / 2f
                        if (outlined) drawCircle(color, r - 2.dp.toPx(), style = Stroke(3.dp.toPx())) else drawCircle(color, r)
                        drawCircle(edge, r, style = Stroke(1.dp.toPx()))
                        if (selected) drawCircle(ring, r + 3.dp.toPx(), style = Stroke(2.dp.toPx()))
                    },
            )
        }
    }
}

@Composable
fun StrokeWidthRow(
    widths: ImmutableList<Dp>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    Row(modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
        widths.forEachIndexed { index, width ->
            val selected = index == selectedIndex
            Box(
                Modifier
                    .size(40.dp, 36.dp)
                    .clip(SyncBoardTheme.shapes.sm)
                    .background(if (selected) colors.primaryContainer else Color.Transparent)
                    .semantics { contentDescription = "Stroke width ${index + 1}" }
                    .selectable(selected, role = Role.RadioButton, onClick = { onSelect(index) }),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .size(20.dp, width.coerceAtLeast(1.5.dp))
                        .clip(RoundedCornerShape(50))
                        .background(if (selected) colors.primary else colors.onSurface),
                )
            }
        }
    }
}

/** A dot for a color legend (grapher rows). */
@Composable
fun ColorDot(color: Color, modifier: Modifier = Modifier, size: Dp = 10.dp) {
    Box(modifier.size(size).clip(CircleShape).background(color))
}

@Composable
private fun ToolOptionsPreviewContent() {
    val colors = SyncBoardTheme.colors
    FloatingSurface(level = Elevation.Overlay) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OptionLabel("Stroke color")
            ColorSwatchRow(
                colors = persistentListOf(
                    colors.primary,
                    colors.ink.red,
                    colors.ink.blue,
                    colors.ink.green,
                    colors.ink.purple,
                ),
                labels = persistentListOf("Primary", "Red", "Blue", "Green", "Purple"),
                selectedIndex = 0,
                onSelect = {},
            )
            OptionDivider()
            OptionLabel("Stroke width")
            StrokeWidthRow(
                widths = persistentListOf(2.dp, 4.dp, 8.dp, 16.dp),
                selectedIndex = 1,
                onSelect = {},
            )
        }
    }
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH)
@Composable
private fun ToolOptionsPreviewMobileLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    ToolOptionsPreviewContent()
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH)
@Composable
private fun ToolOptionsPreviewMobileDark() = SyncBoardPreview(dark = true, LayoutMode.Compact) {
    ToolOptionsPreviewContent()
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH)
@Composable
private fun ToolOptionsPreviewDesktopLight() = SyncBoardPreview(dark = false, LayoutMode.Expanded) {
    ToolOptionsPreviewContent()
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH)
@Composable
private fun ToolOptionsPreviewDesktopDark() = SyncBoardPreview(dark = true, LayoutMode.Expanded) {
    ToolOptionsPreviewContent()
}
