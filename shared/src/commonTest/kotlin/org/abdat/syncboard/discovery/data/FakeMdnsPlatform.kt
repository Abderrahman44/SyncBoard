package org.abdat.syncboard.discovery.data

import org.abdat.syncboard.discovery.application.MdnsBrowseListener
import org.abdat.syncboard.discovery.application.MdnsFailure
import org.abdat.syncboard.discovery.application.MdnsHandle
import org.abdat.syncboard.discovery.application.MdnsPlatform
import org.abdat.syncboard.discovery.application.MdnsRegistrationListener
import org.abdat.syncboard.discovery.application.MdnsService
import org.abdat.syncboard.discovery.application.ResolvedService

/** Records registrations and lets tests play the network's part in browsing. */
class FakeMdnsPlatform(private val refuseRegistration: MdnsFailure? = null) : MdnsPlatform {

    class Registration(val service: MdnsService) {
        var cancelled = false
            internal set
    }

    val registrations = mutableListOf<Registration>()
    val active: List<Registration> get() = registrations.filterNot { it.cancelled }

    private val browsers = mutableListOf<Pair<String, MdnsBrowseListener>>()
    var browseCount = 0
        private set
    val activeBrowsers: Int get() = browsers.size

    override fun register(service: MdnsService, listener: MdnsRegistrationListener): MdnsHandle {
        val registration = Registration(service)
        registrations += registration
        if (refuseRegistration != null) listener.onFailure(refuseRegistration) else listener.onRegistered()
        return MdnsHandle { registration.cancelled = true }
    }

    override fun browse(type: String, listener: MdnsBrowseListener): MdnsHandle {
        val entry = type to listener
        browsers += entry
        browseCount++
        return MdnsHandle { browsers.remove(entry) }
    }

    fun found(service: ResolvedService) = browsers.toList().forEach { it.second.onFound(service) }

    fun lost(instance: String) = browsers.toList().forEach { it.second.onLost(instance) }

    fun fail(failure: MdnsFailure) = browsers.toList().forEach { it.second.onFailure(failure) }
}
