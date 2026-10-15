package org.abdat.syncboard.assistant.application

/**
 * What a platform adds for board tools (design D9, D17): a text measurer and the MCP endpoint
 * that serves the tools. Only the desktop has one; elsewhere `PlatformServices.assistant` is null.
 */
class AssistantPlatform(
    val measurer: ItemMeasurer,
    val endpoint: (BoardTools) -> McpEndpoint,
)
