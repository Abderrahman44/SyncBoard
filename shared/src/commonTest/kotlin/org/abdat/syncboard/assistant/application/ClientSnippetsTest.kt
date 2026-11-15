package org.abdat.syncboard.assistant.application

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.abdat.syncboard.assistant.domain.AiClient
import org.abdat.syncboard.assistant.domain.Connection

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

    private val bridge = Connection.Bridge("/opt/syncboard/bin/SyncBoard")

    @Test
    fun `claude code bridge snippet passes the token as an env var`() = assertEquals(
        """claude mcp add syncboard --env SYNCBOARD_MCP_TOKEN=abc -- "/opt/syncboard/bin/SyncBoard" --mcp-stdio --port 7777""",
        ClientSnippets.of(AiClient.ClaudeCode, 7777, "abc", bridge),
    )

    @Test
    fun `codex bridge snippet is a stdio command with the token in env`() = assertEquals(
        """
        [mcp_servers.syncboard]
        command = "/opt/syncboard/bin/SyncBoard"
        args = ["--mcp-stdio", "--port", "7777"]
        env = { SYNCBOARD_MCP_TOKEN = "abc" }
        """.trimIndent(),
        ClientSnippets.of(AiClient.Codex, 7777, "abc", bridge),
    )

    @Test
    fun `json bridge snippets parse and escape Windows paths`() {
        val windows = Connection.Bridge("C:\\Program Files\\SyncBoard\\SyncBoard.exe")
        val antigravity = Json.parseToJsonElement(ClientSnippets.of(AiClient.Antigravity, 7790, "abc", windows)).jsonObject["mcpServers"]!!.jsonObject["syncboard"]!!.jsonObject
        assertEquals(windows.launcher, antigravity["command"]!!.jsonPrimitive.content)
        assertEquals(listOf("--mcp-stdio", "--port", "7790"), antigravity["args"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertEquals("abc", antigravity["env"]!!.jsonObject["SYNCBOARD_MCP_TOKEN"]!!.jsonPrimitive.content)

        val opencode = Json.parseToJsonElement(ClientSnippets.of(AiClient.OpenCode, 7790, "abc", windows)).jsonObject["mcp"]!!.jsonObject["syncboard"]!!.jsonObject
        assertEquals("local", opencode["type"]!!.jsonPrimitive.content)
        assertEquals(listOf(windows.launcher, "--mcp-stdio", "--port", "7790"), opencode["command"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertEquals("abc", opencode["environment"]!!.jsonObject["SYNCBOARD_MCP_TOKEN"]!!.jsonPrimitive.content)
    }

    @Test
    fun `bridge snippets follow the port and hide the token`() = AiClient.entries.forEach { client ->
        val snippet = ClientSnippets.of(client, 7790, token = null, bridge)
        assertTrue("7790" in snippet && "<token>" in snippet && "--mcp-stdio" in snippet, client.name)
    }
}
