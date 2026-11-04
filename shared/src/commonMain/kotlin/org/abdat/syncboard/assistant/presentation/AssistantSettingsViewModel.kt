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
import org.abdat.syncboard.assistant.application.ClientConfigs
import org.abdat.syncboard.assistant.application.ClientSnippets
import org.abdat.syncboard.assistant.application.McpEndpoint
import org.abdat.syncboard.assistant.application.McpServerState
import org.abdat.syncboard.assistant.application.Rejections
import org.abdat.syncboard.assistant.application.ToolCall
import org.abdat.syncboard.assistant.domain.AiClient
import org.abdat.syncboard.assistant.domain.ClientEntry
import org.abdat.syncboard.assistant.domain.ClientStatus
import org.abdat.syncboard.assistant.domain.Connection
import org.abdat.syncboard.assistant.domain.McpSettings
import org.abdat.syncboard.assistant.domain.McpToken
import org.abdat.syncboard.assistant.domain.SetUpResult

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
    val lastClient: String? = null,
    val rejections: Rejections = Rejections(),
    /** False where SyncBoard cannot reach the clients' config files; Check clients and Set up are hidden. */
    val canManageClients: Boolean = false,
    /** Each client's status from the last Check clients; empty until then. */
    val clientStatus: Map<AiClient, ClientStatus> = emptyMap(),
    val checking: Boolean = false,
    /** The outcome of the last Set up or update, per client. */
    val setUpResult: Map<AiClient, SetUpResult> = emptyMap(),
    /** Set up needs the token in clear, so it works only while the fresh token is on screen (design E4). */
    val canSetUp: Boolean = false,
    /** Non-null while the Regenerate confirmation is open: the clients that use the current token. */
    val confirmRegenerate: List<AiClient>? = null,
    /** After a Regenerate: the clients that used the old token and can be updated in one step. */
    val updateOffer: List<AiClient> = emptyList(),
    /** The bridge option exists only when the packaged launcher is known (mcp-stdio-bridge spec). */
    val bridgeAvailable: Boolean = false,
    val useBridge: Boolean = false,
)

sealed interface AssistantAction {
    data class SetEnabled(val enabled: Boolean) : AssistantAction
    data class ChangePort(val text: String) : AssistantAction

    /** Opens the confirmation; nothing changes until [ConfirmRegenerate]. */
    data object Regenerate : AssistantAction
    data object ConfirmRegenerate : AssistantAction
    data object CancelRegenerate : AssistantAction
    data class SelectClient(val client: AiClient) : AssistantAction
    data object CheckClients : AssistantAction
    data class SetUp(val client: AiClient) : AssistantAction

    /** Sets up again, with the new token, every client that used the old one. */
    data object UpdateClients : AssistantAction
    data class SetBridge(val on: Boolean) : AssistantAction

    /** The panel closed: the fresh token is never shown again (app-screens spec "Reopened later"). */
    data object Closed : AssistantAction
}

/** The Connect AI panel (app-screens spec "Connect AI panel", mcp-client-setup spec); the server follows the saved settings. */
class AssistantSettingsViewModel(
    private val settings: AssistantSettings,
    private val endpoint: McpEndpoint,
    private val clientConfigs: ClientConfigs? = null,
    private val bridgeLauncher: String? = null,
) : ViewModel() {

    private data class Local(
        val portText: String? = null,
        val freshToken: String? = null,
        val client: AiClient = AiClient.ClaudeCode,
        val clientStatus: Map<AiClient, ClientStatus> = emptyMap(),
        val checking: Boolean = false,
        val setUpResult: Map<AiClient, SetUpResult> = emptyMap(),
        val confirmRegenerate: List<AiClient>? = null,
        val updateOffer: List<AiClient> = emptyList(),
        val useBridge: Boolean = false,
    )

    private val local = MutableStateFlow(Local())

    private val activity = combine(endpoint.state, endpoint.lastCall, endpoint.lastClient, endpoint.rejections) { server, call, client, rejections ->
        Activity(server, call, client, rejections)
    }

    private data class Activity(val server: McpServerState, val lastCall: ToolCall?, val lastClient: String?, val rejections: Rejections)

    val state: StateFlow<AssistantUiState> = combine(settings.mcp, activity, local) { saved, activity, local ->
        val portText = local.portText ?: saved.port.toString()
        AssistantUiState(
            enabled = saved.enabled,
            portText = portText,
            portError = portError(portText),
            canEditPort = !saved.enabled,
            server = activity.server,
            freshToken = local.freshToken,
            hasToken = saved.tokenHash != null,
            client = local.client,
            snippet = ClientSnippets.of(local.client, saved.port, local.freshToken, connection(local)),
            lastCall = activity.lastCall,
            lastClient = activity.lastClient,
            rejections = activity.rejections,
            canManageClients = clientConfigs != null,
            clientStatus = local.clientStatus,
            checking = local.checking,
            setUpResult = local.setUpResult,
            canSetUp = clientConfigs != null && local.freshToken != null,
            confirmRegenerate = local.confirmRegenerate,
            updateOffer = local.updateOffer,
            bridgeAvailable = bridgeLauncher != null,
            useBridge = local.useBridge && bridgeLauncher != null,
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
            AssistantAction.Regenerate -> viewModelScope.launch {
                val inUse = check().filterValues { it == ClientStatus.SetUp }.keys.toList()
                local.update { it.copy(confirmRegenerate = inUse) }
            }
            AssistantAction.CancelRegenerate -> local.update { it.copy(confirmRegenerate = null) }
            AssistantAction.ConfirmRegenerate -> viewModelScope.launch {
                val inUse = local.value.confirmRegenerate ?: return@launch
                local.update { it.copy(confirmRegenerate = null, updateOffer = inUse.takeIf { clientConfigs != null }.orEmpty(), setUpResult = emptyMap()) }
                newToken()
                check()
            }
            is AssistantAction.SelectClient -> local.update { it.copy(client = action.client) }
            AssistantAction.CheckClients -> viewModelScope.launch { check() }
            is AssistantAction.SetUp -> viewModelScope.launch { setUp(listOf(action.client)) }
            AssistantAction.UpdateClients -> viewModelScope.launch {
                val clients = local.value.updateOffer
                local.update { it.copy(updateOffer = emptyList()) }
                setUp(clients)
            }
            is AssistantAction.SetBridge -> local.update { it.copy(useBridge = action.on) }
            AssistantAction.Closed -> local.update {
                it.copy(freshToken = null, portText = null, confirmRegenerate = null, updateOffer = emptyList(), setUpResult = emptyMap())
            }
        }
    }

    private fun connection(local: Local): Connection =
        bridgeLauncher?.takeIf { local.useBridge }?.let(Connection::Bridge) ?: Connection.Http

    /** Reads every client's entry; the result shows on the tabs. Without config access there is nothing to read. */
    private suspend fun check(): Map<AiClient, ClientStatus> {
        val configs = clientConfigs ?: return emptyMap()
        local.update { it.copy(checking = true) }
        val saved = settings.mcp.value
        val statuses = try {
            configs.check(saved.port, saved.tokenHash)
        } finally {
            local.update { it.copy(checking = false) }
        }
        local.update { it.copy(clientStatus = statuses) }
        return statuses
    }

    private suspend fun setUp(clients: List<AiClient>) {
        val configs = clientConfigs ?: return
        val token = local.value.freshToken ?: return
        val entry = ClientEntry(settings.mcp.value.port, token, connection(local.value))
        for (client in clients) {
            val result = configs.setUp(client, entry)
            local.update { it.copy(setUpResult = it.setUpResult + (client to result)) }
        }
        check()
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
