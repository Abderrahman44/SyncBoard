package org.abdat.syncboard.data.fake

import org.abdat.syncboard.domain.model.HostAddress
import org.abdat.syncboard.domain.model.LocalDevice
import org.abdat.syncboard.domain.repository.DeviceRepository

class FakeDeviceRepository(private val deviceName: String) : DeviceRepository {
    override fun localDevice() = LocalDevice(
        name = deviceName,
        address = HostAddress("192.168.1.24", HostAddress.DEFAULT_PORT),
        networkName = FakeLan.NETWORK_NAME,
    )
}
