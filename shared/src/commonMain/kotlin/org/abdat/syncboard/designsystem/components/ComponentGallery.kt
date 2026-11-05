package org.abdat.syncboard.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.persistentListOf
import org.abdat.syncboard.designsystem.adaptive.LayoutMode
import org.abdat.syncboard.designsystem.adaptive.LocalLayoutMode
import org.abdat.syncboard.designsystem.adaptive.LocalPointerKind
import org.abdat.syncboard.designsystem.adaptive.PointerKind
import org.abdat.syncboard.designsystem.adaptive.PointerKindState
import org.abdat.syncboard.designsystem.icons.SbIcons
import org.abdat.syncboard.designsystem.preview.PreviewDims
import org.abdat.syncboard.designsystem.preview.SyncBoardPreview
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme

/**
 * Every design-system component in one scrollable page, rendered in the four previews below
 * (light/dark × Compact/Expanded) and by the JVM screenshot test.
 */
@Composable
fun ComponentGallery(modifier: Modifier = Modifier) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    val expanded = LocalLayoutMode.current == LayoutMode.Expanded
    Column(
        modifier.background(colors.chrome).verticalScroll(rememberScrollState()).padding(spacing.screenHorizontal),
        verticalArrangement = Arrangement.spacedBy(spacing.sectionGap),
    ) {
        Section("Block · rest, raised, pressed, dialog") {
            BlockSamples()
        }
        Section("ToolButton · ToolPill · ToolRail") {
            ToolPill {
                ToolButton(SbIcons.Select, "Select", false, {})
                ToolButton(SbIcons.Pen, "Pen", true, {}, hasOptions = true)
                ToolButton(SbIcons.Shapes, "Shapes", false, {}, hasOptions = true)
                ToolButton(SbIcons.Formula, "Formula", false, {})
                ToolButton(SbIcons.Eraser, "Eraser", false, {}, enabled = false)
                ToolDivider(vertical = true)
                ToolButton(SbIcons.Undo, "Undo", false, {})
            }
            ToolRail {
                ToolButton(SbIcons.Select, "Select", false, {}, shortcut = 'V', shortcutHint = expanded)
                ToolButton(SbIcons.Hand, "Pan", false, {}, shortcut = 'H', shortcutHint = expanded)
                ToolButton(SbIcons.Pen, "Pen", true, {}, hasOptions = true, shortcut = 'P', shortcutHint = expanded)
                ToolDivider(vertical = false)
                ToolButton(SbIcons.Redo, "Redo", false, {})
            }
        }
        Section("ConnectionChip · StatusChip") {
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.inlineGap)) {
                ConnectionChip(ConnectionChipState.Live(4))
                ConnectionChip(ConnectionChipState.Hosting(12))
                ConnectionChip(ConnectionChipState.Reconnecting)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.inlineGap)) {
                ConnectionChip(ConnectionChipState.Offline)
                ConnectionChip(ConnectionChipState.ViewOnly())
                ConnectionChip(ConnectionChipState.LocalOnly)
            }
        }
        Section("FloatingCluster · PeerAvatarStack") {
            FloatingCluster {
                SbIconButton(SbIcons.Back, "Back", {})
                Text("Kinematics lab", style = SyncBoardTheme.typography.label)
                ConnectionChip(ConnectionChipState.Live(4))
            }
            FloatingCluster {
                PeerAvatarStack(
                    persistentListOf(
                        AvatarData("a", "AH", colors.presence(0)), AvatarData("b", "SB", colors.presence(1)),
                        AvatarData("c", "YK", colors.presence(2)), AvatarData("d", "LI", colors.presence(3)),
                    ),
                )
                SbIconButton(SbIcons.Users, "Participants", {})
            }
        }
        Section("Tool options") {
            FloatingSurface {
                Column(Modifier.padding(spacing.md), verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                    OptionLabel("Color")
                    ColorSwatchRow(
                        persistentListOf(colors.ink.black, colors.ink.red, colors.ink.blue, colors.ink.green, colors.ink.purple, colors.ink.amber),
                        persistentListOf("Black", "Red", "Blue", "Green", "Purple", "Amber"),
                        selectedIndex = 0, onSelect = {},
                    )
                    OptionLabel("Width")
                    StrokeWidthRow(persistentListOf(1.5.dp, 3.dp, 5.dp, 7.dp, 10.dp), selectedIndex = 1, onSelect = {})
                }
            }
        }
        Section("SelectionGizmo · ContextActionBar") {
            Box(Modifier.fillMaxWidth().height(200.dp).background(colors.canvas)) {
                val rect = remember { Rect(120f, 110f, 300f, 260f) }
                SelectionGizmo({ rect }, LocalPointerKind.current.current, enabled = true, onMove = {}, onScale = { _, _ -> }, onTransformEnd = {})
                ContextActionBar({ rect }, safeTop = 0f) {
                    SbIconButton(SbIcons.Palette, "Color", {}, size = 36.dp)
                    BarSeparator()
                    SbIconButton(SbIcons.Copy, "Duplicate", {}, size = 36.dp)
                    SbIconButton(SbIcons.Delete, "Delete", {}, size = 36.dp, tint = colors.error)
                }
            }
        }
        Section("Buttons · every style, three sizes, disabled, loading") {
            ButtonsPreviewContent()
            SbIconButton(SbIcons.Add, "Add", {}, style = ButtonStyle.Primary)
        }
        Section("Tiles · incl. the French label") {
            TilesPreviewContent()
        }
        Section("SessionCard · BoardCard") {
            val avatar = { key: String, label: String, slot: Int -> AvatarData(key, label, colors.presence(slot)) }
            SessionCard("Physics 2B — Mr. Haddad", "Galaxy Tab S9 · 12 people", avatar("p", "GT", 1), SessionCardStatus.Idle, {})
            SessionCard("Calculus study group", "Sara's Pixel 8 · 4 people", avatar("c", "SP", 3), SessionCardStatus.Locked, {})
            SessionCard("Biology review", "Nora's iPad · 2 people", avatar("b", "NI", 2), SessionCardStatus.Joining, {})
            SessionCard("Chemistry lab", "Rami's laptop · 6 people", avatar("r", "RL", 5), SessionCardStatus.Failed, {})
            SessionCard("Old protocol", "Sam's phone · 3 people", avatar("o", "SP", 4), SessionCardStatus.Incompatible, {}, note = "Needs a newer SyncBoard")
            BoardCard("Kinematics lab", "Edited yesterday", live = true, onClick = {}, modifier = Modifier.width(200.dp)) {}
        }
        Section("SbTopBar · BackBlock") {
            TopBarPreviewContent()
        }
        Section("Fields · switch · stepper · segmented tabs (a filter, not navigation)") {
            SegmentedTabs(persistentListOf("Nearby · 3", "My boards · 5"), "Nearby · 3", {}, { it }, Modifier.fillMaxWidth(), fill = true)
            SbTextField("Physics 2B", {}, label = "Session name")
            SbTextField("x^2 + 1", {}, mono = true, label = "Equation")
            SbTextField("x^^2", {}, mono = true, label = "Equation", error = "Unexpected “^” at position 3")
            SwitchRow("Students can draw", "You can change this per student later", checked = true, onCheckedChange = {})
            SwitchRow("View only", null, checked = false, onCheckedChange = {})
            SbSwitch(checked = true, onCheckedChange = null, enabled = false)
            SbStepper(value = 3, onValueChange = {}, range = 1..5, label = "Rounds")
        }
        Section("StatusChip · every tone") {
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.inlineGap)) {
                StatusChip("Live 4", ChipTone.Live, dot = true)
                StatusChip("PIN 4821", ChipTone.Pin)
                StatusChip("Round 2 / 3", ChipTone.Dark)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.inlineGap)) {
                StatusChip("Neutral", ChipTone.Neutral)
                StatusChip("Primary", ChipTone.Primary)
                StatusChip("Success", ChipTone.Success, dot = true)
                StatusChip("Warning", ChipTone.Warning, dot = true)
                StatusChip("Error", ChipTone.Error, dot = true)
                StatusChip("Info", ChipTone.Info)
            }
        }
        Section("Avatars") {
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.md), verticalAlignment = Alignment.CenterVertically) {
                Avatar("AH", colors.presence(0), size = 44.dp)
                Avatar("ML", colors.presence(1), size = 32.dp)
                Avatar("1", colors.presence(2), size = 44.dp, round = true)
                Avatar("SB", colors.presence(3), size = 24.dp)
            }
        }
        Section("SbToast · SbBanner · ConfirmDialog · SbBottomSheet") {
            FeedbackPreviewContent()
            SheetSample()
        }
        Section("EmptyState") {
            EmptyState(SbIcons.Wifi, "No sessions on this Wi-Fi yet", "Make sure both devices are on the same network.") {
                SbButton("Host a session", {}, style = ButtonStyle.Tonal)
            }
        }
        Section("ToolDock · horizontal and vertical") {
            ToolDockPreviewContent()
        }
        Section("PinKeypad · Podium · AnswerBlock") {
            GamePreviewContent()
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    val spacing = SyncBoardTheme.spacing
    Column(verticalArrangement = Arrangement.spacedBy(spacing.itemGap), horizontalAlignment = Alignment.Start) {
        Text(title, style = SyncBoardTheme.typography.titleSmall)
        content()
    }
}

/** Forces a layout mode and theme, for previews and screenshot tests. Delegated to preview helper. */
@Composable
fun SyncBoardPreview(dark: Boolean, layoutMode: LayoutMode, content: @Composable () -> Unit) =
    org.abdat.syncboard.designsystem.preview.SyncBoardPreview(dark = dark, layoutMode = layoutMode, content = content)

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.GALLERY_HEIGHT)
@Composable
private fun ComponentsLightCompact() = SyncBoardPreview(dark = false, LayoutMode.Compact) { ComponentGallery() }

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.GALLERY_HEIGHT)
@Composable
private fun ComponentsDarkCompact() = SyncBoardPreview(dark = true, LayoutMode.Compact) { ComponentGallery() }

@Preview(widthDp = PreviewDims.DESKTOP_DIALOG_WIDTH, heightDp = PreviewDims.GALLERY_HEIGHT)
@Composable
private fun ComponentsLightExpanded() = SyncBoardPreview(dark = false, LayoutMode.Expanded) { ComponentGallery() }

@Preview(widthDp = PreviewDims.DESKTOP_DIALOG_WIDTH, heightDp = PreviewDims.GALLERY_HEIGHT)
@Composable
private fun ComponentsDarkExpanded() = SyncBoardPreview(dark = true, LayoutMode.Expanded) { ComponentGallery() }

@Preview
@Composable
private fun AvatarPreview() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    Box(Modifier.padding(8.dp).size(48.dp)) { Avatar("AH", SyncBoardTheme.colors.presence(0)) }
}
