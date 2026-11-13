package org.abdat.syncboard.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import org.abdat.syncboard.designsystem.adaptive.LayoutMode
import org.abdat.syncboard.designsystem.icons.SbIcon
import org.abdat.syncboard.designsystem.icons.SbIcons
import org.abdat.syncboard.designsystem.preview.PreviewDims
import org.abdat.syncboard.designsystem.preview.SyncBoardPreview
import org.abdat.syncboard.designsystem.theme.LocalSyncBoardColors
import org.abdat.syncboard.designsystem.theme.MidnightColors
import org.abdat.syncboard.designsystem.theme.OceanColors
import org.abdat.syncboard.designsystem.theme.PaperColors
import org.abdat.syncboard.designsystem.theme.ChalkboardColors
import org.abdat.syncboard.designsystem.theme.SyncBoardColors
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme
import org.abdat.syncboard.designsystem.theme.block
import org.abdat.syncboard.designsystem.theme.pressableBlock

/**
 * One palette option in the theme picker (theme-palettes spec). The card itself uses the current
 * theme. The small preview inside is drawn with [palette], so it shows that palette whatever the
 * current theme is. A check mark and a raised card mark the choice, so the choice never relies on color alone.
 *
 * Screen readers hear "[group], [name], selected" or "… not selected".
 */
@Composable
fun PaletteSwatch(
    palette: SyncBoardColors,
    name: String,
    group: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    val interaction = remember { MutableInteractionSource() }
    val shape = SyncBoardTheme.shapes.md
    Column(
        modifier
            .width(SwatchWidth)
            .pressableBlock(interaction, shape, fill = if (selected) colors.primaryContainer else colors.surface)
            .selectable(selected, interactionSource = interaction, indication = null, role = Role.RadioButton, onClick = onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = "$group, $name"
                stateDescription = if (selected) "selected" else "not selected"
            }
            .padding(spacing.sm),
        verticalArrangement = Arrangement.spacedBy(spacing.xs),
    ) {
        SwatchPreview(palette, Modifier.fillMaxWidth().height(SwatchPreviewHeight).clearAndSetSemantics {})
        Row(
            Modifier.clearAndSetSemantics {},
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            if (selected) SbIcon(SbIcons.Check, null, tint = colors.onPrimaryContainer, size = 16.dp)
            Text(
                name,
                style = SyncBoardTheme.typography.label,
                color = if (selected) colors.onPrimaryContainer else colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** A tiny screen in [palette]: its page, one block with its outline and shadow, a primary bar and an accent dot. */
@Composable
private fun SwatchPreview(palette: SyncBoardColors, modifier: Modifier) {
    CompositionLocalProvider(LocalSyncBoardColors provides palette) {
        val shapes = SyncBoardTheme.shapes
        Box(modifier.clip(shapes.sm).background(palette.chrome).padding(8.dp)) {
            Column(
                Modifier.fillMaxWidth().block(shapes.sm, fill = palette.surface).padding(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(Modifier.width(36.dp).height(6.dp).clip(CircleShape).background(palette.onSurface))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(28.dp).height(10.dp).clip(CircleShape).background(palette.primary))
                    Box(Modifier.size(10.dp).clip(CircleShape).background(palette.accentLive))
                    Box(Modifier.size(10.dp).clip(CircleShape).background(palette.accentGame))
                }
            }
        }
    }
}

private val SwatchWidth = 124.dp
private val SwatchPreviewHeight = 64.dp

@Composable
internal fun PaletteSwatchPreviewContent() {
    val spacing = SyncBoardTheme.spacing
    Column(Modifier.padding(spacing.lg), verticalArrangement = Arrangement.spacedBy(spacing.md)) {
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.blockGap)) {
            PaletteSwatch(PaperColors, "Paper", "Light theme", selected = true, onClick = {})
            PaletteSwatch(OceanColors, "Ocean", "Light theme", selected = false, onClick = {})
        }
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.blockGap)) {
            PaletteSwatch(MidnightColors, "Midnight", "Dark theme", selected = false, onClick = {})
            PaletteSwatch(ChalkboardColors, "Chalkboard", "Dark theme", selected = true, onClick = {})
        }
    }
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH)
@Composable
private fun PaletteSwatchPreviewMobileLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) { PaletteSwatchPreviewContent() }

@Preview(widthDp = PreviewDims.MOBILE_WIDTH)
@Composable
private fun PaletteSwatchPreviewMobileDark() = SyncBoardPreview(dark = true, LayoutMode.Compact) { PaletteSwatchPreviewContent() }

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH)
@Composable
private fun PaletteSwatchPreviewDesktopLight() = SyncBoardPreview(dark = false, LayoutMode.Expanded) { PaletteSwatchPreviewContent() }

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH)
@Composable
private fun PaletteSwatchPreviewDesktopDark() = SyncBoardPreview(dark = true, LayoutMode.Expanded) { PaletteSwatchPreviewContent() }
