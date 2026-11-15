package org.abdat.syncboard.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.material3.Text
import androidx.compose.ui.unit.dp
import org.abdat.syncboard.designsystem.adaptive.LayoutMode
import org.abdat.syncboard.designsystem.adaptive.LocalPointerKind
import org.abdat.syncboard.designsystem.adaptive.PointerKind
import org.abdat.syncboard.designsystem.icons.SbIcon
import org.abdat.syncboard.designsystem.icons.SbIcons
import org.abdat.syncboard.designsystem.preview.PreviewDims
import org.abdat.syncboard.designsystem.preview.SyncBoardPreview
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme
import org.abdat.syncboard.designsystem.theme.block
import org.jetbrains.compose.resources.DrawableResource

/** The dock's corner radius, from the spec. It is not a shape token. */
private val DockRadius = 22.dp

private val LocalDockVertical = compositionLocalOf { false }

/**
 * The black tool dock with a violet shadow: horizontal at the bottom on Compact, vertical on the
 * edge on Expanded. [content] is a list of [DockButton]s; [onInsert] adds the violet "+" slot that
 * opens Insert. Seven buttons plus "+" fit in 360dp (the buttons share the width).
 */
@Composable
fun ToolDock(
    vertical: Boolean,
    modifier: Modifier = Modifier,
    onInsert: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val colors = SyncBoardTheme.colors
    val surface = modifier
        .block(RoundedCornerShape(DockRadius), fill = colors.inverseSurface, shadowColor = colors.primary)
        .padding(7.dp)
    CompositionLocalProvider(LocalDockVertical provides vertical) {
        if (vertical) {
            Column(surface, verticalArrangement = Arrangement.spacedBy(2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                content()
                if (onInsert != null) InsertSlot(onInsert)
            }
        } else {
            Row(surface.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                content()
                if (onInsert != null) InsertSlot(onInsert)
            }
        }
    }
}

@Composable
private fun InsertSlot(onInsert: () -> Unit) {
    DockButton(SbIcons.Add, "Insert", active = false, onClick = onInsert, plus = true)
}

/**
 * One tool: 38×42dp drawn, the active one on a sun fill and the rest in [SyncBoardColors.onInverseMuted].
 * The touch target is 48dp along the dock's cross axis. On pointer devices a tooltip shows the
 * label and [shortcut]; every button has a content description.
 */
@Composable
fun DockButton(
    icon: DrawableResource,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shortcut: Char? = null,
    hasOptions: Boolean = false,
    enabled: Boolean = true,
    plus: Boolean = false,
) {
    val colors = SyncBoardTheme.colors
    val vertical = LocalDockVertical.current
    val pointer = LocalPointerKind.current.current == PointerKind.Mouse
    val fill = when {
        plus -> colors.primary
        active -> colors.accentGame
        else -> androidx.compose.ui.graphics.Color.Transparent
    }
    val tint = when {
        plus -> colors.onPrimary
        active -> colors.onAccent
        enabled -> colors.onInverseMuted
        else -> colors.onDisabled
    }
    HoverTooltip(label, shortcut, if (vertical) PopupPlacement.End else PopupPlacement.Above, enabled = pointer, modifier = modifier) {
        // The target is 48dp across the dock; the drawn button is centered inside it.
        Box(
            Modifier
                .then(if (vertical) Modifier.size(width = 48.dp, height = 42.dp) else Modifier.size(width = 38.dp, height = 48.dp))
                .clickable(remember { MutableInteractionSource() }, indication = null, enabled = enabled, role = Role.Tab, onClick = onClick)
                .semantics { contentDescription = label; selected = active }
                .alpha(if (enabled) 1f else 0.7f),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .size(width = 38.dp, height = 42.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(fill)
                    .drawBehind {
                        if (hasOptions) {
                            val s = 6.dp.toPx()
                            val inset = 5.dp.toPx()
                            val path = Path().apply {
                                moveTo(size.width - inset, size.height - inset - s)
                                lineTo(size.width - inset, size.height - inset)
                                lineTo(size.width - inset - s, size.height - inset)
                                close()
                            }
                            drawPath(path, tint.copy(alpha = 0.7f))
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                SbIcon(icon, contentDescription = null, tint = tint)
            }
        }
    }
}

/**
 * The one-line dock a view-only student sees instead of the tools (board-chrome spec): the same
 * black block, a [message] that says why, and an optional [action] (the sun Laser button).
 */
@Composable
fun ToolDockMessage(
    message: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    val colors = SyncBoardTheme.colors
    Row(
        modifier
            .fillMaxWidth()
            .block(RoundedCornerShape(DockRadius), fill = colors.inverseSurface, shadowColor = colors.primary)
            .heightIn(min = 62.dp)
            .padding(start = 20.dp, end = 7.dp, top = 7.dp, bottom = 7.dp)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SyncBoardTheme.spacing.inlineGap),
    ) {
        Text(message, style = SyncBoardTheme.typography.body, color = colors.onInverseSurface, modifier = Modifier.weight(1f), maxLines = 2)
        action?.invoke()
    }
}

@Composable
internal fun ToolDockPreviewContent() {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(SyncBoardTheme.spacing.sectionGap)) {
        ToolDock(vertical = false, onInsert = {}) {
            DockButton(SbIcons.Select, "Select", false, {}, shortcut = 'V')
            DockButton(SbIcons.Hand, "Pan", false, {}, shortcut = 'H')
            DockButton(SbIcons.Pen, "Pen", true, {}, shortcut = 'P', hasOptions = true)
            DockButton(SbIcons.Highlighter, "Highlighter", false, {}, hasOptions = true)
            DockButton(SbIcons.Shapes, "Shapes", false, {}, hasOptions = true)
            DockButton(SbIcons.Eraser, "Eraser", false, {}, shortcut = 'E')
            DockButton(SbIcons.Undo, "Undo", false, {}, enabled = false)
        }
        ToolDock(vertical = true, onInsert = {}) {
            DockButton(SbIcons.Select, "Select", false, {}, shortcut = 'V')
            DockButton(SbIcons.Pen, "Pen", true, {}, shortcut = 'P', hasOptions = true)
            DockButton(SbIcons.Eraser, "Eraser", false, {}, shortcut = 'E')
        }
        ToolDockMessage("Ms. Haddad turned drawing off") {
            SbButton("Laser", {}, style = ButtonStyle.Game, icon = SbIcons.Laser)
        }
        ToolDockMessage("Session ended")
    }
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH)
@Composable
private fun ToolDockPreviewMobileLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) { ToolDockPreviewContent() }

@Preview(widthDp = PreviewDims.MOBILE_WIDTH)
@Composable
private fun ToolDockPreviewMobileDark() = SyncBoardPreview(dark = true, LayoutMode.Compact) { ToolDockPreviewContent() }

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH)
@Composable
private fun ToolDockPreviewDesktopLight() = SyncBoardPreview(dark = false, LayoutMode.Expanded) { ToolDockPreviewContent() }

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH)
@Composable
private fun ToolDockPreviewDesktopDark() = SyncBoardPreview(dark = true, LayoutMode.Expanded) { ToolDockPreviewContent() }
