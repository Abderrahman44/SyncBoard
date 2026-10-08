package org.abdat.syncboard.discovery.data

import org.abdat.syncboard.discovery.application.MdnsFailure

/**
 * The byte-level parts of Apple's dns_sd API that are pure logic, kept in common code so they
 * are tested on the JVM: the iOS adapter cannot run on a machine without Xcode (design D2).
 */
object DnsSdWire {

    /** dns_sd error codes this app distinguishes (`dns_sd.h`). */
    const val ERR_NO_AUTH = -65555
    const val ERR_SERVICE_NOT_RUNNING = -65563
    const val ERR_POLICY_DENIED = -65570

    /**
     * A TXT record in RFC 6763 form: each entry is one length byte, then `key=value` in UTF-8.
     * Entries over 255 bytes are dropped (they cannot be encoded); an empty map gives the single
     * zero byte that RFC 6763 §6.1 requires.
     */
    fun encodeTxt(entries: Map<String, String>): ByteArray {
        val out = ArrayList<Byte>()
        for ((key, value) in entries) {
            val bytes = "$key=$value".encodeToByteArray()
            if (key.isEmpty() || bytes.size > 255) continue
            out += bytes.size.toByte()
            bytes.forEach { out += it }
        }
        if (out.isEmpty()) out += 0
        return out.toByteArray()
    }

    /**
     * Decodes a received TXT record. Untrusted: a length running past the end stops decoding,
     * entries without `=` or with an empty key are skipped, invalid UTF-8 is replaced, and the
     * first value of a repeated key wins (RFC 6763 §6.4).
     */
    fun decodeTxt(bytes: ByteArray): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        var i = 0
        while (i < bytes.size) {
            val length = bytes[i].toInt() and 0xFF
            val start = i + 1
            val end = start + length
            if (end > bytes.size) break
            val entry = bytes.decodeToString(start, end)
            val eq = entry.indexOf('=')
            if (eq > 0) {
                val key = entry.substring(0, eq).lowercase()
                if (key !in result) result[key] = entry.substring(eq + 1)
            }
            i = end
        }
        return result
    }

    /** Swaps a 16-bit port between host and network byte order (dns_sd passes ports in network order; Apple CPUs are little-endian). */
    fun swapPort(port: Int): Int = ((port and 0xFF) shl 8) or ((port shr 8) and 0xFF)

    fun failure(errorCode: Int): MdnsFailure = when (errorCode) {
        ERR_POLICY_DENIED, ERR_NO_AUTH -> MdnsFailure.PermissionDenied
        ERR_SERVICE_NOT_RUNNING -> MdnsFailure.Unavailable
        else -> MdnsFailure.Other
    }
}
