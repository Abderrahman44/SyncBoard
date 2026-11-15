package org.abdat.syncboard.assistant.application

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.abdat.syncboard.assistant.domain.McpSettings

sealed interface McpServerState {
    data object Off : McpServerState
    data object Starting : McpServerState
    data class Running(val url: String) : McpServerState
    data class Failed(val reason: String) : McpServerState
}

/** The latest tool call, for the Connect AI panel; never its arguments (mcp-server spec). */
data class ToolCall(val tool: String, val atEpochMillis: Long)

/** Requests refused for a missing or wrong token since the server started (mcp-server spec "Server state is visible"). */
data class Rejections(val count: Int = 0, val lastAtEpochMillis: Long? = null)

/** The local MCP endpoint (mcp-server spec). Only the desktop has one; elsewhere it is absent. */
interface McpEndpoint {
    val state: StateFlow<McpServerState>
    val lastCall: StateFlow<ToolCall?>

    /** 401s since the last start; never any part of the rejected token. */
    val rejections: StateFlow<Rejections>

    /** `clientInfo.title ?: clientInfo.name` from the last `initialize`, for example "Claude Code". */
    val lastClient: StateFlow<String?>

    /** Serves `/mcp` on 127.0.0.1:[port] to callers whose bearer token hashes to [tokenHash]. */
    suspend fun start(port: Int, tokenHash: String)

    suspend fun stop()

    /** 32 bytes from the platform's secure random source, base64url without padding. */
    fun newToken(): String
}

/** The saved MCP settings (mcp-server spec "Desktop-only, off by default"). */
interface AssistantSettings {
    val mcp: StateFlow<McpSettings>
    suspend fun setMcpEnabled(enabled: Boolean)
    suspend fun setMcpPort(port: Int)
    suspend fun setMcpTokenHash(hash: String)
}

/**
 * Keeps the endpoint in step with the settings for the life of the app: it runs while enabled
 * with a token, restarts when the port or token changes, and stops otherwise.
 */
class McpServerController(
    private val settings: AssistantSettings,
    private val endpoint: McpEndpoint,
) {
    fun launchIn(scope: CoroutineScope) {
        scope.launch {
            settings.mcp
                .map { if (it.enabled && it.tokenHash != null) it.port to it.tokenHash else null }
                .distinctUntilChanged()
                .collect { wanted ->
                    endpoint.stop()
                    if (wanted != null) endpoint.start(wanted.first, wanted.second)
                }
        }
    }
}
