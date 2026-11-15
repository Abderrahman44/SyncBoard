package org.abdat.syncboard.assistant.data

import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.abdat.syncboard.assistant.domain.AiClient
import org.abdat.syncboard.assistant.domain.ClientEntry
import org.abdat.syncboard.assistant.domain.ClientStatus
import org.abdat.syncboard.assistant.domain.Connection
import org.abdat.syncboard.assistant.domain.McpToken
import org.abdat.syncboard.assistant.domain.SetUpResult

/** Reading and writing the clients' config files (mcp-client-setup spec, design E2–E3). */
class ClientConfigFilesTest {

    private val home: File = Files.createTempDirectory("syncboard-home").toFile()
    private val current = "current-token"
    private val hash = McpToken.hash(current)
    private val commands = mutableListOf<Pair<List<String>, File?>>()
    private var exitCode = 0
    private val runner = CommandRunner { command, dir -> commands += command to dir; CommandRunner.CommandResult(exitCode, "boom".takeIf { exitCode != 0 }) }
    private val configs = ClientConfigFiles(home, runner, claude = { listOf("/bin/claude") })

    @AfterTest
    fun tearDown() {
        home.deleteRecursively()
    }

    private fun file(path: String, text: String) = File(home, path).also { it.parentFile.mkdirs(); it.writeText(text) }

    private fun antigravity(token: String, port: Int = 7777) = file(
        ".gemini/antigravity/mcp_config.json",
        """{"mcpServers":{"other":{"command":"x"},"syncboard":{"serverUrl":"http://127.0.0.1:$port/mcp","headers":{"Authorization":"Bearer $token"}}}}""",
    )

    private fun check() = runBlocking { configs.check(7777, hash) }

    @Test
    fun `nothing configured is not set up`() {
        assertEquals(AiClient.entries.associateWith { ClientStatus.NotSetUp }, check())
    }

    @Test
    fun `a stale Antigravity token is an old token`() {
        antigravity("5uy0NH-old")
        assertEquals(ClientStatus.OldToken, check()[AiClient.Antigravity])
    }

    @Test
    fun `a matching hash is set up and another port is wrong`() {
        antigravity(current)
        assertEquals(ClientStatus.SetUp, check()[AiClient.Antigravity])
        antigravity(current, port = 7790)
        assertEquals(ClientStatus.WrongPort(7790), check()[AiClient.Antigravity])
    }

    @Test
    fun `a project-scope Claude Code entry is found and the worst entry decides`() {
        file(
            ".claude.json",
            """{"mcpServers":{"syncboard":{"type":"http","url":"http://127.0.0.1:7777/mcp","headers":{"Authorization":"Bearer $current"}}},
               "projects":{"/p":{"mcpServers":{"syncboard":{"type":"http","url":"http://127.0.0.1:7777/mcp","headers":{"Authorization":"Bearer old"}}}}}}""",
        )
        assertEquals(ClientStatus.OldToken, check()[AiClient.ClaudeCode])
    }

    @Test
    fun `a bridge entry is read from its args and env`() {
        file(
            ".config/opencode/opencode.json",
            """{"mcp":{"syncboard":{"type":"local","command":["/opt/syncboard/bin/SyncBoard","--mcp-stdio","--port","7777"],"environment":{"SYNCBOARD_MCP_TOKEN":"$current"}}}}""",
        )
        assertEquals(ClientStatus.SetUp, check()[AiClient.OpenCode])
    }

    @Test
    fun `JSON with comments cannot be checked and is never written`() {
        val text = "{\n  // my servers\n  \"mcp\": {}\n}\n"
        val opencode = file(".config/opencode/opencode.json", text)
        assertIs<ClientStatus.CantCheck>(check()[AiClient.OpenCode])
        val result = runBlocking { configs.setUp(AiClient.OpenCode, ClientEntry(7777, current, Connection.Http)) }
        assertIs<SetUpResult.Failed>(result)
        assertEquals(text, opencode.readText())
        assertFalse(File(opencode.path + ".bak").exists())
    }

    @Test
    fun `a Codex HTTP section cannot be checked because the token is in the environment`() {
        file(".codex/config.toml", "model = \"o4\"\n\n[mcp_servers.syncboard]\nurl = \"http://127.0.0.1:7777/mcp\"\nbearer_token_env_var = \"SYNCBOARD_MCP_TOKEN\"\n")
        assertEquals(ClientStatus.CantCheck("Codex reads the token from SYNCBOARD_MCP_TOKEN"), check()[AiClient.Codex])
    }

    @Test
    fun `no result ever carries the token`() {
        antigravity("secret-token-value")
        file(".claude.json", """{"mcpServers":{"syncboard":{"url":"http://127.0.0.1:7777/mcp","headers":{"Authorization":"Bearer secret-token-value"}}}}""")
        assertFalse("secret-token-value" in check().toString())
        assertFalse("secret-token-value" in ClientEntry(7777, "secret-token-value", Connection.Http).toString())
    }

    @Test
    fun `Antigravity set up keeps other servers and leaves a backup`() {
        val original = antigravity("old")
        val before = original.readText()
        val result = runBlocking { configs.setUp(AiClient.Antigravity, ClientEntry(7777, current, Connection.Http)) }
        assertIs<SetUpResult.Done>(result)
        val servers = (Json.parseToJsonElement(original.readText()) as JsonObject)["mcpServers"]!!.jsonObject
        assertEquals("x", servers["other"]!!.jsonObject["command"]!!.jsonPrimitive.content)
        assertEquals("Bearer $current", servers["syncboard"]!!.jsonObject["headers"]!!.jsonObject["Authorization"]!!.jsonPrimitive.content)
        assertEquals(before, File(original.path + ".bak").readText())
        assertEquals(ClientStatus.SetUp, check()[AiClient.Antigravity])
    }

    @Test
    fun `OpenCode set up creates the file with the schema`() {
        runBlocking { configs.setUp(AiClient.OpenCode, ClientEntry(7777, current, Connection.Bridge("C:\\Program Files\\SyncBoard\\SyncBoard.exe"))) }
        val root = Json.parseToJsonElement(File(home, ".config/opencode/opencode.json").readText()).jsonObject
        assertEquals("https://opencode.ai/config.json", root["\$schema"]!!.jsonPrimitive.content)
        assertEquals("local", root["mcp"]!!.jsonObject["syncboard"]!!.jsonObject["type"]!!.jsonPrimitive.content)
        assertEquals(ClientStatus.SetUp, check()[AiClient.OpenCode])
    }

    @Test
    fun `Codex set up appends once and never rewrites a section`() {
        val toml = file(".codex/config.toml", "model = \"o4\"\n")
        val first = runBlocking { configs.setUp(AiClient.Codex, ClientEntry(7777, current, Connection.Http)) }
        assertTrue(assertIs<SetUpResult.Done>(first).note!!.contains("export SYNCBOARD_MCP_TOKEN=\"$current\""))
        val written = toml.readText()
        assertTrue(written.startsWith("model = \"o4\"\n\n[mcp_servers.syncboard]\n"), written)

        val moved = runBlocking { configs.setUp(AiClient.Codex, ClientEntry(7790, current, Connection.Http)) }
        assertIs<SetUpResult.Failed>(moved)
        assertEquals(written, toml.readText())
    }

    @Test
    fun `Claude Code set up runs the CLI for user scope and each local entry`() {
        val project = File(home, "project").also { it.mkdirs() }
        file(".claude.json", """{"projects":{"${project.path}":{"mcpServers":{"syncboard":{"url":"http://127.0.0.1:7777/mcp"}}}}}""")
        val result = runBlocking { configs.setUp(AiClient.ClaudeCode, ClientEntry(7777, current, Connection.Http)) }
        assertIs<SetUpResult.Done>(result)
        assertEquals(
            listOf(
                listOf("/bin/claude", "mcp", "remove", "-s", "user", "syncboard") to null,
                listOf("/bin/claude", "mcp", "add", "--transport", "http", "-s", "user", "syncboard", "http://127.0.0.1:7777/mcp", "--header", "Authorization: Bearer $current") to null,
                listOf("/bin/claude", "mcp", "remove", "-s", "local", "syncboard") to project,
                listOf("/bin/claude", "mcp", "add", "--transport", "http", "-s", "local", "syncboard", "http://127.0.0.1:7777/mcp", "--header", "Authorization: Bearer $current") to project,
            ),
            commands,
        )
    }

    @Test
    fun `Claude Code bridge set up passes the token as an env var`() {
        runBlocking { configs.setUp(AiClient.ClaudeCode, ClientEntry(7790, current, Connection.Bridge("/opt/syncboard/bin/SyncBoard"))) }
        assertEquals(
            listOf("/bin/claude", "mcp", "add", "-s", "user", "-e", "SYNCBOARD_MCP_TOKEN=$current", "syncboard", "--", "/opt/syncboard/bin/SyncBoard", "--mcp-stdio", "--port", "7790"),
            commands.last().first,
        )
    }

    @Test
    fun `Claude Code set up reports a missing CLI or a failed add`() {
        val noCli = ClientConfigFiles(home, runner, claude = { null })
        assertTrue(assertIs<SetUpResult.Failed>(runBlocking { noCli.setUp(AiClient.ClaudeCode, ClientEntry(7777, current, Connection.Http)) }).reason.contains("not found"))

        val broken = ClientConfigFiles(home, { _, _ -> throw IOException("no such file") }, claude = { listOf("/bin/claude") })
        assertIs<SetUpResult.Failed>(runBlocking { broken.setUp(AiClient.ClaudeCode, ClientEntry(7777, current, Connection.Http)) })

        exitCode = 1
        val failed = assertIs<SetUpResult.Failed>(runBlocking { configs.setUp(AiClient.ClaudeCode, ClientEntry(7777, current, Connection.Http)) })
        assertTrue("boom" in failed.reason, failed.reason)
    }
}
