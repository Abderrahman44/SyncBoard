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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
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
import org.abdat.syncboard.designsystem.components.FloatingSurface
import org.abdat.syncboard.designsystem.components.OptionLabel
import org.abdat.syncboard.designsystem.components.PersonRow
import org.abdat.syncboard.designsystem.components.PopupPlacement
import org.abdat.syncboard.designsystem.components.SbBottomSheet
import org.abdat.syncboard.designsystem.components.SbButton
import org.abdat.syncboard.designsystem.components.SbIconButton
import org.abdat.syncboard.designsystem.components.SbSwitch
import org.abdat.syncboard.designsystem.components.SelectionGizmo
import org.abdat.syncboard.designsystem.components.StatusChip
import org.abdat.syncboard.designsystem.components.SwitchRow
import org.abdat.syncboard.designsystem.icons.SbIcon
import org.abdat.syncboard.designsystem.icons.SbIcons
import org.abdat.syncboard.designsystem.theme.Elevation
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

/** Gizmo + ContextActionBar for the selected item. Screen positions come from the viewport. */
@Composable
internal fun SelectionOverlay(
    selection: CanvasItem?,
    viewport: ViewportState,
    pointerKind: PointerKind,
    canEdit: Boolean,
    safeTop: Float,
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
        ContextActionBar(bounds, safeTop) {
            InkPickerButton(current.ink) { onAction(BoardAction.SetSelectionInk(it)) }
            BarSeparator()
            if (current is TextItem) {
                SbIconButton(SbIcons.Text, "Edit text", { onAction(BoardAction.EditSelectedText) }, size = 36.dp)
            }
            SbIconButton(SbIcons.Copy, "Duplicate", { onAction(BoardAction.DuplicateSelection) }, size = 36.dp)
            SbIconButton(SbIcons.Delete, "Delete", { onAction(BoardAction.DeleteSelection) }, size = 36.dp, tint = SyncBoardTheme.colors.error)
        }
    }
}

@Composable
private fun InkPickerButton(ink: InkColor, onPick: (InkColor) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    Box {
        SbIconButton(SbIcons.Palette, "Color", { open = !open }, size = 36.dp, tint = colors.ink[ink])
        if (open) {
            AnchoredPopup(PopupPlacement.Above, onDismissRequest = { open = false }) {
                FloatingSurface(level = Elevation.Overlay) {
                    ColorSwatchRow(colors.inkSwatches(), InkLabels, ink.ordinal, { onPick(InkColor.entries[it]); open = false }, Modifier.padding(spacing.sm))
                }
            }
        }
    }
}

/** Right-click menu on an item (desktop, or a mouse on a tablet). */
@Composable
internal fun ItemContextMenu(at: Offset?, visible: Boolean, onDismiss: () -> Unit, onAction: (BoardAction) -> Unit) {
    if (at == null || !visible) return
    // The menu anchors to this box, so the box itself moves to the click point.
    Box(Modifier.offset { IntOffset(at.x.roundToInt(), at.y.roundToInt()) }.size(1.dp)) {
        DropdownMenu(expanded = true, onDismissRequest = onDismiss, containerColor = SyncBoardTheme.colors.surface) {
            MenuItem("Duplicate", "Ctrl+D") { onAction(BoardAction.DuplicateSelection); onDismiss() }
            MenuItem("Bring to front", null) { onAction(BoardAction.ReorderSelection(toFront = true)); onDismiss() }
            MenuItem("Send to back", null) { onAction(BoardAction.ReorderSelection(toFront = false)); onDismiss() }
            MenuItem("Delete", "Del") { onAction(BoardAction.DeleteSelection); onDismiss() }
        }
    }
}

@Composable
private fun MenuItem(text: String, shortcut: String?, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(text, style = SyncBoardTheme.typography.body) },
        onClick = onClick,
        trailingIcon = shortcut?.let { { Text(it, style = SyncBoardTheme.typography.caption, color = SyncBoardTheme.colors.onSurfaceMuted) } },
    )
}

/** Participants: a bottom sheet on phones, a 320dp right panel over the board on desktop. */
@Composable
internal fun ParticipantsSheet(state: BoardUiState, onCopy: (String) -> Unit, onAction: (BoardAction) -> Unit) {
    val spacing = SyncBoardTheme.spacing
    SbBottomSheet(onDismiss = { onAction(BoardAction.ClosePanel) }) {
        ParticipantsContent(state, onCopy, onAction, Modifier.padding(horizontal = spacing.sheetHorizontal).padding(bottom = spacing.lg).navigationBarsPadding())
    }
}

@Composable
internal fun ParticipantsPanel(state: BoardUiState, onCopy: (String) -> Unit, onAction: (BoardAction) -> Unit) {
    val spacing = SyncBoardTheme.spacing
    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        FloatingSurface(
            Modifier.align(Alignment.TopEnd).padding(top = 76.dp, end = spacing.chromeInset, bottom = spacing.chromeInset).width(PANEL_WIDTH).fillMaxHeight(),
            level = Elevation.Overlay,
        ) {
            Column(Modifier.padding(spacing.cardPadding)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Session", style = SyncBoardTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    SbIconButton(SbIcons.Close, "Close", { onAction(BoardAction.ClosePanel) }, size = 36.dp)
                }
                ParticipantsContent(state, onCopy, onAction, Modifier.weight(1f))
            }
        }
    }
}

internal val PANEL_WIDTH = 320.dp

@Composable
private fun ParticipantsContent(
    state: BoardUiState,
    onCopy: (String) -> Unit,
    onAction: (BoardAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    Column(modifier, verticalArrangement = Arrangement.spacedBy(spacing.itemGap)) {
        // Everything but the actions scrolls together, so the join info never squeezes the list.
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(spacing.itemGap)) {
            Text(state.title, style = SyncBoardTheme.typography.bodySmall, color = colors.onSurfaceMuted)
            state.joinLink?.let { JoinQrCode(it, state.title, state.showFirewallHint) }
            state.sessionAddress?.let { address ->
                Row(
                    Modifier.fillMaxWidth().clip(SyncBoardTheme.shapes.md).background(colors.surfaceVariant).padding(start = spacing.md, end = spacing.xs, top = spacing.sm, bottom = spacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.inlineGap),
                ) {
                    SbIcon(SbIcons.Wifi, null, tint = colors.onSurfaceMuted, size = 18.dp)
                    Column(Modifier.weight(1f)) {
                        if (address.host == HostAddress.LOOPBACK) {
                            Text("No network found", style = SyncBoardTheme.typography.label)
                            Text("Connect to Wi-Fi so others can join.", style = SyncBoardTheme.typography.caption, color = colors.onSurfaceMuted)
                        } else {
                            Text("Address for manual join", style = SyncBoardTheme.typography.caption, color = colors.onSurfaceMuted)
                            Text(address.toString(), style = SyncBoardTheme.typography.mono)
                            if (state.otherAddresses.isNotEmpty()) {
                                Text(
                                    "If that fails: " + state.otherAddresses.joinToString(", "),
                                    style = SyncBoardTheme.typography.caption,
                                    color = colors.onSurfaceMuted,
                                )
                            }
                        }
                    }
                    if (address.host != HostAddress.LOOPBACK) {
                        SbIconButton(SbIcons.Copy, "Copy address", { onCopy(address.toString()) }, size = 36.dp)
                    }
                }
            }
            if (state.isHost) state.sessionPin?.let { pin -> SessionPinRow(pin) }
            if (state.isHost) {
                SwitchRow(
                    "Follow me",
                    "Bring everyone to your view as you pan and zoom",
                    state.spotlightOn,
                    { onAction(BoardAction.SetSpotlight(it)) },
                )
                SwitchRow(
                    "Students can draw",
                    "Everyone now, and anyone who joins later",
                    state.studentsCanDraw,
                    { onAction(BoardAction.SetEveryoneCanDraw(it)) },
                )
            }
            OptionLabel("Participants · ${state.peers.size}")
            Column {
                state.peers.forEach { peer ->
                    val moderated = state.isHost && peer.role == SessionRole.Student
                    var menuOpen by remember(peer.id) { mutableStateOf(false) }
                    PersonRow(
                        avatar = peer.avatar(colors),
                        name = if (peer.isLocal) "${peer.name.value} (you)" else peer.name.value,
                        subtitle = peer.subtitle(),
                        // A right-click on a student's row opens the same menu as its overflow button.
                        modifier = if (moderated) Modifier.onSecondaryClick { menuOpen = true } else Modifier,
                    ) {
                        when {
                            peer.role == SessionRole.Host -> StatusChip("Host", ChipTone.Info)
                            moderated -> Row(verticalAlignment = Alignment.CenterVertically) {
                                SbSwitch(peer.canDraw, { onAction(BoardAction.SetPeerCanDraw(peer.id, it)) })
                                Box {
                                    SbIconButton(SbIcons.More, "More for ${peer.name.value}", { menuOpen = true }, size = 36.dp)
                                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }, containerColor = colors.surface) {
                                        val canPoint = peer.id in state.pointerPeers
                                        MenuItem(if (canPoint) "Disable laser pointer" else "Allow laser pointer", null) {
                                            menuOpen = false
                                            onAction(BoardAction.SetPeerCanPoint(peer.id, !canPoint))
                                        }
                                        MenuItem("Remove…", null) { menuOpen = false; onAction(BoardAction.RequestRemovePeer(peer.id)) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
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
            icon = SbIcons.Logout,
        )
    }
}

/** The session PIN, for the host to say aloud or project; never in the QR code (session-pin spec). */
@Composable
private fun SessionPinRow(pin: String) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    Row(
        Modifier.fillMaxWidth().clip(SyncBoardTheme.shapes.md).background(colors.surfaceVariant).padding(horizontal = spacing.md, vertical = spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.inlineGap),
    ) {
        SbIcon(SbIcons.Lock, null, tint = colors.onSurfaceMuted, size = 18.dp)
        Text("PIN", style = SyncBoardTheme.typography.caption, color = colors.onSurfaceMuted)
        Text(pin, style = SyncBoardTheme.typography.mono.copy(fontSize = SyncBoardTheme.typography.title.fontSize))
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

/** The host ends the session for everyone; a student only leaves, and may keep a copy first. */
@Composable
internal fun LeaveSessionDialog(isHost: Boolean, onAction: (BoardAction) -> Unit) {
    if (isHost) {
        BoardConfirmDialog(
            title = "End session?",
            body = "Everyone will be disconnected and keeps a view-only copy. The board stays saved on this device.",
            confirm = "End session",
            onConfirm = { onAction(BoardAction.ConfirmLeave) },
            onCancel = { onAction(BoardAction.CancelLeave) },
        )
    } else {
        StudentLeaveDialog(onAction)
    }
}

@Composable
private fun StudentLeaveDialog(onAction: (BoardAction) -> Unit) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    AlertDialog(
        onDismissRequest = { onAction(BoardAction.CancelLeave) },
        title = { Text("Leave session?", style = SyncBoardTheme.typography.title) },
        text = { Text("The board closes on this device.", style = SyncBoardTheme.typography.body) },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(spacing.inlineGap)) {
                SbButton("Save a copy and leave", { onAction(BoardAction.SaveCopyAndLeave) }, icon = SbIcons.Folder)
                Row(horizontalArrangement = Arrangement.spacedBy(spacing.inlineGap)) {
                    SbButton("Cancel", { onAction(BoardAction.CancelLeave) }, style = ButtonStyle.Ghost)
                    SbButton("Leave", { onAction(BoardAction.ConfirmLeave) }, style = ButtonStyle.Danger)
                }
            }
        },
        containerColor = colors.surface,
        shape = SyncBoardTheme.shapes.xl,
    )
}

/** "Remove Ada?": she is disconnected and can't come back to this session (session-moderation spec). */
@Composable
internal fun RemovePeerDialog(peer: Peer, onAction: (BoardAction) -> Unit) = BoardConfirmDialog(
    title = "Remove ${peer.name.value}?",
    body = "They can't rejoin this session.",
    confirm = "Remove",
    onConfirm = { onAction(BoardAction.ConfirmRemovePeer) },
    onCancel = { onAction(BoardAction.CancelRemovePeer) },
)

@Composable
internal fun ClearBoardDialog(onAction: (BoardAction) -> Unit) = BoardConfirmDialog(
    title = "Clear the board for everyone?",
    body = "Every item disappears from every device. You can undo this.",
    confirm = "Clear board",
    onConfirm = { onAction(BoardAction.ConfirmClearBoard) },
    onCancel = { onAction(BoardAction.CancelClearBoard) },
)

@Composable
private fun BoardConfirmDialog(title: String, body: String, confirm: String, onConfirm: () -> Unit, onCancel: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(title, style = SyncBoardTheme.typography.title) },
        text = { Text(body, style = SyncBoardTheme.typography.body) },
        confirmButton = { SbButton(confirm, onConfirm, style = ButtonStyle.Danger) },
        dismissButton = { SbButton("Cancel", onCancel, style = ButtonStyle.Ghost) },
        containerColor = SyncBoardTheme.colors.surface,
        shape = SyncBoardTheme.shapes.xl,
    )
}

/** "Ada joined", "12 people joined": small, below the peers, gone by itself (presence-notices spec). */
@Composable
internal fun PresenceToast(change: PresenceChange?, modifier: Modifier = Modifier) {
    if (change == null) return
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    FloatingSurface(modifier, shape = SyncBoardTheme.shapes.pill, level = Elevation.Overlay) {
        Row(
            Modifier.padding(horizontal = spacing.md, vertical = spacing.xs),
            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SbIcon(SbIcons.Users, null, tint = colors.onSurfaceMuted, size = 14.dp)
            Text(presenceText(change), style = SyncBoardTheme.typography.caption)
        }
    }
}

internal fun presenceText(change: PresenceChange): String = when (change) {
    is PresenceChange.Joined -> change.names.singleOrNull()?.let { "${it.value} joined" } ?: "${change.names.size} people joined"
    is PresenceChange.Left -> change.names.singleOrNull()?.let { "${it.value} left" } ?: "${change.names.size} people left"
    is PresenceChange.Mixed -> "${change.joined} joined · ${change.left} left"
}

/** A short notice ("The host turned off drawing") that dismisses itself. */
@Composable
internal fun BoardNoticeToast(notice: BoardNotice?, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    if (notice == null) return
    LaunchedEffect(notice) {
        delay(3_000)
        onDismiss()
    }
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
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
    FloatingSurface(modifier, shape = SyncBoardTheme.shapes.md, color = colors.onSurface) {
        Text(text, style = SyncBoardTheme.typography.bodySmall, color = colors.surface, modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.sm))
    }
}

/** Space the chrome covers, as a Rect of insets (left, top, right, bottom px), so "fit" keeps content clear of it. */
internal fun chromeInsets(expanded: Boolean, density: Float) = if (expanded) {
    Rect(88f * density, 72f * density, 24f * density, 24f * density)
} else {
    Rect(16f * density, 72f * density, 16f * density, 88f * density)
}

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
