package org.abdat.syncboard.home.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import org.abdat.syncboard.designsystem.components.FieldError
import org.abdat.syncboard.designsystem.components.FloatingSurface
import org.abdat.syncboard.designsystem.components.initialsOf
import org.abdat.syncboard.designsystem.icons.SbIcon
import org.abdat.syncboard.designsystem.icons.SbIcons
import org.abdat.syncboard.designsystem.theme.BlockShadow
import org.abdat.syncboard.designsystem.theme.Elevation
import org.abdat.syncboard.designsystem.theme.block
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import org.abdat.syncboard.designsystem.adaptive.LayoutMode
import org.abdat.syncboard.designsystem.components.ButtonStyle
import org.abdat.syncboard.designsystem.components.SbButton
import org.abdat.syncboard.designsystem.preview.SyncBoardPreview
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme
import org.abdat.syncboard.home.presentation.HomeAction
import org.abdat.syncboard.home.presentation.JoinLinkPhase
import org.abdat.syncboard.home.presentation.JoinLinkUi
import org.abdat.syncboard.home.presentation.ManualJoinError
import org.abdat.syncboard.kernel.HostAddress
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import syncboard.shared.generated.resources.Res
import syncboard.shared.generated.resources.cancel
import syncboard.shared.generated.resources.join
import syncboard.shared.generated.resources.join_error_full
import syncboard.shared.generated.resources.join_error_invalid
import syncboard.shared.generated.resources.join_error_not_syncboard
import syncboard.shared.generated.resources.join_error_rejected
import syncboard.shared.generated.resources.join_error_removed
import syncboard.shared.generated.resources.join_error_unreachable
import syncboard.shared.generated.resources.join_error_version
import syncboard.shared.generated.resources.join_link_checking
import syncboard.shared.generated.resources.join_link_leaves_session
import syncboard.shared.generated.resources.join_link_participants
import syncboard.shared.generated.resources.join_link_title
import syncboard.shared.generated.resources.join_link_unnamed

/**
 * The confirmation every join link opens (join-link spec, screen 08): nothing connects before
 * Join. A dialog on both layouts, as in the mockup and roadmap §3.1.
 */
@Composable
internal fun JoinLinkDialog(link: JoinLinkUi, onAction: (HomeAction) -> Unit) {
    Dialog(onDismissRequest = { onAction(HomeAction.CancelJoinLink) }) {
        JoinLinkDialogContent(link, onAction)
    }
}

@Composable
internal fun JoinLinkDialogContent(link: JoinLinkUi, onAction: (HomeAction) -> Unit = {}) {
    val colors = SyncBoardTheme.colors
    val type = SyncBoardTheme.typography
    val spacing = SyncBoardTheme.spacing
    val ready = link.phase as? JoinLinkPhase.Ready
    val name = ready?.let { it.sessionName ?: stringResource(Res.string.join_link_unnamed) }
    FloatingSurface(Modifier.widthIn(max = 440.dp).fillMaxWidth(), shape = SyncBoardTheme.shapes.xl, level = Elevation.Modal, color = colors.chrome) {
        Column(Modifier.padding(spacing.dialogPadding), verticalArrangement = Arrangement.spacedBy(spacing.lg)) {
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.md), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(64.dp + BlockShadow).block(SyncBoardTheme.shapes.md, fill = colors.accentLive),
                    contentAlignment = Alignment.Center,
                ) {
                    if (name != null) {
                        Text(initialsOf(name), style = type.titleSmall, color = colors.onAccent, modifier = Modifier.padding(end = BlockShadow, bottom = BlockShadow))
                    } else {
                        SbIcon(SbIcons.Link, null, tint = colors.onAccent, modifier = Modifier.padding(end = BlockShadow, bottom = BlockShadow))
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(spacing.xxs)) {
                    // The name the host reports about itself, never the one written in the link.
                    Text(name?.let { "Join $it?" } ?: stringResource(Res.string.join_link_title), style = type.title, maxLines = 2)
                    when (val phase = link.phase) {
                        JoinLinkPhase.Checking -> Row(horizontalArrangement = Arrangement.spacedBy(spacing.inlineGap), verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = colors.primary)
                            Text(stringResource(Res.string.join_link_checking, link.address.toString()), style = type.bodySmall, color = colors.onSurfaceMuted)
                        }
                        is JoinLinkPhase.Ready -> Text(
                            pluralStringResource(Res.plurals.join_link_participants, phase.participants, phase.participants, link.address.toString()),
                            style = type.bodySmall,
                            color = colors.onSurfaceMuted,
                        )
                        is JoinLinkPhase.Failed -> Unit
                    }
                }
            }
            Column(
                Modifier
                    .fillMaxWidth()
                    .block(SyncBoardTheme.shapes.md, fill = colors.surface)
                    .padding(end = BlockShadow, bottom = BlockShadow)
                    .padding(horizontal = spacing.md, vertical = spacing.sm),
            ) {
                Text("FROM THE LINK", style = type.caption, color = colors.onSurfaceMuted)
                Text(link.address.toString(), style = type.mono.copy(fontSize = type.body.fontSize))
            }
            (link.phase as? JoinLinkPhase.Failed)?.let { FieldError(stringResource(failureMessage(it.reason))) }
            if (link.leavesCurrentSession) {
                Row(horizontalArrangement = Arrangement.spacedBy(spacing.inlineGap), verticalAlignment = Alignment.CenterVertically) {
                    SbIcon(SbIcons.Logout, null, tint = colors.onSurfaceMuted, size = 18.dp)
                    Text(stringResource(Res.string.join_link_leaves_session), style = type.bodySmall, color = colors.onSurfaceMuted)
                }
            }
            DialogActions {
                SbButton(stringResource(Res.string.cancel), { onAction(HomeAction.CancelJoinLink) }, style = ButtonStyle.Secondary)
                SbButton(
                    stringResource(Res.string.join),
                    { onAction(HomeAction.ConfirmJoinLink) },
                    enabled = link.phase is JoinLinkPhase.Ready,
                    loading = link.isConnecting,
                )
            }
        }
    }
}

private fun failureMessage(reason: ManualJoinError) = when (reason) {
    ManualJoinError.InvalidFormat -> Res.string.join_error_invalid
    ManualJoinError.Unreachable -> Res.string.join_error_unreachable
    ManualJoinError.NotSyncBoard -> Res.string.join_error_not_syncboard
    ManualJoinError.VersionMismatch -> Res.string.join_error_version
    ManualJoinError.Full -> Res.string.join_error_full
    ManualJoinError.Rejected -> Res.string.join_error_rejected
    ManualJoinError.Removed -> Res.string.join_error_removed
}

private val previewAddress = HostAddress("192.168.1.20", 8080)

@Preview
@Composable
private fun JoinLinkReadyPreviewLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    JoinLinkDialogContent(JoinLinkUi(previewAddress, JoinLinkPhase.Ready("Physics 2B", 12), leavesCurrentSession = true))
}

@Preview
@Composable
private fun JoinLinkFailedPreviewDark() = SyncBoardPreview(dark = true, LayoutMode.Compact) {
    JoinLinkDialogContent(JoinLinkUi(previewAddress, JoinLinkPhase.Failed(ManualJoinError.NotSyncBoard)))
}
