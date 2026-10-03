package org.abdat.syncboard.session.data

import org.abdat.syncboard.kernel.HostAddress
import org.abdat.syncboard.session.application.DeviceRepository
import org.abdat.syncboard.session.domain.DisplayName
import org.abdat.syncboard.session.domain.LocalDevice

class FakeDeviceRepository(private val deviceName: String) : DeviceRepository {
    override fun localDevice() = LocalDevice(
        name = DisplayName.fromDevice(deviceName),
        address = HostAddress("192.168.1.24", HostAddress.DEFAULT_PORT),
        networkName = FakeLan.NETWORK_NAME,
    )
}
