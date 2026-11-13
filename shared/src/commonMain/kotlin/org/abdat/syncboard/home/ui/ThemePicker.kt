package org.abdat.syncboard.home.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.window.Dialog
import kotlinx.collections.immutable.toImmutableList
import org.abdat.syncboard.designsystem.adaptive.LayoutMode
import org.abdat.syncboard.designsystem.components.PaletteSwatch
import org.abdat.syncboard.designsystem.components.SbBottomSheet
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
 * The theme picker (theme-palettes spec, add-theme-palettes D7): mode, light palette and dark palette.
 * A bottom sheet on phones, a dialog on wide screens, like the Host sheet. Every tap applies right
 * away, so the app (and this picker) restyles while it stays open. Back, a tap outside or Escape closes it.
 */
@Composable
internal fun ThemePicker(choice: ThemeChoice, onChange: (ThemeChoice) -> Unit, onDismiss: () -> Unit, layoutMode: LayoutMode) {
    when (layoutMode) {
        LayoutMode.Compact -> SbBottomSheet(onDismiss) {
            ThemePickerContent(
                choice,
                onChange,
                Modifier
                    .padding(horizontal = SyncBoardTheme.spacing.sheetHorizontal)
                    .padding(bottom = SyncBoardTheme.spacing.lg)
                    .navigationBarsPadding(),
            )
        }
        LayoutMode.Expanded -> Dialog(onDismissRequest = onDismiss) {
            LibraryDialogFrame("Theme", onClose = onDismiss) { ThemePickerContent(choice, onChange, showTitle = false) }
        }
    }
}

@Composable
internal fun ThemePickerContent(
    choice: ThemeChoice,
    onChange: (ThemeChoice) -> Unit,
    modifier: Modifier = Modifier,
    showTitle: Boolean = true,
) {
    val spacing = SyncBoardTheme.spacing
    Column(modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(spacing.sectionGap)) {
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

/** "dark, Midnight": the resolved theme and the palette it shows, for the theme block's description. */
internal fun activeThemeLabel(choice: ThemeChoice, systemDark: Boolean): String {
    val dark = when (choice.mode) {
        ThemeMode.System -> systemDark
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
    return if (dark) "dark, ${choice.dark.name}" else "light, ${choice.light.name}"
}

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

@Preview(widthDp = PreviewDims.DESKTOP_DIALOG_WIDTH)
@Composable
private fun ThemePickerPreviewDesktopLight() = SyncBoardPreview(dark = false, LayoutMode.Expanded) {
    LibraryDialogFrame("Theme", onClose = {}) { ThemePickerContent(ThemeChoice(light = LightPalette.Ocean), {}, showTitle = false) }
}

@Preview(widthDp = PreviewDims.DESKTOP_DIALOG_WIDTH)
@Composable
private fun ThemePickerPreviewDesktopDark() = SyncBoardPreview(dark = true, LayoutMode.Expanded) {
    LibraryDialogFrame("Theme", onClose = {}) {
        ThemePickerContent(ThemeChoice(mode = ThemeMode.Dark, dark = DarkPalette.Chalkboard), {}, showTitle = false)
    }
}
