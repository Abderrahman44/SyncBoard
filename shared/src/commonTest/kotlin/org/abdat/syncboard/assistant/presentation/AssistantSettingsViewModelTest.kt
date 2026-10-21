package org.abdat.syncboard.assistant.presentation

import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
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
import org.abdat.syncboard.assistant.application.McpEndpoint
import org.abdat.syncboard.assistant.application.McpServerState
import org.abdat.syncboard.assistant.application.ToolCall
import org.abdat.syncboard.assistant.data.InMemoryAssistantSettings
import org.abdat.syncboard.assistant.domain.McpToken

/** The Connect AI panel's rules (app-screens spec "Connect AI panel"). */
@OptIn(ExperimentalCoroutinesApi::class)
class AssistantSettingsViewModelTest {

    private class FakeEndpoint : McpEndpoint {
        var made = 0
        override val state: StateFlow<McpServerState> = MutableStateFlow(McpServerState.Off)
        override val lastCall: StateFlow<ToolCall?> = MutableStateFlow(null)
        override suspend fun start(port: Int, tokenHash: String) = Unit
        override suspend fun stop() = Unit
        override fun newToken() = "token-${++made}"
    }

    private val settings = InMemoryAssistantSettings()
    private val endpoint = FakeEndpoint()
    private val store = ViewModelStore()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @AfterTest
    fun tearDown() {
        store.clear()
        Dispatchers.resetMain()
    }

    private fun TestScope.viewModel(): AssistantSettingsViewModel {
        val vm = ViewModelProvider.create(store, viewModelFactory { initializer { AssistantSettingsViewModel(settings, endpoint) } })[AssistantSettingsViewModel::class]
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
}
