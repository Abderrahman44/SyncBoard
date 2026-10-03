package org.abdat.syncboard.home.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.launch
import org.abdat.syncboard.designsystem.adaptive.LayoutMode
import org.abdat.syncboard.designsystem.adaptive.plainTextClipEntry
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

/**
 * Hosting asks two questions only: a name and whether students can draw. The address is shown up
 * front as the manual-join fallback. A sheet on phones, a 480dp dialog on desktop.
 */
@Composable
internal fun HostSession(form: HostFormUi, device: LocalDevice, layoutMode: LayoutMode, onAction: (HomeAction) -> Unit) {
    val dismiss = { onAction(HomeAction.DismissHostForm) }
    when (layoutMode) {
        LayoutMode.Compact -> SbBottomSheet(dismiss) {
            HostSessionSheetContent(form, device, onAction)
        }
        LayoutMode.Expanded -> Dialog(onDismissRequest = dismiss) {
            HostSessionDialogContent(form, device, onAction)
        }
    }
}

@Composable
internal fun HostSessionSheetContent(
    form: HostFormUi,
    device: LocalDevice,
    onAction: (HomeAction) -> Unit = {},
) {
    HostForm(form, device, onAction, Modifier.padding(horizontal = 20.dp).padding(bottom = 16.dp).navigationBarsPadding()) {
        SbButton("Start session", { onAction(HomeAction.StartHosting) }, Modifier.fillMaxWidth(), icon = SbIcons.Play, loading = form.isStarting, large = true)
    }
}

@Composable
internal fun HostSessionDialogContent(
    form: HostFormUi,
    device: LocalDevice,
    onAction: (HomeAction) -> Unit = {},
) {
    val dismiss = { onAction(HomeAction.DismissHostForm) }
    FloatingSurface(Modifier.width(480.dp), shape = SyncBoardTheme.shapes.xl, level = Elevation.Modal) {
        Column(Modifier.padding(24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Host a session", style = SyncBoardTheme.typography.title, modifier = Modifier.weight(1f))
                SbIconButton(SbIcons.Close, "Close", dismiss, size = 36.dp)
            }
            HostForm(form, device, onAction, showTitle = false) {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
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
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboard.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (showTitle) Text("Host a session", style = SyncBoardTheme.typography.title)
        Text(
            "Anyone on ${device.networkName ?: "this Wi-Fi"} will see it under Nearby.",
            style = SyncBoardTheme.typography.bodySmall,
            color = colors.onSurfaceMuted,
        )
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
        Row(
            Modifier.fillMaxWidth().clip(SyncBoardTheme.shapes.md).background(colors.surfaceVariant).padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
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
private fun HostSessionPreviewNoNetwork() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    Box(Modifier.fillMaxWidth().background(SyncBoardTheme.colors.surface)) {
        HostSessionSheetContent(sampleHostForm(), sampleHostDevice().copy(address = HostAddress(HostAddress.LOOPBACK, 8080)))
    }
}
