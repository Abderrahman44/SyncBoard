package org.abdat.syncboard.home.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.launch
import org.abdat.syncboard.board.domain.BoardSummary
import org.abdat.syncboard.designsystem.adaptive.LayoutMode
import org.abdat.syncboard.designsystem.adaptive.plainTextClipEntry
import org.abdat.syncboard.designsystem.components.ButtonSize
import org.abdat.syncboard.designsystem.components.ButtonStyle
import org.abdat.syncboard.designsystem.components.FieldError
import org.abdat.syncboard.designsystem.components.FloatingSurface
import org.abdat.syncboard.designsystem.components.SbBottomSheet
import org.abdat.syncboard.designsystem.components.SbButton
import org.abdat.syncboard.designsystem.components.SbIconButton
import org.abdat.syncboard.designsystem.components.SbSwitch
import org.abdat.syncboard.designsystem.components.SbTextField
import org.abdat.syncboard.designsystem.components.SwitchRow
import org.abdat.syncboard.designsystem.icons.SbIcon
import org.abdat.syncboard.designsystem.icons.SbIcons
import org.abdat.syncboard.designsystem.preview.PreviewDims
import org.abdat.syncboard.designsystem.preview.SyncBoardPreview
import org.abdat.syncboard.designsystem.theme.BlockShadow
import org.abdat.syncboard.designsystem.theme.Elevation
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme
import org.abdat.syncboard.designsystem.theme.block
import org.abdat.syncboard.designsystem.theme.pressableBlock
import org.abdat.syncboard.home.presentation.HomeAction
import org.abdat.syncboard.home.presentation.HomeUiState
import org.abdat.syncboard.home.presentation.HostFormUi
import org.abdat.syncboard.home.presentation.HostGameFormUi
import org.abdat.syncboard.home.presentation.HostKind
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.InvalidText
import org.abdat.syncboard.kernel.TextLimits
import org.abdat.syncboard.session.domain.InvalidPin
import org.abdat.syncboard.session.domain.LocalDevice
import org.abdat.syncboard.session.domain.SessionPin
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.stringResource
import syncboard.shared.generated.resources.Res
import syncboard.shared.generated.resources.dismiss
import syncboard.shared.generated.resources.host_permission_body
import syncboard.shared.generated.resources.host_permission_title
import syncboard.shared.generated.resources.open_settings

/**
 * The single Host sheet (screen 07, redesign-home-blocks D5): four kind blocks over the fields of
 * the kind on screen. A bottom sheet on Compact, a 480dp dialog on Expanded. Starting a board or a
 * game asks for local-network access first (hosting-keep-alive spec); a refusal starts nothing.
 */
@Composable
internal fun HostSheet(state: HomeUiState, layoutMode: LayoutMode, onAction: (HomeAction) -> Unit) {
    val kind = state.hostKind ?: return
    val dismiss = { onAction(HomeAction.DismissHostForm) }
    val access = rememberLocalNetworkAccess()
    var denied by remember { mutableStateOf(false) }
    val gated: (HomeAction) -> Unit = { action ->
        if (action == HomeAction.StartHosting || action == HomeAction.SubmitHostGame) {
            access.request(forHosting = true) { granted -> if (granted) onAction(action) else denied = true }
        } else {
            onAction(action)
        }
    }
    when (layoutMode) {
        LayoutMode.Compact -> SbBottomSheet(dismiss) {
            HostSheetContent(
                state,
                kind,
                gated,
                Modifier
                    .padding(horizontal = SyncBoardTheme.spacing.sheetHorizontal)
                    .padding(bottom = SyncBoardTheme.spacing.lg)
                    .navigationBarsPadding()
                    .imePadding(),
            )
        }
        LayoutMode.Expanded -> Dialog(onDismissRequest = dismiss) {
            FloatingSurface(Modifier.width(HostDialogWidth), shape = SyncBoardTheme.shapes.xl, level = Elevation.Modal) {
                HostSheetContent(state, kind, gated, Modifier.padding(SyncBoardTheme.spacing.dialogPadding))
            }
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

private val HostDialogWidth = 480.dp

@Composable
internal fun HostSheetContent(state: HomeUiState, kind: HostKind, onAction: (HomeAction) -> Unit, modifier: Modifier = Modifier) {
    val spacing = SyncBoardTheme.spacing
    val form = state.hostForm ?: HostFormUi(name = "")
    val gameForm = state.hostGameForm ?: HostGameFormUi()
    Column(modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(spacing.itemGap)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Host a session", style = SyncBoardTheme.typography.title, modifier = Modifier.weight(1f))
            SbIconButton(SbIcons.Close, "Close", { onAction(HomeAction.DismissHostForm) }, style = ButtonStyle.Secondary)
        }
        KindRow(kind, onAction)
        when (kind) {
            HostKind.New -> BoardFields(form, onAction)
            HostKind.Saved -> {
                SavedBoardStrip(state.boards, form.boardId, onAction)
                BoardFields(form, onAction)
            }
            HostKind.Draw -> GameFields(gameForm, onAction)
            HostKind.Quiz -> QuizIntro()
        }
        if (kind != HostKind.Quiz) JoinAddressLine(state.device)
        when (kind) {
            HostKind.New, HostKind.Saved -> SbButton(
                "Start session",
                { onAction(HomeAction.StartHosting) },
                Modifier.fillMaxWidth(),
                icon = SbIcons.Broadcast,
                loading = form.isStarting,
                size = ButtonSize.Large,
            )
            HostKind.Draw -> SbButton(
                "Open lobby",
                { onAction(HomeAction.SubmitHostGame) },
                Modifier.fillMaxWidth(),
                style = ButtonStyle.Game,
                icon = SbIcons.Palette,
                loading = gameForm.isStarting,
                size = ButtonSize.Large,
            )
            HostKind.Quiz -> SbButton(
                "Set up quiz",
                { onAction(HomeAction.OpenQuizSetup) },
                Modifier.fillMaxWidth(),
                icon = SbIcons.Bolt,
                size = ButtonSize.Large,
            )
        }
    }
}

private class KindOption(val kind: HostKind, val label: String, val icon: DrawableResource)

private val KindOptions = listOf(
    KindOption(HostKind.New, "New", SbIcons.Monitor),
    KindOption(HostKind.Saved, "Saved", SbIcons.Grid),
    KindOption(HostKind.Draw, "Draw", SbIcons.Palette),
    KindOption(HostKind.Quiz, "Quiz", SbIcons.Bolt),
)

/** Four kind blocks; the selected one is a violet block with ink or white text by theme. */
@Composable
private fun KindRow(selected: HostKind, onAction: (HomeAction) -> Unit) {
    val colors = SyncBoardTheme.colors
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(SyncBoardTheme.spacing.blockGap)) {
        KindOptions.forEach { option ->
            val isSelected = option.kind == selected
            val interaction = remember { MutableInteractionSource() }
            val content = if (isSelected) colors.onPrimary else colors.onSurface
            Column(
                Modifier
                    .weight(1f)
                    .height(64.dp + BlockShadow)
                    .pressableBlock(
                        interaction,
                        SyncBoardTheme.shapes.md,
                        fill = if (isSelected) colors.primary else colors.surface,
                        pressedFill = if (isSelected) colors.primary else colors.primaryContainer,
                    )
                    .semantics { this.selected = isSelected }
                    .clickable(interaction, indication = null, role = Role.Tab) { onAction(HomeAction.SelectHostKind(option.kind)) }
                    .padding(end = BlockShadow, bottom = BlockShadow),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                SbIcon(option.icon, null, tint = content, size = 22.dp)
                Text(option.label, style = SyncBoardTheme.typography.bodySmall, color = content, maxLines = 1)
            }
        }
    }
}

@Composable
private fun BoardFields(form: HostFormUi, onAction: (HomeAction) -> Unit) {
    val spacing = SyncBoardTheme.spacing
    Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
        SbTextField(
            value = form.name,
            onValueChange = { onAction(HomeAction.HostNameChanged(it)) },
            modifier = Modifier.fillMaxWidth(),
            label = "Session name",
            isError = form.nameError != null,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onAction(HomeAction.StartHosting) }),
        )
        NameError(form.nameError, "Give the session a name")
    }
    SwitchRow("Students can draw", null, form.studentsCanDraw, { onAction(HomeAction.StudentsCanDrawChanged(it)) })
    PinRow(
        enabled = form.pinEnabled,
        pin = form.pin,
        error = form.pinError,
        onEnabled = { onAction(HomeAction.HostPinEnabledChanged(it)) },
        onPin = { onAction(HomeAction.HostPinChanged(it)) },
        onRoll = { onAction(HomeAction.RollHostPin) },
        onDone = { onAction(HomeAction.StartHosting) },
    )
}

@Composable
private fun GameFields(form: HostGameFormUi, onAction: (HomeAction) -> Unit) {
    val spacing = SyncBoardTheme.spacing
    Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
        SbTextField(
            value = form.name,
            onValueChange = { onAction(HomeAction.HostGameNameChanged(it)) },
            modifier = Modifier.fillMaxWidth(),
            label = "Game name",
            isError = form.nameError != null,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onAction(HomeAction.SubmitHostGame) }),
        )
        NameError(form.nameError, "Give the game a name")
    }
    PinRow(
        enabled = form.pinEnabled,
        pin = form.pin,
        error = form.pinError,
        onEnabled = { onAction(HomeAction.HostGamePinEnabledChanged(it)) },
        onPin = { onAction(HomeAction.HostGamePinChanged(it)) },
        onRoll = { onAction(HomeAction.RollHostPin) },
        onDone = { onAction(HomeAction.SubmitHostGame) },
    )
    form.error?.let { FieldError(it) }
}

@Composable
private fun QuizIntro() {
    Text(
        "Pick question banks, rounds and timers on the next screen. Players join from Nearby or the QR code.",
        style = SyncBoardTheme.typography.body,
        color = SyncBoardTheme.colors.onSurfaceMuted,
    )
}

@Composable
private fun NameError(reason: InvalidText.Reason?, blank: String) {
    when (reason) {
        InvalidText.Reason.Blank -> FieldError(blank)
        InvalidText.Reason.TooLong -> FieldError("Keep it under ${TextLimits().sessionName} characters")
        InvalidText.Reason.BadCharacter -> FieldError("Use letters, numbers and punctuation only")
        null -> Unit
    }
}

/**
 * "Require a PIN" with the generated PIN in a sun chip and a dice block (design D6). Tapping the
 * chip edits the PIN in a field; the dice rolls new digits.
 */
@Composable
private fun PinRow(
    enabled: Boolean,
    pin: String,
    error: InvalidPin.Reason?,
    onEnabled: (Boolean) -> Unit,
    onPin: (String) -> Unit,
    onRoll: () -> Unit,
    onDone: () -> Unit,
) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    var editing by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
            // Same style as SwitchRow's title, so the two switches read as one list.
            Text(
                "Require a PIN",
                style = SyncBoardTheme.typography.label.copy(fontSize = SyncBoardTheme.typography.body.fontSize),
                modifier = Modifier.weight(1f),
            )
            if (enabled && !editing) {
                val interaction = remember { MutableInteractionSource() }
                Box(
                    Modifier
                        .pressableBlock(interaction, SyncBoardTheme.shapes.sm, fill = colors.accentGame)
                        .semantics { contentDescription = "PIN ${pin.toList().joinToString(" ")}. Edit" }
                        .clickable(interaction, indication = null, role = Role.Button) { editing = true }
                        .padding(end = BlockShadow, bottom = BlockShadow)
                        .padding(horizontal = spacing.md, vertical = spacing.xs),
                ) {
                    Text(pin.ifEmpty { "····" }, style = SyncBoardTheme.typography.mono.copy(fontSize = SyncBoardTheme.typography.title.fontSize), color = colors.onAccent)
                }
                SbIconButton(SbIcons.Refresh, "Roll a new PIN", onRoll, size = 40.dp, style = ButtonStyle.Secondary)
            }
            SbSwitch(enabled, { editing = false; onEnabled(it) })
        }
        if (enabled && editing) {
            SbTextField(
                value = pin,
                onValueChange = onPin,
                modifier = Modifier.fillMaxWidth(),
                placeholder = "4 to 6 digits",
                isError = error != null,
                mono = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { editing = false; onDone() }),
            )
        }
        when (error) {
            InvalidPin.Reason.TooShort -> FieldError("Use at least ${SessionPin.MIN_LENGTH} digits")
            InvalidPin.Reason.TooLong -> FieldError("Use at most ${SessionPin.MAX_LENGTH} digits")
            InvalidPin.Reason.NotDigits -> FieldError("Use digits only")
            null -> Unit
        }
        if (enabled) {
            Text("Students type it to join. It is never in the QR code.", style = SyncBoardTheme.typography.caption, color = colors.onSurfaceMuted)
        }
    }
}

/** Saved kind: the 8 newest boards to pick from, then "More in My boards". */
@Composable
private fun SavedBoardStrip(boards: List<BoardSummary>, picked: BoardId?, onAction: (HomeAction) -> Unit) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    if (boards.isEmpty()) {
        Text("No saved boards yet. Pick New to start on a blank board.", style = SyncBoardTheme.typography.bodySmall, color = colors.onSurfaceMuted)
        return
    }
    val newest = boards.sortedByDescending { it.editedAtEpochMillis }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(spacing.blockGap)) {
        newest.take(SavedStripCount).forEach { board ->
            val isPicked = board.id == picked
            val interaction = remember { MutableInteractionSource() }
            Column(
                Modifier
                    .width(132.dp + BlockShadow)
                    .pressableBlock(
                        interaction,
                        SyncBoardTheme.shapes.md,
                        fill = if (isPicked) colors.primaryContainer else colors.surface,
                        pressedFill = colors.primaryContainer,
                        shadowColor = if (isPicked) colors.primary else androidx.compose.ui.graphics.Color.Unspecified,
                    )
                    .semantics { selected = isPicked }
                    .clickable(interaction, indication = null, role = Role.RadioButton, onClickLabel = "Host ${board.title.value}") {
                        onAction(HomeAction.PickHostBoard(board.id))
                    }
                    .padding(end = BlockShadow, bottom = BlockShadow)
                    .padding(spacing.sm),
                verticalArrangement = Arrangement.spacedBy(spacing.xxs),
            ) {
                Text(
                    board.title.value,
                    style = SyncBoardTheme.typography.bodySmall,
                    color = if (isPicked) colors.onPrimaryContainer else colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(editedLabel(board.editedAtEpochMillis), style = SyncBoardTheme.typography.caption, color = colors.onSurfaceMuted, maxLines = 1)
            }
        }
        if (boards.size > SavedStripCount) {
            SbButton("More in My boards", { onAction(HomeAction.DismissHostForm); onAction(HomeAction.OpenBoards) }, style = ButtonStyle.Ghost, size = ButtonSize.Small)
        }
    }
}

private const val SavedStripCount = 8

/** "Others join at 192.168.1.24:8080" with a copy block, or "No network found". */
@Composable
private fun JoinAddressLine(device: LocalDevice) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboard.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.inlineGap)) {
        SbIcon(if (device.isOnNetwork) SbIcons.Wifi else SbIcons.WifiOff, null, tint = colors.onSurfaceMuted, size = 18.dp)
        if (device.isOnNetwork) {
            Text("Others join at ", style = SyncBoardTheme.typography.bodySmall, color = colors.onSurfaceMuted)
            Text(device.address.toString(), style = SyncBoardTheme.typography.mono, modifier = Modifier.weight(1f, fill = false))
            SbIconButton(SbIcons.Copy, "Copy address", { scope.launch { clipboard.setClipEntry(plainTextClipEntry(device.address.toString())) } }, size = 36.dp)
        } else {
            Text("No network found. Connect to Wi-Fi so others can join.", style = SyncBoardTheme.typography.bodySmall, color = colors.onSurfaceMuted)
        }
    }
}

// ── Previews ────────────────────────────────────────────────────────────────

internal fun sampleHostSheetState(kind: HostKind, pinEnabled: Boolean = false) = sampleHomeStatePopulated().copy(
    hostKind = kind,
    hostForm = HostFormUi(
        name = if (kind == HostKind.Saved) "Vectors & Planes" else "Physics 2B · Monday",
        boardId = if (kind == HostKind.Saved) BoardId("b1") else null,
        pinEnabled = pinEnabled,
        pin = if (pinEnabled) "4821" else "",
    ),
    hostGameForm = HostGameFormUi(pinEnabled = pinEnabled, pin = if (pinEnabled) "4821" else ""),
)

@Composable
private fun HostSheetPreviewFrame(kind: HostKind, dark: Boolean, pin: Boolean = false) = SyncBoardPreview(dark, LayoutMode.Compact) {
    Box(Modifier.fillMaxWidth().background(SyncBoardTheme.colors.chrome).padding(vertical = SyncBoardTheme.spacing.lg)) {
        HostSheetContent(sampleHostSheetState(kind, pin), kind, {}, Modifier.padding(horizontal = SyncBoardTheme.spacing.sheetHorizontal))
    }
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH)
@Composable
private fun HostSheetPreviewNewLight() = HostSheetPreviewFrame(HostKind.New, dark = false, pin = true)

@Preview(widthDp = PreviewDims.MOBILE_WIDTH)
@Composable
private fun HostSheetPreviewNewDark() = HostSheetPreviewFrame(HostKind.New, dark = true, pin = true)

@Preview(widthDp = PreviewDims.MOBILE_WIDTH)
@Composable
private fun HostSheetPreviewSavedLight() = HostSheetPreviewFrame(HostKind.Saved, dark = false)

@Preview(widthDp = PreviewDims.MOBILE_WIDTH)
@Composable
private fun HostSheetPreviewSavedDark() = HostSheetPreviewFrame(HostKind.Saved, dark = true)

@Preview(widthDp = PreviewDims.MOBILE_WIDTH)
@Composable
private fun HostSheetPreviewDrawLight() = HostSheetPreviewFrame(HostKind.Draw, dark = false)

@Preview(widthDp = PreviewDims.MOBILE_WIDTH)
@Composable
private fun HostSheetPreviewDrawDark() = HostSheetPreviewFrame(HostKind.Draw, dark = true)

@Preview(widthDp = PreviewDims.MOBILE_WIDTH)
@Composable
private fun HostSheetPreviewQuizLight() = HostSheetPreviewFrame(HostKind.Quiz, dark = false)

@Preview(widthDp = PreviewDims.MOBILE_WIDTH)
@Composable
private fun HostSheetPreviewQuizDark() = HostSheetPreviewFrame(HostKind.Quiz, dark = true)

@Preview(widthDp = PreviewDims.DESKTOP_DIALOG_WIDTH, heightDp = PreviewDims.DESKTOP_DIALOG_HEIGHT)
@Composable
private fun HostSheetPreviewDesktopLight() = SyncBoardPreview(dark = false, LayoutMode.Expanded) {
    FloatingSurface(Modifier.width(HostDialogWidth), shape = SyncBoardTheme.shapes.xl, level = Elevation.Modal) {
        HostSheetContent(sampleHostSheetState(HostKind.New, pinEnabled = true), HostKind.New, {}, Modifier.padding(SyncBoardTheme.spacing.dialogPadding))
    }
}

@Preview(widthDp = PreviewDims.DESKTOP_DIALOG_WIDTH, heightDp = PreviewDims.DESKTOP_DIALOG_HEIGHT)
@Composable
private fun HostSheetPreviewDesktopDark() = SyncBoardPreview(dark = true, LayoutMode.Expanded) {
    FloatingSurface(Modifier.width(HostDialogWidth), shape = SyncBoardTheme.shapes.xl, level = Elevation.Modal) {
        HostSheetContent(sampleHostSheetState(HostKind.Draw, pinEnabled = true), HostKind.Draw, {}, Modifier.padding(SyncBoardTheme.spacing.dialogPadding))
    }
}
