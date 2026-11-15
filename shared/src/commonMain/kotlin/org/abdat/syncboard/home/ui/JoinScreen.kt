package org.abdat.syncboard.home.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import org.abdat.syncboard.designsystem.theme.Elevation
import org.abdat.syncboard.designsystem.components.SbTile
import org.abdat.syncboard.designsystem.components.FloatingSurface
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import org.abdat.syncboard.designsystem.adaptive.LayoutMode
import org.abdat.syncboard.designsystem.adaptive.LocalLayoutMode
import org.abdat.syncboard.designsystem.components.AvatarData
import org.abdat.syncboard.designsystem.components.ButtonStyle
import org.abdat.syncboard.designsystem.components.ChipTone
import org.abdat.syncboard.designsystem.components.EmptyState
import org.abdat.syncboard.designsystem.components.FieldError
import org.abdat.syncboard.designsystem.components.SbButton
import org.abdat.syncboard.designsystem.components.SbIconButton
import org.abdat.syncboard.designsystem.components.SbTextField
import org.abdat.syncboard.designsystem.components.SbTopBar
import org.abdat.syncboard.designsystem.components.SessionCard
import org.abdat.syncboard.designsystem.components.SessionCardStatus
import org.abdat.syncboard.designsystem.components.StatusChip
import org.abdat.syncboard.designsystem.components.initialsOf
import org.abdat.syncboard.designsystem.icons.SbIcon
import org.abdat.syncboard.designsystem.icons.SbIcons
import org.abdat.syncboard.designsystem.preview.PreviewDims
import org.abdat.syncboard.designsystem.preview.SyncBoardPreview
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme
import org.abdat.syncboard.discovery.domain.DiscoveryBlock
import org.abdat.syncboard.discovery.domain.NearbySession
import org.abdat.syncboard.home.presentation.HomeAction
import org.abdat.syncboard.home.presentation.HomeUiState
import org.abdat.syncboard.home.presentation.HomeViewModel
import org.abdat.syncboard.home.presentation.JoinStatus
import org.abdat.syncboard.home.presentation.ManualJoinError
import org.abdat.syncboard.home.presentation.NearbySessionUi
import org.abdat.syncboard.session.domain.LocalDevice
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

/**
 * Join: nearby LAN sessions, the opt-in, permission and empty states, and manual IP join, with a
 * Back block (app-screens spec "Join screen"). It shares Home's view model (design D1).
 */
@Composable
fun JoinScreen(viewModel: HomeViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    NavigationBackHandler(rememberNavigationEventState(NavigationEventInfo.None), onBackCompleted = onBack)
    JoinScreenContent(state, viewModel::onAction, onBack)
}

@Composable
fun JoinScreenContent(state: HomeUiState, onAction: (HomeAction) -> Unit = {}, onBack: () -> Unit = {}) {
    val layoutMode = LocalLayoutMode.current
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    when (layoutMode) {
        LayoutMode.Compact -> Column(Modifier.fillMaxSize().background(colors.chrome).windowInsetsPadding(WindowInsets.safeDrawing).imePadding()) {
            SbTopBar(
                "Join a session",
                Modifier.padding(horizontal = spacing.screenHorizontal, vertical = spacing.sm),
                onBack = onBack,
                subtitle = state.networkName,
            )
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                NearbyList(
                    state,
                    onAction,
                    Modifier.widthIn(max = JoinListMaxWidth).fillMaxSize(),
                    PaddingValues(horizontal = spacing.screenHorizontal, vertical = spacing.screenVertical),
                    showTiles = true,
                )
            }
        }
        // Expanded: a dialog over Home, which stays composed behind the scrim (design D11).
        LayoutMode.Expanded -> Box(
            Modifier
                .fillMaxSize()
                .background(colors.scrim)
                .clickable(interactionSource = null, indication = null, onClick = onBack),
            contentAlignment = Alignment.Center,
        ) {
            FloatingSurface(
                Modifier
                    .width(JoinDialogWidth)
                    .fillMaxHeight(0.86f)
                    .clickable(interactionSource = null, indication = null) {},
                shape = SyncBoardTheme.shapes.xl,
                level = Elevation.Modal,
                color = colors.chrome,
            ) {
                Column(Modifier.padding(top = spacing.dialogPadding)) {
                    Row(Modifier.padding(horizontal = spacing.dialogPadding), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Join a session", style = SyncBoardTheme.typography.title)
                            state.networkName?.let { Text(it, style = SyncBoardTheme.typography.bodySmall, color = colors.onSurfaceMuted) }
                        }
                        SbIconButton(SbIcons.Close, "Close", onBack, style = ButtonStyle.Secondary)
                    }
                    NearbyList(
                        state,
                        onAction,
                        Modifier.fillMaxSize(),
                        PaddingValues(spacing.dialogPadding),
                        showTiles = true,
                    )
                }
            }
        }
    }
    state.pinPrompt?.let { PinPrompt(it, layoutMode, onAction) }
    // "Host one" in the nothing-found state opens the Host sheet here.
    HostSheet(state, layoutMode, onAction)
}

private val JoinDialogWidth = 520.dp

/**
 * Scan QR (sun, where a scanner exists) and Type IP (screen 04). A scanned join link goes through
 * the join-link confirmation; a scanned plain address joins like a typed one.
 */
@Composable
private fun JoinTiles(state: HomeUiState, onAction: (HomeAction) -> Unit) {
    val colors = SyncBoardTheme.colors
    val scanner = rememberJoinScanner(onAction)
    Row(horizontalArrangement = Arrangement.spacedBy(SyncBoardTheme.spacing.blockGap)) {
        if (scanner.isAvailable) {
            SbTile("Scan QR", SbIcons.Qr, colors.accentGame, { scanner.launch() }, Modifier.weight(1f), status = "Point at the board")
        }
        SbTile(
            "Type IP",
            SbIcons.Link,
            colors.surface,
            { onAction(HomeAction.OpenManualJoin) },
            Modifier.weight(1f),
            status = if (state.isManualJoinOpen) "Type it below" else "Like 192.168.1.24:8080",
        )
    }
}

@Composable
private fun rememberJoinScanner(onAction: (HomeAction) -> Unit): QrScannerLauncher = rememberQrScannerLauncher { scanned ->
    val link = org.abdat.syncboard.discovery.domain.JoinLink.parse(scanned.trim())
    if (link != null) {
        org.abdat.syncboard.app.DeepLinkInbox.deliver(scanned.trim())
    } else {
        onAction(HomeAction.ManualAddressChanged(scanned.trim()))
        onAction(HomeAction.SubmitManualAddress)
    }
}

private val JoinListMaxWidth = 720.dp

/** "Found on this Wi-Fi" with a Scanning chip while discovery runs (screen 04). */
@Composable
private fun ScanningHeader(state: HomeUiState, modifier: Modifier = Modifier) {
    val spacing = SyncBoardTheme.spacing
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.inlineGap)) {
        Text("Found on this Wi-Fi", style = SyncBoardTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        if (state.isScanning && state.nearbyEnabled) StatusChip("Scanning", ChipTone.Success, dot = true, pulsing = true, small = true)
    }
}

@Composable
internal fun NearbyList(
    state: HomeUiState,
    onAction: (HomeAction) -> Unit,
    modifier: Modifier,
    contentPadding: PaddingValues,
    showTiles: Boolean = false,
) {
    val spacing = SyncBoardTheme.spacing
    LazyColumn(modifier, contentPadding = contentPadding, verticalArrangement = Arrangement.spacedBy(spacing.itemGap)) {
        if (showTiles) item(key = "tiles") { JoinTiles(state, onAction) }
        item(key = "header") { ScanningHeader(state, Modifier.padding(top = if (showTiles) spacing.sm else 0.dp)) }
        nearbyNotice(state)?.let { notice -> item(key = "notice") { NearbyNotice(notice, onAction) } }
        items(state.sessions, key = { it.session.id.value }) { item ->
            NearbySessionCard(item, dense = false, onAction)
        }
        item(key = "manual") { ManualJoin(state, onAction) }
        item(key = "device") { DeviceCard(state.device) }
    }
}

/** The always-visible Nearby column of the Expanded home: content, not navigation. */
@Composable
internal fun NearbyColumn(state: HomeUiState, onAction: (HomeAction) -> Unit, modifier: Modifier) {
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
        ScanningHeader(state)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            nearbyNotice(state)?.let { NearbyNotice(it, onAction) }
            state.sessions.forEach { NearbySessionCard(it, dense = true, onAction) }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.outlineVariant))
        ManualJoin(state.copy(isManualJoinOpen = true), onAction)
        DeviceCard(state.device)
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
    val scanner = rememberJoinScanner(onAction)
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

/** This device's name and LAN address (it used to sit in the desktop sidebar). */
@Composable
internal fun DeviceCard(device: LocalDevice, modifier: Modifier = Modifier) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    Row(
        modifier.fillMaxWidth().clip(SyncBoardTheme.shapes.md).background(colors.surfaceVariant).padding(spacing.md),
        horizontalArrangement = Arrangement.spacedBy(spacing.inlineGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SbIcon(SbIcons.Monitor, null, tint = colors.onSurfaceMuted, size = 20.dp)
        Column {
            Text("This device", style = SyncBoardTheme.typography.caption, color = colors.onSurfaceMuted)
            Text(device.name.value, style = SyncBoardTheme.typography.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (device.isOnNetwork) device.address.host else "No network",
                style = SyncBoardTheme.typography.caption.copy(fontFamily = SyncBoardTheme.typography.mono.fontFamily),
                color = colors.onSurfaceMuted,
            )
        }
    }
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun JoinScreenPreviewMobileLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    JoinScreenContent(sampleHomeStatePopulated())
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun JoinScreenPreviewMobileDark() = SyncBoardPreview(dark = true, LayoutMode.Compact) {
    JoinScreenContent(sampleHomeStatePopulated())
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun JoinScreenPreviewDesktopLight() = SyncBoardPreview(dark = false, LayoutMode.Expanded) {
    JoinScreenContent(sampleHomeStatePopulated())
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun JoinScreenPreviewDesktopDark() = SyncBoardPreview(dark = true, LayoutMode.Expanded) {
    JoinScreenContent(sampleHomeStatePopulated())
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun JoinScreenPreviewMobileEmptyLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    JoinScreenContent(sampleHomeStateEmpty())
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun JoinScreenPreviewMobileBlockedDark() = SyncBoardPreview(dark = true, LayoutMode.Compact) {
    JoinScreenContent(sampleHomeStateEmpty().copy(discoveryBlocked = DiscoveryBlock.PermissionDenied, scanFoundNothing = false))
}
