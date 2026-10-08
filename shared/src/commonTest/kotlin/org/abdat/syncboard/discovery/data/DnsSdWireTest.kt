package org.abdat.syncboard.discovery.data

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import org.abdat.syncboard.discovery.application.MdnsFailure
import org.abdat.syncboard.discovery.domain.ServiceRecord
import org.abdat.syncboard.session.domain.DisplayName
import org.abdat.syncboard.session.domain.SessionName

class DnsSdWireTest {

    @Test
    fun `entries are length-prefixed key and value strings`() {
        val bytes = DnsSdWire.encodeTxt(linkedMapOf("pv" to "1", "pin" to "0"))
        assertContentEquals(byteArrayOf(4) + "pv=1".encodeToByteArray() + byteArrayOf(5) + "pin=0".encodeToByteArray(), bytes)
    }

    @Test
    fun `a full service record survives the byte round trip with utf-8`() {
        val record = ServiceRecord(
            1, "3f2a9c1e-7b4d-4e8a-9c2f-1a2b3c4d5e6f",
            SessionName.parse("الفيزياء · ondes 2B").getOrThrow(), DisplayName.parse("Mme Amel").getOrThrow(), pinRequired = true,
        )
        val decoded = DnsSdWire.decodeTxt(DnsSdWire.encodeTxt(record.encode()))
        assertEquals(record, ServiceRecord.decode(decoded))
    }

    @Test
    fun `an empty record is the single zero byte`() {
        assertContentEquals(byteArrayOf(0), DnsSdWire.encodeTxt(emptyMap()))
        assertEquals(emptyMap(), DnsSdWire.decodeTxt(byteArrayOf(0)))
    }

    @Test
    fun `an entry over 255 bytes is dropped on encode`() {
        val bytes = DnsSdWire.encodeTxt(linkedMapOf("a" to "x".repeat(253), "b" to "x".repeat(254)))
        assertEquals(setOf("a"), DnsSdWire.decodeTxt(bytes).keys)
    }

    @Test
    fun `a length past the end stops decoding without throwing`() {
        val bytes = byteArrayOf(4) + "pv=1".encodeToByteArray() + byteArrayOf(50) + "sid".encodeToByteArray()
        assertEquals(mapOf("pv" to "1"), DnsSdWire.decodeTxt(bytes))
    }

    @Test
    fun `entries without a key are skipped and the first value wins`() {
        val bytes = byteArrayOf(3) + "=xy".encodeToByteArray() + byteArrayOf(4) + "flag".encodeToByteArray() +
            byteArrayOf(4) + "PV=1".encodeToByteArray() + byteArrayOf(4) + "pv=2".encodeToByteArray()
        assertEquals(mapOf("pv" to "1"), DnsSdWire.decodeTxt(bytes))
    }

    @Test
    fun `random bytes never throw`() {
        val random = kotlin.random.Random(7)
        repeat(2_000) {
            DnsSdWire.decodeTxt(random.nextBytes(random.nextInt(0, 600)))
        }
    }

    @Test
    fun `ports swap between host and network order`() {
        assertEquals(0x901F, DnsSdWire.swapPort(8080)) // 8080 = 0x1F90
        assertEquals(8080, DnsSdWire.swapPort(DnsSdWire.swapPort(8080)))
        assertEquals(1, DnsSdWire.swapPort(256))
        assertEquals(65535, DnsSdWire.swapPort(65535))
    }

    @Test
    fun `policy denial maps to a permission failure`() {
        assertEquals(MdnsFailure.PermissionDenied, DnsSdWire.failure(-65570))
        assertEquals(MdnsFailure.PermissionDenied, DnsSdWire.failure(-65555))
        assertEquals(MdnsFailure.Unavailable, DnsSdWire.failure(-65563))
        assertEquals(MdnsFailure.Other, DnsSdWire.failure(-65537))
    }
}
