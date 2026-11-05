package org.abdat.syncboard.home.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.launch
import org.abdat.syncboard.designsystem.adaptive.LayoutMode
import org.abdat.syncboard.designsystem.adaptive.plainTextClipEntry
import org.abdat.syncboard.designsystem.components.ButtonSize
import org.abdat.syncboard.designsystem.components.ButtonStyle
import org.abdat.syncboard.designsystem.components.FieldError
import org.abdat.syncboard.designsystem.components.FloatingSurface
import org.abdat.syncboard.designsystem.components.SbBottomSheet
import org.abdat.syncboard.designsystem.components.SbButton
import org.abdat.syncboard.designsystem.components.SbIconButton
import org.abdat.syncboard.designsystem.components.SbTextField
import org.abdat.syncboard.designsystem.components.SwitchRow
import org.abdat.syncboard.designsystem.icons.SbIcon
import org.abdat.syncboard.designsystem.icons.SbIcons
import org.abdat.syncboard.designsystem.preview.PreviewDims
import org.abdat.syncboard.designsystem.preview.SyncBoardPreview
import org.abdat.syncboard.designsystem.theme.Elevation
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme
import org.abdat.syncboard.home.presentation.HomeAction
import org.abdat.syncboard.home.presentation.HostGameFormUi
import org.abdat.syncboard.kernel.HostAddress
import org.abdat.syncboard.kernel.InvalidText
import org.abdat.syncboard.kernel.TextLimits
import org.abdat.syncboard.session.domain.DisplayName
import org.abdat.syncboard.session.domain.InvalidPin
import org.abdat.syncboard.session.domain.LocalDevice
import org.abdat.syncboard.session.domain.SessionPin
import org.jetbrains.compose.resources.stringResource
import syncboard.shared.generated.resources.Res
import syncboard.shared.generated.resources.dismiss
import syncboard.shared.generated.resources.host_permission_body
import syncboard.shared.generated.resources.host_permission_title
import syncboard.shared.generated.resources.open_settings

/**
 * Hosting a Draw & Guess game asks for a session name and an optional PIN. A sheet on phones,
 * a 480dp dialog on desktop.
 */
@Composable
internal fun HostGameSession(form: HostGameFormUi, device: LocalDevice, layoutMode: LayoutMode, onAction: (HomeAction) -> Unit) {
    val dismiss = { onAction(HomeAction.DismissHostGameForm) }
    val access = rememberLocalNetworkAccess()
    var denied by remember { mutableStateOf(false) }
    val gated: (HomeAction) -> Unit = { action ->
        if (action == HomeAction.SubmitHostGame) {
            access.request(forHosting = true) { granted -> if (granted) onAction(action) else denied = true }
        } else {
            onAction(action)
        }
    }
    when (layoutMode) {
        LayoutMode.Compact -> SbBottomSheet(dismiss) {
            HostGameSessionSheetContent(form, device, gated)
        }
        LayoutMode.Expanded -> Dialog(onDismissRequest = dismiss) {
            HostGameSessionDialogContent(form, device, gated)
        }
    }
    if (denied) {
        Dialog(onDismissRequest = { denied = false }) {
            LibraryDialogFrame(stringResource(Res.string.host_permission_title), onClose = { denied = false }) {
                Text(stringResource(Res.string.host_permission_body), style = SyncBoardTheme.typography.body, color = SyncBoardTheme.colors.onSurfaceMuted)
                DialogActions {
                    SbButton(stringResource(Res.string.dismiss), { denied = false }, style = ButtonStyle.Ghost)
                    if (access.canOpenSettings) {
                        SbButton(stringResource(Res.string.open_settings), { denied = false; access.openSettings() })
                    }
                }
            }
        }
    }
}

@Composable
internal fun HostGameSessionSheetContent(
    form: HostGameFormUi,
    device: LocalDevice,
    onAction: (HomeAction) -> Unit = {},
) {
    val spacing = SyncBoardTheme.spacing
    HostGameForm(
        form,
        device,
        onAction,
        Modifier
            .padding(horizontal = spacing.sheetHorizontal)
            .padding(bottom = spacing.lg)
            .navigationBarsPadding()
            .imePadding(),
    ) {
        SbButton("Open lobby", { onAction(HomeAction.SubmitHostGame) }, Modifier.fillMaxWidth(), icon = SbIcons.Play, loading = form.isStarting, size = ButtonSize.Large)
    }
}

@Composable
internal fun HostGameSessionDialogContent(
    form: HostGameFormUi,
    device: LocalDevice,
    onAction: (HomeAction) -> Unit = {},
) {
    val dismiss = { onAction(HomeAction.DismissHostGameForm) }
    val spacing = SyncBoardTheme.spacing
    FloatingSurface(Modifier.width(480.dp), shape = SyncBoardTheme.shapes.xl, level = Elevation.Modal) {
        Column(Modifier.padding(spacing.dialogPadding)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Host a game", style = SyncBoardTheme.typography.title, modifier = Modifier.weight(1f))
                SbIconButton(SbIcons.Close, "Close", dismiss, size = 36.dp)
            }
            HostGameForm(form, device, onAction, showTitle = false) {
                Row(Modifier.fillMaxWidth().padding(top = spacing.sm), horizontalArrangement = Arrangement.spacedBy(spacing.inlineGap, Alignment.End)) {
                    SbButton("Cancel", dismiss, style = ButtonStyle.Ghost)
                    SbButton("Open lobby", { onAction(HomeAction.SubmitHostGame) }, icon = SbIcons.Play, loading = form.isStarting)
                }
            }
        }
    }
}

@Composable
private fun HostGameForm(
    form: HostGameFormUi,
    device: LocalDevice,
    onAction: (HomeAction) -> Unit,
    modifier: Modifier = Modifier,
    showTitle: Boolean = true,
    actions: @Composable () -> Unit,
) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboard.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(spacing.itemGap)) {
        if (showTitle) Text("Host a game", style = SyncBoardTheme.typography.title)
        Text(
            "Anyone on ${device.networkName ?: "this Wi-Fi"} will see it under Nearby.",
            style = SyncBoardTheme.typography.bodySmall,
            color = colors.onSurfaceMuted,
        )
        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            Text("Game name", style = SyncBoardTheme.typography.label, color = colors.onSurfaceMuted)
            SbTextField(
                value = form.name,
                onValueChange = { onAction(HomeAction.HostGameNameChanged(it)) },
                isError = form.nameError != null,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onAction(HomeAction.SubmitHostGame) }),
            )
            when (form.nameError) {
                InvalidText.Reason.Blank -> FieldError("Give the game a name")
                InvalidText.Reason.TooLong -> FieldError("Keep it under ${TextLimits().sessionName} characters")
                InvalidText.Reason.BadCharacter -> FieldError("Use letters, numbers and punctuation only")
                null -> Unit
            }
        }
        SwitchRow(
            "Require a PIN",
            "Players type it to join. It is never shown in the QR code.",
            form.pinEnabled,
            { onAction(HomeAction.HostGamePinEnabledChanged(it)) },
        )
        if (form.pinEnabled) {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                SbTextField(
                    value = form.pin,
                    onValueChange = { onAction(HomeAction.HostGamePinChanged(it)) },
                    placeholder = "4 to 6 digits",
                    isError = form.pinError != null,
                    mono = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { onAction(HomeAction.SubmitHostGame) }),
                )
                when (form.pinError) {
                    InvalidPin.Reason.TooShort -> FieldError("Use at least ${SessionPin.MIN_LENGTH} digits")
                    InvalidPin.Reason.TooLong -> FieldError("Use at most ${SessionPin.MAX_LENGTH} digits")
                    InvalidPin.Reason.NotDigits -> FieldError("Use digits only")
                    null -> Unit
                }
            }
        }
        form.error?.let {
            FieldError(it)
        }
        Row(
            Modifier.fillMaxWidth().clip(SyncBoardTheme.shapes.md).background(colors.surfaceVariant).padding(start = spacing.md, end = spacing.xs, top = spacing.sm, bottom = spacing.sm),
            horizontalArrangement = Arrangement.spacedBy(spacing.inlineGap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SbIcon(SbIcons.Info, null, tint = colors.info, size = 20.dp)
            Column(Modifier.weight(1f)) {
                if (device.isOnNetwork) {
                    Text("Others join by typing this address", style = SyncBoardTheme.typography.bodySmall, color = colors.onSurfaceMuted)
                    Text(device.address.toString(), style = SyncBoardTheme.typography.mono)
                } else {
                    Text("No network found", style = SyncBoardTheme.typography.label)
                    Text("Connect to Wi-Fi so others can join.", style = SyncBoardTheme.typography.bodySmall, color = colors.onSurfaceMuted)
                }
            }
            if (device.isOnNetwork) {
                SbIconButton(SbIcons.Copy, "Copy address", { scope.launch { clipboard.setClipEntry(plainTextClipEntry(device.address.toString())) } }, size = 36.dp)
            }
        }
        actions()
    }
}

private fun sampleHostGameForm() = HostGameFormUi(
    name = "Draw & Guess",
)

private fun sampleHostGameDevice() = LocalDevice(
    name = DisplayName.parse("Marie's iPad").getOrThrow(),
    address = HostAddress("192.168.1.42", 8080),
    networkName = "Classroom Wi-Fi",
)

@Preview(widthDp = PreviewDims.MOBILE_WIDTH)
@Composable
private fun HostGameSessionPreviewMobileLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    Box(Modifier.fillMaxWidth().background(SyncBoardTheme.colors.surface)) {
        HostGameSessionSheetContent(sampleHostGameForm(), sampleHostGameDevice())
    }
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH)
@Composable
private fun HostGameSessionPreviewMobileDark() = SyncBoardPreview(dark = true, LayoutMode.Compact) {
    Box(Modifier.fillMaxWidth().background(SyncBoardTheme.colors.surface)) {
        HostGameSessionSheetContent(sampleHostGameForm(), sampleHostGameDevice())
    }
}

@Preview(widthDp = PreviewDims.DESKTOP_DIALOG_WIDTH, heightDp = PreviewDims.DESKTOP_DIALOG_HEIGHT)
@Composable
private fun HostGameSessionPreviewDesktopLight() = SyncBoardPreview(dark = false, LayoutMode.Expanded) {
    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
        HostGameSessionDialogContent(sampleHostGameForm(), sampleHostGameDevice())
    }
}

@Preview(widthDp = PreviewDims.DESKTOP_DIALOG_WIDTH, heightDp = PreviewDims.DESKTOP_DIALOG_HEIGHT)
@Composable
private fun HostGameSessionPreviewDesktopDark() = SyncBoardPreview(dark = true, LayoutMode.Expanded) {
    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
        HostGameSessionDialogContent(sampleHostGameForm(), sampleHostGameDevice())
    }
}
