package org.abdat.syncboard.assistant.presentation

import org.abdat.syncboard.assistant.domain.AiClient
import org.abdat.syncboard.assistant.domain.ClientStatus

/** Where each client's snippet goes, shown above it in the Connect AI panel. */
val AiClient.where: String
    get() = when (this) {
        AiClient.ClaudeCode -> "Run once in a terminal"
        AiClient.Codex -> "Add to ~/.codex/config.toml, and export the token in the shell that starts Codex"
        AiClient.Antigravity -> "MCP Servers → Manage MCP Servers → View raw config, then restart Antigravity"
        AiClient.OpenCode -> "Add to opencode.json in your project or ~/.config/opencode/opencode.json"
    }

/** The status a client's tab shows after Check clients (mcp-client-setup spec "Check clients"). */
val ClientStatus.label: String
    get() = when (this) {
        ClientStatus.SetUp -> "Set up"
        ClientStatus.OldToken -> "Old token"
        is ClientStatus.WrongPort -> "Wrong port ($port)"
        ClientStatus.NotSetUp -> "Not set up"
        is ClientStatus.CantCheck -> "Can't check"
    }

/** A sentence under the status, or null when the label says it all. */
val ClientStatus.detail: String?
    get() = when (this) {
        ClientStatus.OldToken -> "Its token is not the current one, so SyncBoard refuses it. Regenerate, then update it."
        is ClientStatus.WrongPort -> "It points at port $port, not this server's port."
        is ClientStatus.CantCheck -> reason
        ClientStatus.SetUp, ClientStatus.NotSetUp -> null
    }

/** "Claude Code and Antigravity use the current token and will stop working until they are updated". */
fun regenerateWarning(inUse: List<AiClient>): String = when (inUse.size) {
    0 -> "Every client set up with the current token will stop working until it gets the new one."
    else -> "${names(inUse)} ${if (inUse.size == 1) "uses" else "use"} the current token and will stop working until " +
        "${if (inUse.size == 1) "it is" else "they are"} updated. You can update ${if (inUse.size == 1) "it" else "them"} right after."
}

private fun names(clients: List<AiClient>): String {
    val labels = clients.map { it.label }
    return if (labels.size == 1) labels.single() else labels.dropLast(1).joinToString(", ") + " and " + labels.last()
}
