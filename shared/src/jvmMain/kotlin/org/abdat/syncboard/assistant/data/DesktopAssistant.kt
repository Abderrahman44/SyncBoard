package org.abdat.syncboard.assistant.data

import org.abdat.syncboard.assistant.application.AssistantPlatform

/** The desktop's board tools: Compose text measuring and the loopback MCP server. */
fun desktopAssistant(version: String): AssistantPlatform = AssistantPlatform(JvmItemMeasurer()) { tools ->
    McpBoardServer(tools, version, now = System::currentTimeMillis, log = { println("SyncBoard: $it") })
}
