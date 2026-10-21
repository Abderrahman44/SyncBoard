package org.abdat.syncboard.assistant.domain

import org.abdat.syncboard.kernel.toHex
import org.kotlincrypto.hash.sha2.SHA256

/** The saved state of the local MCP server (mcp-server spec): off by default, on port 7777. */
data class McpSettings(
    val enabled: Boolean = false,
    val port: Int = DEFAULT_PORT,
    /** SHA-256 of the token, lowercase hex; the token itself is never stored (design D6). */
    val tokenHash: String? = null,
) {
    companion object {
        const val DEFAULT_PORT = 7777
        val PORTS = 1024..65535
    }
}

/** The bearer token's stored form: lowercase hex SHA-256 of its UTF-8 bytes. */
object McpToken {
    fun hash(token: String): String = SHA256().digest(token.encodeToByteArray()).toHex()
}
