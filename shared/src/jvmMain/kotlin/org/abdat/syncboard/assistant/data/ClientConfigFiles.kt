package org.abdat.syncboard.assistant.data

import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import org.abdat.syncboard.assistant.application.ClientConfigs
import org.abdat.syncboard.assistant.application.ClientSnippets
import org.abdat.syncboard.assistant.domain.AiClient
import org.abdat.syncboard.assistant.domain.ClientEntry
import org.abdat.syncboard.assistant.domain.ClientStatus
import org.abdat.syncboard.assistant.domain.Connection
import org.abdat.syncboard.assistant.domain.McpSettings
import org.abdat.syncboard.assistant.domain.McpToken
import org.abdat.syncboard.assistant.domain.SetUpResult

private val isWindows = System.getProperty("os.name").orEmpty().startsWith("Windows")

/** Runs a command and reports its exit code and the first line of its error output (design E3). */
fun interface CommandRunner {
    /** Throws [IOException] when the program cannot be started. */
    fun run(command: List<String>, directory: File?): CommandResult

    data class CommandResult(val exitCode: Int, val firstErrorLine: String?)

    companion object {
        val System = CommandRunner { command, directory ->
            val process = ProcessBuilder(command)
                .directory(directory)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectInput(ProcessBuilder.Redirect.from(File(if (isWindows) "NUL" else "/dev/null")))
                .start()
            val error = process.errorStream.bufferedReader().use { it.readText() }
            if (!process.waitFor(30, TimeUnit.SECONDS)) {
                process.destroyForcibly()
                CommandResult(-1, "Timed out")
            } else {
                CommandResult(process.exitValue(), error.lineSequence().map(String::trim).firstOrNull(String::isNotEmpty))
            }
        }
    }
}

/**
 * The four clients' config files under [home] (mcp-client-setup spec, design E2–E3). A token read from a
 * file is hashed at once and never kept, logged or shown. Files are written only by [setUp], with a `.bak`
 * copy and an atomic move, and never when they fail to parse.
 */
class ClientConfigFiles(
    private val home: File = File(java.lang.System.getProperty("user.home")),
    private val runner: CommandRunner = CommandRunner.System,
    private val claude: () -> List<String>? = { findClaude(home) },
) : ClientConfigs {

    private val claudeJson get() = File(home, ".claude.json")
    private val antigravityJson get() = File(home, ".gemini/antigravity/mcp_config.json")
    private val openCodeJson get() = File(home, ".config/opencode/opencode.json")
    private val codexToml get() = File(home, ".codex/config.toml")

    override suspend fun check(port: Int, tokenHash: String?): Map<AiClient, ClientStatus> = withContext(Dispatchers.IO) {
        AiClient.entries.associateWith { client ->
            try {
                when (client) {
                    AiClient.ClaudeCode -> checkClaude(port, tokenHash)
                    AiClient.Antigravity -> checkJson(antigravityJson, MCP_SERVERS, port, tokenHash)
                    AiClient.OpenCode -> checkJson(openCodeJson, OPENCODE_MCP, port, tokenHash)
                    AiClient.Codex -> checkCodex(port, tokenHash)
                }
            } catch (_: IOException) {
                ClientStatus.CantCheck("The config file could not be read")
            }
        }
    }

    override suspend fun setUp(client: AiClient, entry: ClientEntry): SetUpResult = withContext(Dispatchers.IO) {
        try {
            when (client) {
                AiClient.ClaudeCode -> setUpClaude(entry)
                AiClient.Antigravity -> setUpJson(antigravityJson, MCP_SERVERS, entryJson(client, entry), newFile = JsonObject(emptyMap()))
                AiClient.OpenCode -> setUpJson(openCodeJson, OPENCODE_MCP, entryJson(client, entry), newFile = JsonObject(mapOf("\$schema" to JsonPrimitive(OPENCODE_SCHEMA))))
                AiClient.Codex -> setUpCodex(entry)
            }
        } catch (_: IOException) {
            SetUpResult.Failed("The config file could not be written")
        }
    }

    // ---- Claude Code: read ~/.claude.json, write only through the claude CLI ----

    private fun checkClaude(port: Int, tokenHash: String?): ClientStatus {
        val root = readJson(claudeJson) ?: return if (claudeJson.exists()) unreadable() else ClientStatus.NotSetUp
        val entries = claudeEntries(root).map { (_, entry) -> status(entry, port, tokenHash) }
        return ClientStatus.worst(entries)
    }

    /** The `syncboard` entries in [root]: the user-scope one (project null) and each project's local one. */
    private fun claudeEntries(root: JsonObject): List<Pair<String?, JsonObject>> {
        val user = root.obj(MCP_SERVERS)?.obj(NAME)?.let { listOf(null to it) }.orEmpty()
        val local = root.obj("projects")?.mapNotNull { (path, project) ->
            (project as? JsonObject)?.obj(MCP_SERVERS)?.obj(NAME)?.let { path to it }
        }.orEmpty()
        return user + local
    }

    private fun setUpClaude(entry: ClientEntry): SetUpResult {
        val cli = claude() ?: return SetUpResult.Failed("The Claude Code CLI (claude) was not found; run the command below in a terminal")
        val projects = readJson(claudeJson)?.let(::claudeEntries).orEmpty().mapNotNull { it.first }.map(::File).filter(File::isDirectory)
        val scopes = listOf<File?>(null) + projects
        for (project in scopes) {
            val scope = if (project == null) "user" else "local"
            try {
                runner.run(cli + listOf("mcp", "remove", "-s", scope, NAME), project)
                val added = runner.run(cli + claudeAdd(scope, entry), project)
                if (added.exitCode != 0) return SetUpResult.Failed("claude mcp add failed: ${added.firstErrorLine ?: "exit ${added.exitCode}"}")
            } catch (_: IOException) {
                return SetUpResult.Failed("The Claude Code CLI (claude) could not be started; run the command below in a terminal")
            }
        }
        return SetUpResult.Done("Run /mcp in Claude Code and reconnect syncboard, or restart it")
    }

    private fun claudeAdd(scope: String, entry: ClientEntry): List<String> = when (val connection = entry.connection) {
        Connection.Http -> listOf("mcp", "add", "--transport", "http", "-s", scope, NAME, entry.url, "--header", "Authorization: Bearer ${entry.token}")
        is Connection.Bridge -> listOf("mcp", "add", "-s", scope, "-e", "${ClientSnippets.TOKEN_VARIABLE}=${entry.token}", NAME, "--", connection.launcher) +
            ClientSnippets.bridgeArgs(entry.port)
    }

    // ---- Antigravity and OpenCode: one JSON file each ----

    private fun checkJson(file: File, container: String, port: Int, tokenHash: String?): ClientStatus {
        if (!file.exists()) return ClientStatus.NotSetUp
        val root = readJson(file) ?: return unreadable()
        val entry = root.obj(container)?.obj(NAME) ?: return ClientStatus.NotSetUp
        return status(entry, port, tokenHash)
    }

    /** The entry exactly as the client's snippet shows it, so the panel and the file never disagree. */
    private fun entryJson(client: AiClient, entry: ClientEntry): JsonObject {
        val container = if (client == AiClient.OpenCode) OPENCODE_MCP else MCP_SERVERS
        val snippet = Json.parseToJsonElement(ClientSnippets.of(client, entry.port, entry.token, entry.connection)) as JsonObject
        return checkNotNull(snippet.obj(container)?.obj(NAME))
    }

    private fun setUpJson(file: File, container: String, entry: JsonObject, newFile: JsonObject): SetUpResult {
        val root = if (file.exists()) readJson(file) ?: return SetUpResult.Failed(UNREADABLE) else newFile
        val servers = root.obj(container) ?: JsonObject(emptyMap())
        val updated = JsonObject(root + (container to JsonObject(servers + (NAME to entry))))
        write(file, pretty.encodeToString(JsonElement.serializer(), updated) + "\n")
        return SetUpResult.Done("Restart or reconnect the client so it reads the new entry")
    }

    // ---- Codex: a small TOML section, appended only when absent ----

    private fun checkCodex(port: Int, tokenHash: String?): ClientStatus {
        if (!codexToml.exists()) return ClientStatus.NotSetUp
        val section = codexSection(codexToml.readText()) ?: return ClientStatus.NotSetUp
        val url = Regex("""(?m)^\s*url\s*=\s*"([^"]*)"""").find(section)?.groupValues?.get(1)
        val entryPort = url?.let(::portOf) ?: bridgePort(Regex(""""([^"]*)"""").findAll(section).map { it.groupValues[1] }.toList())
        val token = Regex("""${ClientSnippets.TOKEN_VARIABLE}\s*=\s*"([^"]*)"""").find(section)?.groupValues?.get(1)
        return when {
            entryPort != null && entryPort != port -> ClientStatus.WrongPort(entryPort)
            token == null && "bearer_token_env_var" in section -> ClientStatus.CantCheck("Codex reads the token from ${ClientSnippets.CODEX_TOKEN_VARIABLE}")
            else -> ClientStatus.of(entryPort, token?.let(McpToken::hash), port, tokenHash)
        }
    }

    private fun setUpCodex(entry: ClientEntry): SetUpResult {
        val text = if (codexToml.exists()) codexToml.readText() else ""
        val export = (entry.connection as? Connection.Http)?.let { ClientSnippets.codexExport(entry.token) }
        if (codexSection(text) != null) {
            val status = checkCodex(entry.port, McpToken.hash(entry.token))
            val fine = status == ClientStatus.SetUp || (export != null && status is ClientStatus.CantCheck)
            return if (fine) SetUpResult.Done(export?.let { "Run in the shell that starts Codex: $it" })
            else SetUpResult.Failed("~/.codex/config.toml already has [mcp_servers.syncboard]; replace it by hand with the snippet below")
        }
        val section = ClientSnippets.codexSection(entry.port, entry.token, entry.connection)
        val separator = if (text.isEmpty() || text.endsWith("\n\n")) "" else if (text.endsWith("\n")) "\n" else "\n\n"
        write(codexToml, text + separator + section + "\n")
        return SetUpResult.Done(export?.let { "Run in the shell that starts Codex: $it" } ?: "Restart Codex so it reads the new entry")
    }

    /** `[mcp_servers.syncboard]` and its sub-tables, up to the next other table. */
    private fun codexSection(text: String): String? {
        val lines = text.lines()
        val start = lines.indexOfFirst { it.trim() == "[$CODEX_TABLE]" }
        if (start < 0) return null
        val end = (start + 1 until lines.size).firstOrNull { i ->
            val line = lines[i].trim()
            line.startsWith("[") && !line.startsWith("[$CODEX_TABLE.")
        } ?: lines.size
        return lines.subList(start, end).joinToString("\n")
    }

    // ---- Shared ----

    /** Compares one entry with the settings; the token it holds is hashed here and goes no further. */
    private fun status(entry: JsonObject, port: Int, tokenHash: String?): ClientStatus {
        val url = (entry["url"] ?: entry["serverUrl"])?.string()
        val command = entry["command"]
        val words = (entry["args"] as? JsonArray).strings() + (command as? JsonArray).strings() + listOfNotNull(command?.string())
        val entryPort = url?.let(::portOf) ?: bridgePort(words)
        val bearer = entry.obj("headers")?.get("Authorization")?.string()?.let(McpBoardServer::bearerToken)
        val token = bearer ?: (entry.obj("env") ?: entry.obj("environment"))?.get(ClientSnippets.TOKEN_VARIABLE)?.string()
        return ClientStatus.of(entryPort, token?.let(McpToken::hash), port, tokenHash)
    }

    private fun bridgePort(words: List<String>): Int? {
        if ("--mcp-stdio" !in words) return null
        val i = words.indexOf("--port")
        return if (i >= 0) words.getOrNull(i + 1)?.toIntOrNull() else McpSettings.DEFAULT_PORT
    }

    private fun portOf(url: String): Int? = runCatching {
        val uri = java.net.URI(url)
        if (uri.host !in setOf("127.0.0.1", "localhost") || uri.path?.trimEnd('/') != "/mcp") null
        else if (uri.port == -1) 80 else uri.port
    }.getOrNull()

    private fun readJson(file: File): JsonObject? {
        if (!file.exists()) return null
        return runCatching { Json.parseToJsonElement(file.readText()) as? JsonObject }.getOrNull()
    }

    private fun write(file: File, text: String) {
        file.parentFile?.mkdirs()
        if (file.exists()) Files.copy(file.toPath(), File(file.path + ".bak").toPath(), StandardCopyOption.REPLACE_EXISTING)
        val temp = File(file.parentFile, ".${file.name}.syncboard.tmp")
        temp.writeText(text)
        try {
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    private fun unreadable() = ClientStatus.CantCheck(UNREADABLE)

    companion object {
        private const val NAME = "syncboard"
        private const val MCP_SERVERS = "mcpServers"
        private const val OPENCODE_MCP = "mcp"
        private const val OPENCODE_SCHEMA = "https://opencode.ai/config.json"
        private const val CODEX_TABLE = "mcp_servers.syncboard"
        private const val UNREADABLE = "The file is not plain JSON (comments or a syntax error), so SyncBoard leaves it alone"

        private val pretty = Json { prettyPrint = true }

        private fun JsonObject.obj(key: String) = this[key] as? JsonObject
        private fun JsonElement.string() = (this as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
        private fun JsonArray?.strings() = this?.mapNotNull { it.string() }.orEmpty()

        /**
         * The `claude` command: from PATH, then from the places its installers use, because an app opened
         * from the desktop often has a shorter PATH than the user's shell.
         */
        fun findClaude(home: File): List<String>? {
            val names = if (isWindows) listOf("claude.exe", "claude.cmd") else listOf("claude")
            val path = java.lang.System.getenv("PATH").orEmpty().split(File.pathSeparator).filter(String::isNotEmpty).map(::File)
            val extra = listOf(File(home, ".local/bin"), File(home, ".claude/local"), File("/usr/local/bin"), File("/opt/homebrew/bin"), File(home, ".npm-global/bin"))
            val found = (path + extra).firstNotNullOfOrNull { dir -> names.map { File(dir, it) }.firstOrNull { it.isFile && it.canExecute() } }
                ?: return null
            return if (found.name.endsWith(".cmd")) listOf("cmd", "/c", found.path) else listOf(found.path)
        }
    }
}
