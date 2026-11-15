package org.abdat.syncboard.assistant.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import org.abdat.syncboard.designsystem.adaptive.LocalLayoutMode
import org.abdat.syncboard.designsystem.components.SbTopBar
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.launch
import org.abdat.syncboard.assistant.application.ClientSnippets
import org.abdat.syncboard.assistant.application.McpServerState
import org.abdat.syncboard.assistant.application.Rejections
import org.abdat.syncboard.assistant.application.ToolCall
import org.abdat.syncboard.assistant.domain.AiClient
import org.abdat.syncboard.assistant.domain.ClientStatus
import org.abdat.syncboard.assistant.domain.SetUpResult
import org.abdat.syncboard.assistant.presentation.AssistantAction
import org.abdat.syncboard.assistant.presentation.AssistantSettingsViewModel
import org.abdat.syncboard.assistant.presentation.AssistantUiState
import org.abdat.syncboard.assistant.presentation.detail
import org.abdat.syncboard.assistant.presentation.label
import org.abdat.syncboard.assistant.presentation.regenerateWarning
import org.abdat.syncboard.assistant.presentation.where
import org.abdat.syncboard.designsystem.adaptive.LayoutMode
import org.abdat.syncboard.designsystem.adaptive.plainTextClipEntry
import org.abdat.syncboard.designsystem.components.ButtonStyle
import org.abdat.syncboard.designsystem.components.ChipTone
import org.abdat.syncboard.designsystem.components.FieldError
import org.abdat.syncboard.designsystem.components.FloatingSurface
import org.abdat.syncboard.designsystem.components.SbButton
import org.abdat.syncboard.designsystem.components.SbIconButton
import org.abdat.syncboard.designsystem.components.SbTextField
import org.abdat.syncboard.designsystem.components.SegmentedTabs
import org.abdat.syncboard.designsystem.components.StatusChip
import org.abdat.syncboard.designsystem.components.SwitchRow
import org.abdat.syncboard.designsystem.icons.SbIcons
import org.abdat.syncboard.designsystem.preview.PreviewDims
import org.abdat.syncboard.designsystem.preview.SyncBoardPreview
import org.abdat.syncboard.designsystem.theme.Elevation
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme

/**
 * The Connect AI destination (app-screens spec "Connect AI panel"); desktop only. On Expanded it
 * is a 420dp side panel over the route below it, which stays visible behind a scrim; on Compact
 * it is a full screen with a Back block. Back, Esc, the scrim and the close button all call [onClose].
 */
@Composable
fun ConnectAiScreen(viewModel: AssistantSettingsViewModel, onClose: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // The token is shown once: closing the panel forgets it.
    DisposableEffect(viewModel) { onDispose { viewModel.onAction(AssistantAction.Closed) } }
    NavigationBackHandler(rememberNavigationEventState(NavigationEventInfo.None), onBackCompleted = onClose)
    ConnectAiScreenContent(state, viewModel::onAction, onClose)
    state.confirmRegenerate?.let { inUse ->
        AlertDialog(
            onDismissRequest = { viewModel.onAction(AssistantAction.CancelRegenerate) },
            title = { Text("Regenerate the token?", style = SyncBoardTheme.typography.title) },
            text = { Text(regenerateWarning(inUse), style = SyncBoardTheme.typography.body) },
            confirmButton = { SbButton("Regenerate", { viewModel.onAction(AssistantAction.ConfirmRegenerate) }, style = ButtonStyle.Danger) },
            dismissButton = { SbButton("Cancel", { viewModel.onAction(AssistantAction.CancelRegenerate) }, style = ButtonStyle.Ghost) },
            containerColor = SyncBoardTheme.colors.surface,
            shape = SyncBoardTheme.shapes.xl,
        )
    }
}

/** Stateless layout of [ConnectAiScreen], for previews and screenshots. */
@Composable
fun ConnectAiScreenContent(state: AssistantUiState, onAction: (AssistantAction) -> Unit = {}, onClose: () -> Unit = {}) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    when (LocalLayoutMode.current) {
        LayoutMode.Expanded -> Box(Modifier.fillMaxSize()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(colors.scrim)
                    .clickable(interactionSource = null, indication = null, onClickLabel = "Close Connect AI", onClick = onClose),
            )
            Box(
                Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .width(ConnectAiPanelWidth)
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.End))
                    .padding(spacing.lg),
            ) {
                ConnectAiPanelContent(state, onAction, onClose, Modifier.fillMaxSize())
            }
        }
        LayoutMode.Compact -> Column(
            Modifier
                .fillMaxSize()
                .background(colors.chrome)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .imePadding(),
        ) {
            SbTopBar(
                "Connect AI",
                Modifier.padding(horizontal = spacing.screenHorizontal, vertical = spacing.sm),
                onBack = onClose,
            )
            ConnectAiBody(state, onAction, Modifier.weight(1f).padding(horizontal = spacing.screenHorizontal))
        }
    }
}

private val ConnectAiPanelWidth = 420.dp

@Composable
fun ConnectAiPanelContent(
    state: AssistantUiState,
    onAction: (AssistantAction) -> Unit = {},
    onClose: () -> Unit = {},
    modifier: Modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(),
) {
    val spacing = SyncBoardTheme.spacing
    FloatingSurface(modifier, shape = SyncBoardTheme.shapes.xl, level = Elevation.Modal) {
        Column(Modifier.padding(top = spacing.dialogPadding, start = spacing.dialogPadding, end = spacing.dialogPadding)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Connect AI", style = SyncBoardTheme.typography.title, modifier = Modifier.weight(1f))
                SbIconButton(SbIcons.Close, "Close", onClose, size = 36.dp)
            }
            ConnectAiBody(state, onAction, Modifier.weight(1f, fill = false))
        }
    }
}

/** Everything below the title: the same on the side panel and the Compact screen. */
@Composable
private fun ConnectAiBody(state: AssistantUiState, onAction: (AssistantAction) -> Unit, modifier: Modifier = Modifier) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboard.current
    val copy = { text: String -> scope.launch { clipboard.setClipEntry(plainTextClipEntry(text)) }; Unit }
    Column(modifier.verticalScroll(rememberScrollState()).padding(vertical = spacing.lg), verticalArrangement = Arrangement.spacedBy(spacing.lg)) {
        Text(
            "Let an AI agent on this computer read and add to the open board. The agent's own app provides the AI; " +
                "SyncBoard sends nothing to the internet.",
            style = SyncBoardTheme.typography.bodySmall,
            color = colors.onSurfaceMuted,
        )
        SwitchRow(
            "Let AI agents on this computer edit boards",
            "Only programs on this computer that have the token can connect.",
            state.enabled,
            { onAction(AssistantAction.SetEnabled(it)) },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.itemGap), verticalAlignment = Alignment.Top) {
            Column(Modifier.width(120.dp), verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                Text("Port", style = SyncBoardTheme.typography.label, color = colors.onSurfaceMuted)
                SbTextField(
                    value = state.portText,
                    onValueChange = { if (state.canEditPort) onAction(AssistantAction.ChangePort(it)) },
                    isError = state.portError != null,
                    mono = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            }
            Column(Modifier.weight(1f).padding(top = spacing.xl), verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                ServerStatus(state.server)
                if (state.server is McpServerState.Running) Activity(state.lastClient, state.lastCall, state.rejections)
            }
        }
        state.portError?.let { FieldError(it) }
        if (!state.canEditPort) {
            Text("Turn the switch off to change the port.", style = SyncBoardTheme.typography.caption, color = colors.onSurfaceMuted)
        }
        TokenArea(state, onAction, copy)
        if (state.canManageClients) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.itemGap)) {
                Text("Clients", style = SyncBoardTheme.typography.label, color = colors.onSurfaceMuted, modifier = Modifier.weight(1f))
                SbButton("Check clients", { onAction(AssistantAction.CheckClients) }, style = ButtonStyle.Secondary, icon = SbIcons.Search, loading = state.checking)
            }
        }
        if (state.bridgeAvailable) {
            SwitchRow(
                "Start with the agent (bridge)",
                "The agent starts SyncBoard's bridge itself, so it connects even if SyncBoard opens later.",
                state.useBridge,
                { onAction(AssistantAction.SetBridge(it)) },
            )
        }
        SegmentedTabs(AiClient.entries.toImmutableList(), state.client, { onAction(AssistantAction.SelectClient(it)) }, { it.label }, Modifier.fillMaxWidth(), fill = true)
        if (state.canManageClients) ClientArea(state, onAction)
        Text(state.client.where, style = SyncBoardTheme.typography.bodySmall, color = colors.onSurfaceMuted)
        Snippet(state.snippet, copy)
    }
}

@Composable
private fun ServerStatus(server: McpServerState) = when (server) {
    McpServerState.Off -> StatusChip("Off", ChipTone.Neutral, dot = true)
    McpServerState.Starting -> StatusChip("Starting…", ChipTone.Info, dot = true, pulsing = true)
    is McpServerState.Running -> StatusChip("Running · ${server.url}", ChipTone.Success, dot = true)
    is McpServerState.Failed -> StatusChip(server.reason, ChipTone.Error, icon = SbIcons.Warning)
}

/** Who connected, what they called, and how many requests had a missing or old token (mcp-server spec). */
@Composable
private fun Activity(lastClient: String?, lastCall: ToolCall?, rejections: Rejections) {
    val colors = SyncBoardTheme.colors
    val caption = SyncBoardTheme.typography.caption
    lastClient?.let { Text("Last client: $it", style = caption, color = colors.onSurfaceMuted) }
    lastCall?.let { Text("Last call: ${it.tool} at ${clock(it.atEpochMillis)}", style = caption, color = colors.onSurfaceMuted) }
    if (rejections.count > 0) {
        val last = rejections.lastAtEpochMillis?.let { " · last at ${clock(it)}" }.orEmpty()
        val plural = if (rejections.count == 1) "request" else "requests"
        Text("${rejections.count} rejected $plural$last", style = caption, color = colors.warning)
        Text(
            "A client is using a missing or old token. Use Check clients, or update it with the current token.",
            style = caption,
            color = colors.onSurfaceMuted,
        )
    }
}

private fun clock(epochMillis: Long): String {
    val seconds = (epochMillis / 1000) % 86_400
    return "${(seconds / 3600).pad()}:${(seconds % 3600 / 60).pad()}:${(seconds % 60).pad()} UTC"
}

private fun Long.pad() = toString().padStart(2, '0')

@Composable
private fun TokenArea(state: AssistantUiState, onAction: (AssistantAction) -> Unit, copy: (String) -> Unit) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
        Text("Token", style = SyncBoardTheme.typography.label, color = colors.onSurfaceMuted)
        val token = state.freshToken
        when {
            token != null -> {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.inlineGap)) {
                    SelectionContainer(Modifier.weight(1f)) {
                        Text(token, style = SyncBoardTheme.typography.bodySmall.copy(fontFamily = SyncBoardTheme.typography.mono.fontFamily))
                    }
                    SbIconButton(SbIcons.Copy, "Copy token", { copy(token) }, size = 36.dp)
                }
                Text("Shown once — copy it now.", style = SyncBoardTheme.typography.caption, color = colors.warning)
                if (state.updateOffer.isNotEmpty()) {
                    val n = state.updateOffer.size
                    SbButton(
                        "Update $n ${if (n == 1) "client" else "clients"}",
                        { onAction(AssistantAction.UpdateClients) },
                        icon = SbIcons.Refresh,
                    )
                }
            }
            state.hasToken -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.itemGap)) {
                Text("Token set", style = SyncBoardTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                SbButton("Regenerate", { onAction(AssistantAction.Regenerate) }, style = ButtonStyle.Secondary, icon = SbIcons.Refresh)
            }
            else -> Text("A token is made when you turn the switch on.", style = SyncBoardTheme.typography.bodySmall, color = colors.onSurfaceMuted)
        }
    }
}

/** The selected client's status, Set up, and the outcome of the last set-up (mcp-client-setup spec). */
@Composable
private fun ClientArea(state: AssistantUiState, onAction: (AssistantAction) -> Unit) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    val status = state.clientStatus[state.client]
    Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.itemGap)) {
            Box(Modifier.weight(1f)) {
                if (status != null) StatusChip(status.label, status.tone, dot = true)
                else Text("Press Check clients to see whether ${state.client.label} is set up.", style = SyncBoardTheme.typography.caption, color = colors.onSurfaceMuted)
            }
            SbButton("Set up", { onAction(AssistantAction.SetUp(state.client)) }, style = ButtonStyle.Tonal, icon = SbIcons.Link, enabled = state.canSetUp)
        }
        status?.detail?.let { Text(it, style = SyncBoardTheme.typography.caption, color = colors.onSurfaceMuted) }
        if (!state.canSetUp) {
            Text("Regenerate to set up a client: the token is needed in full, and it is shown only once.", style = SyncBoardTheme.typography.caption, color = colors.onSurfaceMuted)
        }
        when (val result = state.setUpResult[state.client]) {
            is SetUpResult.Done -> Text(
                listOfNotNull("${state.client.label} is set up.", result.note).joinToString(" "),
                style = SyncBoardTheme.typography.caption,
                color = colors.success,
            )
            is SetUpResult.Failed -> Text(result.reason, style = SyncBoardTheme.typography.caption, color = colors.error)
            null -> Unit
        }
    }
}

private val ClientStatus.tone: ChipTone
    get() = when (this) {
        ClientStatus.SetUp -> ChipTone.Success
        ClientStatus.OldToken, is ClientStatus.WrongPort -> ChipTone.Error
        ClientStatus.NotSetUp -> ChipTone.Neutral
        is ClientStatus.CantCheck -> ChipTone.Warning
    }

@Composable
private fun Snippet(snippet: String, copy: (String) -> Unit) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    Box(Modifier.fillMaxWidth().clip(SyncBoardTheme.shapes.md).background(colors.surfaceVariant)) {
        SelectionContainer(Modifier.horizontalScroll(rememberScrollState()).padding(start = spacing.md, top = spacing.md, bottom = spacing.md, end = 48.dp)) {
            Text(snippet, style = SyncBoardTheme.typography.caption.copy(fontFamily = SyncBoardTheme.typography.mono.fontFamily), softWrap = false)
        }
        SbIconButton(SbIcons.Copy, "Copy config", { copy(snippet) }, Modifier.align(Alignment.TopEnd), size = 36.dp)
    }
}

private fun previewState(fresh: Boolean) = AssistantUiState(
    enabled = true,
    portText = "7777",
    canEditPort = false,
    server = McpServerState.Running("http://127.0.0.1:7777/mcp"),
    freshToken = "kR3m8f2QpL0xYv9w1Tz6Hn4Jb7Cs5DgEaU-_iOoPqWe".takeIf { fresh },
    hasToken = true,
    snippet = ClientSnippets.of(AiClient.ClaudeCode, 7777, "kR3m8f2QpL0xYv9w1Tz6Hn4Jb7Cs5DgEaU-_iOoPqWe".takeIf { fresh }),
    lastCall = ToolCall("add_latex", 1_760_183_400_000),
    lastClient = "Claude Code",
    canManageClients = true,
    canSetUp = fresh,
    clientStatus = mapOf(AiClient.ClaudeCode to ClientStatus.SetUp, AiClient.OpenCode to ClientStatus.OldToken),
    rejections = if (fresh) Rejections() else Rejections(3, 1_760_183_460_000),
)

@Preview(widthDp = PreviewDims.DESKTOP_DIALOG_WIDTH)
@Composable
private fun ConnectAiPanelPreviewFreshToken() = SyncBoardPreview(dark = false, LayoutMode.Expanded) {
    Box(Modifier.padding(24.dp)) { ConnectAiPanelContent(previewState(fresh = true)) }
}

@Preview(widthDp = PreviewDims.DESKTOP_DIALOG_WIDTH)
@Composable
private fun ConnectAiPanelPreviewDark() = SyncBoardPreview(dark = true, LayoutMode.Expanded) {
    Box(Modifier.padding(24.dp)) { ConnectAiPanelContent(previewState(fresh = false).copy(client = AiClient.OpenCode, snippet = ClientSnippets.of(AiClient.OpenCode, 7777, null))) }
}
