package org.abdat.syncboard.assistant.application

import org.abdat.syncboard.assistant.domain.AiClient
import org.abdat.syncboard.assistant.domain.Connection

/**
 * The config each client needs (design D4, E5): the URL plus a bearer header, or the bridge command with
 * the token in `SYNCBOARD_MCP_TOKEN`. The token is filled in while it is on screen, and is a `<token>`
 * placeholder otherwise.
 */
object ClientSnippets {

    const val TOKEN_PLACEHOLDER = "<token>"
    const val TOKEN_VARIABLE = "SYNCBOARD_MCP_TOKEN"
    const val CODEX_TOKEN_VARIABLE = TOKEN_VARIABLE

    fun of(client: AiClient, port: Int, token: String?, connection: Connection = Connection.Http): String =
        when (connection) {
            Connection.Http -> http(client, port, token ?: TOKEN_PLACEHOLDER)
            is Connection.Bridge -> bridge(client, port, token ?: TOKEN_PLACEHOLDER, connection.launcher)
        }

    /** Codex's `[mcp_servers.syncboard]` table; over HTTP its token comes from [CODEX_TOKEN_VARIABLE]. */
    fun codexSection(port: Int, token: String, connection: Connection): String = when (connection) {
        Connection.Http -> """
            |[mcp_servers.syncboard]
            |url = "http://127.0.0.1:$port/mcp"
            |bearer_token_env_var = "$CODEX_TOKEN_VARIABLE"
        """.trimMargin()
        is Connection.Bridge -> """
            |[mcp_servers.syncboard]
            |command = ${quoted(connection.launcher)}
            |args = [${bridgeArgs(port).joinToString(", ") { quoted(it) }}]
            |env = { $TOKEN_VARIABLE = ${quoted(token)} }
        """.trimMargin()
    }

    /** The line Codex's user runs in the shell that starts Codex. */
    fun codexExport(token: String): String = """export $CODEX_TOKEN_VARIABLE="$token""""

    /** The bridge's arguments after the launcher (mcp-stdio-bridge spec "Bridge launch mode"). */
    fun bridgeArgs(port: Int): List<String> = listOf("--mcp-stdio", "--port", port.toString())

    private fun http(client: AiClient, port: Int, token: String): String {
        val url = "http://127.0.0.1:$port/mcp"
        val bearer = "Bearer $token"
        return when (client) {
            AiClient.ClaudeCode -> """claude mcp add --transport http syncboard $url --header "Authorization: $bearer""""
            AiClient.Codex -> codexSection(port, token, Connection.Http) + "\n\n" + codexExport(token)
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

    private fun bridge(client: AiClient, port: Int, token: String, launcher: String): String {
        val args = bridgeArgs(port)
        val quotedArgs = args.joinToString(", ") { quoted(it) }
        return when (client) {
            AiClient.ClaudeCode ->
                """claude mcp add syncboard --env $TOKEN_VARIABLE=$token -- "$launcher" ${args.joinToString(" ")}"""
            AiClient.Codex -> codexSection(port, token, Connection.Bridge(launcher))
            AiClient.Antigravity -> """
                |{
                |  "mcpServers": {
                |    "syncboard": {
                |      "command": ${quoted(launcher)},
                |      "args": [$quotedArgs],
                |      "env": { "$TOKEN_VARIABLE": ${quoted(token)} }
                |    }
                |  }
                |}
            """.trimMargin()
            AiClient.OpenCode -> """
                |{
                |  "${'$'}schema": "https://opencode.ai/config.json",
                |  "mcp": {
                |    "syncboard": {
                |      "type": "local",
                |      "command": [${quoted(launcher)}, $quotedArgs],
                |      "environment": { "$TOKEN_VARIABLE": ${quoted(token)} }
                |    }
                |  }
                |}
            """.trimMargin()
        }
    }

    /** A JSON (and TOML basic) string: Windows launcher paths carry backslashes. */
    private fun quoted(value: String): String =
        "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
}
