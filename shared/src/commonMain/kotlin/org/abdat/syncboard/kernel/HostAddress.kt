package org.abdat.syncboard.kernel

/** A LAN endpoint in `ipv4:port` form, used as the manual-join fallback when mDNS is blocked. */
data class HostAddress(val host: String, val port: Int) {

    override fun toString(): String = "$host:$port"

    companion object {
        const val DEFAULT_PORT = 8080

        /** Where a device with no LAN address reaches itself. */
        const val LOOPBACK = "127.0.0.1"

        /** Returns `null` unless [input] is exactly `a.b.c.d:port` with valid octets and port. */
        fun parse(input: String): HostAddress? {
            val parts = input.trim().split(':')
            if (parts.size != 2) return null
            val (host, portText) = parts
            val port = portText.toIntOrNull()?.takeIf { it in 1..65_535 } ?: return null
            return if (isIpv4(host)) HostAddress(host, port) else null
        }

        private fun isIpv4(host: String): Boolean {
            val octets = host.split('.')
            return octets.size == 4 && octets.all { octet ->
                octet.length in 1..3 && octet.all(Char::isDigit) && octet.toInt() in 0..255
            }
        }
    }
}
