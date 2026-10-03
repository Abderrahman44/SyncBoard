package org.abdat.syncboard.session.data

import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CPointerVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.pointed
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.toKString
import kotlinx.cinterop.value
import org.abdat.syncboard.session.domain.NetworkInterfaceInfo
import platform.darwin.freeifaddrs
import platform.darwin.getifaddrs
import platform.darwin.ifaddrs
import platform.darwin.inet_ntop
import platform.posix.AF_INET
import platform.posix.IFF_UP
import platform.posix.INET_ADDRSTRLEN
import platform.posix.sockaddr_in

@OptIn(ExperimentalForeignApi::class)
actual fun localIpv4Interfaces(): List<NetworkInterfaceInfo> = memScoped {
    val head = alloc<CPointerVar<ifaddrs>>()
    if (getifaddrs(head.ptr) != 0) return@memScoped emptyList()
    val result = mutableListOf<NetworkInterfaceInfo>()
    try {
        var cursor = head.value
        while (cursor != null) {
            val ifa = cursor.pointed
            val addr = ifa.ifa_addr
            if (addr != null && addr.pointed.sa_family.toInt() == AF_INET && (ifa.ifa_flags.toInt() and IFF_UP) != 0) {
                val buffer = allocArray<ByteVar>(INET_ADDRSTRLEN)
                val sin = addr.reinterpret<sockaddr_in>().pointed
                inet_ntop(AF_INET, sin.sin_addr.ptr, buffer, INET_ADDRSTRLEN.convert())?.toKString()?.let { ip ->
                    result += NetworkInterfaceInfo(ifa.ifa_name?.toKString().orEmpty(), ip)
                }
            }
            cursor = ifa.ifa_next
        }
    } finally {
        freeifaddrs(head.value)
    }
    result
}
