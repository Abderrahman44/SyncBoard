package org.abdat.syncboard.session.data

import org.abdat.syncboard.kernel.HostAddress
import org.abdat.syncboard.session.application.DeviceRepository
import org.abdat.syncboard.session.application.SettingsStore
import org.abdat.syncboard.session.domain.DisplayName
import org.abdat.syncboard.session.domain.LocalDevice

/** The local device on the fake LAN. Its name is the saved display name, else the platform's device name. */
class FakeDeviceRepository(
    private val deviceName: String,
    private val settings: SettingsStore = InMemorySettingsStore(),
) : DeviceRepository {
    override fun localDevice() = LocalDevice(
        name = settings.displayName.value ?: DisplayName.fromDevice(deviceName),
        address = HostAddress("192.168.1.24", HostAddress.DEFAULT_PORT),
        networkName = FakeLan.NETWORK_NAME,
    )
}
