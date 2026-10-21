package org.abdat.syncboard.assistant.application

import org.abdat.syncboard.game.application.GameTools

/**
 * What a platform adds for board and game tools (design D9, D12, D17): a text measurer and the MCP endpoint
 * that serves the tools. Only the desktop has one; elsewhere `PlatformServices.assistant` is null.
 */
class AssistantPlatform(
    val measurer: ItemMeasurer,
    val endpoint: (BoardTools, GameTools) -> McpEndpoint,
) {
    constructor(
        measurer: ItemMeasurer,
        legacyEndpoint: (BoardTools) -> McpEndpoint,
    ) : this(measurer, { boardTools, _ -> legacyEndpoint(boardTools) })
}
