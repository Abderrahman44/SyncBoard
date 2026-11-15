package org.abdat.syncboard.assistant.presentation

import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.abdat.syncboard.assistant.application.ClientConfigs
import org.abdat.syncboard.assistant.application.McpEndpoint
import org.abdat.syncboard.assistant.application.McpServerState
import org.abdat.syncboard.assistant.application.Rejections
import org.abdat.syncboard.assistant.application.ToolCall
import org.abdat.syncboard.assistant.data.InMemoryAssistantSettings
import org.abdat.syncboard.assistant.domain.AiClient
import org.abdat.syncboard.assistant.domain.ClientEntry
import org.abdat.syncboard.assistant.domain.ClientStatus
import org.abdat.syncboard.assistant.domain.Connection
import org.abdat.syncboard.assistant.domain.McpToken
import org.abdat.syncboard.assistant.domain.SetUpResult

/** The Connect AI panel's rules (app-screens spec "Connect AI panel"). */
@OptIn(ExperimentalCoroutinesApi::class)
class AssistantSettingsViewModelTest {

    private class FakeEndpoint : McpEndpoint {
        var made = 0
        override val state: StateFlow<McpServerState> = MutableStateFlow(McpServerState.Off)
        override val lastCall: StateFlow<ToolCall?> = MutableStateFlow(null)
        override val rejections = MutableStateFlow(Rejections())
        override val lastClient = MutableStateFlow<String?>(null)
        override suspend fun start(port: Int, tokenHash: String) = Unit
        override suspend fun stop() = Unit
        override fun newToken() = "token-${++made}"
    }

    /** Clients that are "Set up" while their token's hash is the saved one. */
    private inner class FakeConfigs : ClientConfigs {
        val tokens = mutableMapOf<AiClient, String>()
        val setUps = mutableListOf<Pair<AiClient, ClientEntry>>()
        override suspend fun check(port: Int, tokenHash: String?) = AiClient.entries.associateWith { client ->
            val token = tokens[client]
            if (token == null) ClientStatus.NotSetUp else ClientStatus.of(port, McpToken.hash(token), port, tokenHash)
        }
        override suspend fun setUp(client: AiClient, entry: ClientEntry): SetUpResult {
            setUps += client to entry
            tokens[client] = entry.token
            return SetUpResult.Done()
        }
    }

    private val settings = InMemoryAssistantSettings()
    private val endpoint = FakeEndpoint()
    private val configs = FakeConfigs()
    private val store = ViewModelStore()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @AfterTest
    fun tearDown() {
        store.clear()
        Dispatchers.resetMain()
    }

    private var launcher: String? = null

    private fun TestScope.viewModel(): AssistantSettingsViewModel {
        val vm = ViewModelProvider.create(store, viewModelFactory { initializer { AssistantSettingsViewModel(settings, endpoint, configs, launcher) } })[AssistantSettingsViewModel::class]
        backgroundScope.launch { vm.state.collect {} }
        runCurrent()
        return vm
    }

    @Test
    fun `the first switch-on makes a token and shows it once`() = runTest {
        val vm = viewModel()
        vm.onAction(AssistantAction.SetEnabled(true))
        runCurrent()
        val state = vm.state.value
        assertTrue(state.enabled)
        assertEquals("token-1", state.freshToken)
        assertEquals(McpToken.hash("token-1"), settings.mcp.value.tokenHash)
        assertTrue("Bearer token-1" in state.snippet)

        vm.onAction(AssistantAction.Closed)
        runCurrent()
        assertNull(vm.state.value.freshToken)
        assertTrue("<token>" in vm.state.value.snippet)
        assertTrue(vm.state.value.hasToken)
    }

    @Test
    fun `turning on again keeps the token and regenerate replaces it`() = runTest {
        val vm = viewModel()
        vm.onAction(AssistantAction.SetEnabled(true)); runCurrent()
        vm.onAction(AssistantAction.SetEnabled(false)); runCurrent()
        vm.onAction(AssistantAction.SetEnabled(true)); runCurrent()
        assertEquals(1, endpoint.made)
        vm.onAction(AssistantAction.Regenerate); runCurrent()
        assertEquals(McpToken.hash("token-1"), settings.mcp.value.tokenHash)
        vm.onAction(AssistantAction.ConfirmRegenerate); runCurrent()
        assertEquals(McpToken.hash("token-2"), settings.mcp.value.tokenHash)
        assertEquals("token-2", vm.state.value.freshToken)
    }

    @Test
    fun `the port changes only while the server is off`() = runTest {
        val vm = viewModel()
        vm.onAction(AssistantAction.ChangePort("7790")); runCurrent()
        assertEquals(7790, settings.mcp.value.port)
        assertTrue("127.0.0.1:7790" in vm.state.value.snippet)
        vm.onAction(AssistantAction.ChangePort("80")); runCurrent()
        assertEquals(7790, settings.mcp.value.port)
        assertTrue(vm.state.value.portError != null)

        vm.onAction(AssistantAction.ChangePort("7790")); runCurrent()
        vm.onAction(AssistantAction.SetEnabled(true)); runCurrent()
        vm.onAction(AssistantAction.ChangePort("7800")); runCurrent()
        assertEquals(7790, settings.mcp.value.port)
        assertEquals(false, vm.state.value.canEditPort)
    }

    @Test
    fun `Set up works only while the fresh token is on screen`() = runTest {
        val vm = viewModel()
        vm.onAction(AssistantAction.SetEnabled(true)); runCurrent()
        assertTrue(vm.state.value.canSetUp)
        vm.onAction(AssistantAction.SetUp(AiClient.Antigravity)); runCurrent()
        assertEquals(listOf(AiClient.Antigravity), configs.setUps.map { it.first })
        assertEquals("token-1", configs.setUps.single().second.token)
        assertEquals(ClientStatus.SetUp, vm.state.value.clientStatus[AiClient.Antigravity])

        vm.onAction(AssistantAction.Closed); runCurrent()
        assertFalse(vm.state.value.canSetUp)
        vm.onAction(AssistantAction.SetUp(AiClient.OpenCode)); runCurrent()
        assertEquals(1, configs.setUps.size)
    }

    @Test
    fun `Regenerate then Cancel keeps the token`() = runTest {
        configs.tokens[AiClient.ClaudeCode] = "token-1"
        val vm = viewModel()
        vm.onAction(AssistantAction.SetEnabled(true)); runCurrent()
        vm.onAction(AssistantAction.Closed); runCurrent()
        vm.onAction(AssistantAction.Regenerate); runCurrent()
        assertEquals(listOf(AiClient.ClaudeCode), vm.state.value.confirmRegenerate)
        vm.onAction(AssistantAction.CancelRegenerate); runCurrent()
        assertNull(vm.state.value.confirmRegenerate)
        assertEquals(McpToken.hash("token-1"), settings.mcp.value.tokenHash)
        assertEquals(1, endpoint.made)
    }

    @Test
    fun `Regenerate then Update sets up exactly the clients that used the old token`() = runTest {
        configs.tokens[AiClient.ClaudeCode] = "token-1"
        configs.tokens[AiClient.Antigravity] = "token-1"
        configs.tokens[AiClient.OpenCode] = "ancient"
        val vm = viewModel()
        vm.onAction(AssistantAction.SetEnabled(true)); runCurrent()
        vm.onAction(AssistantAction.Closed); runCurrent()

        vm.onAction(AssistantAction.Regenerate); runCurrent()
        vm.onAction(AssistantAction.ConfirmRegenerate); runCurrent()
        assertEquals(listOf(AiClient.ClaudeCode, AiClient.Antigravity), vm.state.value.updateOffer)
        assertEquals(ClientStatus.OldToken, vm.state.value.clientStatus[AiClient.ClaudeCode])

        vm.onAction(AssistantAction.UpdateClients); runCurrent()
        assertEquals(listOf(AiClient.ClaudeCode to "token-2", AiClient.Antigravity to "token-2"), configs.setUps.map { it.first to it.second.token })
        assertEquals(ClientStatus.SetUp, vm.state.value.clientStatus[AiClient.ClaudeCode])
        assertEquals(ClientStatus.SetUp, vm.state.value.clientStatus[AiClient.Antigravity])
        assertEquals(ClientStatus.OldToken, vm.state.value.clientStatus[AiClient.OpenCode])
        assertTrue(vm.state.value.updateOffer.isEmpty())
    }

    @Test
    fun `the bridge option exists only with a known launcher`() = runTest {
        val vm = viewModel()
        assertFalse(vm.state.value.bridgeAvailable)
        vm.onAction(AssistantAction.SetBridge(true)); runCurrent()
        assertFalse(vm.state.value.useBridge)
        assertTrue("--transport http" in vm.state.value.snippet)
    }

    @Test
    fun `with a launcher the bridge switches snippets and set up`() = runTest {
        launcher = "/opt/syncboard/bin/SyncBoard"
        val vm = viewModel()
        assertTrue(vm.state.value.bridgeAvailable)
        vm.onAction(AssistantAction.SetBridge(true))
        vm.onAction(AssistantAction.SetEnabled(true)); runCurrent()
        assertTrue("-- \"/opt/syncboard/bin/SyncBoard\" --mcp-stdio --port 7777" in vm.state.value.snippet, vm.state.value.snippet)
        vm.onAction(AssistantAction.SetUp(AiClient.ClaudeCode)); runCurrent()
        assertEquals(Connection.Bridge("/opt/syncboard/bin/SyncBoard"), configs.setUps.single().second.connection)
    }
}
