package org.abdat.syncboard.home.ui

import androidx.compose.foundation.layout.Arrangement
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

/** The confirmation every join link opens (join-link spec): nothing connects before Join. */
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
    LibraryDialogFrame(stringResource(Res.string.join_link_title), onClose = { onAction(HomeAction.CancelJoinLink) }) {
        when (val phase = link.phase) {
            JoinLinkPhase.Checking -> Row(horizontalArrangement = Arrangement.spacedBy(spacing.inlineGap), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = colors.primary)
                Text(stringResource(Res.string.join_link_checking, link.address.toString()), style = type.body, color = colors.onSurfaceMuted)
            }
            is JoinLinkPhase.Ready -> {
                // The name the host reports about itself, never the one written in the link.
                Text(phase.sessionName ?: stringResource(Res.string.join_link_unnamed), style = type.titleSmall)
                Text(
                    pluralStringResource(Res.plurals.join_link_participants, phase.participants, phase.participants, link.address.toString()),
                    style = type.bodySmall,
                    color = colors.onSurfaceMuted,
                )
            }
            is JoinLinkPhase.Failed -> Text(stringResource(failureMessage(phase.reason)), style = type.body, color = colors.error)
        }
        if (link.leavesCurrentSession) {
            Text(stringResource(Res.string.join_link_leaves_session), style = type.bodySmall, color = colors.onSurfaceMuted)
        }
        DialogActions {
            SbButton(stringResource(Res.string.cancel), { onAction(HomeAction.CancelJoinLink) }, style = ButtonStyle.Ghost)
            SbButton(
                stringResource(Res.string.join),
                { onAction(HomeAction.ConfirmJoinLink) },
                enabled = link.phase is JoinLinkPhase.Ready,
                loading = link.isConnecting,
            )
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
