package org.abdat.syncboard.board.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import org.abdat.syncboard.board.domain.CanvasItem
import org.abdat.syncboard.board.presentation.BoardAction
import org.abdat.syncboard.board.presentation.BoardNotice
import org.abdat.syncboard.board.presentation.BoardUiState
import org.abdat.syncboard.board.presentation.ItemTransform
import org.abdat.syncboard.designsystem.adaptive.PointerKind
import org.abdat.syncboard.designsystem.components.AnchoredPopup
import org.abdat.syncboard.designsystem.components.BarSeparator
import org.abdat.syncboard.designsystem.components.ButtonStyle
import org.abdat.syncboard.designsystem.components.ChipTone
import org.abdat.syncboard.designsystem.components.ColorSwatchRow
import org.abdat.syncboard.board.domain.TextItem
import org.abdat.syncboard.designsystem.components.ContextActionBar
import org.abdat.syncboard.designsystem.components.PopupPlacement
import org.abdat.syncboard.designsystem.components.SbBottomSheet
import org.abdat.syncboard.designsystem.components.SbButton
import org.abdat.syncboard.designsystem.components.SbIconButton
import org.abdat.syncboard.designsystem.components.SelectionGizmo
import org.abdat.syncboard.designsystem.components.StatusChip
import org.abdat.syncboard.designsystem.components.SwitchRow
import org.abdat.syncboard.designsystem.icons.SbIcon
import org.abdat.syncboard.designsystem.icons.SbIcons
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme
import org.abdat.syncboard.kernel.InkColor
import org.abdat.syncboard.session.domain.SessionRole
import androidx.compose.ui.tooling.preview.Preview
import kotlinx.collections.immutable.persistentListOf
import org.abdat.syncboard.board.presentation.ToolOptions
import org.abdat.syncboard.board.presentation.ToolbarState
import org.abdat.syncboard.designsystem.adaptive.LayoutMode
import org.abdat.syncboard.designsystem.preview.PreviewDims
import org.abdat.syncboard.designsystem.preview.SyncBoardPreview
import org.abdat.syncboard.kernel.HostAddress
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.session.domain.ConnectionStatus
import org.abdat.syncboard.session.domain.DisplayName
import org.abdat.syncboard.session.domain.Peer
import org.abdat.syncboard.session.domain.PresenceChange
import syncboard.shared.generated.resources.join_info_firewall_hint
import syncboard.shared.generated.resources.Res
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.DrawableResource
import org.abdat.syncboard.designsystem.theme.block
import org.abdat.syncboard.designsystem.theme.DialogShadow
import org.abdat.syncboard.designsystem.theme.BlockOutline
import org.abdat.syncboard.designsystem.components.blockPointerInput
import org.abdat.syncboard.designsystem.components.ConfirmDialog
import org.abdat.syncboard.designsystem.components.ButtonSize
import org.abdat.syncboard.designsystem.components.Avatar
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.BorderStroke

/** Gizmo and the ink action bar for the selected item. Screen positions come from the viewport. */
@Composable
internal fun SelectionOverlay(
    selection: CanvasItem?,
    viewport: ViewportState,
    pointerKind: PointerKind,
    canEdit: Boolean,
    safeTop: Float,
    safeBottomInset: Float,
    onAction: (BoardAction) -> Unit,
) {
    if (selection == null) return
    val current by rememberUpdatedState(selection)
    val bounds = { viewport.toScreen(current.bounds) }
    SelectionGizmo(
        bounds = bounds,
        pointerKind = pointerKind,
        enabled = canEdit,
        onMove = { delta ->
            onAction(BoardAction.TransformSelection(ItemTransform.Move(delta.x / viewport.pxPerUnit, delta.y / viewport.pxPerUnit)))
        },
        onScale = { anchor, factor -> onAction(BoardAction.TransformSelection(ItemTransform.Scale(viewport.toWorld(anchor), factor))) },
        onTransformEnd = { onAction(BoardAction.TransformFinished) },
    )
    if (canEdit) {
        ContextActionBar(bounds, safeTop, safeBottomInset = safeBottomInset) {
            InkPickerButton(current.ink) { onAction(BoardAction.SetSelectionInk(it)) }
            BarSeparator()
            if (current is TextItem) BarAction(SbIcons.Pen, "Edit") { onAction(BoardAction.EditSelectedText) }
            BarAction(SbIcons.Copy, "Duplicate") { onAction(BoardAction.DuplicateSelection) }
            BarAction(SbIcons.Front, "Front") { onAction(BoardAction.ReorderSelection(toFront = true)) }
            SbIconButton(SbIcons.Delete, "Delete", { onAction(BoardAction.DeleteSelection) }, size = 40.dp, tint = SyncBoardTheme.colors.accentLive)
        }
    }
}

/** A labelled action on the ink bar: icon and word, 44dp tall. */
@Composable
private fun BarAction(icon: DrawableResource, label: String, onClick: () -> Unit) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    Row(
        Modifier
            .clip(SyncBoardTheme.shapes.md)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 44.dp)
            .padding(horizontal = spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(spacing.xs + 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SbIcon(icon, null, tint = colors.onInverseSurface, size = 20.dp)
        Text(label, style = SyncBoardTheme.typography.label, color = colors.onInverseSurface, maxLines = 1)
    }
}

@Composable
private fun InkPickerButton(ink: InkColor, onPick: (InkColor) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    Box {
        Box(
            Modifier
                .size(44.dp)
                .clip(SyncBoardTheme.shapes.md)
                .clickable(role = Role.Button, onClickLabel = "Color") { open = !open }
                .semantics { contentDescription = "Color" },
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(22.dp).clip(CircleShape).background(colors.ink[ink]).border(2.dp, colors.onInverseSurface, CircleShape))
        }
        if (open) {
            AnchoredPopup(PopupPlacement.Above, onDismissRequest = { open = false }) {
                Box(Modifier.block(SyncBoardTheme.shapes.lg, fill = colors.surface).padding(spacing.sm)) {
                    ColorSwatchRow(colors.inkSwatches(), InkLabels, ink.ordinal, { onPick(InkColor.entries[it]); open = false })
                }
            }
        }
    }
}

/** Right-click menu on an item (desktop, or a mouse on a tablet): the bar's actions plus Send to back. */
@Composable
internal fun ItemContextMenu(at: Offset?, visible: Boolean, onDismiss: () -> Unit, onAction: (BoardAction) -> Unit) {
    if (at == null || !visible) return
    // The menu anchors to this box, so the box itself moves to the click point.
    Box(Modifier.offset { IntOffset(at.x.roundToInt(), at.y.roundToInt()) }.size(1.dp)) {
        BlocksMenu(expanded = true, onDismiss = onDismiss) {
            MenuItem("Duplicate", "Ctrl+D") { onAction(BoardAction.DuplicateSelection); onDismiss() }
            MenuItem("Bring to front", null) { onAction(BoardAction.ReorderSelection(toFront = true)); onDismiss() }
            MenuItem("Send to back", null) { onAction(BoardAction.ReorderSelection(toFront = false)); onDismiss() }
            MenuItem("Delete", "Del", danger = true) { onAction(BoardAction.DeleteSelection); onDismiss() }
        }
    }
}

/** A dropdown in Blocks style: surface fill, ink outline, no soft shadow. */
@Composable
private fun BlocksMenu(expanded: Boolean, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val colors = SyncBoardTheme.colors
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        shape = SyncBoardTheme.shapes.md,
        containerColor = colors.surface,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        border = BorderStroke(BlockOutline, colors.outline),
        content = content,
    )
}

@Composable
private fun MenuItem(text: String, shortcut: String?, danger: Boolean = false, onClick: () -> Unit) {
    val colors = SyncBoardTheme.colors
    DropdownMenuItem(
        text = { Text(text, style = SyncBoardTheme.typography.body, color = if (danger) colors.error else colors.onSurface) },
        onClick = onClick,
        trailingIcon = shortcut?.let { { Text(it, style = SyncBoardTheme.typography.caption, color = colors.onSurfaceMuted) } },
    )
}

/** People (screen 13): a tall sheet on phones, a 360dp right side panel on desktop. */
@Composable
internal fun ParticipantsSheet(state: BoardUiState, onCopy: (String) -> Unit, onAction: (BoardAction) -> Unit) {
    val spacing = SyncBoardTheme.spacing
    SbBottomSheet(onDismiss = { onAction(BoardAction.ClosePanel) }) {
        Column(Modifier.padding(horizontal = spacing.sheetHorizontal).padding(bottom = spacing.lg).navigationBarsPadding()) {
            PeopleHeader(state, onAction)
            ParticipantsContent(state, onCopy, onAction)
        }
    }
}

@Composable
internal fun ParticipantsPanel(state: BoardUiState, onCopy: (String) -> Unit, onAction: (BoardAction) -> Unit) {
    val spacing = SyncBoardTheme.spacing
    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        Column(
            Modifier
                .align(Alignment.TopEnd)
                .padding(top = spacing.chromeInset + 56.dp, end = spacing.chromeInset, bottom = spacing.chromeInset)
                .width(PANEL_WIDTH)
                .fillMaxHeight()
                .block(SyncBoardTheme.shapes.xl, fill = SyncBoardTheme.colors.chrome, shadow = DialogShadow)
                .blockPointerInput()
                .padding(spacing.cardPadding),
        ) {
            PeopleHeader(state, onAction)
            ParticipantsContent(state, onCopy, onAction, Modifier.weight(1f))
        }
    }
}

internal val PANEL_WIDTH = 360.dp

@Composable
private fun PeopleHeader(state: BoardUiState, onAction: (BoardAction) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(bottom = SyncBoardTheme.spacing.md), verticalAlignment = Alignment.CenterVertically) {
        Text("People · ${state.peers.size}", style = SyncBoardTheme.typography.title, modifier = Modifier.weight(1f))
        SbIconButton(SbIcons.Close, "Close", { onAction(BoardAction.ClosePanel) }, style = ButtonStyle.Secondary)
    }
}

@Composable
private fun ParticipantsContent(
    state: BoardUiState,
    onCopy: (String) -> Unit,
    onAction: (BoardAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = SyncBoardTheme.spacing
    Column(modifier, verticalArrangement = Arrangement.spacedBy(spacing.itemGap)) {
        // Everything but the actions scrolls together, so the invite block never squeezes the list.
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(spacing.itemGap)) {
            if (state.isHost) InviteBlock(state, onCopy)
            if (state.isHost) {
                SwitchRow(
                    "Students can draw",
                    null,
                    state.studentsCanDraw,
                    { onAction(BoardAction.SetEveryoneCanDraw(it)) },
                )
                SwitchRow(
                    "Allow laser pointer",
                    null,
                    state.allStudentsCanPoint,
                    { onAction(BoardAction.SetEveryoneCanPoint(it)) },
                )
                SwitchRow(
                    "Follow me",
                    "Everyone sees your view as you pan and zoom",
                    state.spotlightOn,
                    { onAction(BoardAction.SetSpotlight(it)) },
                )
            }
            state.peers.forEach { peer -> PeerBlock(peer, state, onAction) }
        }
        if (state.isHost) {
            SbButton("Clear board…", { onAction(BoardAction.RequestClearBoard) }, Modifier.fillMaxWidth(), style = ButtonStyle.Secondary, icon = SbIcons.Delete)
        } else if (state.role == SessionRole.Student) {
            SbButton("Save a copy", { onAction(BoardAction.SaveCopy) }, Modifier.fillMaxWidth(), style = ButtonStyle.Secondary, icon = SbIcons.Folder)
        }
        SbButton(
            if (state.isHost) "End session" else "Leave session",
            { onAction(BoardAction.RequestLeave) },
            Modifier.fillMaxWidth(),
            style = ButtonStyle.Danger,
            size = ButtonSize.Large,
        )
    }
}

/**
 * Invite students (screen 13): the join QR, the address for manual join, the PIN when there is
 * one (never in the QR, session-pin spec), and a copy block. Falls back to "No network found".
 */
@Composable
private fun InviteBlock(state: BoardUiState, onCopy: (String) -> Unit) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    val address = state.sessionAddress
    val noNetwork = address == null || address.host == HostAddress.LOOPBACK
    Column(
        Modifier.fillMaxWidth().block(SyncBoardTheme.shapes.xl, fill = colors.surface).padding(spacing.md),
        verticalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.md), verticalAlignment = Alignment.CenterVertically) {
            state.joinLink?.let { JoinQrImage(it, state.title, size = 84.dp) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(spacing.xxs)) {
                Text("Invite students", style = SyncBoardTheme.typography.titleSmall)
                if (noNetwork) {
                    Text("No network found", style = SyncBoardTheme.typography.label)
                    Text("Connect to Wi-Fi so others can join.", style = SyncBoardTheme.typography.caption, color = colors.onSurfaceMuted)
                } else {
                    Text(address.toString(), style = SyncBoardTheme.typography.mono.copy(fontSize = 13.sp), maxLines = 1, softWrap = false)
                }
                state.sessionPin?.let { pin ->
                    Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs), verticalAlignment = Alignment.Bottom) {
                        Text("PIN", style = SyncBoardTheme.typography.caption, color = colors.onSurfaceMuted)
                        Text(pin, style = SyncBoardTheme.typography.mono.copy(fontSize = SyncBoardTheme.typography.title.fontSize))
                    }
                }
            }
            if (!noNetwork) {
                SbIconButton(SbIcons.Copy, "Copy address", { onCopy(address.toString()) }, style = ButtonStyle.Secondary)
            }
        }
        if (!noNetwork && state.otherAddresses.isNotEmpty()) {
            Text("If that fails: " + state.otherAddresses.joinToString(", "), style = SyncBoardTheme.typography.caption, color = colors.onSurfaceMuted)
        }
        if (state.showFirewallHint) {
            Text(stringResource(Res.string.join_info_firewall_hint), style = SyncBoardTheme.typography.bodySmall, color = colors.warning)
        }
    }
}

/**
 * One person as a block: avatar, name, and a Host chip, or for the host looking at a student,
 * Remove and a "⋯" menu with per-student drawing and laser (also on right-click).
 */
@Composable
private fun PeerBlock(peer: Peer, state: BoardUiState, onAction: (BoardAction) -> Unit) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    val moderated = state.isHost && peer.role == SessionRole.Student
    var menuOpen by remember(peer.id) { mutableStateOf(false) }
    val avatar = peer.avatar(colors)
    Row(
        Modifier
            .fillMaxWidth()
            .block(SyncBoardTheme.shapes.lg, fill = colors.surface)
            .then(if (moderated) Modifier.onSecondaryClick { menuOpen = true } else Modifier)
            .heightIn(min = 60.dp)
            .padding(start = spacing.md, end = spacing.xs, top = spacing.xs, bottom = spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(avatar.label, avatar.color, size = 36.dp)
        Column(Modifier.weight(1f)) {
            Text(
                if (peer.isLocal) "You" else peer.name.value,
                style = SyncBoardTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (peer.role == SessionRole.Student) {
                Text(peer.subtitle(), style = SyncBoardTheme.typography.caption, color = colors.onSurfaceMuted, maxLines = 1)
            }
        }
        when {
            peer.role == SessionRole.Host -> StatusChip("Host", ChipTone.Pin)
            moderated -> {
                Text(
                    "Remove",
                    style = SyncBoardTheme.typography.label,
                    color = colors.error,
                    modifier = Modifier
                        .clip(SyncBoardTheme.shapes.sm)
                        .clickable(role = Role.Button, onClickLabel = "Remove ${peer.name.value}") { onAction(BoardAction.RequestRemovePeer(peer.id)) }
                        .heightIn(min = 44.dp)
                        .wrapContentHeight()
                        .padding(horizontal = spacing.sm),
                )
                Box {
                    SbIconButton(SbIcons.More, "More for ${peer.name.value}", { menuOpen = true }, size = 40.dp)
                    BlocksMenu(expanded = menuOpen, onDismiss = { menuOpen = false }) {
                        MenuItem(if (peer.canDraw) "Can't draw" else "Can draw", null) {
                            menuOpen = false
                            onAction(BoardAction.SetPeerCanDraw(peer.id, !peer.canDraw))
                        }
                        val canPoint = peer.id in state.pointerPeers
                        MenuItem(if (canPoint) "Disable laser pointer" else "Allow laser pointer", null) {
                            menuOpen = false
                            onAction(BoardAction.SetPeerCanPoint(peer.id, !canPoint))
                        }
                        MenuItem("Remove…", null, danger = true) { menuOpen = false; onAction(BoardAction.RequestRemovePeer(peer.id)) }
                    }
                }
            }
        }
    }
}

/** Calls [onClick] on a secondary (right) mouse button press, without consuming other input. */
private fun Modifier.onSecondaryClick(onClick: () -> Unit): Modifier = pointerInput(onClick) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent()
            if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) onClick()
        }
    }
}

/** The host ends the session for everyone (screen 16); a student only leaves, and may keep a copy first. */
@Composable
internal fun LeaveSessionDialog(isHost: Boolean, people: Int, onAction: (BoardAction) -> Unit) {
    if (isHost) {
        ConfirmDialog(
            title = "End the session for everyone?",
            body = "All $people people are disconnected and keep a view-only copy. " +
                "The board stays saved on this device, and you can host it again later.",
            confirmLabel = "End session",
            onConfirm = { onAction(BoardAction.ConfirmLeave) },
            onDismiss = { onAction(BoardAction.CancelLeave) },
            danger = true,
            icon = SbIcons.Warning,
            cancelLabel = "Keep going",
        )
    } else {
        StudentLeaveDialog(onAction)
    }
}

/** Three choices, so it is its own block dialog rather than a [ConfirmDialog]. */
@Composable
private fun StudentLeaveDialog(onAction: (BoardAction) -> Unit) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    Dialog(onDismissRequest = { onAction(BoardAction.CancelLeave) }) {
        Column(
            Modifier
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .block(SyncBoardTheme.shapes.xl, shadow = DialogShadow, fill = colors.chrome)
                .padding(spacing.dialogPadding),
            verticalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            Box(
                Modifier.size(48.dp).block(SyncBoardTheme.shapes.md, fill = colors.accentLive),
                contentAlignment = Alignment.Center,
            ) { SbIcon(SbIcons.Logout, null, tint = colors.onAccent, size = 26.dp) }
            Text("Leave session?", style = SyncBoardTheme.typography.title)
            Text("The board closes on this device.", style = SyncBoardTheme.typography.body, color = colors.onSurfaceMuted)
            SbButton("Save a copy and leave", { onAction(BoardAction.SaveCopyAndLeave) }, Modifier.fillMaxWidth(), icon = SbIcons.Folder)
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.blockGap, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(spacing.blockGap),
            ) {
                SbButton("Cancel", { onAction(BoardAction.CancelLeave) }, style = ButtonStyle.Secondary)
                SbButton("Leave", { onAction(BoardAction.ConfirmLeave) }, style = ButtonStyle.Danger)
            }
        }
    }
}

/** "Remove Ada?": she is disconnected and can't come back to this session (session-moderation spec). */
@Composable
internal fun RemovePeerDialog(peer: Peer, onAction: (BoardAction) -> Unit) = ConfirmDialog(
    title = "Remove ${peer.name.value}?",
    body = "They can't rejoin this session.",
    confirmLabel = "Remove",
    onConfirm = { onAction(BoardAction.ConfirmRemovePeer) },
    onDismiss = { onAction(BoardAction.CancelRemovePeer) },
    danger = true,
    icon = SbIcons.Warning,
)

@Composable
internal fun ClearBoardDialog(onAction: (BoardAction) -> Unit) = ConfirmDialog(
    title = "Clear the board for everyone?",
    body = "Every item disappears from every device. You can undo this.",
    confirmLabel = "Clear board",
    onConfirm = { onAction(BoardAction.ConfirmClearBoard) },
    onDismiss = { onAction(BoardAction.CancelClearBoard) },
    danger = true,
    icon = SbIcons.Warning,
)

/** "Ada joined", "12 people joined": a black toast under the people chips, gone by itself (presence-notices spec). */
@Composable
internal fun PresenceToast(change: PresenceChange?, modifier: Modifier = Modifier) {
    if (change == null) return
    InkToast(presenceText(change), modifier, icon = SbIcons.Users)
}

internal fun presenceText(change: PresenceChange): String = when (change) {
    is PresenceChange.Joined -> change.names.singleOrNull()?.let { "${it.value} joined" } ?: "${change.names.size} people joined"
    is PresenceChange.Left -> change.names.singleOrNull()?.let { "${it.value} left" } ?: "${change.names.size} people left"
    is PresenceChange.Mixed -> "${change.joined} joined · ${change.left} left"
}

/** A short notice ("The host turned off drawing") that dismisses itself after 3 s. */
@Composable
internal fun BoardNoticeToast(notice: BoardNotice?, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    if (notice == null) return
    LaunchedEffect(notice) {
        delay(3_000)
        onDismiss()
    }
    val text = when (notice) {
        BoardNotice.DrawingDisabledByHost -> "The host turned off drawing. You can still look around."
        BoardNotice.DrawingEnabledByHost -> "The host turned drawing back on."
        BoardNotice.ItemTooLargeToShare -> "That item is too large to share, so it was removed."
        BoardNotice.SessionEnded -> "The host ended the session. The board stays here, view only."
        BoardNotice.RemovedByHost -> "The host removed you from the session."
        BoardNotice.TextDeletedRemotely -> "Someone else deleted this text."
        BoardNotice.MediaUnsupported -> "That file is not an image or a sound (MP3 or WAV)."
        BoardNotice.ImageUnreadable -> "That image could not be opened."
        BoardNotice.SoundTooLarge -> "Sounds can be at most 4 MB."
        BoardNotice.BoardMediaFull -> "This board is full of media (16 MB). Delete an image or sound first."
        is BoardNotice.FilesSkipped -> if (notice.count == 1) "1 file skipped: unsupported type." else "${notice.count} files skipped: unsupported type."
        BoardNotice.CopySaved -> "Saved to My boards."
    }
    InkToast(text, modifier)
}

/** The black toast style (spec §04) without its own timer: the board's notices time themselves. */
@Composable
private fun InkToast(text: String, modifier: Modifier = Modifier, icon: DrawableResource? = null) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    Row(
        modifier
            .widthIn(max = 520.dp)
            .block(SyncBoardTheme.shapes.md, fill = colors.inverseSurface, shadowColor = colors.primary)
            .semantics { liveRegion = LiveRegionMode.Polite }
            .padding(horizontal = spacing.md, vertical = spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(spacing.inlineGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) SbIcon(icon, null, tint = colors.onInverseSurface, size = 16.dp)
        Text(text, style = SyncBoardTheme.typography.bodySmall, color = colors.onInverseSurface)
    }
}

/** Where toasts sit: under the top bar and the people chips. */
internal val BoardToastTop = 116.dp

/**
 * Space the chrome covers, as a Rect of insets (left, top, right, bottom px), so "fit" keeps
 * content clear of it: the top bar and chips, and the dock with its colors (board-chrome spec).
 */
internal fun chromeInsets(expanded: Boolean, density: Float) = if (expanded) {
    Rect(136f * density, 116f * density, 24f * density, 72f * density)
} else {
    Rect(16f * density, 116f * density, 16f * density, 140f * density)
}

/** The bottom band the dock covers, in px, so the selection bar never lands under it. */
internal fun dockInset(expanded: Boolean, density: Float): Float = (if (expanded) 72f else 140f) * density

@Composable
internal fun ParticipantsSheetPreviewContent(
    state: BoardUiState,
    onCopy: (String) -> Unit = {},
    onAction: (BoardAction) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val spacing = SyncBoardTheme.spacing
    Column(
        modifier
            .fillMaxWidth()
            .clip(SyncBoardTheme.shapes.xl)
            .background(SyncBoardTheme.colors.surface)
            .padding(top = spacing.sm),
    ) {
        Box(
            Modifier
                .align(Alignment.CenterHorizontally)
                .width(36.dp)
                .height(4.dp)
                .clip(SyncBoardTheme.shapes.pill)
                .background(SyncBoardTheme.colors.outline)
        )
        Row(
            Modifier.fillMaxWidth().padding(horizontal = spacing.sheetHorizontal, vertical = spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Session", style = SyncBoardTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            SbIconButton(SbIcons.Close, "Close", { onAction(BoardAction.ClosePanel) }, size = 36.dp)
        }
        ParticipantsContent(
            state = state,
            onCopy = onCopy,
            onAction = onAction,
            modifier = Modifier.padding(horizontal = spacing.sheetHorizontal).padding(bottom = spacing.lg),
        )
    }
}

private fun sampleOverlayBoardState() = BoardUiState(
    boardId = BoardId("vectors-1"),
    title = "Vectors & Calculus Seminar",
    isLoading = false,
    role = SessionRole.Host,
    connection = ConnectionStatus.Hosting(3),
    showOfflineBanner = false,
    peers = persistentListOf(
        Peer(PeerId("p1"), previewName("Marie Curie (Host)"), SessionRole.Host, canDraw = true, presenceSlot = 0, isLocal = true),
        Peer(PeerId("p2"), previewName("Richard Feynman"), SessionRole.Student, canDraw = true, presenceSlot = 1, isLocal = false),
        Peer(PeerId("p3"), previewName("Ada Lovelace"), SessionRole.Student, canDraw = false, presenceSlot = 2, isLocal = false),
    ),
    sessionAddress = HostAddress("192.168.1.15", 8080),
    joinLink = "syncboard://join?h=192.168.1.15&p=8080&n=Vectors%20%26%20Calculus%20Seminar",
    sessionPin = "4821",
    items = persistentListOf(),
    toolbar = ToolbarState(),
    options = ToolOptions(),
    isToolOptionsOpen = false,
)

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun ParticipantsPanelDesktopPreviewLight() = SyncBoardPreview(dark = false, LayoutMode.Expanded) {
    Box(Modifier.fillMaxSize().background(SyncBoardTheme.colors.canvas)) {
        ParticipantsPanel(sampleOverlayBoardState(), onCopy = {}, onAction = {})
    }
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun ParticipantsPanelDesktopPreviewDark() = SyncBoardPreview(dark = true, LayoutMode.Expanded) {
    Box(Modifier.fillMaxSize().background(SyncBoardTheme.colors.canvas)) {
        ParticipantsPanel(sampleOverlayBoardState(), onCopy = {}, onAction = {})
    }
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun ParticipantsSheetMobilePreviewLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    Box(Modifier.fillMaxSize().background(SyncBoardTheme.colors.canvas), contentAlignment = Alignment.BottomCenter) {
        ParticipantsSheetPreviewContent(sampleOverlayBoardState())
    }
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun ParticipantsSheetMobilePreviewDark() = SyncBoardPreview(dark = true, LayoutMode.Compact) {
    Box(Modifier.fillMaxSize().background(SyncBoardTheme.colors.canvas), contentAlignment = Alignment.BottomCenter) {
        ParticipantsSheetPreviewContent(sampleOverlayBoardState())
    }
}

/** A student's view: no moderation, a copy to save, and someone just joined. */
private fun sampleStudentState() = sampleOverlayBoardState().copy(
    role = SessionRole.Student,
    connection = ConnectionStatus.Live(3),
    joinLink = null,
    sessionPin = null,
    peers = persistentListOf(
        Peer(PeerId("p1"), previewName("Marie Curie"), SessionRole.Host, canDraw = true, presenceSlot = 0),
        Peer(PeerId("p2"), previewName("Richard Feynman"), SessionRole.Student, canDraw = true, presenceSlot = 1, isLocal = true),
        Peer(PeerId("p3"), previewName("Ada Lovelace"), SessionRole.Student, canDraw = false, presenceSlot = 2),
    ),
)

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun ParticipantsSheetStudentPreviewLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    Box(Modifier.fillMaxSize().background(SyncBoardTheme.colors.canvas), contentAlignment = Alignment.BottomCenter) {
        ParticipantsSheetPreviewContent(sampleStudentState())
    }
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun ParticipantsPanelStudentPreviewDark() = SyncBoardPreview(dark = true, LayoutMode.Expanded) {
    Box(Modifier.fillMaxSize().background(SyncBoardTheme.colors.canvas)) {
        ParticipantsPanel(sampleStudentState(), onCopy = {}, onAction = {})
    }
}

@Preview
@Composable
private fun PresenceToastPreviewLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PresenceToast(PresenceChange.Joined(listOf(previewName("Ada Lovelace"))))
        PresenceToast(PresenceChange.Joined(List(12) { previewName("Student $it") }))
        PresenceToast(PresenceChange.Mixed(joined = 3, left = 1))
    }
}

@Preview
@Composable
private fun PresenceToastPreviewDark() = SyncBoardPreview(dark = true, LayoutMode.Compact) {
    Column(Modifier.padding(16.dp)) {
        PresenceToast(PresenceChange.Left(listOf(previewName("Richard Feynman"))))
    }
}

private fun previewName(raw: String) = DisplayName.parse(raw).getOrThrow()
