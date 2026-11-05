package org.abdat.syncboard.home.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import org.abdat.syncboard.board.domain.BoardSummary
import org.abdat.syncboard.board.domain.BoardTitle
import org.abdat.syncboard.board.ui.BoardThumbnail
import org.abdat.syncboard.discovery.domain.DiscoveryBlock
import org.abdat.syncboard.discovery.domain.NearbySession
import org.abdat.syncboard.designsystem.adaptive.LayoutMode
import org.abdat.syncboard.designsystem.adaptive.LocalLayoutMode
import org.abdat.syncboard.designsystem.components.AvatarData
import org.abdat.syncboard.designsystem.components.BoardCard
import org.abdat.syncboard.designsystem.components.ButtonStyle
import org.abdat.syncboard.designsystem.components.ChipTone
import org.abdat.syncboard.designsystem.components.EmptyState
import org.abdat.syncboard.designsystem.components.FieldError
import org.abdat.syncboard.designsystem.components.SbButton
import org.abdat.syncboard.designsystem.components.SbFab
import org.abdat.syncboard.designsystem.components.SbIconButton
import org.abdat.syncboard.designsystem.components.SbTextField
import org.abdat.syncboard.designsystem.components.SegmentedTabs
import org.abdat.syncboard.designsystem.components.SessionCard
import org.abdat.syncboard.designsystem.components.SessionCardStatus
import org.abdat.syncboard.designsystem.components.StatusChip
import org.abdat.syncboard.designsystem.components.initialsOf
import org.abdat.syncboard.designsystem.icons.SbIcon
import org.abdat.syncboard.designsystem.icons.SbIcons
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme
import org.abdat.syncboard.home.presentation.HomeAction
import org.abdat.syncboard.home.presentation.HomeTab
import org.abdat.syncboard.home.presentation.HomeUiState
import org.abdat.syncboard.home.presentation.HomeViewModel
import org.abdat.syncboard.home.presentation.JoinStatus
import org.abdat.syncboard.home.presentation.ManualJoinError
import org.abdat.syncboard.home.presentation.NearbySessionUi
import androidx.compose.ui.tooling.preview.Preview
import org.abdat.syncboard.designsystem.preview.PreviewDims
import org.abdat.syncboard.designsystem.preview.SyncBoardPreview
import org.jetbrains.compose.resources.stringResource
import syncboard.shared.generated.resources.Res
import syncboard.shared.generated.resources.join_error_full
import syncboard.shared.generated.resources.join_error_rejected
import syncboard.shared.generated.resources.join_error_removed
import syncboard.shared.generated.resources.join_error_version
import syncboard.shared.generated.resources.nearby_blocked_permission_body
import syncboard.shared.generated.resources.nearby_blocked_title
import syncboard.shared.generated.resources.nearby_blocked_unavailable_body
import syncboard.shared.generated.resources.nearby_hotspot_hint
import syncboard.shared.generated.resources.nearby_opt_in_action
import syncboard.shared.generated.resources.nearby_opt_in_body
import syncboard.shared.generated.resources.nearby_opt_in_title
import syncboard.shared.generated.resources.nearby_qr_hint
import syncboard.shared.generated.resources.open_settings
import syncboard.shared.generated.resources.session_needs_newer
import syncboard.shared.generated.resources.session_needs_older
import syncboard.shared.generated.resources.session_not_responding
import org.abdat.syncboard.kernel.HostAddress
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.SessionId
import org.abdat.syncboard.session.domain.DisplayName
import org.abdat.syncboard.session.domain.LocalDevice
import org.abdat.syncboard.session.domain.Session
import org.abdat.syncboard.session.domain.SessionName
import org.jetbrains.compose.resources.DrawableResource

/**
 * Home / Lobby: nearby LAN sessions and boards saved on this device, with one primary action,
 * Host. No sign-in, no paywall, no bottom navigation (app-screens spec).
 */
@Composable
fun HomeScreen(viewModel: HomeViewModel, connectAi: (@Composable (onClose: () -> Unit) -> Unit)? = null) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val onAction: (HomeAction) -> Unit = viewModel::onAction
    val importBoard = rememberBoardFiles(state.pendingExport, onAction)
    var connectAiOpen by remember { mutableStateOf(false) }
    HomeScreenContent(state, onAction, importBoard, onConnectAi = connectAi?.let { { connectAiOpen = true } })
    if (connectAiOpen) connectAi?.invoke { connectAiOpen = false }
}

/**
 * [onImport] opens the platform file picker; previews leave it empty. [onConnectAi] opens the
 * Connect AI panel; it is null where there is none (Android, iOS), so no control points at it.
 */
@Composable
fun HomeScreenContent(state: HomeUiState, onAction: (HomeAction) -> Unit = {}, onImport: () -> Unit = {}, onConnectAi: (() -> Unit)? = null) {
    val layoutMode = LocalLayoutMode.current
    val spacing = SyncBoardTheme.spacing
    Box(Modifier.fillMaxSize()) {
        when (layoutMode) {
            LayoutMode.Compact -> HomeCompact(state, onAction, onImport, onConnectAi)
            LayoutMode.Expanded -> HomeExpanded(state, onAction, onImport, onConnectAi)
        }
        ImportErrorToast(
            state.importError,
            onDismiss = { onAction(HomeAction.DismissImportError) },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(
                    bottom = if (layoutMode == LayoutMode.Compact) 88.dp else spacing.xl,
                    start = spacing.screenHorizontal,
                    end = spacing.screenHorizontal,
                ),
        )
    }
    state.hostForm?.let { form ->
        HostSession(form, state.device, layoutMode, onAction)
    }
    state.hostGameForm?.let { form ->
        HostGameSession(form, state.device, layoutMode, onAction)
    }
    state.rename?.let { RenameBoardDialog(it, onAction) }
    state.deleteConfirmation?.let { DeleteBoardDialog(it, onAction) }
    // The PIN prompt takes the join link's place while it is open (design D6).
    state.joinLink?.takeIf { state.pinPrompt == null }?.let { JoinLinkDialog(it, onAction) }
    state.pinPrompt?.let { PinPrompt(it, layoutMode, onAction) }
}

/** Phones: two tabs replace a bottom bar; Nearby is first because joining a class is the common task. */
@Composable
private fun HomeCompact(state: HomeUiState, onAction: (HomeAction) -> Unit, onImport: () -> Unit, onConnectAi: (() -> Unit)?) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    Box(Modifier.fillMaxSize().background(colors.chrome).windowInsetsPadding(WindowInsets.safeDrawing).imePadding()) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.padding(start = spacing.screenHorizontal, end = spacing.xs, top = spacing.xs, bottom = 0.dp), verticalAlignment = Alignment.CenterVertically) {
                AppMark(Modifier.weight(1f).padding(vertical = spacing.sm))
                SbIconButton(SbIcons.Palette, "Draw & Guess", { onAction(HomeAction.OpenHostGameForm) }, size = 48.dp)
                SbIconButton(SbIcons.Text, "Quiz Game", { onAction(HomeAction.OpenQuizSetup) }, size = 48.dp)
                TopBarMenu(state.isImporting, onImport, onConnectAi)
            }
            SegmentedTabs(
                persistentListOf(HomeTab.Nearby, HomeTab.MyBoards),
                state.tab,
                { onAction(HomeAction.SelectTab(it)) },
                { tab -> if (tab == HomeTab.Nearby) "Nearby · ${state.sessions.size}" else "My boards · ${state.boards.size}" },
                Modifier.fillMaxWidth().padding(horizontal = spacing.screenHorizontal),
                fill = true,
            )
            val listPadding = PaddingValues(
                start = spacing.screenHorizontal,
                top = spacing.screenVertical,
                end = spacing.screenHorizontal,
                bottom = 96.dp,
            )
            when (state.tab) {
                HomeTab.Nearby -> NearbyList(state, onAction, Modifier.weight(1f), contentPadding = listPadding)
                HomeTab.MyBoards -> BoardGrid(state.boards, columns = GridCells.Fixed(2), onAction, Modifier.weight(1f), listPadding, onImport = onImport)
            }
        }
        SbFab("Host", SbIcons.Broadcast, { onAction(HomeAction.OpenHostForm) }, Modifier.align(Alignment.BottomEnd).padding(spacing.screenHorizontal))
    }
}

/**
 * Desktop and tablets: the sidebar picks the main view; nearby sessions stay visible on the right
 * while browsing boards, so joining is never more than one click away.
 */
@Composable
private fun HomeExpanded(state: HomeUiState, onAction: (HomeAction) -> Unit, onImport: () -> Unit, onConnectAi: (() -> Unit)?) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    val centerSides = if (state.tab == HomeTab.MyBoards) {
        WindowInsetsSides.Vertical
    } else {
        WindowInsetsSides.Vertical + WindowInsetsSides.End
    }
    Row(Modifier.fillMaxSize().background(colors.chrome)) {
        Sidebar(state, onAction, onConnectAi, Modifier.width(240.dp).fillMaxHeight())
        Column(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(centerSides))
                .imePadding()
                .padding(horizontal = spacing.screenHorizontal),
        ) {
            Row(Modifier.fillMaxWidth().padding(top = spacing.screenVertical, bottom = spacing.lg), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(if (state.tab == HomeTab.MyBoards) "My boards" else "Nearby sessions", style = SyncBoardTheme.typography.display)
                    Text(
                        if (state.tab == HomeTab.MyBoards) "Saved on this device · open any board to continue offline or host it."
                        else "Sessions on ${state.networkName ?: "this network"} appear here on their own.",
                        style = SyncBoardTheme.typography.bodySmall,
                        color = colors.onSurfaceMuted,
                    )
                }
                SbButton("Host a session", { onAction(HomeAction.OpenHostForm) }, icon = SbIcons.Broadcast)
            }
            when (state.tab) {
                HomeTab.MyBoards -> BoardGrid(
                    state.boards, GridCells.Adaptive(200.dp), onAction, Modifier.fillMaxSize(), PaddingValues(bottom = spacing.screenVertical),
                    showNewBoard = true, onImport = onImport, isImporting = state.isImporting,
                )
                HomeTab.Nearby -> NearbyList(state, onAction, Modifier.fillMaxSize(), PaddingValues(bottom = spacing.screenVertical))
            }
        }
        if (state.tab == HomeTab.MyBoards) {
            NearbyColumn(state, onAction, Modifier.width(320.dp).fillMaxHeight())
        }
    }
}

/** Compact has no room for an Import tile or a sidebar, so Import and Connect AI live in the top bar's menu (app-screens spec). */
@Composable
private fun TopBarMenu(isImporting: Boolean, onImport: () -> Unit, onConnectAi: (() -> Unit)?) {
    var open by remember { mutableStateOf(false) }
    Box {
        SbIconButton(SbIcons.More, "More options", { open = true }, size = 48.dp, enabled = !isImporting)
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = SyncBoardTheme.colors.surface) {
            LibraryMenuItem("Import board", SbIcons.Folder, { open = false; onImport() })
            onConnectAi?.let { LibraryMenuItem("Connect AI", SbIcons.Link, { open = false; it() }) }
        }
    }
}

@Composable
private fun AppMark(modifier: Modifier = Modifier) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.inlineGap)) {
        Box(Modifier.size(32.dp).clip(SyncBoardTheme.shapes.md).background(colors.primary), contentAlignment = Alignment.Center) {
            SbIcon(SbIcons.Broadcast, null, tint = colors.onPrimary, size = 20.dp)
        }
        Text("SyncBoard", style = SyncBoardTheme.typography.title)
    }
}

@Composable
private fun Sidebar(state: HomeUiState, onAction: (HomeAction) -> Unit, onConnectAi: (() -> Unit)?, modifier: Modifier) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    val startSides = WindowInsetsSides.Vertical + WindowInsetsSides.Start
    Column(
        modifier
            .background(colors.surface)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(startSides))
            .padding(spacing.lg),
        verticalArrangement = Arrangement.spacedBy(spacing.xs),
    ) {
        AppMark(Modifier.padding(bottom = spacing.lg))
        NavItem("My boards", SbIcons.Grid, state.boards.size, state.tab == HomeTab.MyBoards) { onAction(HomeAction.SelectTab(HomeTab.MyBoards)) }
        NavItem("Nearby", SbIcons.Wifi, state.sessions.size, state.tab == HomeTab.Nearby) { onAction(HomeAction.SelectTab(HomeTab.Nearby)) }
        NavItem("Draw & Guess", SbIcons.Palette, count = null, selected = false, role = Role.Button) { onAction(HomeAction.OpenHostGameForm) }
        NavItem("Quiz Game", SbIcons.Text, count = null, selected = false, role = Role.Button) { onAction(HomeAction.OpenQuizSetup) }
        Spacer(Modifier.weight(1f))
        onConnectAi?.let { NavItem("Connect AI", SbIcons.Link, count = null, selected = false, role = Role.Button, onClick = it) }
        Row(
            Modifier.fillMaxWidth().clip(SyncBoardTheme.shapes.md).background(colors.surfaceVariant).padding(spacing.md),
            horizontalArrangement = Arrangement.spacedBy(spacing.inlineGap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SbIcon(SbIcons.Monitor, null, tint = colors.onSurfaceMuted, size = 20.dp)
            Column {
                Text("This device", style = SyncBoardTheme.typography.caption, color = colors.onSurfaceMuted)
                Text(state.device.name.value, style = SyncBoardTheme.typography.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (state.device.isOnNetwork) state.device.address.host else "No network", style = SyncBoardTheme.typography.caption.copy(fontFamily = SyncBoardTheme.typography.mono.fontFamily), color = colors.onSurfaceMuted)
            }
        }
    }
}

@Composable
private fun NavItem(label: String, icon: DrawableResource, count: Int?, selected: Boolean, role: Role = Role.Tab, onClick: () -> Unit) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    Row(
        Modifier
            .fillMaxWidth()
            .clip(SyncBoardTheme.shapes.md)
            .background(if (selected) colors.primaryContainer else colors.surface)
            .clickable(role = role, onClick = onClick)
            .padding(horizontal = spacing.md, vertical = spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SbIcon(icon, null, tint = if (selected) colors.primary else colors.onSurfaceMuted, size = 20.dp)
        Text(label, style = SyncBoardTheme.typography.label, color = if (selected) colors.onPrimaryContainer else colors.onSurface, modifier = Modifier.weight(1f))
        if (count != null) Text("$count", style = SyncBoardTheme.typography.caption, color = colors.onSurfaceMuted)
    }
}

@Composable
private fun ScanningHeader(state: HomeUiState, modifier: Modifier = Modifier) {
    val spacing = SyncBoardTheme.spacing
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.inlineGap)) {
        if (state.isScanning) StatusChip("Scanning this Wi-Fi…", ChipTone.Success, dot = true, pulsing = true)
        Spacer(Modifier.weight(1f))
        state.networkName?.let { network ->
            SbIcon(SbIcons.Wifi, null, tint = SyncBoardTheme.colors.onSurfaceMuted, size = 16.dp)
            Text(network, style = SyncBoardTheme.typography.bodySmall, color = SyncBoardTheme.colors.onSurfaceMuted)
        }
    }
}

@Composable
private fun NearbyList(state: HomeUiState, onAction: (HomeAction) -> Unit, modifier: Modifier, contentPadding: PaddingValues) {
    val spacing = SyncBoardTheme.spacing
    LazyColumn(modifier, contentPadding = contentPadding, verticalArrangement = Arrangement.spacedBy(spacing.itemGap)) {
        item(key = "header") { ScanningHeader(state) }
        nearbyNotice(state)?.let { notice -> item(key = "notice") { NearbyNotice(notice, onAction) } }
        items(state.sessions, key = { it.session.id.value }) { item ->
            NearbySessionCard(item, dense = false, onAction)
        }
        item(key = "manual") { ManualJoin(state, onAction) }
    }
}

/** The always-visible Nearby column of the Expanded home. */
@Composable
private fun NearbyColumn(state: HomeUiState, onAction: (HomeAction) -> Unit, modifier: Modifier) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    val endSides = WindowInsetsSides.Vertical + WindowInsetsSides.End
    Column(
        modifier
            .background(colors.surface)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(endSides))
            .imePadding()
            .padding(spacing.lg),
        verticalArrangement = Arrangement.spacedBy(spacing.itemGap),
    ) {
        Text("Nearby sessions", style = SyncBoardTheme.typography.titleSmall)
        ScanningHeader(state)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            nearbyNotice(state)?.let { NearbyNotice(it, onAction) }
            state.sessions.forEach { NearbySessionCard(it, dense = true, onAction) }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.outlineVariant))
        ManualJoin(state.copy(isManualJoinOpen = true), onAction)
    }
}

@Composable
private fun NearbySessionCard(item: NearbySessionUi, dense: Boolean, onAction: (HomeAction) -> Unit) {
    val colors = SyncBoardTheme.colors
    val session = item.session
    val note = when {
        item.compatibility == NearbySession.Compatibility.NeedsNewerApp -> stringResource(Res.string.session_needs_newer)
        item.compatibility == NearbySession.Compatibility.NeedsOlderApp -> stringResource(Res.string.session_needs_older)
        !item.reachable -> stringResource(Res.string.session_not_responding)
        else -> null
    }
    SessionCard(
        title = session.name.value,
        subtitle = "${session.hostName.value} · ${session.participantCount} ${if (session.participantCount == 1) "person" else "people"}",
        avatar = AvatarData(session.id.value, initialsOf(session.hostName.value), colors.presence(session.id.value.hashCode())),
        status = when {
            item.compatibility != NearbySession.Compatibility.Compatible -> SessionCardStatus.Incompatible
            item.status == JoinStatus.Connecting -> SessionCardStatus.Joining
            item.status == JoinStatus.Failed -> SessionCardStatus.Failed
            item.requiresPin -> SessionCardStatus.Locked
            else -> SessionCardStatus.Idle
        },
        onJoin = { onAction(HomeAction.Join(session.id)) },
        dense = dense,
        note = note,
        failureText = when (item.failure) {
            ManualJoinError.Removed -> stringResource(Res.string.join_error_removed)
            ManualJoinError.Full -> stringResource(Res.string.join_error_full)
            ManualJoinError.VersionMismatch -> stringResource(Res.string.join_error_version)
            ManualJoinError.Rejected -> stringResource(Res.string.join_error_rejected)
            else -> null
        },
    )
}

/** What Nearby shows instead of (or before) session cards; at most one at a time. */
private enum class NearbyNoticeKind { OptIn, PermissionDenied, Unavailable, NothingFound }

private fun nearbyNotice(state: HomeUiState): NearbyNoticeKind? = when {
    !state.nearbyEnabled -> NearbyNoticeKind.OptIn
    state.discoveryBlocked == DiscoveryBlock.PermissionDenied -> NearbyNoticeKind.PermissionDenied
    state.discoveryBlocked == DiscoveryBlock.Unavailable -> NearbyNoticeKind.Unavailable
    state.scanFoundNothing -> NearbyNoticeKind.NothingFound
    else -> null
}

/** Every empty state offers the next step; manual entry always stays below it. */
@Composable
private fun NearbyNotice(kind: NearbyNoticeKind, onAction: (HomeAction) -> Unit) {
    val access = rememberLocalNetworkAccess()
    val muted = SyncBoardTheme.colors.onSurfaceMuted
    when (kind) {
        NearbyNoticeKind.OptIn -> EmptyState(
            icon = SbIcons.Wifi,
            title = stringResource(Res.string.nearby_opt_in_title),
            body = stringResource(Res.string.nearby_opt_in_body),
            modifier = Modifier.fillMaxWidth(),
        ) {
            // The permission prompt follows this tap, never app launch (design D9). A denial comes back as PermissionDenied.
            SbButton(stringResource(Res.string.nearby_opt_in_action), {
                access.request(forHosting = false) { onAction(HomeAction.EnableNearby) }
            }, style = ButtonStyle.Tonal, icon = SbIcons.Wifi)
        }
        NearbyNoticeKind.PermissionDenied, NearbyNoticeKind.Unavailable -> EmptyState(
            icon = SbIcons.Wifi,
            title = stringResource(Res.string.nearby_blocked_title),
            body = stringResource(
                if (kind == NearbyNoticeKind.PermissionDenied) Res.string.nearby_blocked_permission_body else Res.string.nearby_blocked_unavailable_body,
            ),
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (kind == NearbyNoticeKind.PermissionDenied && access.canOpenSettings) {
                SbButton(stringResource(Res.string.open_settings), access::openSettings, style = ButtonStyle.Tonal)
            }
        }
        NearbyNoticeKind.NothingFound -> EmptyState(
            icon = SbIcons.Wifi,
            title = "No sessions on this Wi-Fi yet",
            body = "Make sure both devices are on the same network. Guest networks often block devices from seeing each other.",
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(Res.string.nearby_qr_hint), style = SyncBoardTheme.typography.bodySmall, color = muted, textAlign = TextAlign.Center)
            Text(stringResource(Res.string.nearby_hotspot_hint), style = SyncBoardTheme.typography.bodySmall, color = muted, textAlign = TextAlign.Center)
            SbButton("Host a session", { onAction(HomeAction.OpenHostForm) }, style = ButtonStyle.Tonal, icon = SbIcons.Broadcast)
        }
    }
}

/** Fallback when multicast is blocked: `ipv4:port`, validated before connecting. */
@Composable
private fun ManualJoin(state: HomeUiState, onAction: (HomeAction) -> Unit) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    val scanner = rememberQrScannerLauncher { scanned ->
        val link = org.abdat.syncboard.discovery.domain.JoinLink.parse(scanned.trim())
        if (link != null) {
            org.abdat.syncboard.app.DeepLinkInbox.deliver(scanned.trim())
        } else {
            onAction(HomeAction.ManualAddressChanged(scanned.trim()))
            onAction(HomeAction.SubmitManualAddress)
        }
    }
    if (!state.isManualJoinOpen) {
        Row(
            Modifier.fillMaxWidth().clip(SyncBoardTheme.shapes.md).clickable(role = Role.Button) { onAction(HomeAction.OpenManualJoin) }.padding(spacing.md),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SbIcon(if (scanner.isAvailable) SbIcons.Qr else SbIcons.Link, null, tint = colors.primary, size = 18.dp)
            Spacer(Modifier.width(spacing.inlineGap))
            Text(if (scanner.isAvailable) "Scan QR code or enter address" else "Enter IP or QR link manually", style = SyncBoardTheme.typography.label, color = colors.primary)
        }
        return
    }
    val join = state.manualJoin
    Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
        Text("Enter IP or QR link manually", style = SyncBoardTheme.typography.label, color = colors.onSurfaceMuted)
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.inlineGap), verticalAlignment = Alignment.CenterVertically) {
            SbTextField(
                value = join.input,
                onValueChange = { onAction(HomeAction.ManualAddressChanged(it)) },
                modifier = Modifier.weight(1f),
                placeholder = "192.168.1.24:8080 or syncboard://join?...",
                isError = join.error != null,
                mono = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { onAction(HomeAction.SubmitManualAddress) }),
            )
            if (scanner.isAvailable) {
                SbIconButton(SbIcons.Qr, "Scan QR code", { scanner.launch() }, size = 40.dp)
            }
            SbButton("Join", { onAction(HomeAction.SubmitManualAddress) }, style = ButtonStyle.Secondary, enabled = join.input.isNotBlank(), loading = join.isConnecting)
        }
        when (join.error) {
            ManualJoinError.InvalidFormat -> FieldError("Use the format 192.168.1.24:8080")
            ManualJoinError.Unreachable -> FieldError("Couldn't reach a host at that address. Check that both devices are on the same Wi-Fi and that the host's firewall allows the port.")
            ManualJoinError.NotSyncBoard -> FieldError("Something answered, but it is not a SyncBoard session. Check the port.")
            ManualJoinError.VersionMismatch -> FieldError("The host runs a different version of SyncBoard. Update both apps.")
            ManualJoinError.Full -> FieldError("This session is full.")
            ManualJoinError.Rejected -> FieldError("The host didn't let you join.")
            ManualJoinError.Removed -> FieldError(stringResource(Res.string.join_error_removed))
            null -> Unit
        }
    }
}

@Composable
private fun BoardGrid(
    boards: List<BoardSummary>,
    columns: GridCells,
    onAction: (HomeAction) -> Unit,
    modifier: Modifier,
    contentPadding: PaddingValues,
    showNewBoard: Boolean = false,
    onImport: () -> Unit = {},
    isImporting: Boolean = false,
) {
    val spacing = SyncBoardTheme.spacing
    LazyVerticalGrid(
        columns = columns,
        modifier = modifier,
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(spacing.itemGap),
        verticalArrangement = Arrangement.spacedBy(spacing.itemGap),
    ) {
        if (showNewBoard) {
            item(key = "new", span = { GridItemSpan(1) }) { NewBoardTile(onAction) }
            item(key = "import", span = { GridItemSpan(1) }) { ImportBoardTile(isImporting, onImport) }
        }
        if (boards.isEmpty() && !showNewBoard) {
            item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                EmptyState(SbIcons.Grid, "No boards yet", "Boards you create or host are saved here and work offline.") {
                    SbButton("New board", { onAction(HomeAction.NewBoard) }, style = ButtonStyle.Tonal, icon = SbIcons.Add)
                    SbButton("Import board", onImport, style = ButtonStyle.Ghost, icon = SbIcons.Folder)
                }
            }
        }
        items(boards, key = { it.id.value }) { board ->
            BoardCard(
                title = board.title.value,
                subtitle = editedLabel(board.editedAtEpochMillis),
                live = board.isLive,
                onClick = { onAction(HomeAction.OpenBoard(board.id)) },
                menu = { BoardCardMenu(board, onAction) },
            ) {
                val preview = remember(board.preview) { board.preview.toImmutableList() }
                BoardThumbnail(preview)
            }
        }
    }
}

@Composable
private fun NewBoardTile(onAction: (HomeAction) -> Unit) = ActionTile("New board", SbIcons.Add) { onAction(HomeAction.NewBoard) }

@Composable
private fun ImportBoardTile(isImporting: Boolean, onImport: () -> Unit) =
    ActionTile(if (isImporting) "Importing…" else "Import board", SbIcons.Folder, enabled = !isImporting, onClick = onImport)

@Composable
private fun ActionTile(label: String, icon: DrawableResource, enabled: Boolean = true, onClick: () -> Unit) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    Column(
        Modifier
            .fillMaxWidth()
            .height(170.dp)
            .clip(SyncBoardTheme.shapes.lg)
            .border(1.5.dp, colors.outline, SyncBoardTheme.shapes.lg)
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = label, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.size(40.dp).clip(SyncBoardTheme.shapes.pill).background(colors.primaryContainer), contentAlignment = Alignment.Center) {
            SbIcon(icon, null, tint = colors.primary)
        }
        Spacer(Modifier.height(spacing.sm))
        Text(label, style = SyncBoardTheme.typography.label, color = colors.onSurfaceMuted)
    }
}

/** "Edited 2 h ago" — coarse on purpose; exact times add noise. */
@OptIn(ExperimentalTime::class)
private fun editedLabel(editedAtEpochMillis: Long): String {
    val elapsed = (Clock.System.now().toEpochMilliseconds() - editedAtEpochMillis).coerceAtLeast(0)
    val minutes = elapsed / 60_000
    val hours = minutes / 60
    val days = hours / 24
    return when {
        minutes < 1 -> "Edited just now"
        minutes < 60 -> "Edited $minutes min ago"
        hours < 24 -> "Edited $hours h ago"
        days == 1L -> "Edited yesterday"
        days < 7 -> "Edited $days days ago"
        else -> "Edited ${days / 7} ${if (days / 7 == 1L) "week" else "weeks"} ago"
    }
}

private fun sampleHomeDevice() = LocalDevice(
    name = DisplayName.parse("Amina's Device").getOrThrow(),
    address = HostAddress("192.168.1.15", 8080),
    networkName = "Campus Wi-Fi",
)

private fun sampleHomeStatePopulated() = HomeUiState(
    device = sampleHomeDevice(),
    tab = HomeTab.Nearby,
    isScanning = false,
    sessions = persistentListOf(
        NearbySessionUi(
            Session(
                id = SessionId("sess-1"),
                name = SessionName.parse("Linear Algebra 101").getOrThrow(),
                hostName = DisplayName.parse("Marie").getOrThrow(),
                participantCount = 12,
                address = HostAddress("192.168.1.42", 8080),
                boardId = BoardId("b1"),
                studentsCanDraw = true,
            ),
            JoinStatus.Idle,
        ),
        NearbySessionUi(
            Session(
                id = SessionId("sess-2"),
                name = SessionName.parse("Physics Lab - Mechanics").getOrThrow(),
                hostName = DisplayName.parse("Prof. Chen").getOrThrow(),
                participantCount = 6,
                address = HostAddress("192.168.1.55", 8080),
                boardId = BoardId("b2"),
                studentsCanDraw = false,
            ),
            JoinStatus.Connecting,
        ),
    ),
    boards = persistentListOf(
        BoardSummary(BoardId("b1"), BoardTitle.parse("Vectors & Planes").getOrThrow(), 1727788800000L, false, persistentListOf()),
        BoardSummary(BoardId("b2"), BoardTitle.parse("Complex Analysis").getOrThrow(), 1727702400000L, false, persistentListOf()),
    ),
)

private fun sampleHomeStateEmpty() = HomeUiState(
    device = sampleHomeDevice(),
    tab = HomeTab.Nearby,
    isScanning = false,
    scanFoundNothing = true,
    sessions = persistentListOf(),
    boards = persistentListOf(),
)

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun HomeScreenPreviewMobilePopulatedLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    HomeScreenContent(sampleHomeStatePopulated())
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun HomeScreenPreviewMobilePopulatedDark() = SyncBoardPreview(dark = true, LayoutMode.Compact) {
    HomeScreenContent(sampleHomeStatePopulated())
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun HomeScreenPreviewDesktopPopulatedLight() = SyncBoardPreview(dark = false, LayoutMode.Expanded) {
    HomeScreenContent(sampleHomeStatePopulated())
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun HomeScreenPreviewDesktopPopulatedDark() = SyncBoardPreview(dark = true, LayoutMode.Expanded) {
    HomeScreenContent(sampleHomeStatePopulated())
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun HomeScreenPreviewMobileEmptyLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    HomeScreenContent(sampleHomeStateEmpty())
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun HomeScreenPreviewDesktopEmptyLight() = SyncBoardPreview(dark = false, LayoutMode.Expanded) {
    HomeScreenContent(sampleHomeStateEmpty())
}
