package org.abdat.syncboard.session.data.ktor

import org.abdat.syncboard.session.domain.PROTOCOL_VERSION
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.net.ServerSocket
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlinx.coroutines.runBlocking
import org.abdat.syncboard.kernel.HostAddress
import org.abdat.syncboard.session.data.HostHealth
import org.abdat.syncboard.session.domain.SessionError

/** `HostProbe` on the Ktor client against real sockets (task 4.2, design D4). */
class HostProbeTest {

    private val client = KtorClientTransport()

    /** A plain web server on 127.0.0.1 answering every path with [status] and [body]. */
    private fun webServer(status: Int, body: String, block: suspend (Int) -> Unit) {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            val bytes = body.encodeToByteArray()
            exchange.sendResponseHeaders(status, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            runBlocking { block(server.address.port) }
        } finally {
            server.stop(0)
            client.close()
        }
    }

    @Test
    fun `a SyncBoard host reports its session`() = runBlocking {
        val h = LoopbackHarness()
        try {
            h.startHost()
            assertEquals(HostHealth(PROTOCOL_VERSION, "sid-1", "Algebra", 1), client.probe(h.address, 3_000).getOrThrow())
        } finally {
            h.close()
            client.close()
        }
    }

    @Test
    fun `nobody listening is unreachable`() = runBlocking {
        val port = ServerSocket(0).use { it.localPort }
        assertIs<SessionError.HostUnreachable>(client.probe(HostAddress("127.0.0.1", port), 2_000).exceptionOrNull())
        client.close()
    }

    @Test
    fun `a web page is not SyncBoard`() = webServer(200, "<html><body>Dev server</body></html>") { port ->
        assertIs<SessionError.NotSyncBoard>(client.probe(HostAddress("127.0.0.1", port), 2_000).exceptionOrNull())
    }

    @Test
    fun `a 404 is not SyncBoard`() = webServer(404, "Not found") { port ->
        assertIs<SessionError.NotSyncBoard>(client.probe(HostAddress("127.0.0.1", port), 2_000).exceptionOrNull())
    }

    @Test
    fun `JSON of another shape is not SyncBoard`() = webServer(200, """{"status":"ok"}""") { port ->
        assertIs<SessionError.NotSyncBoard>(client.probe(HostAddress("127.0.0.1", port), 2_000).exceptionOrNull())
    }
}
