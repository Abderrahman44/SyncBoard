package org.abdat.syncboard.session.data.ktor

import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.request.contentLength
import io.ktor.server.request.receiveChannel
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondText
import io.ktor.server.routing.RoutingContext
import io.ktor.server.routing.get
import io.ktor.server.routing.put
import io.ktor.server.routing.routing
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.webSocket
import io.ktor.utils.io.readRemaining
import io.ktor.websocket.CloseReason
import io.ktor.websocket.close
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.io.readByteArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.abdat.syncboard.session.application.ASSET_TOKEN_HEADER
import org.abdat.syncboard.session.application.BoundServer
import org.abdat.syncboard.session.application.CloseCode
import org.abdat.syncboard.session.application.Connection
import org.abdat.syncboard.session.application.HostTransport
import org.abdat.syncboard.session.data.AssetReply
import org.abdat.syncboard.session.data.AssetRoutes
import org.abdat.syncboard.session.data.HealthInfo
import org.abdat.syncboard.session.domain.PROTOCOL_VERSION
import org.abdat.syncboard.session.domain.SessionLimits

/**
 * The host's server (design D9): Ktor CIO on all interfaces with `/ws`, `/health`, and
 * `GET`/`PUT /asset/{hash}` when the session serves assets (asset-transfer spec); anything else is 404. It tries the preferred port, then one the OS chooses. At most
 * `SessionLimits.maxSockets` WebSockets are open; one more is closed with 1013. Ktor's own ping
 * is off, since liveness is the protocol's `hb`. A failure in one socket's handler closes that
 * socket with 1011 and nothing else.
 */
class KtorHostTransport(
    private val health: HealthInfo,
    private val host: String = "0.0.0.0",
    /** Errors inside the engine that no caller can see; codes only reach the log (logging policy). */
    private val onEngineError: (Throwable) -> Unit = {},
) : HostTransport {

    override suspend fun start(preferredPort: Int, limits: SessionLimits): BoundServer {
        val connections = Channel<Connection>(Channel.UNLIMITED)
        val sockets = SocketCap(limits.maxSockets)
        val server = try {
            bind(preferredPort, limits, connections, sockets)
        } catch (_: BindFailure) {
            // Usually "address in use": let the OS choose a free port.
            bind(0, limits, connections, sockets)
        }
        val port = server.engine.resolvedConnectors().first().port
        return object : BoundServer {
            override val port: Int = port
            override val connections: Flow<Connection> = connections.receiveAsFlow()

            override suspend fun stop() {
                connections.close()
                server.stopSuspend(gracePeriodMillis = 200, timeoutMillis = 1_000)
            }
        }
    }

    @OptIn(DelicateCoroutinesApi::class) // the server's lifetime is the BoundServer's, ended by stop()
    private suspend fun bind(port: Int, limits: SessionLimits, connections: Channel<Connection>, sockets: SocketCap): EmbeddedServer<*, *> {
        val server = GlobalScope.embeddedServer(
            CIO, port = port, host = host, watchPaths = emptyList(), parentCoroutineContext = contained,
        ) {
            routes(limits, connections, sockets)
        }
        try {
            server.startSuspend(wait = false)
        } catch (e: Throwable) {
            // CIO reports a failed bind as its server job's cancellation; only ours stays a cancellation.
            currentCoroutineContext().ensureActive()
            runCatching { server.stopSuspend(gracePeriodMillis = 0, timeoutMillis = 0) }
            throw BindFailure(e)
        }
        return server
    }

    /**
     * The engine's own coroutines run under this handler. A failed bind also escapes the engine's accept
     * job; it is already reported by `startSuspend`, and must not reach the platform's uncaught-exception
     * handler, which crashes an Android app.
     */
    private val contained = CoroutineExceptionHandler { _, error -> onEngineError(error) }

    private suspend fun RoutingContext.respond(reply: AssetReply) {
        val status = HttpStatusCode.fromValue(reply.status)
        val bytes = reply.bytes
        if (bytes == null) call.respond(status) else call.respondBytes(bytes, ContentType.parse(reply.contentType ?: "application/octet-stream"), status)
    }

    /** The server could not start on the requested port. */
    class BindFailure(cause: Throwable) : Exception(cause)

    private fun Application.routes(limits: SessionLimits, connections: Channel<Connection>, sockets: SocketCap) {
        install(WebSockets) {
            maxFrameSize = MAX_FRAME_BYTES
        }
        routing {
            get(HEALTH_PATH) {
                val body = buildJsonObject {
                    put("pv", PROTOCOL_VERSION)
                    put("sid", health.sessionId)
                    put("name", health.sessionName)
                    put("n", health.participants())
                    put("pin", health.pinRequired)
                }
                call.respondText(body.toString(), ContentType.Application.Json)
            }
            health.assets?.let { gate ->
                val assets = AssetRoutes(gate)
                get(ASSET_ROUTE) {
                    respond(assets.get(call.parameters[HASH].orEmpty(), call.request.headers[ASSET_TOKEN_HEADER]))
                }
                put(ASSET_ROUTE) {
                    val reply = assets.put(call.parameters[HASH].orEmpty(), call.request.headers[ASSET_TOKEN_HEADER], call.request.contentLength()) { max ->
                        call.receiveChannel().readRemaining(max.toLong()).readByteArray()
                    }
                    respond(reply)
                }
            }
            webSocket(WS_PATH) {
                if (!sockets.tryAcquire()) {
                    close(CloseReason(CloseCode.TRY_AGAIN_LATER.code, ""))
                    return@webSocket
                }
                try {
                    val connection = KtorConnection(this, call.request.local.remoteAddress, limits.maxMessageBytes)
                    connections.send(connection)
                    // The WebSocket lives only as long as this handler.
                    connection.awaitClosed()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    runCatching { close(CloseReason(CloseCode.INTERNAL.code, "")) }
                } finally {
                    sockets.release()
                }
            }
        }
    }

    /** Open WebSockets, capped (design D9). */
    private class SocketCap(private val max: Int) {
        private val lock = Mutex()
        private var open = 0

        suspend fun tryAcquire(): Boolean = lock.withLock { if (open < max) { open++; true } else false }

        suspend fun release() = lock.withLock { open-- }
    }
}
