package org.abdat.syncboard.discovery.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HostAddressTest {

    @Test
    fun `parses ipv4 and port`() {
        assertEquals(HostAddress("192.168.1.24", 8080), HostAddress.parse("192.168.1.24:8080"))
    }

    @Test
    fun `trims surrounding spaces`() {
        assertEquals(HostAddress("10.0.0.1", 9000), HostAddress.parse("  10.0.0.1:9000 "))
    }

    @Test
    fun `formats as host colon port`() {
        assertEquals("192.168.1.24:8080", HostAddress("192.168.1.24", 8080).toString())
    }

    @Test
    fun `rejects malformed input`() {
        listOf(
            "192.168.1.24",
            "192.168.1.",
            "192.168.1.256:8080",
            "192.168.1.24:0",
            "192.168.1.24:70000",
            "teacher-laptop:8080",
            "192.168.1.24:80:80",
            "",
        ).forEach { assertNull(HostAddress.parse(it), "should reject \"$it\"") }
    }
}
