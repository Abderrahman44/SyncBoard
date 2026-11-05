package org.abdat.syncboard.home.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.abdat.syncboard.designsystem.adaptive.LayoutMode
import org.abdat.syncboard.designsystem.components.ButtonStyle
import org.abdat.syncboard.designsystem.components.FieldError
import org.abdat.syncboard.designsystem.components.PinKeypad
import org.abdat.syncboard.designsystem.components.PinMaxLength
import org.abdat.syncboard.designsystem.components.PinSlots
import org.abdat.syncboard.designsystem.components.SbButton
import org.abdat.syncboard.designsystem.components.SbTopBar
import org.abdat.syncboard.designsystem.icons.SbIcon
import org.abdat.syncboard.designsystem.icons.SbIcons
import org.abdat.syncboard.designsystem.preview.PreviewDims
import org.abdat.syncboard.designsystem.preview.SyncBoardPreview
import org.abdat.syncboard.designsystem.theme.BlockShadow
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme
import org.abdat.syncboard.designsystem.theme.block
import org.abdat.syncboard.home.presentation.HomeAction
import org.abdat.syncboard.home.presentation.JoinTarget
import org.abdat.syncboard.home.presentation.PinPromptUi
import org.abdat.syncboard.kernel.SessionId

private const val WRONG_PIN = "Wrong PIN. After 5 wrong tries, wait a minute before trying again."

/**
 * Asks for the session PIN before connecting (session-pin spec, screen 06, design D7). Compact: a
 * full screen with the keypad, whose bottom-right key is Join. Expanded: a dialog where the
 * keyboard types into the slots (soft keyboard on tablets) and Enter submits; no on-screen keypad.
 * Nothing submits by itself, because the PIN can be 4, 5 or 6 digits.
 */
@Composable
internal fun PinPrompt(prompt: PinPromptUi, layoutMode: LayoutMode, onAction: (HomeAction) -> Unit) {
    val cancel = { onAction(HomeAction.CancelPin) }
    when (layoutMode) {
        LayoutMode.Compact -> Dialog(onDismissRequest = cancel, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            PinPromptFullScreen(prompt, onAction)
        }
        LayoutMode.Expanded -> Dialog(onDismissRequest = cancel) {
            LibraryDialogFrame(TITLE, onClose = cancel) {
                PinPromptKeyboard(prompt, onAction)
            }
        }
    }
}

@Composable
internal fun PinPromptFullScreen(prompt: PinPromptUi, onAction: (HomeAction) -> Unit = {}) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    Column(
        Modifier
            .fillMaxSize()
            .background(colors.chrome)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = spacing.screenHorizontal, vertical = spacing.sm),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spacing.lg),
    ) {
        SbTopBar(TITLE, onBack = { onAction(HomeAction.CancelPin) }, subtitle = prompt.sessionName)
        LockBlock()
        Text(HINT, style = SyncBoardTheme.typography.body, color = colors.onSurfaceMuted, textAlign = TextAlign.Center)
        PinKeypad(
            value = prompt.pin,
            onValueChange = { onAction(HomeAction.PromptPinChanged(it)) },
            onSubmit = { onAction(HomeAction.SubmitPin) },
            error = if (prompt.wrongPin) WRONG_PIN else null,
            submitting = prompt.isConnecting,
        )
    }
}

/** Expanded: the slots over a focused digits-only field, so any keyboard types into them. */
@Composable
internal fun PinPromptKeyboard(prompt: PinPromptUi, onAction: (HomeAction) -> Unit = {}) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val submit = { if (prompt.canSubmit) onAction(HomeAction.SubmitPin) }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(spacing.md)) {
        LockBlock()
        Text(
            prompt.sessionName?.let { "“$it” asks for a PIN. $HINT" } ?: HINT,
            style = SyncBoardTheme.typography.body,
            color = colors.onSurfaceMuted,
            textAlign = TextAlign.Center,
        )
        BasicTextField(
            value = prompt.pin,
            onValueChange = { onAction(HomeAction.PromptPinChanged(it.take(PinMaxLength))) },
            modifier = Modifier
                .focusRequester(focus)
                .onPreviewKeyEvent { event ->
                    val enter = event.type == KeyEventType.KeyDown && (event.key == Key.Enter || event.key == Key.NumPadEnter)
                    if (enter) submit()
                    enter
                },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { submit() }),
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.Center) {
                    // The real field is invisible; the slots show what it holds.
                    Box(Modifier.size(1.dp).alpha(0f)) { inner() }
                    PinSlots(prompt.pin, error = prompt.wrongPin)
                }
            },
        )
        if (prompt.wrongPin) FieldError(WRONG_PIN)
        DialogActions {
            SbButton("Cancel", { onAction(HomeAction.CancelPin) }, style = ButtonStyle.Secondary)
            SbButton("Join", submit, enabled = prompt.canSubmit, loading = prompt.isConnecting)
        }
    }
}

/** The sun lock block over the slots (screen 06). */
@Composable
private fun LockBlock() {
    val colors = SyncBoardTheme.colors
    Box(Modifier.size(64.dp + BlockShadow).block(SyncBoardTheme.shapes.lg, fill = colors.accentGame), contentAlignment = Alignment.Center) {
        SbIcon(SbIcons.Lock, null, tint = colors.onAccent, size = 28.dp, modifier = Modifier.padding(end = BlockShadow, bottom = BlockShadow))
    }
}

private const val TITLE = "Enter the PIN"
private const val HINT = "The host shows the PIN on their screen."

// ── Previews: 0, 4 and 6 digits, and the wrong-PIN state ────────────────────

private val samplePrompt = PinPromptUi(JoinTarget.Nearby(SessionId("physics-2b")), "Physics 2B")

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun PinPromptPreviewEmptyLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) { PinPromptFullScreen(samplePrompt) }

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun PinPromptPreviewFourDark() = SyncBoardPreview(dark = true, LayoutMode.Compact) { PinPromptFullScreen(samplePrompt.copy(pin = "4821")) }

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun PinPromptPreviewSixLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) { PinPromptFullScreen(samplePrompt.copy(pin = "482137")) }

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun PinPromptPreviewWrongDark() = SyncBoardPreview(dark = true, LayoutMode.Compact) { PinPromptFullScreen(samplePrompt.copy(wrongPin = true)) }

@Preview(widthDp = PreviewDims.DESKTOP_DIALOG_WIDTH, heightDp = PreviewDims.DESKTOP_DIALOG_HEIGHT)
@Composable
private fun PinPromptPreviewDesktopLight() = SyncBoardPreview(dark = false, LayoutMode.Expanded) {
    Box(Modifier.fillMaxWidth().padding(SyncBoardTheme.spacing.dialogPadding)) {
        LibraryDialogFrame(TITLE, onClose = {}) { PinPromptKeyboard(samplePrompt.copy(pin = "48")) }
    }
}

@Preview(widthDp = PreviewDims.DESKTOP_DIALOG_WIDTH, heightDp = PreviewDims.DESKTOP_DIALOG_HEIGHT)
@Composable
private fun PinPromptPreviewDesktopDark() = SyncBoardPreview(dark = true, LayoutMode.Expanded) {
    Box(Modifier.fillMaxWidth().padding(SyncBoardTheme.spacing.dialogPadding)) {
        LibraryDialogFrame(TITLE, onClose = {}) { PinPromptKeyboard(samplePrompt.copy(pin = "4821", isConnecting = true)) }
    }
}
