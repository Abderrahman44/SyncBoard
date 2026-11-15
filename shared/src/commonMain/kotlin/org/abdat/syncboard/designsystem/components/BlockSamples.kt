package org.abdat.syncboard.designsystem.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.clickable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import org.abdat.syncboard.designsystem.adaptive.LayoutMode
import org.abdat.syncboard.designsystem.preview.PreviewDims
import org.abdat.syncboard.designsystem.theme.DialogShadow
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme
import org.abdat.syncboard.designsystem.theme.block
import org.abdat.syncboard.designsystem.theme.pressableBlock

/** The block primitive in each state and shape, for the gallery and previews. */
@Composable
internal fun BlockSamples() {
    val colors = SyncBoardTheme.colors
    val shapes = SyncBoardTheme.shapes
    Column(verticalArrangement = Arrangement.spacedBy(SyncBoardTheme.spacing.blockGap)) {
        Row(horizontalArrangement = Arrangement.spacedBy(SyncBoardTheme.spacing.blockGap)) {
            Sample("Rest", Modifier.block(shapes.lg, fill = colors.surface))
            Sample("Raised", Modifier.block(shapes.lg, raised = true, fill = colors.surface))
            Sample("Pressed", Modifier.block(shapes.lg, pressed = true, fill = colors.surface))
            Sample("Dialog", Modifier.block(shapes.xl, shadow = DialogShadow, fill = colors.surface))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(SyncBoardTheme.spacing.blockGap)) {
            Sample("sm", Modifier.block(shapes.sm, fill = colors.accentGame), colors.onAccent)
            Sample("md", Modifier.block(shapes.md, fill = colors.accentLive), colors.onAccent)
            Sample("xl", Modifier.block(shapes.xl, fill = colors.accentQuiz), colors.onAccent)
            Sample("sheet", Modifier.block(shapes.sheet, fill = colors.accentAi), colors.onAccent)
            Sample("pill", Modifier.block(shapes.pill, fill = colors.primary), colors.onPrimary)
        }
        PressMe()
        PressableRow()
    }
}

@Composable
private fun Sample(label: String, block: Modifier, text: Color = SyncBoardTheme.colors.onSurface) {
    Box(block.size(64.dp), contentAlignment = Alignment.Center) {
        Text(label, style = SyncBoardTheme.typography.caption, color = text)
    }
}

/** A live pressable block, to feel the 90ms press in previews and the running app. */
@Composable
private fun PressMe() {
    val colors = SyncBoardTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val fill = if (pressed && SyncBoardTheme.motion.reduceMotion) colors.primaryContainer else colors.accentGame
    Box(
        Modifier
            .block(SyncBoardTheme.shapes.md, pressed = pressed, fill = fill)
            .clickable(interaction, indication = null) {}
            .size(width = 160.dp, height = 48.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text("Press me", style = SyncBoardTheme.typography.label, color = colors.onAccent)
    }
}

/** `pressableBlock`: enabled, disabled, and an ink block with a violet shadow. */
@Composable
private fun PressableRow() {
    val colors = SyncBoardTheme.colors
    val shape = SyncBoardTheme.shapes.md
    Row(horizontalArrangement = Arrangement.spacedBy(SyncBoardTheme.spacing.blockGap)) {
        PressableSample("Enabled", true, colors.accentGame, colors.onAccent)
        PressableSample("Disabled", false, colors.surfaceVariant, colors.onDisabled)
        PressableSample("Ink", true, colors.inverseSurface, colors.onInverseSurface, colors.primary)
    }
}

@Composable
private fun PressableSample(label: String, enabled: Boolean, fill: Color, text: Color, shadow: Color = Color.Unspecified) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        Modifier
            .pressableBlock(interaction, SyncBoardTheme.shapes.md, enabled, fill, shadowColor = shadow)
            .clickable(interaction, indication = null, enabled = enabled) {}
            .size(width = 96.dp, height = 44.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = SyncBoardTheme.typography.label, color = text)
    }
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH)
@Composable
private fun BlockPreviewMobileLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) { BlockSamples() }

@Preview(widthDp = PreviewDims.MOBILE_WIDTH)
@Composable
private fun BlockPreviewMobileDark() = SyncBoardPreview(dark = true, LayoutMode.Compact) { BlockSamples() }

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH)
@Composable
private fun BlockPreviewDesktopLight() = SyncBoardPreview(dark = false, LayoutMode.Expanded) { BlockSamples() }

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH)
@Composable
private fun BlockPreviewDesktopDark() = SyncBoardPreview(dark = true, LayoutMode.Expanded) { BlockSamples() }
