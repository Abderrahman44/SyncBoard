package org.abdat.syncboard.home.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import kotlinx.collections.immutable.toImmutableList
import org.abdat.syncboard.designsystem.adaptive.LayoutMode
import org.abdat.syncboard.designsystem.components.PaletteSwatch
import org.abdat.syncboard.designsystem.components.SegmentedTabs
import org.abdat.syncboard.designsystem.preview.PreviewDims
import org.abdat.syncboard.designsystem.preview.SyncBoardPreview
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme
import org.abdat.syncboard.designsystem.theme.colors
import org.abdat.syncboard.kernel.DarkPalette
import org.abdat.syncboard.kernel.LightPalette
import org.abdat.syncboard.kernel.ThemeChoice
import org.abdat.syncboard.kernel.ThemeMode

/**
 * The theme picker groups (theme-palettes spec): mode, light palette and dark palette, shown inline
 * in Settings › Appearance (add-settings-screen D6). Every tap applies right away, so the app
 * restyles while Settings stays open. It does not scroll by itself; Settings scrolls as a whole.
 */
@Composable
internal fun ThemePickerContent(
    choice: ThemeChoice,
    onChange: (ThemeChoice) -> Unit,
    modifier: Modifier = Modifier,
    showTitle: Boolean = true,
) {
    val spacing = SyncBoardTheme.spacing
    Column(modifier, verticalArrangement = Arrangement.spacedBy(spacing.sectionGap)) {
        if (showTitle) Text("Theme", style = SyncBoardTheme.typography.title, modifier = Modifier.semantics { heading() })
        PickerGroup("Mode") {
            SegmentedTabs(
                ThemeMode.entries.toImmutableList(),
                choice.mode,
                { onChange(choice.copy(mode = it)) },
                { it.name },
                Modifier.fillMaxWidth(),
                fill = true,
            )
        }
        PickerGroup(LightGroup) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(spacing.blockGap), verticalArrangement = Arrangement.spacedBy(spacing.blockGap)) {
                LightPalette.entries.forEach { palette ->
                    PaletteSwatch(palette.colors, palette.name, LightGroup, palette == choice.light, { onChange(choice.copy(light = palette)) })
                }
            }
        }
        PickerGroup(DarkGroup) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(spacing.blockGap), verticalArrangement = Arrangement.spacedBy(spacing.blockGap)) {
                DarkPalette.entries.forEach { palette ->
                    PaletteSwatch(palette.colors, palette.name, DarkGroup, palette == choice.dark, { onChange(choice.copy(dark = palette)) })
                }
            }
        }
    }
}

@Composable
private fun PickerGroup(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(SyncBoardTheme.spacing.itemGap)) {
        Text(
            title,
            style = SyncBoardTheme.typography.titleSmall,
            color = SyncBoardTheme.colors.onSurfaceMuted,
            modifier = Modifier.semantics { heading() },
        )
        content()
    }
}

private const val LightGroup = "Light theme"
private const val DarkGroup = "Dark theme"

@Preview(widthDp = PreviewDims.MOBILE_WIDTH)
@Composable
private fun ThemePickerPreviewMobileLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    ThemePickerContent(ThemeChoice(), {}, Modifier.padding(SyncBoardTheme.spacing.lg))
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH)
@Composable
private fun ThemePickerPreviewMobileDark() = SyncBoardPreview(dark = true, LayoutMode.Compact) {
    ThemePickerContent(ThemeChoice(mode = ThemeMode.Dark), {}, Modifier.padding(SyncBoardTheme.spacing.lg))
}
