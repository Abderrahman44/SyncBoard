package org.abdat.syncboard.board.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.toImmutableList
import org.abdat.syncboard.board.domain.PenKind
import org.abdat.syncboard.board.domain.ShapeKind
import org.abdat.syncboard.board.domain.StrokeWidth
import org.abdat.syncboard.board.presentation.BoardAction
import org.abdat.syncboard.board.presentation.BoardUiState
import org.abdat.syncboard.board.presentation.ViewOnlyReason
import org.abdat.syncboard.session.domain.SessionRole
import org.abdat.syncboard.board.presentation.MediaKind
import org.abdat.syncboard.board.presentation.Tool
import org.abdat.syncboard.designsystem.adaptive.LayoutMode
import org.abdat.syncboard.designsystem.components.ButtonStyle
import org.abdat.syncboard.designsystem.components.ChipTone
import org.abdat.syncboard.designsystem.components.ColorSwatchRow
import org.abdat.syncboard.designsystem.components.ConnectionChip
import org.abdat.syncboard.designsystem.components.FloatingCluster
import org.abdat.syncboard.designsystem.components.FloatingSurface
import org.abdat.syncboard.designsystem.components.OptionDivider
import org.abdat.syncboard.designsystem.components.OptionLabel
import org.abdat.syncboard.designsystem.components.PeerAvatarStack
import org.abdat.syncboard.designsystem.components.PopupPlacement
import org.abdat.syncboard.designsystem.components.SbButton
import org.abdat.syncboard.designsystem.components.SbIconButton
import org.abdat.syncboard.designsystem.components.StatusChip
import org.abdat.syncboard.designsystem.components.StrokeWidthRow
import org.abdat.syncboard.designsystem.components.ToolButton
import org.abdat.syncboard.designsystem.components.ToolDivider
import org.abdat.syncboard.designsystem.components.ToolOptionsPopover
import org.abdat.syncboard.designsystem.components.ToolPill
import org.abdat.syncboard.designsystem.components.ToolRail
import org.abdat.syncboard.designsystem.components.WarningBanner
import org.abdat.syncboard.designsystem.icons.SbIcons
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme
import org.abdat.syncboard.kernel.InkColor

/**
 * Compact chrome (phones): two top clusters and a bottom ToolPill. Everything fades out while a
 * stroke is drawn and returns after 400 ms idle; faded chrome leaves composition, so the next
 * touch always reaches the canvas.
 */
@Composable
internal fun CompactBoardChrome(
    state: BoardUiState,
    visible: Boolean,
    onAction: (BoardAction) -> Unit,
    onPickMedia: (MediaKind) -> Unit = {},
) {
    val motion = SyncBoardTheme.motion
    val spacing = SyncBoardTheme.spacing
    val enter = fadeIn(tween(motion.duration(motion.standardMillis)))
    val exit = fadeOut(tween(motion.duration(motion.quickMillis)))
    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        AnimatedVisibility(visible, Modifier.align(Alignment.TopStart).padding(spacing.chromeInset), enter, exit) {
            TitleCluster(state, onAction, titleMaxWidth = 150.dp, stacked = true)
        }
        if (state.role != null) {
            AnimatedVisibility(visible, Modifier.align(Alignment.TopEnd).padding(spacing.chromeInset), enter, exit) {
                PeersCluster(state, onAction, maxAvatars = 2, compact = true)
            }
        }
        BoardBanners(state, onAction, Modifier.align(Alignment.TopCenter).padding(top = 72.dp, start = spacing.chromeInset, end = spacing.chromeInset))
        AnimatedVisibility(visible && state.toolbar.canRedo, Modifier.align(Alignment.BottomEnd).padding(end = spacing.lg, bottom = 84.dp), enter, exit) {
            FloatingSurface {
                SbIconButton(SbIcons.Redo, "Redo", { onAction(BoardAction.Redo) }, size = 48.dp)
            }
        }
        AnimatedVisibility(visible, Modifier.align(Alignment.BottomCenter).padding(bottom = spacing.chromeInset, start = spacing.sm, end = spacing.sm), enter, exit) {
            ToolPill {
                ToolButtons(state, LayoutMode.Compact, onAction, onPickMedia)
                ToolDivider(vertical = true)
                ToolButton(SbIcons.Undo, "Undo", selected = false, onClick = { onAction(BoardAction.Undo) }, enabled = state.toolbar.canUndo)
            }
        }
    }
}

/**
 * Expanded chrome (desktop, tablets): a ToolRail docked left, floating top clusters and a
 * zoom control. It stays visible while drawing; only popovers close.
 */
@Composable
internal fun ExpandedBoardChrome(
    state: BoardUiState,
    viewport: ViewportState,
    viewportCenter: () -> Offset,
    onFit: () -> Unit,
    rightInset: Dp,
    onAction: (BoardAction) -> Unit,
    onPickMedia: (MediaKind) -> Unit = {},
) {
    val spacing = SyncBoardTheme.spacing
    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        TitleCluster(state, onAction, titleMaxWidth = 280.dp, modifier = Modifier.align(Alignment.TopStart).padding(spacing.chromeInset))
        if (state.role != null) {
            PeersCluster(state, onAction, Modifier.align(Alignment.TopEnd).padding(spacing.chromeInset))
        }
        BoardBanners(state, onAction, Modifier.align(Alignment.TopCenter).padding(top = 76.dp))
        ToolRail(Modifier.align(Alignment.CenterStart).padding(start = spacing.chromeInset)) {
            ToolButtons(state, LayoutMode.Expanded, onAction, onPickMedia)
            ToolDivider(vertical = false)
            ToolButton(SbIcons.Undo, "Undo", false, { onAction(BoardAction.Undo) }, enabled = state.toolbar.canUndo)
            ToolButton(SbIcons.Redo, "Redo", false, { onAction(BoardAction.Redo) }, enabled = state.toolbar.canRedo)
        }
        ZoomControl(
            viewport,
            viewportCenter,
            onFit,
            onAction,
            Modifier.align(Alignment.BottomEnd).padding(end = spacing.chromeInset + rightInset, bottom = spacing.chromeInset),
        )
    }
}

/** Every tool in the shared order; the active tool with options carries its popover. */
@Composable
private fun ToolButtons(state: BoardUiState, layoutMode: LayoutMode, onAction: (BoardAction) -> Unit, onPickMedia: (MediaKind) -> Unit) {
    val expanded = layoutMode == LayoutMode.Expanded
    Tool.ordered.filter { state.toolbar.isVisible(it, expanded) }.forEach { tool ->
        // A menu tool lights up while its menu is open; it never becomes the active tool.
        val active = if (tool.opensMenu) state.isMediaMenuOpen else state.toolbar.active == tool
        Box {
            ToolButton(
                icon = tool.icon(state.options),
                label = tool.label,
                selected = active,
                onClick = { onAction(BoardAction.SelectTool(tool)) },
                enabled = state.toolbar.isEnabled(tool),
                hasOptions = tool.hasOptions,
                shortcut = tool.shortcut,
                shortcutHint = expanded,
            )
            if (active && (state.isToolOptionsOpen || tool.opensMenu)) {
                ToolOptionsPopover(
                    placement = if (expanded) PopupPlacement.End else PopupPlacement.Above,
                    onDismiss = { onAction(BoardAction.DismissToolOptions) },
                ) {
                    if (tool == Tool.Media) MediaMenu(onAction, onPickMedia) else ToolOptionsContent(tool, state, onAction)
                }
            }
        }
    }
}

@Composable
private fun ToolOptionsContent(tool: Tool, state: BoardUiState, onAction: (BoardAction) -> Unit) {
    val options = state.options
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    when (tool) {
        Tool.Pen -> {
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs), verticalAlignment = Alignment.CenterVertically) {
                SbIconButton(SbIcons.Pen, "Pen", { onAction(BoardAction.SetPenKind(PenKind.Pen)) }, selected = options.penKind == PenKind.Pen)
                SbIconButton(SbIcons.Highlighter, "Highlighter", { onAction(BoardAction.SetPenKind(PenKind.Highlighter)) }, selected = options.penKind == PenKind.Highlighter)
            }
            OptionDivider()
            InkAndWidth(state, onAction)
        }
        Tool.Shapes -> {
            OptionLabel("Shape")
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                ShapeKind.entries.forEach { kind ->
                    SbIconButton(kind.icon, kind.label, { onAction(BoardAction.SetShape(kind)) }, selected = options.shape == kind)
                }
            }
            OptionDivider()
            InkAndWidth(state, onAction)
        }
        Tool.Eraser -> {
            OptionLabel("Eraser size")
            StrokeWidthRow(StrokeWidthPreview, options.eraserWidth.ordinal, { onAction(BoardAction.SetStrokeWidth(StrokeWidth.entries[it])) })
            Text("Erases whole items it touches", style = SyncBoardTheme.typography.bodySmall, color = colors.onSurfaceMuted)
        }
        else -> Unit
    }
}

/** "Image" and "Sound"; each closes the menu and opens the platform's own picker. */
@Composable
private fun MediaMenu(onAction: (BoardAction) -> Unit, onPickMedia: (MediaKind) -> Unit) {
    OptionLabel("Insert")
    Row(horizontalArrangement = Arrangement.spacedBy(SyncBoardTheme.spacing.inlineGap)) {
        SbButton("Image", { onAction(BoardAction.DismissToolOptions); onPickMedia(MediaKind.Image) }, icon = SbIcons.Image)
        SbButton("Sound", { onAction(BoardAction.DismissToolOptions); onPickMedia(MediaKind.Sound) }, icon = SbIcons.MusicNote)
    }
}

@Composable
private fun InkAndWidth(state: BoardUiState, onAction: (BoardAction) -> Unit) {
    val colors = SyncBoardTheme.colors
    OptionLabel("Color")
    ColorSwatchRow(colors.inkSwatches(), InkLabels, state.options.ink.ordinal, { onAction(BoardAction.SetInk(InkColor.entries[it])) })
    OptionLabel("Width")
    StrokeWidthRow(StrokeWidthPreview, state.options.width.ordinal, { onAction(BoardAction.SetStrokeWidth(StrokeWidth.entries[it])) })
}

/** Back, title and connection chip. [stacked] puts the chip under the title to save width on phones. */
@Composable
private fun TitleCluster(
    state: BoardUiState,
    onAction: (BoardAction) -> Unit,
    titleMaxWidth: Dp,
    modifier: Modifier = Modifier,
    stacked: Boolean = false,
) {
    val spacing = SyncBoardTheme.spacing
    val chip = connectionChipState(state.connection, state.role, state.canEdit, state.viewOnlyReason)
    val title = @Composable {
        Text(
            state.title,
            style = SyncBoardTheme.typography.label.copy(fontSize = SyncBoardTheme.typography.body.fontSize),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = titleMaxWidth),
        )
    }
    FloatingCluster(modifier) {
        SbIconButton(SbIcons.Back, "Leave board", { onAction(BoardAction.RequestLeave) })
        if (stacked) {
            Column(Modifier.padding(end = spacing.sm), verticalArrangement = Arrangement.spacedBy(spacing.xxs)) {
                title()
                ConnectionChip(chip, small = true)
            }
        } else {
            Box(Modifier.padding(horizontal = spacing.xs)) { title() }
            ConnectionChip(chip, Modifier.padding(end = spacing.xs))
        }
    }
}

/** Peer avatars open the participants list; on phones the stack itself is the only control. */
@Composable
private fun PeersCluster(
    state: BoardUiState,
    onAction: (BoardAction) -> Unit,
    modifier: Modifier = Modifier,
    maxAvatars: Int = 3,
    compact: Boolean = false,
) {
    val colors = SyncBoardTheme.colors
    val avatars = state.peers.filterNot { it.isLocal }.map { it.avatar(colors) }.toImmutableList()
    val open = { onAction(BoardAction.OpenParticipants) }
    FloatingCluster(modifier) {
        PeerAvatarStack(avatars, max = maxAvatars, onClick = open)
        if (state.isHost) {
            SbIconButton(
                SbIcons.Broadcast,
                "Follow me",
                { onAction(BoardAction.SetSpotlight(!state.spotlightOn)) },
                selected = state.spotlightOn,
            )
        }
        when {
            compact -> Unit
            state.isHost -> SbButton("Invite", open, icon = SbIcons.UserAdd, style = ButtonStyle.Primary)
            else -> SbIconButton(SbIcons.Users, "Participants", open)
        }
    }
}

/**
 * Quiet status, loud problems: the banner appears only after 2 s offline (app-screens spec). Once
 * the host is gone for good, it offers the student a copy instead (participant-copy spec).
 * When Follow me is on, a student sees "Following host" or the "Follow host" chip (live-canvas spec).
 */
@Composable
private fun BoardBanners(state: BoardUiState, onAction: (BoardAction) -> Unit, modifier: Modifier = Modifier) {
    val spacing = SyncBoardTheme.spacing
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
        if (state.isDetachedFromHost) {
            FloatingSurface {
                StatusChip(
                    "Follow host",
                    ChipTone.Primary,
                    Modifier.clickable(role = Role.Button, onClickLabel = "Follow host") { onAction(BoardAction.RejoinSpotlight) },
                    icon = SbIcons.Visibility,
                )
            }
        } else if (state.isFollowingHost) {
            FloatingSurface {
                StatusChip("Following host", ChipTone.Info, icon = SbIcons.Visibility)
            }
        }
        if (state.viewOnlyReason == ViewOnlyReason.SessionEnded && state.role == SessionRole.Student) {
            WarningBanner(
                "Session ended — the board stays here, view only",
                SbIcons.Info,
                Modifier.widthIn(max = 520.dp),
            ) {
                SbButton("Save a copy", { onAction(BoardAction.SaveCopy) }, style = ButtonStyle.Secondary)
            }
        } else if (state.showOfflineBanner) {
            WarningBanner(
                "Offline — your edits are saved and will sync when reconnected",
                SbIcons.WifiOff,
                Modifier.widthIn(max = 520.dp),
            )
        }
    }
}

@Composable
private fun ZoomControl(
    viewport: ViewportState,
    center: () -> Offset,
    onFit: () -> Unit,
    onAction: (BoardAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    FloatingCluster(modifier) {
        SbIconButton(SbIcons.Remove, "Zoom out", { viewport.zoomBy(0.8f, center()); onAction(BoardAction.ViewportMovedByUser) }, size = 36.dp)
        Text(
            "${viewport.zoomPercent}%",
            style = SyncBoardTheme.typography.label,
            modifier = Modifier.widthIn(min = 44.dp).padding(horizontal = SyncBoardTheme.spacing.xxs),
            textAlign = TextAlign.Center,
        )
        SbIconButton(SbIcons.Add, "Zoom in", { viewport.zoomBy(1.25f, center()); onAction(BoardAction.ViewportMovedByUser) }, size = 36.dp)
        SbIconButton(SbIcons.Fit, "Fit board", { onFit(); onAction(BoardAction.ViewportMovedByUser) }, size = 36.dp)
    }
}
