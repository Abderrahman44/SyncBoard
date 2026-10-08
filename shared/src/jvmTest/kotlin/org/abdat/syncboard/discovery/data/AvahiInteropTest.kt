package org.abdat.syncboard.discovery.data

import java.io.File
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
 * Spike S2, desktop slice: JmDNS against Avahi, an independent mDNS stack, in both directions.
 * Runs only where `avahi-publish` and `avahi-browse` exist and the Avahi daemon answers.
 */
class AvahiInteropTest {

    private val lan = AddressRanking.lanOnly(localIpv4Interfaces()).take(1)
    private val avahi = listOf("/usr/bin/avahi-publish", "/usr/bin/avahi-browse").all { File(it).canExecute() }

    private val record = ServiceRecord(
        1, "avahi-" + System.nanoTime().toString(16),
        SessionName.parse("Physique 2B · ondes").getOrThrow(), DisplayName.parse("Mme Amel").getOrThrow(), pinRequired = false,
    )

    private fun skip(): Boolean {
        if (lan.isEmpty() || !avahi) println("AvahiInteropTest skipped: needs a LAN interface and Avahi")
        return lan.isEmpty() || !avahi
    }

    @Test
    fun `jmdns finds a session that avahi advertises`() {
        if (skip()) return
        val instance = "SyncBoard-avahi-" + record.sessionId.takeLast(6)
        val txt = record.encode().map { (k, v) -> "$k=$v" }
        val publisher = ProcessBuilder(listOf("avahi-publish", "-s", instance, ServiceRecord.SERVICE_TYPE, "48124") + txt)
            .redirectErrorStream(true).start()
        val events = LinkedBlockingQueue<ResolvedService>()
        val browse = JmdnsMdnsPlatform(addresses = { lan }).browse(ServiceRecord.SERVICE_TYPE, object : MdnsBrowseListener {
            override fun onFound(service: ResolvedService) { if (service.instance == instance) events += service }
            override fun onLost(instance: String) = Unit
            override fun onFailure(failure: MdnsFailure) = Unit
        })
        try {
            val found = events.poll(20, TimeUnit.SECONDS)
            assertNotNull(found, "JmDNS sees the Avahi service within 20 s")
            assertEquals(48124, found.port)
            assertEquals(record, ServiceRecord.decode(found.txt), "TXT intact: ${found.txt}")
        } finally {
            browse.cancel()
            publisher.destroy()
        }
    }

    @Test
    fun `avahi finds a session that jmdns advertises`() {
        if (skip()) return
        val instance = ServiceRecord.instanceName(record.sessionId) + "-" + record.sessionId.takeLast(6)
        val registered = LinkedBlockingQueue<Any>()
        val ad = JmdnsMdnsPlatform(addresses = { lan }).register(
            MdnsService(ServiceRecord.SERVICE_TYPE, instance, 48125, record.encode()),
            object : MdnsRegistrationListener {
                override fun onRegistered() { registered += "ok" }
                override fun onFailure(failure: MdnsFailure) { registered += failure }
            },
        )
        try {
            assertEquals("ok", registered.poll(15, TimeUnit.SECONDS))
            // -r resolve, -p parsable, -t terminate after the cache dump; retry while the announcement spreads.
            var line: String? = null
            repeat(10) {
                if (line != null) return@repeat
                val out = ProcessBuilder("avahi-browse", "-rpt", ServiceRecord.SERVICE_TYPE).redirectErrorStream(true).start()
                out.waitFor(10, TimeUnit.SECONDS)
                line = out.inputStream.bufferedReader().readLines().firstOrNull { it.startsWith("=") && instance in it && ";IPv4;" in it }
                if (line == null) Thread.sleep(1_000)
            }
            assertNotNull(line, "Avahi resolves the JmDNS service")
            val fields = line!!.split(';')
            // =;iface;IPv4;name;type;domain;host;address;port;"txt" "txt"
            assertEquals("48125", fields[8])
            assertEquals(lan.single(), fields[7])
            val txt = Regex("\"([^\"]*)\"").findAll(fields.drop(9).joinToString(";")).map { it.groupValues[1] }
                .associate { it.substringBefore('=') to it.substringAfter('=') }
            assertTrue(txt["sid"] == record.sessionId && txt["pv"] == "1", "Avahi reads the TXT record: $txt")
        } finally {
            ad.cancel()
        }
    }
}
