package org.abdat.syncboard.session.data.ktor

import org.abdat.syncboard.session.domain.PROTOCOL_VERSION
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocketSession
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.websocket.send
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.abdat.syncboard.board.domain.FreehandStroke
import org.abdat.syncboard.board.domain.StrokeWidth
import org.abdat.syncboard.kernel.HostAddress
import org.abdat.syncboard.kernel.InkColor
import org.abdat.syncboard.kernel.Point
import org.abdat.syncboard.session.application.CloseCode
import org.abdat.syncboard.session.application.Connection
import org.abdat.syncboard.session.application.RawFrame
import org.abdat.syncboard.session.domain.ConnectionStatus
import org.abdat.syncboard.session.domain.SessionError
import org.abdat.syncboard.session.domain.SessionLimits

/** The Ktor transport checks over real sockets on 127.0.0.1 (task 6.3). */
class KtorTransportTest {

    private val raw = HttpClient(CIO) { install(WebSockets) }

    private fun <T> loopback(
        preferredPort: Int = 0,
        pin: String? = null,
        limits: SessionLimits = SessionLimits(),
        block: suspend (LoopbackHarness) -> T,
    ): T = runBlocking {
        val h = LoopbackHarness(preferredPort, limits = limits, pin = pin)
        try {
            withTimeout(60_000) {
                h.startHost()
                block(h)
            }
        } finally {
            h.close()
            raw.close()
        }
    }

    private suspend fun rawSession(port: Int): DefaultClientWebSocketSession =
        raw.webSocketSession(host = "127.0.0.1", port = port, path = WS_PATH)

    @Test
    fun `the host falls back to another port when 8080 is busy`() {
        // Occupy 8080 on loopback; if something else already holds it, it is busy anyway.
        val blocker = try {
            ServerSocket().apply { bind(InetSocketAddress(InetAddress.getLoopbackAddress(), 8080)) }
        } catch (_: IOException) {
            null
        }
        try {
            loopback(preferredPort = 8080) { h ->
                assertNotEquals(8080, h.port)
                assertTrue(h.port > 0)
                h.addStudent()
                h.awaitUntil("a student joins on the fallback port") { h.students.single().session!!.status.value is ConnectionStatus.Live }
                // The failed bind stayed inside the transport: on Android, an uncaught one crashes the app.
                if (blocker != null) assertTrue(h.engineErrors.any { it is java.net.BindException }, "engine errors: ${h.engineErrors}")
            }
        } finally {
            blocker?.close()
        }
    }

    @Test
    fun `health reports the version, session, participant count and pin flag only`() = loopback { h ->
        val response = raw.get("http://127.0.0.1:${h.port}$HEALTH_PATH")
        assertEquals(HttpStatusCode.OK, response.status)
        val body = Json.parseToJsonElement(response.bodyAsText()).jsonObject
        assertEquals(setOf("pv", "sid", "name", "n", "pin"), body.keys)
        assertEquals(PROTOCOL_VERSION, body.getValue("pv").jsonPrimitive.int)
        assertEquals("sid-1", body.getValue("sid").jsonPrimitive.content)
        assertEquals("Algebra", body.getValue("name").jsonPrimitive.content)
        assertEquals(1, body.getValue("n").jsonPrimitive.int)
        assertEquals(false, body.getValue("pin").jsonPrimitive.boolean)
    }

    @Test
    fun `health says a pin is needed and never shows it`() = loopback(pin = "4821") { h ->
        val text = raw.get("http://127.0.0.1:${h.port}$HEALTH_PATH").bodyAsText()
        assertEquals(true, Json.parseToJsonElement(text).jsonObject.getValue("pin").jsonPrimitive.boolean)
        assertFalse("4821" in text)
    }

    @Test
    fun `any other path is 404`() = loopback { h ->
        assertEquals(HttpStatusCode.NotFound, raw.get("http://127.0.0.1:${h.port}/board").status)
    }

    @Test
    fun `the 65th socket is closed with 1013 and the other 64 carry on`() = runBlocking {
        val limits = SessionLimits()
        val server = KtorHostTransport(LoopbackHarness().health, host = "127.0.0.1").start(0, limits)
        try {
            withTimeout(60_000) {
                val accepted = Channel<Connection>(Channel.UNLIMITED)
                val acceptor = launch { server.connections.collect { accepted.send(it) } }
                val clients = List(limits.maxSockets) { rawSession(server.port) }
                val connections = List(limits.maxSockets) { accepted.receive() }
                assertTrue(connections.all { it.remoteAddress == "127.0.0.1" }, "remote addresses: ${connections.map { it.remoteAddress }.toSet()}")

                val extra = rawSession(server.port)
                assertEquals(CloseCode.TRY_AGAIN_LATER.code, extra.closeReason.await()?.code)

                assertTrue(clients.all { it.isActive })
                // Sockets are accepted in any order, so listen on all of them.
                val frames = Channel<RawFrame>(Channel.UNLIMITED)
                val readers = connections.map { c -> launch { c.incoming.collect { frames.send(it) } } }
                clients.last().send("""{"type":"hb","pv":1}""")
                assertEquals("""{"type":"hb","pv":1}""", (frames.receive() as RawFrame.Text).text)
                (readers + acceptor).forEach { it.cancel() }
                clients.forEach { it.cancel() }
            }
        } finally {
            server.stop()
            raw.close()
        }
    }

    @Test
    fun `a 1,5 MiB frame gets TOO_LARGE and the link stays open`() = loopback { h ->
        val connection = KtorClientTransport().connect(h.address, 5_000).getOrThrow()
        val texts = Channel<String>(Channel.UNLIMITED)
        val reader = h.scope.launch { connection.incoming.collect { (it as? RawFrame.Text)?.let { f -> texts.send(f.text) } } }
        connection.send("""{"type":"hello","pv":3,"peerId":"raw","name":"Raw"}""")
        while (!texts.receive().startsWith("""{"type":"welcome"""")) Unit

        val big = """{"type":"hb","pv":1,"pad":"${"a".repeat(3 shl 19)}"}"""
        connection.send(big)
        while (!texts.receive().let { it.startsWith("""{"type":"error"""") && "TOO_LARGE" in it }) Unit
        // Still open: the next bad frame gets its own answer.
        connection.send("""{"type":"op","pv":1}""")
        while (!texts.receive().let { it.startsWith("""{"type":"error"""") && "INVALID" in it }) Unit
        reader.cancel()
        connection.close(CloseCode.NORMAL)
    }

    @Test
    fun `a frame over 2 MiB is closed with 1009`() = loopback { h ->
        val session = rawSession(h.port)
        session.send("""{"type":"hb","pv":1,"pad":"${"a".repeat(5 shl 19)}"}""")
        assertEquals(CloseCode.TOO_BIG.code, session.closeReason.await()?.code)
    }

    @Test
    fun `a student joins a 3 MiB board`() = loopback { h ->
        repeat(160) { i ->
            h.hostDevice.add { id -> FreehandStroke(id, List(1_000) { Point(1234.5677f + it, -9876.543f - i) }, InkColor.Green, StrokeWidth.Medium) }
        }
        h.addStudent()
        h.awaitUntil("the student receives the whole board") { h.converged() }
        assertEquals(160, h.students.single().board().items.size)
    }

    @Test
    fun `host and two students over loopback recover from a dropped viewport and a lost laser down=false`() =
        loopback(limits = SessionLimits(livePreviewStaleMillis = 300, laserFadeMillis = 150)) { h ->
            val a = h.addStudent("a")
            val b = h.addStudent("b")
            h.awaitUntil("both students join") {
                a.session!!.status.value is ConnectionStatus.Live && b.session!!.status.value is ConnectionStatus.Live
            }

            // Host turns Follow me on; the first viewport is overwritten/dropped before the next tick, and the second arrives.
            h.host.setSpotlight(true)
            h.host.sendLive(org.abdat.syncboard.session.domain.LiveEvent.Viewport(Point(10f, 10f), 1.0f))
            h.host.sendLive(org.abdat.syncboard.session.domain.LiveEvent.Viewport(Point(120f, 240f), 2.0f))
            val expectedViewport = org.abdat.syncboard.session.domain.LiveEvent.Viewport(Point(120f, 240f), 2.0f)
            h.awaitUntil("both students follow the latest host viewport") {
                a.session!!.spotlight.value &&
                    b.session!!.spotlight.value &&
                    a.session.viewport.value == expectedViewport &&
                    b.session.viewport.value == expectedViewport
            }

            // Host grants laser pointer permission to student a; student a sends down=true and its down=false is lost.
            h.host.setCanPoint(a.peerId, true)
            h.awaitUntil("student a receives canPoint") { a.session!!.canPoint.value }
            a.session!!.sendLive(org.abdat.syncboard.session.domain.LiveEvent.Laser(Point(40f, 50f), down = true))
            h.awaitUntil("student b and host see student a's laser") {
                b.session!!.lasers.value.any { it.peerId == a.peerId && it.down } &&
                    h.host.lasers.value.any { it.peerId == a.peerId && it.down }
            }
            h.awaitUntil("the silent laser with lost down=false expires after livePreviewStaleMillis") {
                b.session!!.lasers.value.isEmpty() && h.host.lasers.value.isEmpty()
            }
        }

    @Test
    fun `connecting where nobody listens fails with HostUnreachable within the timeout`() = runBlocking {
        val port = ServerSocket(0).use { it.localPort }
        val transport = KtorClientTransport()
        try {
            val started = System.currentTimeMillis()
            val result = transport.connect(HostAddress("127.0.0.1", port), 2_000)
            assertIs<SessionError.HostUnreachable>(result.exceptionOrNull())
            assertTrue(System.currentTimeMillis() - started < 3_000)

            // A black-holed address takes the whole timeout, and no more.
            val slowStart = System.currentTimeMillis()
            val slow = transport.connect(HostAddress("10.255.255.1", 8080), 500)
            assertIs<SessionError.HostUnreachable>(slow.exceptionOrNull())
            assertTrue(System.currentTimeMillis() - slowStart < 2_500)
        } finally {
            transport.close()
            raw.close()
        }
    }
}
