package org.abdat.syncboard.assistant.data

import java.io.BufferedReader
import java.io.Reader
import java.io.Writer
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.LinkedBlockingQueue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.abdat.syncboard.assistant.application.ActiveBoard
import org.abdat.syncboard.assistant.application.AiEditJournal
import org.abdat.syncboard.assistant.application.AiGuard
import org.abdat.syncboard.assistant.application.BoardTools
import org.abdat.syncboard.assistant.domain.AiPolicy
import org.abdat.syncboard.assistant.domain.McpToken
import org.abdat.syncboard.board.application.AddItemUseCase
import org.abdat.syncboard.board.application.DeleteItemUseCase
import org.abdat.syncboard.board.application.EditContext
import org.abdat.syncboard.board.application.ObserveBoardUseCase
import org.abdat.syncboard.board.application.UpdateItemUseCase
import org.abdat.syncboard.board.data.InMemoryBoardRepository
import org.abdat.syncboard.grapher.application.ParseExpressionUseCase
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.latex.application.ValidateLatexUseCase

/** The stdio bridge against a real MCP server on 127.0.0.1 (mcp-stdio-bridge spec, design E5). */
class McpStdioBridgeTest {

    private val board = BoardId("b")
    private val boards = InMemoryBoardRepository(now = { 0L }, seed = false)
    private val policy = AiPolicy()
    private val tools = BoardTools(
        targets = { ActiveBoard.Target(board, EditContext(board, canEdit = true), live = false, null, null) },
        observeBoard = ObserveBoardUseCase(boards),
        addItem = AddItemUseCase(boards),
        updateItem = UpdateItemUseCase(boards),
        deleteItem = DeleteItemUseCase(boards),
        validateLatex = ValidateLatexUseCase(),
        parseExpression = ParseExpressionUseCase(),
        measurer = JvmItemMeasurer(),
        guard = AiGuard(policy) { 0L },
        journal = AiEditJournal(policy) { 0L },
        policy = policy,
    )
    private val server = McpBoardServer(tools, version = "test", now = { 0L })
    private val token = server.newToken()
    private val port = ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { it.localPort }

    /** stdin as lines the test sends, with null for end of input. */
    private val stdin = LinkedBlockingQueue<String>()
    private val stdout = Channel<String>(Channel.UNLIMITED)

    private val input = BufferedReader(object : Reader() {
        private var pending = ""
        override fun read(buffer: CharArray, offset: Int, length: Int): Int {
            if (pending.isEmpty()) pending = stdin.take()
            if (pending == EOF) return -1
            val n = minOf(length, pending.length)
            pending.toCharArray(buffer, offset, 0, n)
            pending = pending.substring(n)
            return n
        }
        override fun close() = Unit
    })

    private val output = object : Writer() {
        private val line = StringBuilder()
        override fun write(chars: CharArray, offset: Int, length: Int) {
            for (c in chars.copyOfRange(offset, offset + length)) {
                if (c == '\n') stdout.trySend(line.toString()).also { line.clear() } else line.append(c)
            }
        }
        override fun flush() = Unit
        override fun close() = Unit
    }

    private fun bridged(bridgeToken: String? = token, block: suspend () -> Unit) = runBlocking {
        val bridge = McpStdioBridge(port, bridgeToken, "test", input, output, probeEvery = 100.milliseconds)
        val running = launch(Dispatchers.Default) { bridge.run() }
        try {
            block()
        } finally {
            stdin.put(EOF)
            withTimeout(5_000) { running.join() }
            server.stop()
        }
    }

    private fun send(line: String) = stdin.put(line + "\n")

    private suspend fun receive(): JsonObject = withTimeout(5_000) { Json.parseToJsonElement(stdout.receive()).jsonObject }

    private suspend fun request(id: Int, method: String, params: String = "{}"): JsonObject {
        send("""{"jsonrpc":"2.0","id":$id,"method":"$method","params":$params}""")
        return receive()
    }

    private suspend fun initialize(): JsonObject {
        val reply = request(1, "initialize", """{"protocolVersion":"2025-06-18","capabilities":{},"clientInfo":{"name":"test","version":"1"}}""")
        send("""{"jsonrpc":"2.0","method":"notifications/initialized"}""")
        return reply["result"]!!.jsonObject
    }

    private fun JsonObject.toolNames() = this["result"]!!.jsonObject["tools"]!!.jsonArray.map { it.jsonObject["name"]!!.jsonPrimitive.content }

    private fun JsonObject.text() = this["result"]!!.jsonObject["content"]!!.jsonArray.single().jsonObject["text"]!!.jsonPrimitive.content

    private fun JsonObject.isError() = this["result"]!!.jsonObject["isError"]?.jsonPrimitive?.boolean == true

    @Test
    fun `without SyncBoard the bridge answers with its status tool`() = bridged {
        val result = initialize()
        assertEquals("syncboard", result["serverInfo"]!!.jsonObject["name"]!!.jsonPrimitive.content)
        assertEquals(true, result["capabilities"]!!.jsonObject["tools"]!!.jsonObject["listChanged"]!!.jsonPrimitive.boolean)
        assertEquals(listOf(McpStdioBridge.STATUS_TOOL), request(2, "tools/list").toolNames())

        val call = request(3, "tools/call", """{"name":"get_board","arguments":{}}""")
        assertTrue(call.isError())
        assertTrue(call.text().startsWith("SyncBoard isn't open. Open it and turn on Connect AI"), call.text())

        val status = request(4, "tools/call", """{"name":"syncboard_status","arguments":{}}""")
        assertTrue(!status.isError() && "port $port" in status.text(), status.text())
    }

    @Test
    fun `opening SyncBoard later makes the tools appear`() = bridged {
        initialize()
        assertEquals(listOf(McpStdioBridge.STATUS_TOOL), request(2, "tools/list").toolNames())

        server.start(port, McpToken.hash(token))
        assertEquals("notifications/tools/list_changed", receive()["method"]!!.jsonPrimitive.content)
        val names = request(3, "tools/list").toolNames()
        assertTrue("get_board" in names && McpStdioBridge.STATUS_TOOL !in names, "$names")
        val board = request(4, "tools/call", """{"name":"get_board","arguments":{}}""")
        assertTrue(!board.isError(), board.toString())

        server.stop()
        assertEquals("notifications/tools/list_changed", receive()["method"]!!.jsonPrimitive.content)
        assertEquals(listOf(McpStdioBridge.STATUS_TOOL), request(5, "tools/list").toolNames())
    }

    @Test
    fun `a forwarded initialize still offers list changes`() {
        runBlocking { server.start(port, McpToken.hash(token)) }
        // The bridge probes before it reads stdin, so this initialize goes to the server.
        bridged {
            val result = initialize()
            assertEquals("test", result["serverInfo"]!!.jsonObject["version"]!!.jsonPrimitive.content)
            assertEquals(true, result["capabilities"]!!.jsonObject["tools"]!!.jsonObject["listChanged"]!!.jsonPrimitive.boolean)
        }
    }

    @Test
    fun `a wrong token is reported as rejected`() {
        runBlocking { server.start(port, McpToken.hash(token)) }
        bridged(bridgeToken = "old-token") {
            initialize()
            val call = request(2, "tools/call", """{"name":"syncboard_status","arguments":{}}""")
            assertTrue("rejected the token" in call.text(), call.text())
        }
    }

    @Test
    fun `a missing token is reported`() = bridged(bridgeToken = null) {
        initialize()
        val call = request(2, "tools/call", """{"name":"add_text","arguments":{}}""")
        assertTrue(call.isError() && "SYNCBOARD_MCP_TOKEN is not set" in call.text(), call.text())
    }

    @Test
    fun `bad JSON gets a parse error and the bridge keeps going`() = bridged {
        send("{not json")
        assertEquals(-32700, receive()["error"]!!.jsonObject["code"]!!.jsonPrimitive.content.toInt())
        assertEquals("syncboard", initialize()["serverInfo"]!!.jsonObject["name"]!!.jsonPrimitive.content)
    }

    private companion object {
        const val EOF = "\u0000EOF"
    }
}
