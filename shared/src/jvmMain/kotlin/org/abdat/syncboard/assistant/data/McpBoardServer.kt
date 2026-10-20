package org.abdat.syncboard.assistant.data

import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.cio.CIO
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.embeddedServer
import io.ktor.server.request.contentLength
import io.ktor.server.request.header
import io.ktor.server.request.path
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.modelcontextprotocol.kotlin.sdk.server.Server
import io.modelcontextprotocol.kotlin.sdk.server.ServerOptions
import io.modelcontextprotocol.kotlin.sdk.server.mcpStatelessStreamableHttp
import io.modelcontextprotocol.kotlin.sdk.types.Implementation
import io.modelcontextprotocol.kotlin.sdk.types.ServerCapabilities
import java.net.BindException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.abdat.syncboard.assistant.application.BoardTools
import org.abdat.syncboard.assistant.application.McpEndpoint
import org.abdat.syncboard.assistant.application.McpServerState
import org.abdat.syncboard.assistant.application.ToolCall
import org.abdat.syncboard.assistant.domain.McpToken
import org.abdat.syncboard.game.application.GameTools

/**
 * The local MCP server (mcp-server spec, design D3–D5, D12, D16): stateless Streamable HTTP at `/mcp`
 * on 127.0.0.1 only, separate from the session server. Every request passes, in order, the
 * `Origin` check (403), the bearer token (401) and the body limit (413) before the SDK reads it.
 * Nothing else is served, so the OAuth discovery paths answer 404.
 */
class McpBoardServer(
    tools: BoardTools,
    gameTools: GameTools? = null,
    private val version: String,
    private val now: () -> Long,
    private val log: (String) -> Unit = {},
) : McpEndpoint {

    constructor(
        tools: BoardTools,
        version: String,
        now: () -> Long,
        log: (String) -> Unit = {},
    ) : this(tools, null, version, now, log)

    private val mutableState = MutableStateFlow<McpServerState>(McpServerState.Off)
    override val state: StateFlow<McpServerState> = mutableState.asStateFlow()

    private val mutableLastCall = MutableStateFlow<ToolCall?>(null)
    override val lastCall: StateFlow<ToolCall?> = mutableLastCall.asStateFlow()

    private val definitions = McpBoardTools(tools, onCall = { mutableLastCall.value = ToolCall(it, now()) }, log = log)
    private val gameDefinitions = gameTools?.let { McpGameTools(it, onCall = { mutableLastCall.value = ToolCall(it, now()) }, log = log) }
    private val lifecycle = Mutex()
    private var server: EmbeddedServer<*, *>? = null
    private val random = SecureRandom()

    /** CIO's failed bind also escapes its accept job; it is already reported as Failed, so only log it. */
    private val contained = CoroutineExceptionHandler { _, error -> log("McpEngineError(${error::class.simpleName})") }

    override suspend fun start(port: Int, tokenHash: String) = lifecycle.withLock {
        stopLocked()
        mutableState.value = McpServerState.Starting
        try {
            server = bind(port, tokenHash)
            mutableState.value = McpServerState.Running("http://127.0.0.1:$port$PATH")
        } catch (e: CancellationException) {
            currentCoroutineContext().ensureActive()
            mutableState.value = failure(port, e)
        } catch (e: Exception) {
            mutableState.value = failure(port, e)
        }
    }

    override suspend fun stop() = lifecycle.withLock { stopLocked() }

    override fun newToken(): String {
        val bytes = ByteArray(TOKEN_BYTES).also(random::nextBytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    private suspend fun stopLocked() {
        server?.let { runCatching { it.stopSuspend(gracePeriodMillis = 200, timeoutMillis = 1_000) } }
        server = null
        mutableState.value = McpServerState.Off
    }

    @OptIn(DelicateCoroutinesApi::class) // the server lives until stop(), like the session server
    private suspend fun bind(port: Int, tokenHash: String): EmbeddedServer<*, *> {
        val server = GlobalScope.embeddedServer(CIO, host = HOST, port = port, watchPaths = emptyList(), parentCoroutineContext = contained) {
            module(port, tokenHash)
        }
        try {
            server.startSuspend(wait = false)
        } catch (e: Throwable) {
            runCatching { server.stopSuspend(gracePeriodMillis = 0, timeoutMillis = 0) }
            throw e
        }
        return server
    }

    private fun failure(port: Int, e: Throwable): McpServerState.Failed {
        val busy = generateSequence(e) { it.cause }.any { it is BindException }
        log("McpServerFailed(${e::class.simpleName})")
        // CIO reports a failed bind as the cancellation of its server job, so any failure here is most likely a busy port.
        return McpServerState.Failed(if (busy || e is CancellationException) "Port $port is in use; choose another port" else "The server could not start")
    }

    private fun Application.module(port: Int, tokenHash: String) {
        val origins = setOf("http://127.0.0.1:$port", "http://localhost:$port")
        val expected = tokenHash.encodeToByteArray()
        intercept(ApplicationCallPipeline.Plugins) {
            if (call.request.path() != PATH) return@intercept
            val origin = call.request.header(HttpHeaders.Origin)
            if (origin != null && origin !in origins) {
                call.respond(HttpStatusCode.Forbidden)
                return@intercept finish()
            }
            val token = call.request.header(HttpHeaders.Authorization)?.removePrefix("Bearer ")?.trim()
            val presented = token?.let { McpToken.hash(it).encodeToByteArray() }
            if (presented == null || !MessageDigest.isEqual(presented, expected)) {
                call.response.header(HttpHeaders.WWWAuthenticate, "Bearer")
                call.respond(HttpStatusCode.Unauthorized)
                return@intercept finish()
            }
            if ((call.request.contentLength() ?: 0) > MAX_BODY_BYTES) {
                call.respond(HttpStatusCode.PayloadTooLarge)
                return@intercept finish()
            }
        }
        mcpStatelessStreamableHttp(path = PATH) {
            Server(Implementation("syncboard", version, title = "SyncBoard"), ServerOptions(ServerCapabilities(tools = ServerCapabilities.Tools())), INSTRUCTIONS) {
                addTools(definitions.all + (gameDefinitions?.all ?: emptyList()))
            }
        }
    }

    private companion object {
        const val HOST = "127.0.0.1"
        const val PATH = "/mcp"
        const val TOKEN_BYTES = 32
        const val MAX_BODY_BYTES = 256L * 1024

        const val INSTRUCTIONS = "SyncBoard is a classroom whiteboard; these tools edit the board the teacher has open, " +
            "and students in a session see every change live. Call get_board first. Coordinates are world units with y " +
            "growing downwards; place new items inside visibleArea and next to, not on top of, existing boxes and the ink " +
            "box. Prefer add_items for an answer with several parts: it is one undo step for the teacher. A refused call " +
            "explains why; fix the input and call again. You can only move or delete items you added."
    }
}
