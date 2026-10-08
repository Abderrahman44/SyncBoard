package org.abdat.syncboard.discovery.data

import java.net.InetAddress
import javax.jmdns.JmDNS
import javax.jmdns.ServiceEvent
import javax.jmdns.ServiceInfo
import javax.jmdns.ServiceListener
import kotlin.concurrent.thread
import org.abdat.syncboard.discovery.application.MdnsBrowseListener
import org.abdat.syncboard.discovery.application.MdnsFailure
import org.abdat.syncboard.discovery.application.MdnsHandle
import org.abdat.syncboard.discovery.application.MdnsPlatform
import org.abdat.syncboard.discovery.application.MdnsRegistrationListener
import org.abdat.syncboard.discovery.application.MdnsService
import org.abdat.syncboard.discovery.application.ResolvedService
import org.abdat.syncboard.session.data.localIpv4Interfaces
import org.abdat.syncboard.session.domain.AddressRanking

/**
 * mDNS on the desktop with JmDNS (design D2): one JmDNS instance per LAN interface, because a
 * JmDNS instance binds to one address and laptops often have Wi-Fi plus Ethernet plus Docker.
 * Virtual interfaces are skipped entirely ([AddressRanking.lanOnly]). JmDNS calls block (creating
 * an instance, probing a name, sending goodbyes), so they run on daemon threads; [MdnsHandle.cancel]
 * returns at once.
 */
class JmdnsMdnsPlatform(
    /** The IPv4 addresses to bind, best first. */
    private val addresses: () -> List<String> = { AddressRanking.lanOnly(localIpv4Interfaces()) },
    private val resolveTimeoutMillis: Long = 3_000,
) : MdnsPlatform {

    override fun register(service: MdnsService, listener: MdnsRegistrationListener): MdnsHandle {
        val group = Group()
        thread(isDaemon = true, name = "mdns-register") {
            val bound = group.open(addresses())
            if (bound.isEmpty()) {
                listener.onFailure(MdnsFailure.Unavailable)
                return@thread
            }
            var registered = 0
            bound.forEach { jmdns ->
                try {
                    jmdns.registerService(ServiceInfo.create(qualified(service.type), service.instance, service.port, 0, 0, service.txt))
                    registered++
                } catch (_: Exception) {
                    // That interface may have gone away; the others still advertise.
                }
            }
            if (registered > 0) listener.onRegistered() else listener.onFailure(MdnsFailure.Other)
        }
        return MdnsHandle { group.close(unregister = true) }
    }

    override fun browse(type: String, listener: MdnsBrowseListener): MdnsHandle {
        val group = Group()
        // The same service is usually seen on every interface: report it lost only when no interface sees it.
        val seenOn = HashMap<String, MutableSet<JmDNS>>()
        thread(isDaemon = true, name = "mdns-browse") {
            val bound = group.open(addresses())
            if (bound.isEmpty()) {
                listener.onFailure(MdnsFailure.Unavailable)
                return@thread
            }
            bound.forEach { jmdns ->
                jmdns.addServiceListener(qualified(type), object : ServiceListener {
                    override fun serviceAdded(event: ServiceEvent) {
                        // Ask for SRV, TXT and A records; the answer comes back as serviceResolved.
                        jmdns.requestServiceInfo(event.type, event.name, resolveTimeoutMillis)
                    }

                    override fun serviceRemoved(event: ServiceEvent) {
                        val gone = synchronized(seenOn) {
                            val on = seenOn[event.name] ?: return
                            on.remove(jmdns)
                            on.isEmpty().also { if (it) seenOn.remove(event.name) }
                        }
                        if (gone && !group.closed) listener.onLost(event.name)
                    }

                    override fun serviceResolved(event: ServiceEvent) {
                        val info = event.info ?: return
                        val text = txt(info)
                        if (text.isNotEmpty()) {
                            report(info, text)
                            return
                        }
                        // JmDNS may resolve on SRV and A before the TXT record has arrived: ask for the full info.
                        thread(isDaemon = true, name = "mdns-txt") {
                            val full = try {
                                jmdns.getServiceInfo(event.type, event.name, resolveTimeoutMillis)
                            } catch (_: Exception) {
                                null
                            } ?: return@thread
                            report(full, txt(full))
                        }
                    }

                    private fun report(info: ServiceInfo, text: Map<String, String>) {
                        val hosts = info.inet4Addresses.mapNotNull { it.hostAddress }
                        if (hosts.isEmpty() || info.port !in 1..65_535 || text.isEmpty()) return
                        synchronized(seenOn) { seenOn.getOrPut(info.name) { HashSet() } += jmdns }
                        if (!group.closed) listener.onFound(ResolvedService(info.name, hosts, info.port, text))
                    }
                })
            }
        }
        return MdnsHandle { group.close(unregister = false) }
    }

    /** The JmDNS instances of one registration or browse; closing may race with opening. */
    private class Group {
        private val instances = mutableListOf<JmDNS>()
        @Volatile var closed = false
            private set

        fun open(addresses: List<String>): List<JmDNS> {
            val opened = addresses.mapNotNull { ip ->
                try {
                    JmDNS.create(InetAddress.getByName(ip), "syncboard-" + ip.replace('.', '-'))
                } catch (_: Exception) {
                    null
                }
            }
            synchronized(this) {
                if (!closed) {
                    instances += opened
                    return opened
                }
            }
            opened.forEach(::closeQuietly)
            return emptyList()
        }

        fun close(unregister: Boolean) {
            val toClose = synchronized(this) {
                if (closed) return
                closed = true
                instances.toList().also { instances.clear() }
            }
            if (toClose.isEmpty()) return
            thread(isDaemon = true, name = "mdns-close") {
                toClose.forEach { jmdns ->
                    if (unregister) {
                        try {
                            jmdns.unregisterAllServices()
                        } catch (_: Exception) {
                        }
                    }
                    closeQuietly(jmdns)
                }
            }
        }

        private fun closeQuietly(jmdns: JmDNS) = try {
            jmdns.close()
        } catch (_: Exception) {
        }
    }

    private companion object {
        fun qualified(type: String) = "$type.local."

        /** Values are read as bytes and decoded as UTF-8 here, not by JmDNS's own string reader. */
        fun txt(info: ServiceInfo): Map<String, String> = buildMap {
            for (name in info.propertyNames.asSequence()) {
                val bytes = info.getPropertyBytes(name) ?: continue
                put(name.lowercase(), bytes.decodeToString())
            }
        }
    }
}
