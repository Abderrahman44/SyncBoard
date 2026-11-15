package org.abdat.syncboard.assistant.data

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.contentType
import io.ktor.utils.io.ByteWriteChannel
import io.ktor.utils.io.writeFully
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.abdat.syncboard.assistant.application.ActiveBoard
import org.abdat.syncboard.assistant.application.AiEditJournal
import org.abdat.syncboard.assistant.application.AiGuard
import org.abdat.syncboard.assistant.application.BoardTools
import org.abdat.syncboard.assistant.application.McpServerState
import org.abdat.syncboard.assistant.application.Rejections
import org.abdat.syncboard.assistant.domain.AiPolicy
import org.abdat.syncboard.assistant.domain.McpToken
import org.abdat.syncboard.board.application.AddItemUseCase
import org.abdat.syncboard.board.application.DeleteItemUseCase
import org.abdat.syncboard.board.application.EditContext
import org.abdat.syncboard.board.application.ObserveBoardUseCase
import org.abdat.syncboard.board.application.UpdateItemUseCase
import org.abdat.syncboard.board.data.InMemoryBoardRepository
import org.abdat.syncboard.board.data.SqlDelightAssetStore
import org.abdat.syncboard.board.domain.LatexFormula
import org.abdat.syncboard.game.application.ActiveGame
import org.abdat.syncboard.game.application.GameTools
import org.abdat.syncboard.game.data.SqlDelightGameDecks
import org.abdat.syncboard.grapher.application.ParseExpressionUseCase
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.latex.application.ValidateLatexUseCase
import org.abdat.syncboard.storage.SyncBoardDatabase
import org.abdat.syncboard.storage.inMemoryDriver

/** The MCP server over real sockets on 127.0.0.1 (mcp-server spec, task 5.7). */
class McpBoardServerTest {

    private val board = BoardId("b")
    private val boards = InMemoryBoardRepository(now = { 0L }, seed = false)
    private val policy = AiPolicy()
    private val guard = AiGuard(policy) { 0L }
    private val tools = BoardTools(
        targets = { ActiveBoard.Target(board, EditContext(board, canEdit = true), live = false, null, null) },
        observeBoard = ObserveBoardUseCase(boards),
        addItem = AddItemUseCase(boards),
        updateItem = UpdateItemUseCase(boards),
        deleteItem = DeleteItemUseCase(boards),
        validateLatex = ValidateLatexUseCase(),
        parseExpression = ParseExpressionUseCase(),
        measurer = JvmItemMeasurer(),
        guard = guard,
        journal = AiEditJournal(policy) { 0L },
        policy = policy,
    )
    private val db = SyncBoardDatabase(inMemoryDriver())
    private val assetStore = SqlDelightAssetStore(db, now = { 0L })
    private val activeGame = ActiveGame()
    private val gameDecks = SqlDelightGameDecks(db, assetStore, activeGame = activeGame, now = { 0L })
    private val gameTools = GameTools(gameDecks, activeGame, guard)
    private val server = McpBoardServer(tools, gameTools, version = "test", now = { 42L })
    private val token = server.newToken()
    private val client = HttpClient(CIO) { expectSuccess = false }

    private fun freePort(): Int = ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { it.localPort }

    private fun running(block: suspend (port: Int) -> Unit) = runBlocking {
        val port = freePort()
        server.start(port, McpToken.hash(token))
        try {
            assertEquals(McpServerState.Running("http://127.0.0.1:$port/mcp"), server.state.value)
            block(port)
        } finally {
            server.stop()
            client.close()
        }
    }

    private suspend fun rpc(
        port: Int,
        body: String,
        bearer: String? = token,
        origin: String? = null,
        scheme: String = "Bearer",
        host: String? = null,
    ): HttpResponse =
        client.post("http://127.0.0.1:$port/mcp") {
            contentType(ContentType.Application.Json)
            header("Accept", "application/json, text/event-stream")
            bearer?.let { header("Authorization", "$scheme $it") }
            origin?.let { header("Origin", it) }
            host?.let { header("Host", it) }
            setBody(body)
        }

    /** A body sent with `Transfer-Encoding: chunked` and no `Content-Length`. */
    private suspend fun chunked(port: Int, body: String): HttpResponse =
        client.post("http://127.0.0.1:$port/mcp") {
            header("Accept", "application/json, text/event-stream")
            header("Authorization", "Bearer $token")
            setBody(object : OutgoingContent.WriteChannelContent() {
                override val contentType = ContentType.Application.Json
                override suspend fun writeTo(channel: ByteWriteChannel) {
                    body.encodeToByteArray().asList().chunked(8 * 1024).forEach { channel.writeFully(it.toByteArray()) }
                }
            })
        }

    private val initialize =
        """{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-06-18","capabilities":{},"clientInfo":{"name":"test","version":"1"}}}"""

    private fun call(name: String, arguments: String) =
        """{"jsonrpc":"2.0","id":3,"method":"tools/call","params":{"name":"$name","arguments":$arguments}}"""

    @Test
    fun `Tools listed`() = running { port ->
        val init = rpc(port, initialize)
        assertEquals(HttpStatusCode.OK, init.status)
        val result = Json.parseToJsonElement(init.bodyAsText()).jsonObject["result"]!!.jsonObject
        assertEquals("syncboard", result["serverInfo"]!!.jsonObject["name"]!!.jsonPrimitive.content)
        assertTrue("get_board" in result["instructions"]!!.jsonPrimitive.content)

        val list = rpc(port, """{"jsonrpc":"2.0","id":2,"method":"tools/list"}""")
        val toolsArray = Json.parseToJsonElement(list.bodyAsText()).jsonObject["result"]!!.jsonObject["tools"]!!.jsonArray
        val names = toolsArray.map { it.jsonObject["name"]!!.jsonPrimitive.content }
        val expected = listOf(
            "get_board", "add_text", "add_latex", "add_graph", "add_shape", "add_items", "move_item", "delete_item",
            "list_game_decks", "get_game_deck", "create_game_deck", "add_game_objects", "remove_game_objects", "delete_game_deck", "get_game",
        )
        assertEquals(expected, names)
        for (toolObj in toolsArray) {
            assertTrue(toolObj.jsonObject.containsKey("inputSchema"), "Missing inputSchema for ${toolObj.jsonObject["name"]}")
        }
    }

    @Test
    fun `create_game_deck creates a custom deck over HTTP and is the last call`() = running { port ->
        val response = rpc(
            port,
            call("create_game_deck", """{"name":"Planets","objects":[{"name":"Mars","emoji":"🔴"}]}"""),
        )
        val text = response.bodyAsText()
        assertTrue("deck-" in text && "isError" !in text, text)
        assertEquals("create_game_deck", server.lastCall.value?.tool)

        val resultJson = Json.parseToJsonElement(text).jsonObject["result"]!!.jsonObject
        val content = resultJson["content"]!!.jsonArray.single().jsonObject["text"]!!.jsonPrimitive.content
        assertTrue(content.startsWith("deck-"))

        val deckObjects = gameDecks.objects(content)
        assertEquals(1, deckObjects?.size)
        assertEquals("Mars", deckObjects?.single()?.name)
    }

    @Test
    fun `add_latex adds the formula to the open board and is the last call`() = running { port ->
        val response = rpc(port, call("add_latex", """{"source":"\\frac{a}{b}","x":100,"y":200}"""))
        val text = response.bodyAsText()
        assertTrue("added" in text && "isError" !in text, text)
        val formula = assertIs<LatexFormula>(boards.observeBoard(board).first().items.single())
        assertEquals("\\frac{a}{b}", formula.source)
        assertTrue(formula.bounds.width > 20f && formula.bounds.height > 20f, "${formula.bounds}")
        assertEquals("add_latex", server.lastCall.value?.tool)
    }

    @Test
    fun `bad input comes back as a tool error the agent can read`() = running { port ->
        val graph = rpc(port, call("add_graph", """{"curves":["y = x^2"],"x":0,"y":0}""")).bodyAsText()
        assertTrue("\"isError\":true" in graph && "Unknown name" in graph, graph)
        val types = rpc(port, call("add_text", """{"text":"t","x":"left","y":0}""")).bodyAsText()
        assertTrue("\"isError\":true" in types && "'x' must be a number" in types, types)
        assertEquals(emptyList(), boards.observeBoard(board).first().items)
    }

    @Test
    fun `requests without the right token are refused before anything runs`() = running { port ->
        val none = rpc(port, initialize, bearer = null)
        assertEquals(HttpStatusCode.Unauthorized, none.status)
        assertEquals("Bearer", none.headers["WWW-Authenticate"])
        assertEquals(HttpStatusCode.Unauthorized, rpc(port, initialize, bearer = "wrong").status)
        assertNull(server.lastCall.value)
    }

    @Test
    fun `a regenerated token stops the old one at once`() = running { port ->
        val fresh = server.newToken()
        server.start(port, McpToken.hash(fresh))
        assertEquals(HttpStatusCode.Unauthorized, rpc(port, initialize, bearer = token).status)
        assertEquals(HttpStatusCode.OK, rpc(port, initialize, bearer = fresh).status)
    }

    @Test
    fun `a web page's origin is forbidden even with the token`() = running { port ->
        assertEquals(HttpStatusCode.Forbidden, rpc(port, initialize, origin = "https://evil.example").status)
        assertEquals(HttpStatusCode.Forbidden, rpc(port, initialize, bearer = null, origin = "https://evil.example").status)
        assertEquals(HttpStatusCode.OK, rpc(port, initialize, origin = "http://127.0.0.1:$port").status)
    }

    @Test
    fun `GET is not offered and OAuth discovery finds nothing`() = running { port ->
        val get = client.get("http://127.0.0.1:$port/mcp") { header("Authorization", "Bearer $token") }
        assertEquals(HttpStatusCode.MethodNotAllowed, get.status)
        listOf("/.well-known/oauth-protected-resource", "/.well-known/oauth-authorization-server").forEach {
            assertEquals(HttpStatusCode.NotFound, client.get("http://127.0.0.1:$port$it").status)
        }
    }

    @Test
    fun `a body over 256 KiB is refused`() = running { port ->
        val big = """{"jsonrpc":"2.0","id":9,"method":"tools/list","pad":"${"x".repeat(300 * 1024)}"}"""
        assertEquals(HttpStatusCode.PayloadTooLarge, rpc(port, big).status)
    }

    @Test
    fun `a chunked body over 256 KiB is refused and runs nothing`() = running { port ->
        val big = call("add_text", """{"text":"${"x".repeat(300 * 1024)}","x":0,"y":0}""")
        assertEquals(HttpStatusCode.PayloadTooLarge, chunked(port, big).status)
        assertEquals(emptyList(), boards.observeBoard(board).first().items)
        assertNull(server.lastCall.value)
        assertEquals(HttpStatusCode.OK, chunked(port, initialize).status)
    }

    @Test
    fun `the bearer scheme is matched in any case`() = running { port ->
        assertEquals(HttpStatusCode.OK, rpc(port, initialize, scheme = "bearer").status)
        assertEquals(HttpStatusCode.OK, rpc(port, initialize, scheme = "BEARER").status)
        assertEquals(HttpStatusCode.Unauthorized, rpc(port, initialize, scheme = "Basic").status)
    }

    @Test
    fun `a foreign Host is forbidden before the token is checked`() = running { port ->
        assertEquals(HttpStatusCode.Forbidden, rpc(port, initialize, host = "evil.example:$port").status)
        assertEquals(HttpStatusCode.Forbidden, rpc(port, initialize, bearer = null, host = "evil.example:$port").status)
        assertEquals(HttpStatusCode.Forbidden, rpc(port, initialize, host = "127.0.0.1:1").status)
        assertEquals(HttpStatusCode.OK, rpc(port, initialize, host = "localhost:$port").status)
        assertEquals(0, server.rejections.value.count)
    }

    @Test
    fun `rejected requests are counted until the next start`() = running { port ->
        repeat(3) { rpc(port, initialize, bearer = "old") }
        rpc(port, initialize, bearer = null)
        rpc(port, initialize, origin = "https://evil.example")
        assertEquals(Rejections(4, 42L), server.rejections.value)
        server.start(port, McpToken.hash(token))
        assertEquals(Rejections(), server.rejections.value)
    }

    @Test
    fun `the last client is named from initialize`() = running { port ->
        assertNull(server.lastClient.value)
        rpc(port, initialize)
        assertEquals("test", server.lastClient.value)
        val titled = initialize.replace(""""name":"test"""", """"name":"claude-code","title":"Claude Code"""")
        rpc(port, titled)
        assertEquals("Claude Code", server.lastClient.value)
        rpc(port, """{"jsonrpc":"2.0","id":2,"method":"tools/list"}""")
        assertEquals("Claude Code", server.lastClient.value)
    }

    @Test
    fun `bearer tokens are parsed leniently but never invented`() {
        assertEquals("abc", McpBoardServer.bearerToken("Bearer abc"))
        assertEquals("abc", McpBoardServer.bearerToken("  bearer   abc  "))
        assertNull(McpBoardServer.bearerToken("Bearer"))
        assertNull(McpBoardServer.bearerToken("Bearer   "))
        assertNull(McpBoardServer.bearerToken("abc"))
        assertNull(McpBoardServer.bearerToken("Basic abc"))
        assertNull(McpBoardServer.bearerToken(null))
    }

    @Test
    fun `the server cannot be reached on the LAN address`() = running { port ->
        val lan = NetworkInterface.networkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }
            .firstOrNull { it is Inet4Address } ?: return@running
        try {
            Socket().use { it.connect(InetSocketAddress(lan, port), 1_000) }
            fail("Connected to $lan:$port")
        } catch (_: java.io.IOException) {
            // Refused or unreachable: the listener is on 127.0.0.1 only.
        }
    }

    @Test
    fun `a busy port fails with a clear reason and no other port is tried`() = runBlocking {
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { busy ->
            server.start(busy.localPort, McpToken.hash(token))
            assertEquals(McpServerState.Failed("Port ${busy.localPort} is in use; choose another port"), server.state.value)
        }
        server.stop()
        assertEquals(McpServerState.Off, server.state.value)
    }

    @Test
    fun `tokens are 32 random bytes in base64url`() {
        val a = server.newToken()
        assertEquals(43, a.length)
        assertTrue(a.all { it.isLetterOrDigit() || it == '-' || it == '_' })
        assertTrue(a != server.newToken())
    }

    @Test
    fun `the measurer sizes formulas and text like the editors`() {
        val measurer = JvmItemMeasurer()
        val short = measurer.formula("x")
        val long = measurer.formula("\\int_0^1 x^2 dx = \\frac{1}{3}")
        assertTrue(short.width > 8f && short.height > 28f, "$short")
        assertTrue(long.width > short.width, "$long vs $short")
        val small = measurer.text("Homework", 24f)
        val big = measurer.text("Homework", 48f)
        assertTrue(big.width > small.width * 1.8f && big.height > small.height * 1.8f, "$small vs $big")
        assertTrue(measurer.text("a\nb", 24f).height > small.height * 1.8f)
    }
}
