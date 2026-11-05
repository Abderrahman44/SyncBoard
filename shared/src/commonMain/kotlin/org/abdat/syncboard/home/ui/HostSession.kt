package org.abdat.syncboard.home.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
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
import org.abdat.syncboard.designsystem.theme.Elevation
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme
import org.abdat.syncboard.home.presentation.HomeAction
import org.abdat.syncboard.home.presentation.HostFormUi
import org.abdat.syncboard.session.domain.LocalDevice
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.tooling.preview.Preview
import org.abdat.syncboard.designsystem.preview.PreviewDims
import org.abdat.syncboard.designsystem.preview.SyncBoardPreview
import org.abdat.syncboard.kernel.HostAddress
import org.abdat.syncboard.kernel.InvalidText
import org.abdat.syncboard.kernel.TextLimits
import org.abdat.syncboard.session.domain.DisplayName
import org.abdat.syncboard.session.domain.InvalidPin
import org.abdat.syncboard.session.domain.SessionPin
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import org.jetbrains.compose.resources.stringResource
import syncboard.shared.generated.resources.Res
import syncboard.shared.generated.resources.dismiss
import syncboard.shared.generated.resources.host_permission_body
import syncboard.shared.generated.resources.host_permission_title
import syncboard.shared.generated.resources.open_settings

/**
 * Hosting asks for a name, whether students can draw, and an optional PIN. The address is shown
 * up front as the manual-join fallback. A sheet on phones, a 480dp dialog on desktop.
 */
@Composable
internal fun HostSession(form: HostFormUi, device: LocalDevice, layoutMode: LayoutMode, onAction: (HomeAction) -> Unit) {
    val dismiss = { onAction(HomeAction.DismissHostForm) }
    // "Start session" asks for local-network access first (Android 17+) and for the hosting
    // notification (Android 13+); a refused network permission starts nothing (hosting-keep-alive spec).
    val access = rememberLocalNetworkAccess()
    var denied by remember { mutableStateOf(false) }
    val gated: (HomeAction) -> Unit = { action ->
        if (action == HomeAction.StartHosting) {
            access.request(forHosting = true) { granted -> if (granted) onAction(action) else denied = true }
        } else {
            onAction(action)
        }
    }
    when (layoutMode) {
        LayoutMode.Compact -> SbBottomSheet(dismiss) {
            HostSessionSheetContent(form, device, gated)
        }
        LayoutMode.Expanded -> Dialog(onDismissRequest = dismiss) {
            HostSessionDialogContent(form, device, gated)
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
internal fun HostSessionSheetContent(
    form: HostFormUi,
    device: LocalDevice,
    onAction: (HomeAction) -> Unit = {},
) {
    val spacing = SyncBoardTheme.spacing
    HostForm(
        form,
        device,
        onAction,
        Modifier
            .padding(horizontal = spacing.sheetHorizontal)
            .padding(bottom = spacing.lg)
            .navigationBarsPadding()
            .imePadding(),
    ) {
        SbButton("Start session", { onAction(HomeAction.StartHosting) }, Modifier.fillMaxWidth(), icon = SbIcons.Play, loading = form.isStarting, size = ButtonSize.Large)
    }
}

@Composable
internal fun HostSessionDialogContent(
    form: HostFormUi,
    device: LocalDevice,
    onAction: (HomeAction) -> Unit = {},
) {
    val dismiss = { onAction(HomeAction.DismissHostForm) }
    val spacing = SyncBoardTheme.spacing
    FloatingSurface(Modifier.width(480.dp), shape = SyncBoardTheme.shapes.xl, level = Elevation.Modal) {
        Column(Modifier.padding(spacing.dialogPadding)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Host a session", style = SyncBoardTheme.typography.title, modifier = Modifier.weight(1f))
                SbIconButton(SbIcons.Close, "Close", dismiss, size = 36.dp)
            }
            HostForm(form, device, onAction, showTitle = false) {
                Row(Modifier.fillMaxWidth().padding(top = spacing.sm), horizontalArrangement = Arrangement.spacedBy(spacing.inlineGap, Alignment.End)) {
                    SbButton("Cancel", dismiss, style = ButtonStyle.Ghost)
                    SbButton("Start session", { onAction(HomeAction.StartHosting) }, icon = SbIcons.Play, loading = form.isStarting)
                }
            }
        }
    }
}

@Composable
private fun HostForm(
    form: HostFormUi,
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
        if (showTitle) Text("Host a session", style = SyncBoardTheme.typography.title)
        Text(
            "Anyone on ${device.networkName ?: "this Wi-Fi"} will see it under Nearby.",
            style = SyncBoardTheme.typography.bodySmall,
            color = colors.onSurfaceMuted,
        )
        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            Text("Session name", style = SyncBoardTheme.typography.label, color = colors.onSurfaceMuted)
            SbTextField(
                value = form.name,
                onValueChange = { onAction(HomeAction.HostNameChanged(it)) },
                isError = form.nameError != null,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onAction(HomeAction.StartHosting) }),
            )
            when (form.nameError) {
                InvalidText.Reason.Blank -> FieldError("Give the session a name")
                InvalidText.Reason.TooLong -> FieldError("Keep it under ${TextLimits().sessionName} characters")
                InvalidText.Reason.BadCharacter -> FieldError("Use letters, numbers and punctuation only")
                null -> Unit
            }
        }
        SwitchRow(
            "Students can draw",
            "You can change this per student later",
            form.studentsCanDraw,
            { onAction(HomeAction.StudentsCanDrawChanged(it)) },
        )
        SwitchRow(
            "Require a PIN",
            "Students type it to join. It is never shown in the QR code.",
            form.pinEnabled,
            { onAction(HomeAction.HostPinEnabledChanged(it)) },
        )
        if (form.pinEnabled) {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                SbTextField(
                    value = form.pin,
                    onValueChange = { onAction(HomeAction.HostPinChanged(it)) },
                    placeholder = "4 to 6 digits",
                    isError = form.pinError != null,
                    mono = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { onAction(HomeAction.StartHosting) }),
                )
                when (form.pinError) {
                    InvalidPin.Reason.TooShort -> FieldError("Use at least ${SessionPin.MIN_LENGTH} digits")
                    InvalidPin.Reason.TooLong -> FieldError("Use at most ${SessionPin.MAX_LENGTH} digits")
                    InvalidPin.Reason.NotDigits -> FieldError("Use digits only")
                    null -> Unit
                }
            }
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
                    Text(
                        "If port 8080 is busy, the board's Session info shows the port actually used.",
                        style = SyncBoardTheme.typography.caption,
                        color = colors.onSurfaceMuted,
                    )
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

private fun sampleHostForm() = HostFormUi(
    name = "Linear Algebra 101",
    studentsCanDraw = true,
)

private fun sampleHostDevice() = LocalDevice(
    name = DisplayName.parse("Marie's iPad").getOrThrow(),
    address = HostAddress("192.168.1.42", 8080),
    networkName = "Classroom Wi-Fi",
)

@Preview(widthDp = PreviewDims.MOBILE_WIDTH)
@Composable
private fun HostSessionPreviewMobileLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    Box(Modifier.fillMaxWidth().background(SyncBoardTheme.colors.surface)) {
        HostSessionSheetContent(sampleHostForm(), sampleHostDevice())
    }
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH)
@Composable
private fun HostSessionPreviewMobileDark() = SyncBoardPreview(dark = true, LayoutMode.Compact) {
    Box(Modifier.fillMaxWidth().background(SyncBoardTheme.colors.surface)) {
        HostSessionSheetContent(sampleHostForm(), sampleHostDevice())
    }
}

@Preview(widthDp = PreviewDims.DESKTOP_DIALOG_WIDTH, heightDp = PreviewDims.DESKTOP_DIALOG_HEIGHT)
@Composable
private fun HostSessionPreviewDesktopLight() = SyncBoardPreview(dark = false, LayoutMode.Expanded) {
    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
        HostSessionDialogContent(sampleHostForm(), sampleHostDevice())
    }
}

@Preview(widthDp = PreviewDims.DESKTOP_DIALOG_WIDTH, heightDp = PreviewDims.DESKTOP_DIALOG_HEIGHT)
@Composable
private fun HostSessionPreviewDesktopDark() = SyncBoardPreview(dark = true, LayoutMode.Expanded) {
    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
        HostSessionDialogContent(sampleHostForm(), sampleHostDevice())
    }
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH)
@Composable
private fun HostSessionPreviewPinMobileLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    Box(Modifier.fillMaxWidth().background(SyncBoardTheme.colors.surface)) {
        HostSessionSheetContent(sampleHostForm().copy(pinEnabled = true, pin = "48", pinError = InvalidPin.Reason.TooShort), sampleHostDevice())
    }
}

@Preview(widthDp = PreviewDims.DESKTOP_DIALOG_WIDTH, heightDp = PreviewDims.DESKTOP_DIALOG_HEIGHT)
@Composable
private fun HostSessionPreviewPinDesktopDark() = SyncBoardPreview(dark = true, LayoutMode.Expanded) {
    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
        HostSessionDialogContent(sampleHostForm().copy(pinEnabled = true, pin = "4821"), sampleHostDevice())
    }
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH)
@Composable
private fun HostSessionPreviewNoNetwork() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    Box(Modifier.fillMaxWidth().background(SyncBoardTheme.colors.surface)) {
        HostSessionSheetContent(sampleHostForm(), sampleHostDevice().copy(address = HostAddress(HostAddress.LOOPBACK, 8080)))
    }
}
