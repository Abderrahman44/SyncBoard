package org.abdat.syncboard.assistant.presentation

/** An AI client SyncBoard has a ready-made config for (mcp-server spec "Client compatibility"). */
enum class AiClient(val label: String, val where: String) {
    ClaudeCode("Claude Code", "Run once in a terminal"),
    Codex("Codex", "Add to ~/.codex/config.toml, and export the token in the shell that starts Codex"),
    Antigravity("Antigravity", "MCP Servers → Manage MCP Servers → View raw config, then restart Antigravity"),
    OpenCode("OpenCode", "Add to opencode.json in your project or ~/.config/opencode/opencode.json"),
}

/**
 * The config each client needs: the URL plus a bearer header, nothing else (design D4). The token
 * is filled in while it is on screen, and is a `<token>` placeholder otherwise.
 */
object ClientSnippets {

    const val TOKEN_PLACEHOLDER = "<token>"
    const val CODEX_TOKEN_VARIABLE = "SYNCBOARD_MCP_TOKEN"

    fun of(client: AiClient, port: Int, token: String?): String {
        val url = "http://127.0.0.1:$port/mcp"
        val bearer = "Bearer ${token ?: TOKEN_PLACEHOLDER}"
        return when (client) {
            AiClient.ClaudeCode -> """claude mcp add --transport http syncboard $url --header "Authorization: $bearer""""
            AiClient.Codex -> """
                |[mcp_servers.syncboard]
                |url = "$url"
                |bearer_token_env_var = "$CODEX_TOKEN_VARIABLE"
                |
                |export $CODEX_TOKEN_VARIABLE="${token ?: TOKEN_PLACEHOLDER}"
            """.trimMargin()
            AiClient.Antigravity -> """
                |{
                |  "mcpServers": {
                |    "syncboard": {
                |      "serverUrl": "$url",
                |      "headers": { "Authorization": "$bearer" }
                |    }
                |  }
                |}
            """.trimMargin()
            AiClient.OpenCode -> """
                |{
                |  "${'$'}schema": "https://opencode.ai/config.json",
                |  "mcp": {
                |    "syncboard": {
                |      "type": "remote",
                |      "url": "$url",
                |      "oauth": false,
                |      "headers": { "Authorization": "$bearer" }
                |    }
                |  }
                |}
            """.trimMargin()
        }
    }
}
