package org.abdat.syncboard.session.domain

/** One IPv4 address of one network interface, as the platform reports it. */
data class NetworkInterfaceInfo(val name: String, val ip: String)

/**
 * Orders the device's IPv4 addresses by how likely another device on the LAN can reach them
 * (system_design §7.5). Wi-Fi, Ethernet and hotspot interfaces come first, virtual ones (Docker,
 * VMs, VPNs) last, and RFC 1918 addresses before others within a group. Loopback, link-local and
 * malformed addresses are dropped.
 */
object AddressRanking {

    private val preferred = listOf("wlan", "wl", "en", "eth", "ap", "swlan", "bridge100")
    private val virtual = listOf("docker", "veth", "vboxnet", "vmnet", "utun", "tun", "wg", "tailscale", "br-", "virbr", "zt")

    fun rank(interfaces: List<NetworkInterfaceInfo>): List<String> =
        interfaces
            .mapNotNull { info -> octets(info.ip)?.let { info to it } }
            .filterNot { (_, o) -> o[0] == 127 || o[0] == 0 || (o[0] == 169 && o[1] == 254) }
            .sortedWith(compareBy({ (info, _) -> group(info.name) }, { (_, o) -> if (isPrivate(o)) 0 else 1 }))
            .map { (info, _) -> info.ip }
            .distinct()

    /**
     * Like [rank], without virtual interfaces: where a desktop advertises over mDNS, so a session
     * is never announced on Docker, VM or VPN networks (design D2).
     */
    fun lanOnly(interfaces: List<NetworkInterfaceInfo>): List<String> =
        rank(interfaces.filterNot { group(it.name) == 2 })

    private fun group(name: String): Int {
        val n = name.lowercase()
        return when {
            virtual.any { n.startsWith(it) } -> 2
            preferred.any { n.startsWith(it) } -> 0
            else -> 1
        }
    }

    private fun isPrivate(o: IntArray): Boolean =
        o[0] == 10 || (o[0] == 172 && o[1] in 16..31) || (o[0] == 192 && o[1] == 168)

    private fun octets(ip: String): IntArray? {
        val parts = ip.split('.')
        if (parts.size != 4) return null
        val values = parts.map { p -> p.toIntOrNull()?.takeIf { p.length in 1..3 && it in 0..255 } ?: return null }
        return values.toIntArray()
    }
}
