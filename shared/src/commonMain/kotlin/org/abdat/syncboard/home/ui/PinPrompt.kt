package org.abdat.syncboard.home.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.window.Dialog
import org.abdat.syncboard.designsystem.adaptive.LayoutMode
import org.abdat.syncboard.designsystem.components.ButtonStyle
import org.abdat.syncboard.designsystem.components.FieldError
import org.abdat.syncboard.designsystem.components.SbBottomSheet
import org.abdat.syncboard.designsystem.components.SbButton
import org.abdat.syncboard.designsystem.components.SbTextField
import org.abdat.syncboard.designsystem.preview.PreviewDims
import org.abdat.syncboard.designsystem.preview.SyncBoardPreview
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme
import org.abdat.syncboard.home.presentation.HomeAction
import org.abdat.syncboard.home.presentation.JoinTarget
import org.abdat.syncboard.home.presentation.PinPromptUi
import org.abdat.syncboard.kernel.SessionId

/**
 * Asks for the session PIN before connecting (session-pin spec): a sheet on phones, a dialog on
 * desktop. Digits only; "Join" waits for 4 of them. A wrong PIN clears the field and says so.
 */
@Composable
internal fun PinPrompt(prompt: PinPromptUi, layoutMode: LayoutMode, onAction: (HomeAction) -> Unit) {
    val cancel = { onAction(HomeAction.CancelPin) }
    val spacing = SyncBoardTheme.spacing
    when (layoutMode) {
        LayoutMode.Compact -> SbBottomSheet(cancel) {
            PinPromptContent(
                prompt,
                onAction,
                Modifier
                    .padding(horizontal = spacing.sheetHorizontal)
                    .padding(bottom = spacing.lg)
                    .navigationBarsPadding()
                    .imePadding(),
                showTitle = true,
            )
        }
        LayoutMode.Expanded -> Dialog(onDismissRequest = cancel) {
            LibraryDialogFrame(TITLE, onClose = cancel) {
                PinPromptContent(prompt, onAction, showTitle = false)
            }
        }
    }
}

@Composable
internal fun PinPromptContent(prompt: PinPromptUi, onAction: (HomeAction) -> Unit = {}, modifier: Modifier = Modifier, showTitle: Boolean = true) {
    val colors = SyncBoardTheme.colors
    val type = SyncBoardTheme.typography
    val spacing = SyncBoardTheme.spacing
    val submit = { onAction(HomeAction.SubmitPin) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(spacing.itemGap)) {
        if (showTitle) Text(TITLE, style = type.title)
        Text(
            prompt.sessionName?.let { "“$it” asks for a PIN. Ask the host for it." } ?: "This session asks for a PIN. Ask the host for it.",
            style = type.bodySmall,
            color = colors.onSurfaceMuted,
        )
        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            SbTextField(
                value = prompt.pin,
                onValueChange = { onAction(HomeAction.PromptPinChanged(it)) },
                modifier = Modifier.fillMaxWidth(),
                placeholder = "4 to 6 digits",
                isError = prompt.wrongPin,
                mono = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { if (prompt.canSubmit) submit() }),
            )
            if (prompt.wrongPin) FieldError("Wrong PIN. After 5 wrong tries, wait a minute before trying again.")
        }
        DialogActions {
            SbButton("Cancel", { onAction(HomeAction.CancelPin) }, style = ButtonStyle.Ghost)
            SbButton("Join", submit, enabled = prompt.canSubmit, loading = prompt.isConnecting)
        }
    }
}

private const val TITLE = "Enter the session PIN"

private val samplePrompt = PinPromptUi(JoinTarget.Nearby(SessionId("robotics-club")), "Robotics club", pin = "24")

@Preview(widthDp = PreviewDims.MOBILE_WIDTH)
@Composable
private fun PinPromptPreviewMobileLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    Box(Modifier.fillMaxWidth().background(SyncBoardTheme.colors.surface).padding(vertical = SyncBoardTheme.spacing.lg)) {
        PinPromptContent(samplePrompt, modifier = Modifier.padding(horizontal = SyncBoardTheme.spacing.sheetHorizontal))
    }
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH)
@Composable
private fun PinPromptPreviewWrongDark() = SyncBoardPreview(dark = true, LayoutMode.Compact) {
    Box(Modifier.fillMaxWidth().background(SyncBoardTheme.colors.surface).padding(vertical = SyncBoardTheme.spacing.lg)) {
        PinPromptContent(samplePrompt.copy(pin = "", wrongPin = true), modifier = Modifier.padding(horizontal = SyncBoardTheme.spacing.sheetHorizontal))
    }
}

@Preview(widthDp = PreviewDims.DESKTOP_DIALOG_WIDTH, heightDp = PreviewDims.DESKTOP_DIALOG_HEIGHT)
@Composable
private fun PinPromptPreviewDesktopLight() = SyncBoardPreview(dark = false, LayoutMode.Expanded) {
    Box(Modifier.padding(SyncBoardTheme.spacing.dialogPadding)) {
        LibraryDialogFrame(TITLE, onClose = {}) { PinPromptContent(samplePrompt.copy(pin = "2468"), showTitle = false) }
    }
}

@Preview(widthDp = PreviewDims.DESKTOP_DIALOG_WIDTH, heightDp = PreviewDims.DESKTOP_DIALOG_HEIGHT)
@Composable
private fun PinPromptPreviewDesktopDark() = SyncBoardPreview(dark = true, LayoutMode.Expanded) {
    Box(Modifier.padding(SyncBoardTheme.spacing.dialogPadding)) {
        LibraryDialogFrame(TITLE, onClose = {}) { PinPromptContent(samplePrompt.copy(pin = "2468", isConnecting = true), showTitle = false) }
    }
}
