package org.abdat.syncboard.session.data.ktor

import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngineFactory
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocketSession
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpStatusCode
import io.ktor.utils.io.readBuffer
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import kotlinx.io.readString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.abdat.syncboard.kernel.HostAddress
import org.abdat.syncboard.session.application.ClientTransport
import org.abdat.syncboard.session.application.Connection
import org.abdat.syncboard.session.data.HostHealth
import org.abdat.syncboard.session.data.HostProbe
import org.abdat.syncboard.session.domain.SessionError
import org.abdat.syncboard.session.domain.SessionLimits

/**
 * A student's WebSocket client (design D10): one [HttpClient] per transport, on the platform's
 * engine. A connection attempt that fails or takes longer than its timeout is
 * [SessionError.HostUnreachable]; it never hangs.
 */
class KtorClientTransport(
    private val limits: SessionLimits = SessionLimits(),
    engine: HttpClientEngineFactory<*> = httpClientEngine(),
) : ClientTransport, HostProbe {

    private val client = HttpClient(engine) {
        install(WebSockets) {
            maxFrameSize = MAX_FRAME_BYTES
        }
    }

    override suspend fun connect(address: HostAddress, timeoutMillis: Long): Result<Connection> {
        val session = try {
            withTimeout(timeoutMillis) { client.webSocketSession(host = address.host, port = address.port, path = WS_PATH) }
        } catch (_: TimeoutCancellationException) {
            return Result.failure(SessionError.HostUnreachable(address))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return Result.failure(SessionError.HostUnreachable(address))
        }
        return Result.success(KtorConnection(session, address.host, limits.maxMessageBytes))
    }

    override suspend fun probe(address: HostAddress, timeoutMillis: Long): Result<HostHealth> {
        val body = try {
            withTimeout(timeoutMillis) {
                val response = client.get("http://${address.host}:${address.port}$HEALTH_PATH")
                if (response.status != HttpStatusCode.OK) null else response.bodyAsChannel().readBuffer(MAX_HEALTH_BYTES).readString()
            }
        } catch (_: TimeoutCancellationException) {
            return Result.failure(SessionError.HostUnreachable(address))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return Result.failure(SessionError.HostUnreachable(address))
        }
        return body?.let(::parseHealth)?.let { Result.success(it) } ?: Result.failure(SessionError.NotSyncBoard(address))
    }

    /** Null unless [body] is the `/health` object: an int `pv`, string `sid` and `name`, an int `n`. */
    private fun parseHealth(body: String): HostHealth? = try {
        val json = Json.parseToJsonElement(body).jsonObject
        HostHealth(
            pv = json.getValue("pv").jsonPrimitive.int,
            sessionId = json.getValue("sid").jsonPrimitive.takeIf { it.isString }!!.content,
            sessionName = json.getValue("name").jsonPrimitive.takeIf { it.isString }!!.content,
            participants = json.getValue("n").jsonPrimitive.int,
        )
    } catch (_: Exception) {
        null
    }

    /** Releases the client's engine; open connections end. */
    fun close() = client.close()

    private companion object {
        /** `/health` is about 100 bytes; a bigger answer is not SyncBoard and is not read further. */
        const val MAX_HEALTH_BYTES = 4_096L
    }
}
