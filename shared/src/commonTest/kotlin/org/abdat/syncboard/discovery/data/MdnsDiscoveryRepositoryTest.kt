package org.abdat.syncboard.discovery.data

import org.abdat.syncboard.session.domain.PROTOCOL_VERSION
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.abdat.syncboard.discovery.application.MdnsFailure
import org.abdat.syncboard.discovery.application.ResolvedService
import org.abdat.syncboard.discovery.domain.DiscoveryBlock
import org.abdat.syncboard.discovery.domain.NearbySession
import org.abdat.syncboard.discovery.domain.NearbySessions
import org.abdat.syncboard.discovery.domain.ServiceRecord
import org.abdat.syncboard.kernel.HostAddress
import org.abdat.syncboard.kernel.SessionId
import org.abdat.syncboard.session.data.HostHealth
import org.abdat.syncboard.session.data.HostProbe
import org.abdat.syncboard.session.domain.DisplayName
import org.abdat.syncboard.session.domain.SessionError
import org.abdat.syncboard.session.domain.SessionName

class MdnsDiscoveryRepositoryTest {

    private val platform = FakeMdnsPlatform()

    /** What answers `/health` at each address; anything else is unreachable. */
    private val hosts = mutableMapOf<HostAddress, HostHealth>()
    private val probed = mutableListOf<HostAddress>()
    private val probe = HostProbe { address, _ ->
        probed += address
        hosts[address]?.let { Result.success(it) } ?: Result.failure(SessionError.HostUnreachable(address))
    }

    private fun record(sid: String, name: String = "Physics 2B", pv: Int = 1) =
        ServiceRecord(pv, sid, SessionName.parse(name).getOrThrow(), DisplayName.parse("Ms. Amel").getOrThrow(), pinRequired = false)

    private fun service(sid: String, vararg ips: String, port: Int = 8080, txt: Map<String, String> = record(sid).encode()) =
        ResolvedService(ServiceRecord.instanceName(sid), ips.toList(), port, txt)

    private fun serve(ip: String, sid: String, participants: Int = 3, port: Int = 8080) {
        hosts[HostAddress(ip, port)] = HostHealth(PROTOCOL_VERSION, sid, "Physics 2B", participants)
    }

    private class Harness(val repo: MdnsDiscoveryRepository, val seen: MutableList<NearbySessions>, val job: Job) {
        val latest: NearbySessions get() = seen.last()
        val listed: List<NearbySession> get() = latest.sessions
    }

    private fun TestScope.start(): Harness {
        val repo = MdnsDiscoveryRepository(platform, probe, backgroundScope, now = { testScheduler.currentTime })
        val seen = mutableListOf<NearbySessions>()
        val job = backgroundScope.launch { repo.nearbySessions().collect { seen += it } }
        runCurrent()
        return Harness(repo, seen, job)
    }

    @Test
    fun `a host appears after its health check answers`() = runTest {
        val h = start()
        assertTrue(h.latest.isScanning)
        serve("192.168.1.20", "sid-1", participants = 4)
        platform.found(service("sid-1", "192.168.1.20"))
        runCurrent()
        val session = h.listed.single().session
        assertEquals("Physics 2B", session.name.value)
        assertEquals("Ms. Amel", session.hostName.value)
        assertEquals(HostAddress("192.168.1.20", 8080), session.address)
        assertEquals(3, session.participantCount, "health counts the host; the card counts students")
        assertTrue(h.listed.single().reachable)
    }

    @Test
    fun `a record whose host reports another session id is not listed`() = runTest {
        val h = start()
        serve("192.168.1.20", "someone-else")
        platform.found(service("sid-1", "192.168.1.20"))
        runCurrent()
        assertTrue(h.listed.isEmpty())
    }

    @Test
    fun `a record with no reachable host is never listed and is forgotten`() = runTest {
        val h = start()
        platform.found(service("sid-1", "192.168.1.99"))
        advanceTimeBy(9_000); runCurrent()
        assertTrue(h.listed.isEmpty())
        val probesBefore = probed.size
        advanceTimeBy(5_000); runCurrent()
        assertEquals(probesBefore, probed.size, "a forgotten record is no longer probed")
    }

    @Test
    fun `two interfaces of one host make one card`() = runTest {
        val h = start()
        serve("192.168.1.20", "sid-1")
        platform.found(service("sid-1", "192.168.1.20"))
        platform.found(ResolvedService("SyncBoard-sid1-eth", listOf("10.0.0.20"), 8080, record("sid-1").encode()))
        runCurrent()
        val card = h.listed.single().session
        assertEquals(HostAddress("192.168.1.20", 8080), card.address)
        assertEquals(listOf(HostAddress("10.0.0.20", 8080)), card.otherAddresses)
    }

    @Test
    fun `a silent host is not responding after one failed probe and gone within 10 s`() = runTest {
        val h = start()
        serve("192.168.1.20", "sid-1")
        platform.found(service("sid-1", "192.168.1.20"))
        runCurrent()
        val lastGood = testScheduler.currentTime
        hosts.clear() // the host drops off Wi-Fi without an mDNS goodbye
        advanceTimeBy(3_001); runCurrent()
        assertFalse(h.listed.single().reachable)
        advanceTimeBy(9_900 - (testScheduler.currentTime - lastGood)); runCurrent()
        assertEquals(1, h.listed.size, "still listed at 9.9 s")
        advanceTimeBy(200); runCurrent()
        assertTrue(h.listed.isEmpty(), "removed by 10.1 s")
    }

    @Test
    fun `a host that answers again recovers`() = runTest {
        val h = start()
        serve("192.168.1.20", "sid-1")
        platform.found(service("sid-1", "192.168.1.20"))
        runCurrent()
        val saved = hosts.toMap()
        hosts.clear()
        advanceTimeBy(3_001); runCurrent()
        assertFalse(h.listed.single().reachable)
        hosts.putAll(saved)
        advanceTimeBy(3_000); runCurrent()
        assertTrue(h.listed.single().reachable)
    }

    @Test
    fun `a lost service is removed at once`() = runTest {
        val h = start()
        serve("192.168.1.20", "sid-1")
        platform.found(service("sid-1", "192.168.1.20"))
        runCurrent()
        platform.lost(ServiceRecord.instanceName("sid-1"))
        runCurrent()
        assertTrue(h.listed.isEmpty())
    }

    @Test
    fun `an incompatible host is listed with its version`() = runTest {
        val h = start()
        serve("192.168.1.30", "sid-2")
        platform.found(service("sid-2", "192.168.1.30", txt = record("sid-2", pv = 2).encode()))
        runCurrent()
        assertEquals(NearbySession.Compatibility.NeedsNewerApp, h.listed.single().compatibility(1))
    }

    @Test
    fun `a hostile record is ignored and the others stay`() = runTest {
        val h = start()
        serve("192.168.1.20", "sid-1")
        platform.found(service("sid-1", "192.168.1.20"))
        platform.found(ResolvedService("evil", listOf("192.168.1.66"), 8080, mapOf("pv" to "1", "sid" to "x", "name" to "a\nb", "host" to "h")))
        platform.found(ResolvedService("huge", listOf("192.168.1.67"), 8080, mapOf("host" to "h".repeat(10_000))))
        runCurrent()
        assertEquals(listOf("sid-1"), h.listed.map { it.session.id.value })
        assertFalse(HostAddress("192.168.1.66", 8080) in probed, "an invalid record is never contacted")
    }

    @Test
    fun `ipv6 and garbage host strings are skipped`() = runTest {
        val h = start()
        serve("192.168.1.20", "sid-1")
        platform.found(service("sid-1", "fe80::1", "not an ip", "192.168.1.20"))
        runCurrent()
        assertEquals(HostAddress("192.168.1.20", 8080), h.listed.single().session.address)
    }

    @Test
    fun `a permission denial blocks the list`() = runTest {
        val h = start()
        serve("192.168.1.20", "sid-1")
        platform.found(service("sid-1", "192.168.1.20"))
        runCurrent()
        platform.fail(MdnsFailure.PermissionDenied)
        runCurrent()
        assertEquals(DiscoveryBlock.PermissionDenied, h.latest.blocked)
        assertTrue(h.listed.isEmpty())
        assertFalse(h.latest.isScanning)
    }

    @Test
    fun `browsing stops a while after the last collector leaves`() = runTest {
        val h = start()
        assertEquals(1, platform.activeBrowsers)
        h.job.cancel()
        advanceTimeBy(4_000); runCurrent()
        assertEquals(1, platform.activeBrowsers, "kept across a short gap, like a rotation")
        advanceTimeBy(2_000); runCurrent()
        assertEquals(0, platform.activeBrowsers)
    }

    @Test
    fun `the directory answers with the reachable addresses`() = runTest {
        val h = start()
        serve("192.168.1.20", "sid-1")
        platform.found(service("sid-1", "192.168.1.20", "10.0.0.20"))
        runCurrent()
        assertEquals(
            listOf(HostAddress("192.168.1.20", 8080), HostAddress("10.0.0.20", 8080)),
            h.repo.addresses(SessionId("sid-1")),
        )
    }

    @Test
    fun `the directory browses briefly when nobody is watching`() = runTest {
        val repo = MdnsDiscoveryRepository(platform, probe, backgroundScope, now = { testScheduler.currentTime })
        assertEquals(0, platform.activeBrowsers)
        serve("192.168.1.21", "sid-1")
        val lookup = async { repo.addresses(SessionId("sid-1")) }
        runCurrent()
        assertEquals(1, platform.activeBrowsers)
        platform.found(service("sid-1", "192.168.1.21"))
        runCurrent()
        assertEquals(listOf(HostAddress("192.168.1.21", 8080)), lookup.await())
    }

    @Test
    fun `the directory gives up on an unknown session`() = runTest {
        val repo = MdnsDiscoveryRepository(platform, probe, backgroundScope, now = { testScheduler.currentTime })
        val lookup = async { repo.addresses(SessionId("nope")) }
        advanceTimeBy(3_100); runCurrent()
        assertEquals(emptyList(), lookup.await())
    }
}
