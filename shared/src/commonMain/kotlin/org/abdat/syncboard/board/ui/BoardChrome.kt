package org.abdat.syncboard.board.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.abdat.syncboard.board.domain.PenKind
import org.abdat.syncboard.board.domain.ShapeKind
import org.abdat.syncboard.board.domain.StrokeWidth
import org.abdat.syncboard.board.presentation.BoardAction
import org.abdat.syncboard.board.presentation.BoardUiState
import org.abdat.syncboard.board.presentation.DockSlot
import org.abdat.syncboard.board.presentation.InsertKind
import org.abdat.syncboard.board.presentation.Tool
import org.abdat.syncboard.board.presentation.ViewOnlyReason
import org.abdat.syncboard.board.presentation.dockSlotsOf
import org.abdat.syncboard.board.presentation.dockSwatchesOf
import org.abdat.syncboard.designsystem.components.ButtonStyle
import org.abdat.syncboard.designsystem.components.ChipTone
import org.abdat.syncboard.designsystem.components.ColorSwatchRow
import org.abdat.syncboard.designsystem.components.ConnectionChipState
import org.abdat.syncboard.designsystem.components.DockButton
import org.abdat.syncboard.designsystem.components.OptionDivider
import org.abdat.syncboard.designsystem.components.OptionLabel
import org.abdat.syncboard.designsystem.components.PopupPlacement
import org.abdat.syncboard.designsystem.components.SbBanner
import org.abdat.syncboard.designsystem.components.SbButton
import org.abdat.syncboard.designsystem.components.SbIconButton
import org.abdat.syncboard.designsystem.components.StatusChip
import org.abdat.syncboard.designsystem.components.StrokeWidthRow
import org.abdat.syncboard.designsystem.components.ToolDock
import org.abdat.syncboard.designsystem.components.ToolDockMessage
import org.abdat.syncboard.designsystem.components.ToolOptionsPopover
import org.abdat.syncboard.designsystem.components.blockPointerInput
import org.abdat.syncboard.designsystem.icons.SbIcons
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme
import org.abdat.syncboard.designsystem.theme.block
import org.abdat.syncboard.kernel.InkColor
import org.abdat.syncboard.session.domain.SessionRole

/*
 * The Blocks board chrome (board-chrome spec, screens 09–16): a top bar of three blocks, the people
 * chips, one ToolDock (horizontal on phones, vertical on desktop), the floating colors and, for a
 * view-only student, the one-line message dock. Every block draws with Modifier.block (one
 * drawBehind, no blur) and sits beside the canvas, never inside its layer.
 */

/**
 * Compact chrome (phones). Everything but the banners fades out while a stroke is drawn and
 * returns after 400 ms idle; faded chrome leaves composition, so the next touch reaches the canvas.
 */
@Composable
internal fun CompactBoardChrome(
    state: BoardUiState,
    visible: Boolean,
    onAction: (BoardAction) -> Unit,
) {
    val motion = SyncBoardTheme.motion
    val spacing = SyncBoardTheme.spacing
    val enter = fadeIn(tween(motion.duration(motion.standardMillis)))
    val exit = fadeOut(tween(motion.duration(motion.quickMillis)))
    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(spacing.chromeInset)) {
        Column(Modifier.align(Alignment.TopCenter).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            AnimatedVisibility(visible, enter = enter, exit = exit) {
                Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                    BoardTopBar(state, onAction)
                    PeopleChips(state, onAction, maxChips = 2)
                }
            }
            BoardBanners(state, onAction)
        }
        AnimatedVisibility(visible, Modifier.align(Alignment.BottomCenter).fillMaxWidth(), enter, exit) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(spacing.md)) {
                if (state.viewOnlyReason == null) {
                    Box(Modifier.fillMaxWidth()) {
                        if (showsSwatches(state)) DockSwatches(state, onAction, vertical = false, modifier = Modifier.align(Alignment.Center))
                        if (state.toolbar.canRedo) {
                            SbIconButton(
                                SbIcons.Redo, "Redo", { onAction(BoardAction.Redo) },
                                Modifier.align(Alignment.CenterEnd), style = ButtonStyle.Secondary,
                            )
                        }
                    }
                }
                BoardDock(state, expanded = false, onAction = onAction)
            }
        }
    }
}

/**
 * Expanded chrome (desktop, tablets): the top bar, a vertical dock on the left edge with its color
 * column, Undo and Redo at the bottom-left and the zoom control at the bottom-right. It stays
 * visible while drawing; only popovers close.
 */
@Composable
internal fun ExpandedBoardChrome(
    state: BoardUiState,
    viewport: ViewportState,
    viewportCenter: () -> Offset,
    onFit: () -> Unit,
    rightInset: Dp,
    onAction: (BoardAction) -> Unit,
    onInsert: InsertHandler,
) {
    val spacing = SyncBoardTheme.spacing
    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(spacing.chromeInset)) {
        Column(Modifier.align(Alignment.TopStart).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            BoardTopBar(state, onAction, titleMaxWidth = 480.dp)
            PeopleChips(state, onAction, maxChips = 3)
            BoardBanners(state, onAction, Modifier.align(Alignment.CenterHorizontally))
        }
        if (state.viewOnlyReason == null) {
            Row(Modifier.align(Alignment.CenterStart), horizontalArrangement = Arrangement.spacedBy(spacing.blockGap), verticalAlignment = Alignment.CenterVertically) {
                BoardDock(state, expanded = true, onAction = onAction, onInsert = onInsert)
                if (showsSwatches(state)) DockSwatches(state, onAction, vertical = true)
            }
            Row(Modifier.align(Alignment.BottomStart), horizontalArrangement = Arrangement.spacedBy(spacing.blockGap)) {
                SbIconButton(SbIcons.Undo, "Undo", { onAction(BoardAction.Undo) }, enabled = state.toolbar.canUndo, style = ButtonStyle.Secondary)
                SbIconButton(SbIcons.Redo, "Redo", { onAction(BoardAction.Redo) }, enabled = state.toolbar.canRedo, style = ButtonStyle.Secondary)
            }
        } else {
            BoardDock(state, expanded = true, onAction = onAction, modifier = Modifier.align(Alignment.BottomCenter).widthIn(max = 520.dp))
        }
        ZoomControl(viewport, viewportCenter, onFit, onAction, Modifier.align(Alignment.BottomEnd).padding(end = rightInset))
    }
}

// region Top bar and people

/** Back, the title block with its chip, and People (session boards only). */
@Composable
private fun BoardTopBar(state: BoardUiState, onAction: (BoardAction) -> Unit, titleMaxWidth: Dp = Dp.Unspecified) {
    val spacing = SyncBoardTheme.spacing
    val colors = SyncBoardTheme.colors
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing.blockGap), verticalAlignment = Alignment.CenterVertically) {
        SbIconButton(SbIcons.Back, "Leave board", { onAction(BoardAction.RequestLeave) }, style = ButtonStyle.Secondary)
        Row(
            // Phones: the title block takes the free width. Desktop: it hugs the title up to
            // [titleMaxWidth], and a spacer pushes People to the right edge.
            (if (titleMaxWidth == Dp.Unspecified) Modifier.weight(1f) else Modifier.widthIn(max = titleMaxWidth))
                .heightIn(min = 44.dp)
                .block(SyncBoardTheme.shapes.lg, fill = colors.surface)
                .blockPointerInput()
                .padding(start = spacing.md, end = spacing.sm, top = spacing.xs, bottom = spacing.xs),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                state.title,
                style = SyncBoardTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            BoardTitleChip(state)
        }
        if (titleMaxWidth != Dp.Unspecified) Spacer(Modifier.weight(1f))
        if (state.role != null) {
            SbIconButton(SbIcons.Users, "People", { onAction(BoardAction.OpenParticipants) }, style = ButtonStyle.Secondary)
        }
    }
}

/** "LIVE 4", "Reconnecting…", "VIEW ONLY": short words for the title block (screens 09, 14, 15). */
@Composable
private fun BoardTitleChip(state: BoardUiState) {
    val people = state.peers.size.coerceAtLeast(1)
    when (val chip = connectionChipState(state.connection, state.role, state.canEdit, state.viewOnlyReason)) {
        ConnectionChipState.LocalOnly -> StatusChip("On this device", ChipTone.Neutral, icon = SbIcons.Lock, small = true)
        ConnectionChipState.Connecting -> StatusChip("Connecting…", ChipTone.Neutral, dot = true, pulsing = true, small = true)
        is ConnectionChipState.Hosting, is ConnectionChipState.Live -> StatusChip("LIVE $people", ChipTone.Live, small = true)
        ConnectionChipState.Reconnecting -> StatusChip("Reconnecting…", ChipTone.Warning, dot = true, pulsing = true, small = true)
        ConnectionChipState.Offline -> StatusChip("Offline", ChipTone.Error, icon = SbIcons.WifiOff, small = true)
        is ConnectionChipState.ViewOnly -> StatusChip(chip.label.uppercase(), ChipTone.Neutral, dot = true, small = true)
    }
}

/**
 * One chip per other peer (up to [maxChips], then "+N"), opening People. While Follow me is on a
 * student sees "Following <host>" instead, or the "Follow host" chip after panning away.
 */
@Composable
private fun PeopleChips(state: BoardUiState, onAction: (BoardAction) -> Unit, maxChips: Int) {
    if (state.role == null) return
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    val host = state.peers.firstOrNull { it.role == SessionRole.Host }
    Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm), verticalAlignment = Alignment.CenterVertically) {
        when {
            state.isDetachedFromHost -> PersonChip(
                "Follow host", colors.primary,
                onClick = { onAction(BoardAction.RejoinSpotlight) },
            )
            state.isFollowingHost -> PersonChip(
                "Following ${host?.name?.value ?: "host"}",
                host?.let { colors.presence(it.presenceSlot) } ?: colors.primary,
            )
            else -> {
                val others = state.peers.filterNot { it.isLocal }
                val open = { onAction(BoardAction.OpenParticipants) }
                others.take(maxChips).forEach { peer -> PersonChip(peer.name.value, colors.presence(peer.presenceSlot), open) }
                if (others.size > maxChips) PersonChip("+${others.size - maxChips}", null, open)
            }
        }
    }
}

@Composable
private fun PersonChip(text: String, dot: androidx.compose.ui.graphics.Color?, onClick: (() -> Unit)? = null) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    val shape = RoundedCornerShape(50)
    Row(
        Modifier
            .block(shape, shadow = 0.dp, fill = colors.surface)
            .clip(shape)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier.blockPointerInput())
            .heightIn(min = 32.dp)
            .padding(start = if (dot != null) spacing.xs + 2.dp else spacing.md, end = spacing.md),
        horizontalArrangement = Arrangement.spacedBy(spacing.xs + 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (dot != null) Box(Modifier.size(18.dp).clip(CircleShape).background(dot).border(2.dp, colors.outline, CircleShape))
        Text(text, style = SyncBoardTheme.typography.bodySmall, color = colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * Quiet status, loud problems: the offline banner appears only after 2 s offline (app-screens
 * spec). Once the host is gone for good, it offers the student a copy instead (participant-copy).
 */
@Composable
private fun BoardBanners(state: BoardUiState, onAction: (BoardAction) -> Unit, modifier: Modifier = Modifier) {
    val banner = Modifier.widthIn(max = 520.dp).blockPointerInput()
    Box(modifier) {
        if (state.viewOnlyReason == ViewOnlyReason.SessionEnded && state.role == SessionRole.Student) {
            SbBanner("Session ended — the board stays here, view only", banner, icon = SbIcons.Info, tone = org.abdat.syncboard.designsystem.components.BannerTone.Info) {
                SbButton("Save a copy", { onAction(BoardAction.SaveCopy) }, style = ButtonStyle.Secondary)
            }
        } else if (state.showOfflineBanner) {
            SbBanner(
                "Offline — your edits are saved and will sync when reconnected",
                banner,
                icon = SbIcons.WifiOff,
            )
        }
    }
}

// endregion

// region Dock

/** The tool dock, or the one-line message dock while this board is read-only. */
@Composable
private fun BoardDock(
    state: BoardUiState,
    expanded: Boolean,
    onAction: (BoardAction) -> Unit,
    modifier: Modifier = Modifier,
    onInsert: InsertHandler = {},
) {
    val message = viewOnlyMessageOf(state.viewOnlyReason, state.peers.firstOrNull { it.role == SessionRole.Host }?.name?.value)
    if (message != null) {
        ToolDockMessage(message, modifier) {
            if (state.toolbar.canPoint) {
                val laserOn = state.toolbar.active == Tool.Laser
                SbButton(
                    "Laser",
                    { onAction(BoardAction.SelectTool(if (laserOn) Tool.Select else Tool.Laser)) },
                    Modifier.semantics { selected = laserOn },
                    style = if (laserOn) ButtonStyle.Secondary else ButtonStyle.Game,
                    icon = SbIcons.Laser,
                )
            }
        }
        return
    }
    ToolDock(vertical = expanded, modifier = modifier) {
        dockSlotsOf(expanded, state.toolbar).forEach { slot ->
            when (slot) {
                DockSlot.Undo -> DockButton(SbIcons.Undo, "Undo", active = false, onClick = { onAction(BoardAction.Undo) }, enabled = state.toolbar.canUndo)
                is DockSlot.ToolSlot -> ToolSlotButton(slot.tool, state, expanded, onAction, onInsert)
            }
        }
    }
}

/** One tool button; the active tool with options, and "+", carry their popover or sheet. */
@Composable
private fun ToolSlotButton(tool: Tool, state: BoardUiState, expanded: Boolean, onAction: (BoardAction) -> Unit, onInsert: InsertHandler) {
    val active = state.toolbar.active
    // On phones the Pen slot stands for the laser too (board-chrome spec "Laser on phones").
    val showsLaser = !expanded && tool == Tool.Pen && active == Tool.Laser
    val isActive = when {
        tool == Tool.Insert -> state.isInsertOpen
        showsLaser -> true
        else -> active == tool
    }
    Box {
        DockButton(
            icon = if (showsLaser) SbIcons.Laser else tool.icon(state.options),
            label = if (showsLaser) "Laser" else tool.label,
            active = isActive,
            onClick = { onAction(BoardAction.SelectTool(if (showsLaser) Tool.Pen else tool)) },
            enabled = state.toolbar.isEnabled(tool),
            hasOptions = tool.hasOptions,
            shortcut = tool.shortcut,
            plus = tool == Tool.Insert,
        )
        val placement = if (expanded) PopupPlacement.End else PopupPlacement.Above
        if (tool == Tool.Insert && state.isInsertOpen && expanded) {
            InsertPopover(placement, onChoose = onInsert, onDismiss = { onAction(BoardAction.DismissToolOptions) })
        } else if (tool != Tool.Insert && active == tool && state.isToolOptionsOpen) {
            ToolOptionsPopover(placement = placement, onDismiss = { onAction(BoardAction.DismissToolOptions) }) {
                ToolOptionsContent(tool, state, expanded, onAction)
            }
        }
    }
}

private fun showsSwatches(state: BoardUiState) =
    state.canEdit && (state.toolbar.active == Tool.Pen || state.toolbar.active == Tool.Shapes)

/** Five ink swatches: above the phone dock, or a column beside the desktop dock. */
@Composable
private fun DockSwatches(state: BoardUiState, onAction: (BoardAction) -> Unit, vertical: Boolean, modifier: Modifier = Modifier) {
    val colors = SyncBoardTheme.colors
    val current = state.options.ink
    val swatches = dockSwatchesOf(current)
    val content = @Composable {
        swatches.forEach { ink -> Swatch(ink, ink == current) { onAction(BoardAction.SetInk(ink)) } }
    }
    val surface = modifier.block(RoundedCornerShape(50), fill = colors.surface).blockPointerInput().padding(6.dp)
    if (vertical) {
        Column(surface, verticalArrangement = Arrangement.spacedBy(6.dp)) { content() }
    } else {
        Row(surface, horizontalArrangement = Arrangement.spacedBy(6.dp)) { content() }
    }
}

@Composable
private fun Swatch(ink: InkColor, selected: Boolean, onClick: () -> Unit) {
    val colors = SyncBoardTheme.colors
    Box(
        Modifier
            .size(40.dp)
            .clip(CircleShape)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = ink.label; this.selected = selected }
            .then(if (selected) Modifier.border(2.dp, colors.outline, CircleShape) else Modifier)
            .padding(if (selected) 4.dp else 3.dp)
            .clip(CircleShape)
            .background(colors.ink[ink])
            .border(2.dp, colors.outline, CircleShape),
    )
}

@Composable
private fun ToolOptionsContent(tool: Tool, state: BoardUiState, expanded: Boolean, onAction: (BoardAction) -> Unit) {
    val options = state.options
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    when (tool) {
        Tool.Pen -> {
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs), verticalAlignment = Alignment.CenterVertically) {
                SbIconButton(SbIcons.Pen, "Pen", { onAction(BoardAction.SetPenKind(PenKind.Pen)) }, selected = options.penKind == PenKind.Pen)
                SbIconButton(SbIcons.Highlighter, "Highlighter", { onAction(BoardAction.SetPenKind(PenKind.Highlighter)) }, selected = options.penKind == PenKind.Highlighter)
                // Phones have no Laser button in the dock; it lives here (board-chrome spec).
                if (!expanded && state.toolbar.canPoint) {
                    SbIconButton(SbIcons.Laser, "Laser", { onAction(BoardAction.SelectTool(Tool.Laser)) })
                }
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

@Composable
private fun InkAndWidth(state: BoardUiState, onAction: (BoardAction) -> Unit) {
    val colors = SyncBoardTheme.colors
    OptionLabel("Color")
    ColorSwatchRow(colors.inkSwatches(), InkLabels, state.options.ink.ordinal, { onAction(BoardAction.SetInk(InkColor.entries[it])) })
    OptionLabel("Width")
    StrokeWidthRow(StrokeWidthPreview, state.options.width.ordinal, { onAction(BoardAction.SetStrokeWidth(StrokeWidth.entries[it])) })
}

// endregion

@Composable
private fun ZoomControl(
    viewport: ViewportState,
    center: () -> Offset,
    onFit: () -> Unit,
    onAction: (BoardAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = SyncBoardTheme.colors
    Row(
        modifier.block(SyncBoardTheme.shapes.lg, fill = colors.surface).blockPointerInput().padding(SyncBoardTheme.spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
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

/** What Insert does in the UI: pickers and Frame need the screen, the rest is a view-model action. */
internal typealias InsertHandler = (InsertKind) -> Unit
