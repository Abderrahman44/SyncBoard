package org.abdat.syncboard.session.domain

import kotlin.test.Test
import kotlin.test.assertEquals

class AddressRankingTest {

    private fun rank(vararg pairs: Pair<String, String>) = AddressRanking.rank(pairs.map { NetworkInterfaceInfo(it.first, it.second) })

    @Test
    fun `Wi-Fi comes before Docker`() {
        assertEquals(listOf("192.168.1.20", "172.17.0.1"), rank("docker0" to "172.17.0.1", "wlan0" to "192.168.1.20"))
    }

    @Test
    fun `VPN and VM interfaces are demoted below unknown ones`() {
        assertEquals(
            listOf("192.168.1.5", "10.0.0.7", "192.168.56.1", "100.64.0.2"),
            rank("tailscale0" to "100.64.0.2", "vboxnet0" to "192.168.56.1", "enp3s0" to "192.168.1.5", "lan1" to "10.0.0.7"),
        )
    }

    @Test
    fun `private addresses come first within a group`() {
        assertEquals(listOf("192.168.1.9", "81.2.3.4"), rank("eth0" to "81.2.3.4", "eth1" to "192.168.1.9"))
    }

    @Test
    fun `loopback and link-local and malformed addresses are dropped`() {
        assertEquals(
            listOf("192.168.43.1"),
            rank("lo" to "127.0.0.1", "wlan0" to "169.254.10.2", "wlan1" to "300.1.1.1", "x" to "fe80::1", "ap0" to "192.168.43.1"),
        )
    }

    @Test
    fun `no interfaces give no addresses`() {
        assertEquals(emptyList(), AddressRanking.rank(emptyList()))
    }

    @Test
    fun `lan only drops virtual interfaces entirely`() {
        val interfaces = listOf(
            NetworkInterfaceInfo("docker0", "172.17.0.1"),
            NetworkInterfaceInfo("wlp2s0", "192.168.1.20"),
            NetworkInterfaceInfo("tailscale0", "100.64.0.3"),
            NetworkInterfaceInfo("enp3s0", "10.0.0.20"),
            NetworkInterfaceInfo("lo", "127.0.0.1"),
        )
        assertEquals(listOf("192.168.1.20", "10.0.0.20"), AddressRanking.lanOnly(interfaces))
    }
}
