package org.abdat.syncboard.session.data

import org.abdat.syncboard.kernel.HostAddress
import org.abdat.syncboard.session.application.DeviceRepository
import org.abdat.syncboard.session.application.SettingsStore
import org.abdat.syncboard.session.domain.AddressRanking
import org.abdat.syncboard.session.domain.DisplayName
import org.abdat.syncboard.session.domain.LocalDevice
import org.abdat.syncboard.session.domain.NetworkInterfaceInfo

/**
 * This device on the real LAN: the saved display name, else the platform's device name, and its
 * IPv4 addresses ranked by [AddressRanking], read fresh on every call because Wi-Fi comes and goes.
 * Ports are the default; a running host reports the port it actually bound. The network name
 * (SSID) needs location permission on most platforms, so it stays unknown.
 */
class LanDeviceRepository(
    private val deviceName: String,
    private val settings: SettingsStore,
    private val interfaces: () -> List<NetworkInterfaceInfo> = ::localIpv4Interfaces,
) : DeviceRepository {

    override fun localDevice(): LocalDevice {
        val addresses = AddressRanking.rank(interfaces()).map { HostAddress(it, HostAddress.DEFAULT_PORT) }
        return LocalDevice(
            name = settings.displayName.value ?: DisplayName.fromDevice(deviceName),
            address = addresses.firstOrNull() ?: HostAddress(HostAddress.LOOPBACK, HostAddress.DEFAULT_PORT),
            networkName = null,
            otherAddresses = addresses.drop(1),
        )
    }
}
