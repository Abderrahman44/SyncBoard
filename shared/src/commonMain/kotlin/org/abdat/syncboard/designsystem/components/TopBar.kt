package org.abdat.syncboard.designsystem.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import org.abdat.syncboard.designsystem.adaptive.LayoutMode
import org.abdat.syncboard.designsystem.icons.SbIcons
import org.abdat.syncboard.designsystem.preview.PreviewDims
import org.abdat.syncboard.designsystem.preview.SyncBoardPreview
import org.abdat.syncboard.designsystem.theme.BlockShadow
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme
import org.abdat.syncboard.designsystem.theme.block

/** The square back block that opens every screen's top bar. */
@Composable
fun BackBlock(onClick: () -> Unit, modifier: Modifier = Modifier) {
    SbIconButton(SbIcons.Back, "Back", onClick, modifier, style = ButtonStyle.Secondary)
}

/**
 * A back block, a title block (title, then an optional [subtitle] or [status] chip) and an
 * [actions] slot. Without [onBack] there is no back block (a root screen).
 */
@Composable
fun SbTopBar(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    subtitle: String? = null,
    status: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    Row(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(spacing.blockGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) BackBlock(onBack)
        Row(
            Modifier
                .weight(1f)
                .heightIn(min = 44.dp + BlockShadow)
                .block(SyncBoardTheme.shapes.md, fill = colors.surface)
                .padding(horizontal = spacing.md, vertical = spacing.xs),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f, fill = false)) {
                Text(title, style = SyncBoardTheme.typography.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (subtitle != null) {
                    Text(subtitle, style = SyncBoardTheme.typography.caption, color = colors.onSurfaceMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            status?.invoke()
        }
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.blockGap), verticalAlignment = Alignment.CenterVertically, content = actions)
    }
}

@Composable
internal fun TopBarPreviewContent() {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(SyncBoardTheme.spacing.sectionGap)) {
        SbTopBar("Kinematics lab", onBack = {}, status = { StatusChip("Live 4", ChipTone.Live, dot = true, small = true) }) {
            SbIconButton(SbIcons.Users, "People", {}, style = ButtonStyle.Secondary)
        }
        SbTopBar("Settings", onBack = {}, subtitle = "This device")
        SbTopBar("SyncBoard") {
            SbIconButton(SbIcons.More, "More options", {}, style = ButtonStyle.Secondary)
        }
    }
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH)
@Composable
private fun TopBarPreviewMobileLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) { TopBarPreviewContent() }

@Preview(widthDp = PreviewDims.MOBILE_WIDTH)
@Composable
private fun TopBarPreviewMobileDark() = SyncBoardPreview(dark = true, LayoutMode.Compact) { TopBarPreviewContent() }

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH)
@Composable
private fun TopBarPreviewDesktopLight() = SyncBoardPreview(dark = false, LayoutMode.Expanded) { TopBarPreviewContent() }

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH)
@Composable
private fun TopBarPreviewDesktopDark() = SyncBoardPreview(dark = true, LayoutMode.Expanded) { TopBarPreviewContent() }
