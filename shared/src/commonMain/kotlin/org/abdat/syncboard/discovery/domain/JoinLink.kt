package org.abdat.syncboard.discovery.domain

import org.abdat.syncboard.kernel.HostAddress
import org.abdat.syncboard.session.domain.SessionName

/**
 * A join link, `syncboard://join?h=<ipv4>&p=<port>&n=<session name>` (join-link spec, design D8).
 * It comes from a QR code or another app, so it is untrusted until [parse] accepts it, and even
 * then the app confirms with the host before connecting. It never carries a PIN.
 */
data class JoinLink(val address: HostAddress, val sessionName: SessionName?) {

    fun toUri(): String = buildString {
        append(PREFIX).append("h=").append(address.host).append("&p=").append(address.port)
        sessionName?.let { append("&n=").append(percentEncode(it.value)) }
    }

    companion object {
        const val MAX_LENGTH = 512
        private const val PREFIX = "syncboard://join?"

        fun parse(uri: String): JoinLink? {
            if (uri.length > MAX_LENGTH || uri.any { it !in ' '..'~' }) return null
            val schemeEnd = uri.indexOf("://")
            if (schemeEnd < 0 || !uri.substring(0, schemeEnd).equals("syncboard", ignoreCase = true)) return null
            val rest = uri.substring(schemeEnd + 3)
            val queryStart = rest.indexOf('?')
            val authority = (if (queryStart < 0) rest else rest.substring(0, queryStart)).trimEnd('/')
            if (!authority.equals("join", ignoreCase = true) || queryStart < 0) return null
            val params = rest.substring(queryStart + 1).split('&').mapNotNull { pair ->
                val eq = pair.indexOf('=')
                if (eq <= 0) null else pair.substring(0, eq) to pair.substring(eq + 1)
            }.toMap()
            val host = params["h"] ?: return null
            val port = params["p"] ?: return null
            val address = HostAddress.parse("$host:$port") ?: return null
            val name = params["n"]?.let(::percentDecode)?.let { SessionName.parse(it).getOrNull() }
            return JoinLink(address, name)
        }

        private const val UNRESERVED = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~"
        private const val HEX = "0123456789ABCDEF"

        private fun percentEncode(text: String): String = buildString {
            for (byte in text.encodeToByteArray()) {
                val b = byte.toInt() and 0xFF
                val c = b.toChar()
                if (b < 0x80 && c in UNRESERVED) append(c) else append('%').append(HEX[b shr 4]).append(HEX[b and 0x0F])
            }
        }

        /** Null on a broken escape or invalid UTF-8, so a bad name is dropped rather than garbled. */
        private fun percentDecode(text: String): String? {
            val bytes = ArrayList<Byte>(text.length)
            var i = 0
            while (i < text.length) {
                val c = text[i]
                when {
                    c == '%' -> {
                        if (i + 2 >= text.length) return null
                        val hi = HEX.indexOf(text[i + 1].uppercaseChar())
                        val lo = HEX.indexOf(text[i + 2].uppercaseChar())
                        if (hi < 0 || lo < 0) return null
                        bytes += ((hi shl 4) or lo).toByte()
                        i += 3
                    }
                    c == '+' -> { bytes += ' '.code.toByte(); i++ }
                    else -> { bytes += c.code.toByte(); i++ }
                }
            }
            return try {
                bytes.toByteArray().decodeToString(throwOnInvalidSequence = true)
            } catch (_: CharacterCodingException) {
                null
            }
        }
    }
}
