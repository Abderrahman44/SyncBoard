package org.abdat.syncboard.assistant.data

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.io.Writer
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import org.abdat.syncboard.assistant.application.AiWording
import org.abdat.syncboard.assistant.application.ClientSnippets
import org.abdat.syncboard.assistant.domain.McpSettings

/**
 * `SyncBoard --mcp-stdio` (mcp-stdio-bridge spec, design E5): a stdio MCP server that the agent starts
 * itself, so its connection never fails, and that forwards every message to the app's `/mcp` endpoint.
 * While the app can't be reached it serves one `syncboard_status` tool that says why, and it tells the
 * client to list the tools again whenever reachability changes. It holds no state of its own.
 *
 * stdout carries only JSON-RPC, one message per line; logs go to [log] (stderr) and never contain the token.
 */
class McpStdioBridge(
    private val port: Int,
    private val token: String?,
    private val version: String,
    private val input: BufferedReader,
    private val output: Writer,
    private val log: (String) -> Unit = {},
    private val probeEvery: Duration = 5.seconds,
    private val client: HttpClient = HttpClient(CIO) {
        expectSuccess = false
        engine { requestTimeout = 120_000 }
    },
) {
    /** Whether the app answers, and if not, the reason the status tool gives. */
    sealed interface Reach {
        data object Reachable : Reach
        data class Unreachable(val reason: String) : Reach
    }

    private val url = "http://127.0.0.1:$port/mcp"
    private val writeLock = Mutex()
    private val stateLock = Mutex()
    private var reach: Reach = Reach.Unreachable(token?.let { AiWording.bridgeNotOpen(port) } ?: AiWording.BRIDGE_NO_TOKEN)
    private var initialized = false
    private var protocolVersion: String? = null

    /** Serves until stdin closes. */
    suspend fun run() = coroutineScope {
        probe()
        val prober = launch {
            while (isActive) {
                delay(probeEvery)
                probe()
            }
        }
        try {
            while (true) {
                val line = withContext(Dispatchers.IO) { input.readLine() } ?: break
                if (line.isBlank()) continue
                handle(line)
            }
        } finally {
            prober.cancel()
            client.close()
        }
    }

    private suspend fun handle(line: String) {
        val message = runCatching { Json.parseToJsonElement(line) as? JsonObject }.getOrNull()
        if (message == null) {
            write(error(JsonNull, PARSE_ERROR, "Parse error"))
            return
        }
        val method = (message["method"] as? JsonPrimitive)?.contentOrNull
        val id = message["id"]
        if (method == "initialize") {
            (message["params"] as? JsonObject)?.get("protocolVersion")?.let { protocolVersion = (it as? JsonPrimitive)?.contentOrNull }
        }
        if (currentReach() == Reach.Reachable) {
            val forwarded = forward(line)
            if (forwarded != null) {
                forwarded.response?.let { write(if (method == "initialize") withListChanged(it) else it) }
                if (method == "initialize") initialized = true
                return
            }
        }
        val reply = local(method, id, message) ?: return
        write(reply)
        if (method == "initialize") initialized = true
    }

    /** The app's answer, or null when it can't be reached; then the reach changes and the bridge answers itself. */
    private class Forwarded(val response: String?)

    private suspend fun forward(line: String): Forwarded? {
        val answer = try {
            post(line)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            changeReach(Reach.Unreachable(AiWording.bridgeNotOpen(port)))
            return null
        }
        return when (answer.first) {
            HttpStatusCode.Unauthorized -> {
                changeReach(Reach.Unreachable(AiWording.BRIDGE_REJECTED))
                null
            }
            HttpStatusCode.Accepted -> Forwarded(null)
            else -> Forwarded(answer.second.takeIf(String::isNotBlank)?.let(::oneLine))
        }
    }

    private suspend fun post(body: String): Pair<HttpStatusCode, String> {
        val response = client.post(url) {
            contentType(ContentType.Application.Json)
            header("Accept", "application/json, text/event-stream")
            header("Authorization", "Bearer $token")
            protocolVersion?.let { header("MCP-Protocol-Version", it) }
            setBody(body)
        }
        return response.status to response.bodyAsText()
    }

    private suspend fun probe() {
        if (token == null) return
        val next = try {
            when (post("""{"jsonrpc":"2.0","id":"syncboard-bridge-probe","method":"ping"}""").first) {
                HttpStatusCode.OK -> Reach.Reachable
                HttpStatusCode.Unauthorized -> Reach.Unreachable(AiWording.BRIDGE_REJECTED)
                else -> Reach.Unreachable(AiWording.bridgeNotOpen(port))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Reach.Unreachable(AiWording.bridgeNotOpen(port))
        }
        changeReach(next)
    }

    private suspend fun currentReach() = stateLock.withLock { reach }

    /** On every change between reachable and not, tell an initialized client to list the tools again. */
    private suspend fun changeReach(next: Reach) {
        val changed = stateLock.withLock {
            val before = reach
            reach = next
            (before == Reach.Reachable) != (next == Reach.Reachable)
        }
        if (changed) {
            log(if (next == Reach.Reachable) "McpBridgeReachable" else "McpBridgeUnreachable")
            if (initialized) write("""{"jsonrpc":"2.0","method":"notifications/tools/list_changed"}""")
        }
    }

    /** The bridge's own answers while the app can't be reached; null for notifications, which need none. */
    private suspend fun local(method: String?, id: JsonElement?, message: JsonObject): String? {
        if (id == null) return null
        val reason = (currentReach() as? Reach.Unreachable)?.reason ?: AiWording.bridgeNotOpen(port)
        return when (method) {
            "initialize" -> result(id, initializeResult(message))
            "ping" -> result(id, JsonObject(emptyMap()))
            "tools/list" -> result(id, buildJsonObject { put("tools", buildJsonArray { add(statusTool(reason)) }) })
            "tools/call" -> {
                val name = ((message["params"] as? JsonObject)?.get("name") as? JsonPrimitive)?.contentOrNull
                val text = if (name == STATUS_TOOL) AiWording.bridgeWaiting(reason) else reason
                result(id, buildJsonObject {
                    putJsonArray("content") { add(buildJsonObject { put("type", "text"); put("text", text) }) }
                    put("isError", name != STATUS_TOOL)
                })
            }
            else -> error(id, METHOD_NOT_FOUND, "Method not found while SyncBoard can't be reached: $method")
        }
    }

    private fun initializeResult(message: JsonObject): JsonObject {
        val asked = ((message["params"] as? JsonObject)?.get("protocolVersion") as? JsonPrimitive)?.contentOrNull
        return buildJsonObject {
            put("protocolVersion", asked?.takeIf { it in PROTOCOL_VERSIONS } ?: PROTOCOL_VERSIONS.first())
            putJsonObject("capabilities") { putJsonObject("tools") { put("listChanged", true) } }
            putJsonObject("serverInfo") {
                put("name", "syncboard")
                put("version", version)
                put("title", "SyncBoard")
            }
            put("instructions", McpBoardServer.INSTRUCTIONS)
        }
    }

    private fun statusTool(reason: String) = buildJsonObject {
        put("name", STATUS_TOOL)
        put("description", "$reason ${AiWording.BRIDGE_STATUS_TOOL}")
        putJsonObject("inputSchema") {
            put("type", "object")
            putJsonObject("properties") {}
        }
        putJsonObject("annotations") {
            put("title", "SyncBoard status")
            put("readOnlyHint", true)
            put("openWorldHint", false)
        }
    }

    /** The app's `initialize` answer, with `tools.listChanged` set: only the bridge sends that notification. */
    private fun withListChanged(response: String): String {
        val root = runCatching { Json.parseToJsonElement(response) as? JsonObject }.getOrNull() ?: return response
        val result = root["result"] as? JsonObject ?: return response
        val capabilities = result["capabilities"] as? JsonObject ?: JsonObject(emptyMap())
        val tools = capabilities["tools"] as? JsonObject ?: JsonObject(emptyMap())
        val patched = JsonObject(result + ("capabilities" to JsonObject(capabilities + ("tools" to JsonObject(tools + ("listChanged" to JsonPrimitive(true)))))))
        return JsonObject(root + ("result" to patched)).toString()
    }

    private fun oneLine(body: String): String = runCatching { Json.parseToJsonElement(body).toString() }.getOrDefault(body.replace("\n", ""))

    private fun result(id: JsonElement, result: JsonObject) = buildJsonObject {
        put("jsonrpc", "2.0")
        put("id", id)
        put("result", result)
    }.toString()

    private fun error(id: JsonElement, code: Int, text: String) = buildJsonObject {
        put("jsonrpc", "2.0")
        put("id", id)
        putJsonObject("error") {
            put("code", code)
            put("message", text)
        }
    }.toString()

    private suspend fun write(line: String) = writeLock.withLock {
        withContext(Dispatchers.IO) {
            output.write(line)
            output.write("\n")
            output.flush()
        }
    }

    companion object {
        const val FLAG = "--mcp-stdio"
        const val STATUS_TOOL = "syncboard_status"
        private const val PARSE_ERROR = -32700
        private const val METHOD_NOT_FOUND = -32601

        /** Newest first; the bridge answers `initialize` with the client's version when it is one of these. */
        private val PROTOCOL_VERSIONS = listOf("2025-11-25", "2025-06-18", "2025-03-26", "2024-11-05")

        /**
         * Runs the bridge on this process's stdin and stdout when [args] ask for it, and returns its exit code;
         * returns null when they don't, so the window starts as usual.
         */
        fun runIfAsked(args: Array<String>, version: String): Int? {
            if (FLAG !in args) return null
            val portIndex = args.indexOf("--port")
            val port = if (portIndex >= 0) args.getOrNull(portIndex + 1)?.toIntOrNull()?.takeIf { it in McpSettings.PORTS } else McpSettings.DEFAULT_PORT
            if (port == null) {
                System.err.println("SyncBoard: --port needs a number from ${McpSettings.PORTS.first} to ${McpSettings.PORTS.last}")
                return 2
            }
            val token = System.getenv(ClientSnippets.TOKEN_VARIABLE)?.trim()?.takeIf(String::isNotEmpty)
            val bridge = McpStdioBridge(
                port = port,
                token = token,
                version = version,
                input = BufferedReader(InputStreamReader(System.`in`, Charsets.UTF_8)),
                output = OutputStreamWriter(System.out, Charsets.UTF_8),
                log = { System.err.println("SyncBoard bridge: $it") },
            )
            return try {
                runBlocking { bridge.run() }
                0
            } catch (_: IOException) {
                1
            }
        }
    }
}
