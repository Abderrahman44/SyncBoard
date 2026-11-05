package org.abdat.syncboard.session.data.ktor

import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngineFactory
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocketSession
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.ByteArrayContent
import io.ktor.utils.io.readBuffer
import io.ktor.utils.io.readRemaining
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import kotlinx.io.readByteArray
import kotlinx.io.readString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.abdat.syncboard.board.domain.Asset
import org.abdat.syncboard.board.domain.AssetLimits
import org.abdat.syncboard.kernel.AssetId
import org.abdat.syncboard.kernel.HostAddress
import org.abdat.syncboard.session.application.ASSET_TOKEN_HEADER
import org.abdat.syncboard.session.application.AssetClient
import org.abdat.syncboard.session.application.ClientTransport
import org.abdat.syncboard.session.application.Connection
import org.abdat.syncboard.session.application.DownloadResult
import org.abdat.syncboard.session.application.UploadResult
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
) : ClientTransport, HostProbe, AssetClient {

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

    /**
     * Null unless [body] is the `/health` object: an int `pv`, string `sid` and `name`, an int `n`.
     * `pin` is true only when it is the JSON `true`; an older host leaves it out (lan-transport spec).
     */
    private fun parseHealth(body: String): HostHealth? = try {
        val json = Json.parseToJsonElement(body).jsonObject
        HostHealth(
            pv = json.getValue("pv").jsonPrimitive.int,
            sessionId = json.getValue("sid").jsonPrimitive.takeIf { it.isString }!!.content,
            sessionName = json.getValue("name").jsonPrimitive.takeIf { it.isString }!!.content,
            participants = json.getValue("n").jsonPrimitive.int,
            pinRequired = (json["pin"] as? JsonPrimitive)?.booleanOrNull == true,
        )
    } catch (_: Exception) {
        null
    }

    override suspend fun upload(address: HostAddress, token: String, asset: Asset): UploadResult = try {
        val response = withTimeout(ASSET_TIMEOUT_MILLIS) {
            client.put(assetUrl(address, asset.id)) {
                header(ASSET_TOKEN_HEADER, token)
                setBody(ByteArrayContent(asset.bytes, ContentType.parse(asset.type.mime)))
            }
        }
        if (response.status == HttpStatusCode.NoContent) UploadResult.Stored else UploadResult.Refused(response.status.value)
    } catch (_: TimeoutCancellationException) {
        // Its own clause, before CancellationException: the commonMain metadata compile rejects `e is` here.
        UploadResult.Unreachable
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        UploadResult.Unreachable
    }

    override suspend fun download(address: HostAddress, token: String, id: AssetId): DownloadResult = try {
        withTimeout(ASSET_TIMEOUT_MILLIS) {
            val response = client.get(assetUrl(address, id)) { header(ASSET_TOKEN_HEADER, token) }
            if (response.status != HttpStatusCode.OK) return@withTimeout DownloadResult.Failed
            // Never more than the largest asset; the caller checks the hash.
            val bytes = response.bodyAsChannel().readRemaining(MAX_ASSET_BYTES + 1L).readByteArray()
            if (bytes.size > MAX_ASSET_BYTES) DownloadResult.Failed else DownloadResult.Fetched(bytes)
        }
    } catch (_: TimeoutCancellationException) {
        DownloadResult.Failed
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        DownloadResult.Failed
    }

    private fun assetUrl(address: HostAddress, id: AssetId) = "http://${address.host}:${address.port}$ASSET_PATH/${id.value}"

    /** Releases the client's engine; open connections end. */
    fun close() = client.close()

    private companion object {
        /** `/health` is about 100 bytes; a bigger answer is not SyncBoard and is not read further. */
        const val MAX_HEALTH_BYTES = 4_096L

        /** A 4 MiB clip over a weak classroom Wi-Fi still fits. */
        const val ASSET_TIMEOUT_MILLIS = 60_000L
        val MAX_ASSET_BYTES = AssetLimits().maxAssetBytes
    }
}
