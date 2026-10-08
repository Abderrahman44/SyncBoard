package org.abdat.syncboard.discovery.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.abdat.syncboard.discovery.application.MdnsBrowseListener
import org.abdat.syncboard.discovery.application.MdnsFailure
import org.abdat.syncboard.discovery.application.MdnsHandle
import org.abdat.syncboard.discovery.application.MdnsPlatform
import org.abdat.syncboard.discovery.application.MdnsRegistrationListener
import org.abdat.syncboard.discovery.application.MdnsService
import org.abdat.syncboard.discovery.domain.ServiceRecord
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.HostAddress
import org.abdat.syncboard.kernel.SessionId
import org.abdat.syncboard.session.domain.DisplayName
import org.abdat.syncboard.session.domain.Session
import org.abdat.syncboard.session.domain.SessionName

class MdnsSessionAdvertiserTest {

    private val session = Session(
        id = SessionId("3f2a9c1e-7b4d-4e8a-9c2f-1a2b3c4d5e6f"),
        name = SessionName.parse("Physics 2B").getOrThrow(),
        hostName = DisplayName.parse("Ms. Amel").getOrThrow(),
        participantCount = 0,
        address = HostAddress("192.168.1.20", 49152),
        boardId = BoardId("b1"),
    )

    @Test
    fun `the session is advertised on its bound port with the full record`() {
        val platform = FakeMdnsPlatform()
        MdnsSessionAdvertiser(platform).advertise(session, pinRequired = false)
        val service = platform.active.single().service
        assertEquals("_syncboard._tcp", service.type)
        assertEquals("SyncBoard-3f2a9c1e", service.instance)
        assertEquals(49152, service.port)
        val record = ServiceRecord.decode(service.txt)!!
        assertEquals(session.id.value, record.sessionId)
        assertEquals("Physics 2B", record.name.value)
        assertEquals("Ms. Amel", record.host.value)
        assertEquals(false, record.pinRequired)
    }

    @Test
    fun `stopping cancels the registration and is idempotent`() {
        val platform = FakeMdnsPlatform()
        val ad = MdnsSessionAdvertiser(platform).advertise(session, pinRequired = true)
        assertEquals("1", platform.active.single().service.txt["pin"])
        ad.stop()
        ad.stop()
        assertTrue(platform.active.isEmpty())
    }

    @Test
    fun `a refused registration is logged and never thrown`() {
        val logs = mutableListOf<String>()
        MdnsSessionAdvertiser(FakeMdnsPlatform(refuseRegistration = MdnsFailure.PermissionDenied), logs::add).advertise(session, false).stop()
        assertEquals(listOf("MdnsRegisterFailed(PermissionDenied)"), logs)
    }

    @Test
    fun `a platform that throws does not stop hosting`() {
        val throwing = object : MdnsPlatform {
            override fun register(service: MdnsService, listener: MdnsRegistrationListener): MdnsHandle = error("boom")
            override fun browse(type: String, listener: MdnsBrowseListener): MdnsHandle = error("boom")
        }
        val logs = mutableListOf<String>()
        MdnsSessionAdvertiser(throwing, logs::add).advertise(session, false).stop()
        assertEquals(listOf("MdnsRegisterFailed(IllegalStateException)"), logs)
    }
}
