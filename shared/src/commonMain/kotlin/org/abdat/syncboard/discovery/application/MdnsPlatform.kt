package org.abdat.syncboard.discovery.application

/**
 * The platform's mDNS / DNS-SD, reduced to register, browse and cancel (design D1). Everything
 * else (validation, liveness, merging) lives in common code. Listener-based, with no Flow and no
 * suspend, so every platform can implement it with its native callbacks. Listeners may be called
 * on any thread.
 */
interface MdnsPlatform {
    /** Advertises [service] until the returned handle is cancelled. */
    fun register(service: MdnsService, listener: MdnsRegistrationListener): MdnsHandle

    /** Browses for [type] and reports resolved services until the returned handle is cancelled. */
    fun browse(type: String, listener: MdnsBrowseListener): MdnsHandle
}

/** A service to advertise; [port] is the port the server actually bound. */
data class MdnsService(val type: String, val instance: String, val port: Int, val txt: Map<String, String>)

/** A resolved service; [hosts] are IP literals, in the order the platform reported them. Untrusted. */
data class ResolvedService(val instance: String, val hosts: List<String>, val port: Int, val txt: Map<String, String>)

interface MdnsBrowseListener {
    /** Found or updated (new addresses or TXT); the same [ResolvedService.instance] may be reported again. */
    fun onFound(service: ResolvedService)
    fun onLost(instance: String)
    fun onFailure(failure: MdnsFailure)
}

interface MdnsRegistrationListener {
    fun onRegistered()
    fun onFailure(failure: MdnsFailure)
}

enum class MdnsFailure { PermissionDenied, Unavailable, Other }

fun interface MdnsHandle {
    /** Stops the registration or browse; safe to call more than once. */
    fun cancel()
}

/** Platforms with no mDNS (previews, tests): never finds anything, and advertising is a no-op. */
object SilentMdnsPlatform : MdnsPlatform {
    override fun register(service: MdnsService, listener: MdnsRegistrationListener) = MdnsHandle {}
    override fun browse(type: String, listener: MdnsBrowseListener) = MdnsHandle {}
}
