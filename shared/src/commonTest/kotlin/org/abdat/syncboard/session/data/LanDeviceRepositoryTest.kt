package org.abdat.syncboard.session.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import org.abdat.syncboard.kernel.HostAddress
import org.abdat.syncboard.session.domain.DisplayName
import org.abdat.syncboard.session.domain.NetworkInterfaceInfo

class LanDeviceRepositoryTest {

    @Test
    fun `the best LAN address comes first and the others follow`() {
        val repo = LanDeviceRepository("Pixel 9", InMemorySettingsStore()) {
            listOf(NetworkInterfaceInfo("docker0", "172.17.0.1"), NetworkInterfaceInfo("wlan0", "192.168.1.20"))
        }
        val device = repo.localDevice()
        assertEquals(HostAddress("192.168.1.20", 8080), device.address)
        assertEquals(listOf(HostAddress("172.17.0.1", 8080)), device.otherAddresses)
        assertTrue(device.isOnNetwork)
        assertEquals("Pixel 9", device.name.value)
    }

    @Test
    fun `no network falls back to loopback and says so`() {
        val device = LanDeviceRepository("Laptop", InMemorySettingsStore()) { emptyList() }.localDevice()
        assertEquals(HostAddress("127.0.0.1", 8080), device.address)
        assertFalse(device.isOnNetwork)
    }

    @Test
    fun `the saved display name wins`() = runTest {
        val settings = InMemorySettingsStore()
        settings.setDisplayName(DisplayName.parse("Ms. Benali").getOrThrow())
        assertEquals("Ms. Benali", LanDeviceRepository("Laptop", settings) { emptyList() }.localDevice().name.value)
    }
}
