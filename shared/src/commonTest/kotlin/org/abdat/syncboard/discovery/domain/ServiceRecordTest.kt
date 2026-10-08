package org.abdat.syncboard.discovery.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import org.abdat.syncboard.session.domain.DisplayName
import org.abdat.syncboard.session.domain.SessionName

class ServiceRecordTest {

    private val sid = "3f2a9c1e-7b4d-4e8a-9c2f-1a2b3c4d5e6f"

    private val record = ServiceRecord(
        protocolVersion = 1,
        sessionId = sid,
        name = SessionName.parse("Physique 2B · ondes").getOrThrow(),
        host = DisplayName.parse("Mme Amel").getOrThrow(),
        pinRequired = false,
    )

    private fun txt(vararg overrides: Pair<String, String?>): Map<String, String> {
        val map = record.encode().toMutableMap()
        overrides.forEach { (k, v) -> if (v == null) map.remove(k) else map[k] = v }
        return map
    }

    @Test
    fun `a record survives a round trip`() {
        assertEquals(record, ServiceRecord.decode(record.encode()))
        assertEquals(record.copy(pinRequired = true), ServiceRecord.decode(record.copy(pinRequired = true).encode()))
    }

    @Test
    fun `the record has exactly the five keys and never a pin value`() {
        assertEquals(setOf("pv", "sid", "name", "host", "pin"), record.encode().keys)
        assertEquals("0", record.encode()["pin"])
    }

    @Test
    fun `a missing session id is rejected`() = assertNull(ServiceRecord.decode(txt("sid" to null)))

    @Test
    fun `a missing name or host is rejected`() {
        assertNull(ServiceRecord.decode(txt("name" to null)))
        assertNull(ServiceRecord.decode(txt("host" to null)))
    }

    @Test
    fun `a non-integer version is rejected`() {
        assertNull(ServiceRecord.decode(txt("pv" to "one")))
        assertNull(ServiceRecord.decode(txt("pv" to "-1")))
        assertNull(ServiceRecord.decode(txt("pv" to "")))
        assertNull(ServiceRecord.decode(txt("pv" to "99999999999999999999")))
    }

    @Test
    fun `a line break in the name is rejected`() = assertNull(ServiceRecord.decode(txt("name" to "Physics\n2B")))

    @Test
    fun `a bidi override in the host is rejected`() = assertNull(ServiceRecord.decode(txt("host" to "Amel‮evil")))

    @Test
    fun `a session id with spaces or over 64 characters is rejected`() {
        assertNull(ServiceRecord.decode(txt("sid" to "has space")))
        assertNull(ServiceRecord.decode(txt("sid" to "a".repeat(65))))
        assertNotNull(ServiceRecord.decode(txt("sid" to "a".repeat(64))))
    }

    @Test
    fun `an unknown pin flag is rejected and a missing one means no pin`() {
        assertNull(ServiceRecord.decode(txt("pin" to "yes")))
        assertEquals(false, ServiceRecord.decode(txt("pin" to null))?.pinRequired)
    }

    @Test
    fun `entries are capped at 255 bytes`() {
        // "x=" plus 253 bytes is exactly 255; one more byte is over.
        assertNotNull(ServiceRecord.decode(txt("x" to "a".repeat(253))))
        assertNull(ServiceRecord.decode(txt("x" to "a".repeat(254))))
    }

    @Test
    fun `an extreme value is rejected without throwing`() {
        assertNull(ServiceRecord.decode(txt("host" to "h".repeat(10_000))))
    }

    @Test
    fun `unknown keys are ignored`() = assertEquals(record, ServiceRecord.decode(txt("n" to "12", "future" to "1")))

    @Test
    fun `the instance name is ascii and short`() {
        assertEquals("SyncBoard-3f2a9c1e", ServiceRecord.instanceName(sid))
        assertEquals("SyncBoard-session", ServiceRecord.instanceName("zzzz"))
    }
}
