@file:OptIn(ExperimentalForeignApi::class)

package org.abdat.syncboard.discovery.data

import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.StableRef
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.asStableRef
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.pointed
import kotlinx.cinterop.ptr
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.staticCFunction
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import org.abdat.syncboard.discovery.application.MdnsBrowseListener
import org.abdat.syncboard.discovery.application.MdnsFailure
import org.abdat.syncboard.discovery.application.MdnsHandle
import org.abdat.syncboard.discovery.application.MdnsPlatform
import org.abdat.syncboard.discovery.application.MdnsRegistrationListener
import org.abdat.syncboard.discovery.application.MdnsService
import org.abdat.syncboard.discovery.application.ResolvedService
import platform.darwin.DNSServiceBrowse
import platform.darwin.DNSServiceErrorType
import platform.darwin.DNSServiceFlags
import platform.darwin.DNSServiceGetAddrInfo
import platform.darwin.DNSServiceRef
import platform.darwin.DNSServiceRefDeallocate
import platform.darwin.DNSServiceRefVar
import platform.darwin.DNSServiceRegister
import platform.darwin.DNSServiceResolve
import platform.darwin.DNSServiceSetDispatchQueue
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import platform.darwin.inet_ntop
import platform.darwin.kDNSServiceErr_NoError
import platform.darwin.kDNSServiceFlagsAdd
import platform.darwin.kDNSServiceFlagsMoreComing
import platform.darwin.kDNSServiceProtocol_IPv4
import platform.posix.AF_INET
import platform.posix.INET_ADDRSTRLEN
import platform.posix.sockaddr
import platform.posix.sockaddr_in

/**
 * mDNS on iOS over Apple's dns_sd C API (design D2), written in Kotlin so that it is type-checked
 * by `compileKotlinIosArm64` on any machine. `DNSServiceRegister` advertises the port Ktor already
 * owns (Network.framework can only advertise its own listener). Browsing is `DNSServiceBrowse`,
 * then `DNSServiceResolve` (host name, port, TXT), then `DNSServiceGetAddrInfo` (IPv4 addresses).
 *
 * Every dns_sd call, and every deallocation, runs on the main queue: refs are attached to it with
 * `DNSServiceSetDispatchQueue`, and Apple requires `DNSServiceRefDeallocate` on that same queue.
 * Callbacks reach Kotlin through [StableRef]s passed as the C context and disposed on cancel.
 * Denied Local Network access arrives as `kDNSServiceErr_PolicyDenied` ([DnsSdWire.failure]).
 */
class DnsSdMdnsPlatform : MdnsPlatform {

    override fun register(service: MdnsService, listener: MdnsRegistrationListener): MdnsHandle {
        val op = RegisterOp(listener)
        onMain {
            if (op.cancelled) return@onMain
            val txt = DnsSdWire.encodeTxt(service.txt)
            val port = DnsSdWire.swapPort(service.port).toUShort()
            val ref = memScoped {
                val out = alloc<DNSServiceRefVar>()
                val err = txt.usePinned { pinned ->
                    DNSServiceRegister(
                        out.ptr, 0u, 0u, service.instance, service.type, null, null, port,
                        txt.size.convert(), pinned.addressOf(0), staticCFunction(::onRegisterReply), op.context,
                    )
                }
                if (err != kDNSServiceErr_NoError) {
                    listener.onFailure(DnsSdWire.failure(err))
                    null
                } else {
                    out.value
                }
            }
            if (ref != null) op.attach(ref)
        }
        return MdnsHandle { onMain(op::cancel) }
    }

    override fun browse(type: String, listener: MdnsBrowseListener): MdnsHandle {
        val browse = BrowseOp(listener)
        onMain {
            if (browse.cancelled) return@onMain
            val ref = memScoped {
                val out = alloc<DNSServiceRefVar>()
                val err = DNSServiceBrowse(out.ptr, 0u, 0u, type, null, staticCFunction(::onBrowseReply), browse.context)
                if (err != kDNSServiceErr_NoError) {
                    listener.onFailure(DnsSdWire.failure(err))
                    null
                } else {
                    out.value
                }
            }
            if (ref != null) browse.attach(ref)
        }
        return MdnsHandle { onMain(browse::cancel) }
    }
}

/** One dns_sd operation: its ref, attached to the main queue, and the [StableRef] that is its C context. Main queue only. */
private abstract class DnsSdOp {
    private val self: StableRef<DnsSdOp> = StableRef.create(this)
    val context: COpaquePointer get() = self.asCPointer()
    private var ref: DNSServiceRef? = null
    var cancelled = false
        private set

    fun attach(ref: DNSServiceRef) {
        this.ref = ref
        if (DNSServiceSetDispatchQueue(ref, dispatch_get_main_queue()) != kDNSServiceErr_NoError) {
            fail(MdnsFailure.Other)
            cancel()
        }
    }

    open fun cancel() {
        if (cancelled) return
        cancelled = true
        ref?.let(::DNSServiceRefDeallocate)
        ref = null
        self.dispose()
    }

    abstract fun fail(failure: MdnsFailure)
}

private class RegisterOp(val listener: MdnsRegistrationListener) : DnsSdOp() {
    override fun fail(failure: MdnsFailure) = listener.onFailure(failure)
}

private class BrowseOp(val listener: MdnsBrowseListener) : DnsSdOp() {
    /** Resolves in flight, by instance name; a service reported again restarts its resolve. */
    val resolves = HashMap<String, ResolveOp>()

    override fun fail(failure: MdnsFailure) = listener.onFailure(failure)

    fun added(instance: String, regtype: String, domain: String, interfaceIndex: UInt) {
        resolves.remove(instance)?.cancel()
        val op = ResolveOp(this, instance)
        resolves[instance] = op
        val ref = memScoped {
            val out = alloc<DNSServiceRefVar>()
            val err = DNSServiceResolve(out.ptr, 0u, interfaceIndex, instance, regtype, domain, staticCFunction(::onResolveReply), op.context)
            if (err != kDNSServiceErr_NoError) null else out.value
        }
        if (ref == null) {
            resolves.remove(instance)
            op.cancel()
        } else {
            op.attach(ref)
        }
    }

    fun removed(instance: String) {
        resolves.remove(instance)?.cancel()
        listener.onLost(instance)
    }

    override fun cancel() {
        resolves.values.toList().forEach { it.cancel() }
        resolves.clear()
        super.cancel()
    }
}

/** Resolve, then look up IPv4 addresses for the host name; reports one [ResolvedService]. */
private class ResolveOp(val browse: BrowseOp, val instance: String) : DnsSdOp() {
    var port = 0
    var txt: Map<String, String> = emptyMap()
    val addresses = mutableListOf<String>()
    private var lookup: AddrInfoOp? = null

    override fun fail(failure: MdnsFailure) = Unit // a failed resolve only means this service is not listed

    fun resolved(hostTarget: String, port: Int, txt: Map<String, String>) {
        this.port = port
        this.txt = txt
        lookup?.cancel()
        val op = AddrInfoOp(this)
        lookup = op
        val ref = memScoped {
            val out = alloc<DNSServiceRefVar>()
            val err = DNSServiceGetAddrInfo(out.ptr, 0u, 0u, kDNSServiceProtocol_IPv4, hostTarget, staticCFunction(::onAddrInfoReply), op.context)
            if (err != kDNSServiceErr_NoError) null else out.value
        }
        if (ref == null) op.cancel() else op.attach(ref)
    }

    fun report() {
        if (addresses.isEmpty()) return
        browse.listener.onFound(ResolvedService(instance, addresses.toList(), port, txt))
        if (browse.resolves[instance] === this) browse.resolves.remove(instance)
        cancel()
    }

    override fun cancel() {
        lookup?.cancel()
        lookup = null
        super.cancel()
    }
}

private class AddrInfoOp(val resolve: ResolveOp) : DnsSdOp() {
    override fun fail(failure: MdnsFailure) = Unit
}

private fun onMain(block: () -> Unit) = dispatch_async(dispatch_get_main_queue(), block)

private inline fun <reified T : DnsSdOp> op(context: COpaquePointer?): T? =
    context?.asStableRef<DnsSdOp>()?.get() as? T

// ---- C callbacks (top-level, as staticCFunction requires); all run on the main queue ----

@Suppress("UNUSED_PARAMETER")
private fun onRegisterReply(
    ref: DNSServiceRef?, flags: DNSServiceFlags, error: DNSServiceErrorType,
    name: CPointer<ByteVar>?, regtype: CPointer<ByteVar>?, domain: CPointer<ByteVar>?, context: COpaquePointer?,
) {
    val op = op<RegisterOp>(context)?.takeUnless { it.cancelled } ?: return
    if (error == kDNSServiceErr_NoError) op.listener.onRegistered() else op.listener.onFailure(DnsSdWire.failure(error))
}

@Suppress("UNUSED_PARAMETER")
private fun onBrowseReply(
    ref: DNSServiceRef?, flags: DNSServiceFlags, interfaceIndex: UInt, error: DNSServiceErrorType,
    name: CPointer<ByteVar>?, regtype: CPointer<ByteVar>?, domain: CPointer<ByteVar>?, context: COpaquePointer?,
) {
    val op = op<BrowseOp>(context)?.takeUnless { it.cancelled } ?: return
    if (error != kDNSServiceErr_NoError) {
        op.listener.onFailure(DnsSdWire.failure(error))
        return
    }
    val instance = name?.toKString() ?: return
    if (flags and kDNSServiceFlagsAdd != 0u) {
        op.added(instance, regtype?.toKString() ?: return, domain?.toKString() ?: "local.", interfaceIndex)
    } else {
        op.removed(instance)
    }
}

@Suppress("UNUSED_PARAMETER")
private fun onResolveReply(
    ref: DNSServiceRef?, flags: DNSServiceFlags, interfaceIndex: UInt, error: DNSServiceErrorType,
    fullName: CPointer<ByteVar>?, hostTarget: CPointer<ByteVar>?, port: UShort, txtLength: UShort,
    txtRecord: CPointer<UByteVar>?, context: COpaquePointer?,
) {
    val op = op<ResolveOp>(context)?.takeUnless { it.cancelled } ?: return
    if (error != kDNSServiceErr_NoError) {
        op.cancel()
        return
    }
    val host = hostTarget?.toKString() ?: return
    val txt = txtRecord?.readBytes(txtLength.toInt())?.let(DnsSdWire::decodeTxt) ?: emptyMap()
    op.resolved(host, DnsSdWire.swapPort(port.toInt()), txt)
}

@Suppress("UNUSED_PARAMETER")
private fun onAddrInfoReply(
    ref: DNSServiceRef?, flags: DNSServiceFlags, interfaceIndex: UInt, error: DNSServiceErrorType,
    hostName: CPointer<ByteVar>?, address: CPointer<sockaddr>?, ttl: UInt, context: COpaquePointer?,
) {
    val op = op<AddrInfoOp>(context)?.takeUnless { it.cancelled } ?: return
    if (error == kDNSServiceErr_NoError && flags and kDNSServiceFlagsAdd != 0u && address != null &&
        address.pointed.sa_family.toInt() == AF_INET
    ) {
        ipv4(address)?.let { ip -> if (ip !in op.resolve.addresses) op.resolve.addresses += ip }
    }
    // Answers arrive in batches; report once the batch is complete.
    if (flags and kDNSServiceFlagsMoreComing == 0u) op.resolve.report()
}

private fun ipv4(address: CPointer<sockaddr>): String? = memScoped {
    val buffer = allocArray<ByteVar>(INET_ADDRSTRLEN)
    val sin = address.reinterpret<sockaddr_in>().pointed
    inet_ntop(AF_INET, sin.sin_addr.ptr, buffer, INET_ADDRSTRLEN.convert())?.toKString()
}
