package org.abdat.syncboard.session.data

import java.net.Inet4Address
import java.net.NetworkInterface
import org.abdat.syncboard.session.domain.NetworkInterfaceInfo

actual fun localIpv4Interfaces(): List<NetworkInterfaceInfo> = try {
    NetworkInterface.getNetworkInterfaces().toList()
        .filter { it.isUp && !it.isLoopback }
        .flatMap { nic ->
            nic.inetAddresses.toList().filterIsInstance<Inet4Address>().mapNotNull { address ->
                address.hostAddress?.let { NetworkInterfaceInfo(nic.name, it) }
            }
        }
} catch (_: Exception) {
    // SecurityException or SocketException: no address is better than a crash.
    emptyList()
}
