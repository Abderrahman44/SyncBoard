package org.abdat.syncboard.assistant.ui

import androidx.compose.foundation.background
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
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.launch
import org.abdat.syncboard.assistant.application.McpServerState
import org.abdat.syncboard.assistant.application.ToolCall
import org.abdat.syncboard.assistant.presentation.AiClient
import org.abdat.syncboard.assistant.presentation.AssistantAction
import org.abdat.syncboard.assistant.presentation.AssistantSettingsViewModel
import org.abdat.syncboard.assistant.presentation.AssistantUiState
import org.abdat.syncboard.assistant.presentation.ClientSnippets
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

/** The Connect AI panel over Home (app-screens spec "Connect AI panel"); desktop only. */
@Composable
fun ConnectAiPanel(viewModel: AssistantSettingsViewModel, onClose: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // The token is shown once: closing the panel forgets it.
    DisposableEffect(viewModel) { onDispose { viewModel.onAction(AssistantAction.Closed) } }
    Dialog(onDismissRequest = onClose) {
        ConnectAiPanelContent(state, viewModel::onAction, onClose)
    }
}

@Composable
fun ConnectAiPanelContent(state: AssistantUiState, onAction: (AssistantAction) -> Unit = {}, onClose: () -> Unit = {}) {
    val colors = SyncBoardTheme.colors
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboard.current
    val copy = { text: String -> scope.launch { clipboard.setClipEntry(plainTextClipEntry(text)) }; Unit }
    FloatingSurface(Modifier.widthIn(max = 560.dp).fillMaxWidth(), shape = SyncBoardTheme.shapes.xl, level = Elevation.Modal) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Connect AI", style = SyncBoardTheme.typography.title, modifier = Modifier.weight(1f))
                SbIconButton(SbIcons.Close, "Close", onClose, size = 36.dp)
            }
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
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
                Column(Modifier.width(120.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Port", style = SyncBoardTheme.typography.label, color = colors.onSurfaceMuted)
                    SbTextField(
                        value = state.portText,
                        onValueChange = { if (state.canEditPort) onAction(AssistantAction.ChangePort(it)) },
                        isError = state.portError != null,
                        mono = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                }
                Column(Modifier.weight(1f).padding(top = 26.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ServerStatus(state.server)
                    state.lastCall?.let { LastCall(it) }
                }
            }
            state.portError?.let { FieldError(it) }
            if (!state.canEditPort) {
                Text("Turn the switch off to change the port.", style = SyncBoardTheme.typography.caption, color = colors.onSurfaceMuted)
            }
            TokenArea(state, onAction, copy)
            SegmentedTabs(AiClient.entries.toImmutableList(), state.client, { onAction(AssistantAction.SelectClient(it)) }, { it.label }, Modifier.fillMaxWidth(), fill = true)
            Text(state.client.where, style = SyncBoardTheme.typography.bodySmall, color = colors.onSurfaceMuted)
            Snippet(state.snippet, copy)
        }
    }
}

@Composable
private fun ServerStatus(server: McpServerState) = when (server) {
    McpServerState.Off -> StatusChip("Off", ChipTone.Neutral, dot = true)
    McpServerState.Starting -> StatusChip("Starting…", ChipTone.Info, dot = true, pulsing = true)
    is McpServerState.Running -> StatusChip("Running · ${server.url}", ChipTone.Success, dot = true)
    is McpServerState.Failed -> StatusChip(server.reason, ChipTone.Error, icon = SbIcons.Warning)
}

@Composable
private fun LastCall(call: ToolCall) {
    val seconds = (call.atEpochMillis / 1000) % 86_400
    val time = "${(seconds / 3600).pad()}:${(seconds % 3600 / 60).pad()}:${(seconds % 60).pad()} UTC"
    Text("Last call: ${call.tool} at $time", style = SyncBoardTheme.typography.caption, color = SyncBoardTheme.colors.onSurfaceMuted)
}

private fun Long.pad() = toString().padStart(2, '0')

@Composable
private fun TokenArea(state: AssistantUiState, onAction: (AssistantAction) -> Unit, copy: (String) -> Unit) {
    val colors = SyncBoardTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Token", style = SyncBoardTheme.typography.label, color = colors.onSurfaceMuted)
        val token = state.freshToken
        when {
            token != null -> {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SelectionContainer(Modifier.weight(1f)) {
                        Text(token, style = SyncBoardTheme.typography.bodySmall.copy(fontFamily = SyncBoardTheme.typography.mono.fontFamily))
                    }
                    SbIconButton(SbIcons.Copy, "Copy token", { copy(token) }, size = 36.dp)
                }
                Text("Shown once — copy it now.", style = SyncBoardTheme.typography.caption, color = colors.warning)
            }
            state.hasToken -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Token set", style = SyncBoardTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                SbButton("Regenerate", { onAction(AssistantAction.Regenerate) }, style = ButtonStyle.Secondary, icon = SbIcons.Refresh)
            }
            else -> Text("A token is made when you turn the switch on.", style = SyncBoardTheme.typography.bodySmall, color = colors.onSurfaceMuted)
        }
    }
}

@Composable
private fun Snippet(snippet: String, copy: (String) -> Unit) {
    val colors = SyncBoardTheme.colors
    Box(Modifier.fillMaxWidth().clip(SyncBoardTheme.shapes.md).background(colors.surfaceVariant)) {
        SelectionContainer(Modifier.horizontalScroll(rememberScrollState()).padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 48.dp)) {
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
