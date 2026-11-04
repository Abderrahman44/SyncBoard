package org.abdat.syncboard.assistant.application

import org.abdat.syncboard.game.application.GameTools

/**
 * What a platform adds for board and game tools (design D9, D12, D17, E2, E5): a text measurer, the MCP
 * endpoint that serves the tools, the AI clients' config files, and the launcher the stdio bridge runs
 * from. Only the desktop has one; elsewhere `PlatformServices.assistant` is null.
 */
class AssistantPlatform(
    val measurer: ItemMeasurer,
    val clientConfigs: ClientConfigs? = null,
    /** The packaged app's launcher (`jpackage.app-path`); null when it is not known, as under `gradle run`. */
    val bridgeLauncher: String? = null,
    val endpoint: (BoardTools, GameTools) -> McpEndpoint,
) {
    constructor(
        measurer: ItemMeasurer,
        legacyEndpoint: (BoardTools) -> McpEndpoint,
    ) : this(measurer, endpoint = { boardTools, _ -> legacyEndpoint(boardTools) })
}
