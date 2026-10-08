package org.abdat.syncboard.discovery.data

import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.abdat.syncboard.discovery.application.MdnsBrowseListener
import org.abdat.syncboard.discovery.application.MdnsFailure
import org.abdat.syncboard.discovery.application.MdnsRegistrationListener
import org.abdat.syncboard.discovery.application.MdnsService
import org.abdat.syncboard.discovery.application.ResolvedService
import org.abdat.syncboard.discovery.domain.ServiceRecord
import org.abdat.syncboard.session.data.localIpv4Interfaces
import org.abdat.syncboard.session.domain.AddressRanking
import org.abdat.syncboard.session.domain.DisplayName
import org.abdat.syncboard.session.domain.SessionName

/**
 * Real multicast on this machine's LAN interface (task 5.2): one JmDNS platform advertises, another
 * browses. Skipped, with a message, on a machine with no LAN address (a CI container, for example).
 */
class JmdnsMdnsPlatformTest {

    private val lan = AddressRanking.lanOnly(localIpv4Interfaces()).take(1)

    @Test
    fun `a registered service is found with its txt and lost after cancel`() {
        if (lan.isEmpty()) {
            println("JmdnsMdnsPlatformTest skipped: no LAN interface on this machine")
            return
        }
        val sid = "jmdns-test-" + System.nanoTime().toString(16)
        val record = ServiceRecord(
            1, sid, SessionName.parse("Physique 2B · ondes").getOrThrow(), DisplayName.parse("Mme Amel").getOrThrow(), pinRequired = false,
        )
        val instance = ServiceRecord.instanceName(sid) + "-" + sid.takeLast(6)
        val events = LinkedBlockingQueue<Any>()

        val browser = JmdnsMdnsPlatform(addresses = { lan }).browse(ServiceRecord.SERVICE_TYPE, object : MdnsBrowseListener {
            override fun onFound(service: ResolvedService) { if (service.instance == instance) events += service }
            override fun onLost(instance: String) { if (instance == this@JmdnsMdnsPlatformTest.let { instance }) events += "lost:$instance" }
            override fun onFailure(failure: MdnsFailure) { events += failure }
        })
        val registered = LinkedBlockingQueue<Any>()
        val ad = JmdnsMdnsPlatform(addresses = { lan }).register(
            MdnsService(ServiceRecord.SERVICE_TYPE, instance, 48_123, record.encode()),
            object : MdnsRegistrationListener {
                override fun onRegistered() { registered += "ok" }
                override fun onFailure(failure: MdnsFailure) { registered += failure }
            },
        )
        try {
            assertEquals("ok", registered.poll(15, TimeUnit.SECONDS), "registration")
            val found = generateSequence { events.poll(15, TimeUnit.SECONDS) }.firstOrNull { it is ResolvedService || it is MdnsFailure }
            assertNotNull(found, "the browser finds the service within 15 s")
            found as ResolvedService
            assertEquals(48_123, found.port)
            assertTrue(lan.single() in found.hosts, "resolved to ${found.hosts}")
            assertEquals(record, ServiceRecord.decode(found.txt), "TXT with UTF-8 arrives intact: ${found.txt}")

            ad.cancel()
            val lost = generateSequence { events.poll(15, TimeUnit.SECONDS) }.firstOrNull { it == "lost:$instance" }
            assertNotNull(lost, "the goodbye reaches the browser")
        } finally {
            ad.cancel()
            browser.cancel()
        }
    }
}
