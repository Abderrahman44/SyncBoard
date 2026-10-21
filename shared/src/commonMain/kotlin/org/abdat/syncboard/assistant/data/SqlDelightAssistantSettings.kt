package org.abdat.syncboard.assistant.data

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import org.abdat.syncboard.assistant.application.AssistantSettings
import org.abdat.syncboard.assistant.domain.McpSettings
import org.abdat.syncboard.storage.SyncBoardDatabase

/** MCP settings in the `setting` key-value table; unknown or invalid values read as defaults. */
class SqlDelightAssistantSettings(
    private val db: SyncBoardDatabase,
    scope: CoroutineScope,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : AssistantSettings {

    private fun key(name: String) = db.settingQueries.get(name).asFlow().mapToList(io)

    override val mcp: StateFlow<McpSettings> = combine(key(ENABLED), key(PORT), key(TOKEN_HASH)) { enabled, port, hash ->
        McpSettings(
            enabled = enabled.firstOrNull() == "1",
            port = port.firstOrNull()?.toIntOrNull()?.takeIf { it in McpSettings.PORTS } ?: McpSettings.DEFAULT_PORT,
            tokenHash = hash.firstOrNull()?.takeIf { it.length == 64 },
        )
    }.stateIn(scope, SharingStarted.Eagerly, McpSettings())

    override suspend fun setMcpEnabled(enabled: Boolean) = put(ENABLED, if (enabled) "1" else "0")

    override suspend fun setMcpPort(port: Int) {
        require(port in McpSettings.PORTS) { "Port out of range" }
        put(PORT, port.toString())
    }

    override suspend fun setMcpTokenHash(hash: String) = put(TOKEN_HASH, hash)

    private suspend fun put(key: String, value: String) {
        withContext(io) { db.settingQueries.put(key, value) }
    }

    private companion object {
        const val ENABLED = "mcp.enabled"
        const val PORT = "mcp.port"
        const val TOKEN_HASH = "mcp.tokenHash"
    }
}

/** For previews and tests. */
class InMemoryAssistantSettings(initial: McpSettings = McpSettings()) : AssistantSettings {
    private val state = MutableStateFlow(initial)
    override val mcp: StateFlow<McpSettings> = state.asStateFlow()
    override suspend fun setMcpEnabled(enabled: Boolean) = state.update { it.copy(enabled = enabled) }
    override suspend fun setMcpPort(port: Int) {
        require(port in McpSettings.PORTS) { "Port out of range" }
        state.update { it.copy(port = port) }
    }
    override suspend fun setMcpTokenHash(hash: String) = state.update { it.copy(tokenHash = hash) }
}
