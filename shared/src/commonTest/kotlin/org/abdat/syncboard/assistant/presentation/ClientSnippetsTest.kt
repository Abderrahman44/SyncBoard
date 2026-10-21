package org.abdat.syncboard.assistant.presentation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ClientSnippetsTest {

    @Test
    fun `claude code gets an http add command with the header`() = assertEquals(
        """claude mcp add --transport http syncboard http://127.0.0.1:7777/mcp --header "Authorization: Bearer abc"""",
        ClientSnippets.of(AiClient.ClaudeCode, 7777, "abc"),
    )

    @Test
    fun `codex reads the token from an environment variable`() = assertEquals(
        """
        [mcp_servers.syncboard]
        url = "http://127.0.0.1:7777/mcp"
        bearer_token_env_var = "SYNCBOARD_MCP_TOKEN"

        export SYNCBOARD_MCP_TOKEN="abc"
        """.trimIndent(),
        ClientSnippets.of(AiClient.Codex, 7777, "abc"),
    )

    @Test
    fun `antigravity uses serverUrl and headers`() {
        val snippet = ClientSnippets.of(AiClient.Antigravity, 7777, "abc")
        assertTrue("\"serverUrl\": \"http://127.0.0.1:7777/mcp\"" in snippet)
        assertTrue("\"headers\": { \"Authorization\": \"Bearer abc\" }" in snippet)
        assertFalse("\"url\"" in snippet)
    }

    @Test
    fun `opencode is a remote server with oauth off`() {
        val snippet = ClientSnippets.of(AiClient.OpenCode, 7777, "abc")
        listOf("\"type\": \"remote\"", "\"url\": \"http://127.0.0.1:7777/mcp\"", "\"oauth\": false", "\"Authorization\": \"Bearer abc\"", "\"\$schema\"")
            .forEach { assertTrue(it in snippet, it) }
    }

    @Test
    fun `a port change updates every snippet and a hidden token is a placeholder`() = AiClient.entries.forEach { client ->
        val snippet = ClientSnippets.of(client, 7790, token = null)
        assertTrue("127.0.0.1:7790" in snippet, client.name)
        assertFalse("7777" in snippet, client.name)
        assertTrue("<token>" in snippet, client.name)
    }
}
