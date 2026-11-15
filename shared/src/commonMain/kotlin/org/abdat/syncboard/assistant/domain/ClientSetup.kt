package org.abdat.syncboard.assistant.domain

/** An AI client SyncBoard can configure (mcp-server spec "Client compatibility", mcp-client-setup spec). */
enum class AiClient(val label: String) {
    ClaudeCode("Claude Code"),
    Codex("Codex"),
    Antigravity("Antigravity"),
    OpenCode("OpenCode"),
}

/** How a client reaches SyncBoard: straight to the HTTP endpoint, or through the stdio bridge (mcp-stdio-bridge spec). */
sealed interface Connection {
    data object Http : Connection

    /** [launcher] is the packaged app's own launcher, started with `--mcp-stdio --port <port>`. */
    data class Bridge(val launcher: String) : Connection
}

/** What a client's SyncBoard entry should hold. The token is in memory only, while it is on screen (design E4). */
class ClientEntry(val port: Int, val token: String, val connection: Connection) {
    val url: String get() = "http://127.0.0.1:$port/mcp"

    /** Never the token: entries end up in logs and test failures. */
    override fun toString() = "ClientEntry(port=$port, connection=$connection)"
}

/** One client's SyncBoard entry compared with this device's settings (mcp-client-setup spec "Check clients"). */
sealed interface ClientStatus {
    data object SetUp : ClientStatus
    data object OldToken : ClientStatus
    data class WrongPort(val port: Int) : ClientStatus
    data object NotSetUp : ClientStatus
    data class CantCheck(val reason: String) : ClientStatus

    companion object {
        /**
         * The status of one found entry: [port] is the port it names, if any; [tokenHash] is the hash of the
         * token it holds, or null when the token is not in the file.
         */
        fun of(port: Int?, tokenHash: String?, expectedPort: Int, expectedHash: String?): ClientStatus = when {
            port == null -> CantCheck("The entry names no SyncBoard address")
            port != expectedPort -> WrongPort(port)
            tokenHash == null -> CantCheck("The entry holds no token")
            tokenHash != expectedHash -> OldToken
            else -> SetUp
        }

        /** Several entries for one client (Claude Code scopes): the worst one decides. */
        fun worst(statuses: List<ClientStatus>): ClientStatus =
            statuses.maxByOrNull(::severity) ?: NotSetUp

        private fun severity(status: ClientStatus) = when (status) {
            SetUp -> 0
            NotSetUp -> 1
            is CantCheck -> 2
            OldToken -> 3
            is WrongPort -> 4
        }
    }
}

/** The outcome of writing a client's entry (mcp-client-setup spec "One-click set-up"). */
sealed interface SetUpResult {
    /** [note] is a step left to the user, such as Codex's `export` line, or null. */
    data class Done(val note: String? = null) : SetUpResult
    data class Failed(val reason: String) : SetUpResult
}
