package org.abdat.syncboard.assistant.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.abdat.syncboard.assistant.application.AssistantSettings
import org.abdat.syncboard.assistant.application.McpEndpoint
import org.abdat.syncboard.assistant.application.McpServerState
import org.abdat.syncboard.assistant.application.ToolCall
import org.abdat.syncboard.assistant.domain.McpSettings
import org.abdat.syncboard.assistant.domain.McpToken

data class AssistantUiState(
    val enabled: Boolean = false,
    /** What the port field shows; saved once it is a valid port. */
    val portText: String = McpSettings.DEFAULT_PORT.toString(),
    val portError: String? = null,
    /** The port can change only while the server is off (client configs name it). */
    val canEditPort: Boolean = true,
    val server: McpServerState = McpServerState.Off,
    /** The token right after it was made; shown once, never again after the panel closes. */
    val freshToken: String? = null,
    val hasToken: Boolean = false,
    val client: AiClient = AiClient.ClaudeCode,
    val snippet: String = "",
    val lastCall: ToolCall? = null,
)

sealed interface AssistantAction {
    data class SetEnabled(val enabled: Boolean) : AssistantAction
    data class ChangePort(val text: String) : AssistantAction
    data object Regenerate : AssistantAction
    data class SelectClient(val client: AiClient) : AssistantAction

    /** The panel closed: the fresh token is never shown again (app-screens spec "Reopened later"). */
    data object Closed : AssistantAction
}

/** The Connect AI panel (app-screens spec "Connect AI panel"); the server follows the saved settings. */
class AssistantSettingsViewModel(
    private val settings: AssistantSettings,
    private val endpoint: McpEndpoint,
) : ViewModel() {

    private data class Local(val portText: String? = null, val freshToken: String? = null, val client: AiClient = AiClient.ClaudeCode)

    private val local = MutableStateFlow(Local())

    val state: StateFlow<AssistantUiState> = combine(settings.mcp, endpoint.state, endpoint.lastCall, local) { saved, server, lastCall, local ->
        val portText = local.portText ?: saved.port.toString()
        AssistantUiState(
            enabled = saved.enabled,
            portText = portText,
            portError = portError(portText),
            canEditPort = !saved.enabled,
            server = server,
            freshToken = local.freshToken,
            hasToken = saved.tokenHash != null,
            client = local.client,
            snippet = ClientSnippets.of(local.client, saved.port, local.freshToken),
            lastCall = lastCall,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AssistantUiState())

    fun onAction(action: AssistantAction) {
        when (action) {
            is AssistantAction.SetEnabled -> viewModelScope.launch {
                if (action.enabled && settings.mcp.value.tokenHash == null) newToken()
                settings.setMcpEnabled(action.enabled)
            }
            is AssistantAction.ChangePort -> {
                if (settings.mcp.value.enabled) return
                val text = action.text.filter(Char::isDigit).take(5)
                local.update { it.copy(portText = text) }
                text.toIntOrNull()?.takeIf { it in McpSettings.PORTS }?.let { port -> viewModelScope.launch { settings.setMcpPort(port) } }
            }
            AssistantAction.Regenerate -> viewModelScope.launch { newToken() }
            is AssistantAction.SelectClient -> local.update { it.copy(client = action.client) }
            AssistantAction.Closed -> local.update { it.copy(freshToken = null, portText = null) }
        }
    }

    /** Saving the new hash restarts a running server with it, so the old token stops at once. */
    private suspend fun newToken() {
        val token = endpoint.newToken()
        settings.setMcpTokenHash(McpToken.hash(token))
        local.update { it.copy(freshToken = token) }
    }

    private fun portError(text: String): String? =
        if (text.toIntOrNull()?.let { it in McpSettings.PORTS } == true) null
        else "Use a port from ${McpSettings.PORTS.first} to ${McpSettings.PORTS.last}"
}
