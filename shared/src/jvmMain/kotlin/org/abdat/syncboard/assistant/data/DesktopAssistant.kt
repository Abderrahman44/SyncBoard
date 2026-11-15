package org.abdat.syncboard.assistant.data

import org.abdat.syncboard.assistant.application.AssistantPlatform

/** The desktop's board and game tools: Compose text measuring, the loopback MCP server and the clients' config files. */
fun desktopAssistant(version: String): AssistantPlatform = AssistantPlatform(
    measurer = JvmItemMeasurer(),
    clientConfigs = ClientConfigFiles(),
    bridgeLauncher = System.getProperty("jpackage.app-path")?.takeIf(String::isNotBlank),
) { boardTools, gameTools ->
    McpBoardServer(boardTools, gameTools, version, now = System::currentTimeMillis, log = { println("SyncBoard: $it") })
}
