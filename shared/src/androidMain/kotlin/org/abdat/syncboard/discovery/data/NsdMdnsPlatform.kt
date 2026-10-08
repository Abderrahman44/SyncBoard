package org.abdat.syncboard.discovery.data

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.net.Inet4Address
import java.util.concurrent.Executor
import org.abdat.syncboard.discovery.application.MdnsBrowseListener
import org.abdat.syncboard.discovery.application.MdnsFailure
import org.abdat.syncboard.discovery.application.MdnsHandle
import org.abdat.syncboard.discovery.application.MdnsPlatform
import org.abdat.syncboard.discovery.application.MdnsRegistrationListener
import org.abdat.syncboard.discovery.application.MdnsService
import org.abdat.syncboard.discovery.application.ResolvedService

/**
 * mDNS on Android with `NsdManager` (design D2).
 * - API 34+: each found service is followed with `registerServiceInfoCallback`, which reports
 *   every address and TXT update (`resolveService` is deprecated there). Its callbacks run on the
 *   main looper: NsdManager still calls that executor after `unregisterServiceInfoCallback` returns,
 *   so it must be one that is never shut down (a terminated pool crashes NsdManager's thread).
 * - Older: `resolveService`, one at a time, because the legacy backend fails a second concurrent
 *   resolve with `FAILURE_ALREADY_ACTIVE`.
 * Discovery restarts every [rebrowseMillis], since some OEM builds silently stop reporting. Below
 * API 33 a multicast lock is held while browsing. On API 37 without `ACCESS_LOCAL_NETWORK`, NSD
 * fails with `FAILURE_PERMISSION_DENIED`, reported as [MdnsFailure.PermissionDenied].
 */
class NsdMdnsPlatform(
    context: Context,
    private val rebrowseMillis: Long = 30_000,
) : MdnsPlatform {

    private val appContext = context.applicationContext
    private val nsd = appContext.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val main = Handler(Looper.getMainLooper())

    override fun register(service: MdnsService, listener: MdnsRegistrationListener): MdnsHandle {
        val info = NsdServiceInfo().apply {
            serviceName = service.instance
            serviceType = service.type
            port = service.port
            service.txt.forEach { (key, value) ->
                try {
                    setAttribute(key, value)
                } catch (_: IllegalArgumentException) {
                    // Over the TXT size limits: ServiceRecord keeps entries small, so this is a record we would reject anyway.
                }
            }
        }
        val callback = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) = listener.onRegistered()
            override fun onRegistrationFailed(info: NsdServiceInfo, errorCode: Int) = listener.onFailure(failure(errorCode))
            override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(info: NsdServiceInfo, errorCode: Int) = Unit
        }
        try {
            nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, callback)
        } catch (e: RuntimeException) {
            listener.onFailure(MdnsFailure.Other)
            return MdnsHandle {}
        }
        var cancelled = false
        return MdnsHandle {
            if (cancelled) return@MdnsHandle
            cancelled = true
            try {
                nsd.unregisterService(callback)
            } catch (_: IllegalArgumentException) {
                // Registration had failed, so there is nothing to unregister.
            }
        }
    }

    override fun browse(type: String, listener: MdnsBrowseListener): MdnsHandle {
        val session = BrowseSession(type, listener)
        main.post(session::start)
        return MdnsHandle { main.post(session::stop) }
    }

    /** One browse; all its state is touched on the main thread only. */
    private inner class BrowseSession(private val type: String, private val listener: MdnsBrowseListener) {
        private var stopped = false
        private var discovery: NsdManager.DiscoveryListener? = null
        private val onMain = Executor { main.post(it) }
        private val followers = HashMap<String, Any>() // API 34+: ServiceInfoCallback per service name
        private val resolveQueue = ArrayDeque<NsdServiceInfo>()
        private var resolving = false
        private val lock: WifiManager.MulticastLock? =
            if (Build.VERSION.SDK_INT < 33) {
                (appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager)
                    ?.createMulticastLock("syncboard-discovery")?.apply { setReferenceCounted(false) }
            } else {
                null
            }
        private val rebrowse = Runnable { restart() }

        fun start() {
            if (stopped) return
            try {
                lock?.acquire()
            } catch (_: SecurityException) {
                // Without CHANGE_WIFI_MULTICAST_STATE, discovery may still work on many devices.
            }
            discover()
        }

        private fun discover() {
            val listener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(serviceType: String) = Unit
                override fun onDiscoveryStopped(serviceType: String) = Unit
                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                    main.post { if (!stopped) this@BrowseSession.listener.onFailure(failure(errorCode)) }
                }
                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
                override fun onServiceFound(info: NsdServiceInfo) {
                    main.post { if (!stopped) follow(info) }
                }
                override fun onServiceLost(info: NsdServiceInfo) {
                    main.post {
                        if (stopped) return@post
                        unfollow(info.serviceName)
                        this@BrowseSession.listener.onLost(info.serviceName)
                    }
                }
            }
            discovery = listener
            try {
                nsd.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, listener)
            } catch (e: RuntimeException) {
                this.listener.onFailure(MdnsFailure.Other)
                return
            }
            main.postDelayed(rebrowse, rebrowseMillis)
        }

        private fun restart() {
            if (stopped) return
            stopDiscovery()
            discover()
        }

        private fun follow(info: NsdServiceInfo) {
            if (Build.VERSION.SDK_INT >= 34) followApi34(info) else enqueueResolve(info)
        }

        @androidx.annotation.RequiresApi(34)
        private fun followApi34(info: NsdServiceInfo) {
            if (info.serviceName in followers) return
            val callback = object : NsdManager.ServiceInfoCallback {
                override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) {
                    followers.remove(info.serviceName, this)
                }
                override fun onServiceUpdated(updated: NsdServiceInfo) {
                    val hosts = updated.hostAddresses.filterIsInstance<Inet4Address>().mapNotNull { it.hostAddress }
                    report(updated, hosts)
                }
                override fun onServiceLost() = Unit // onServiceLost of the discovery listener reports it
                override fun onServiceInfoCallbackUnregistered() = Unit
            }
            followers[info.serviceName] = callback
            try {
                nsd.registerServiceInfoCallback(info, onMain, callback)
            } catch (_: RuntimeException) {
                followers.remove(info.serviceName)
            }
        }

        private fun enqueueResolve(info: NsdServiceInfo) {
            resolveQueue.addLast(info)
            resolveNext()
        }

        @Suppress("DEPRECATION")
        private fun resolveNext() {
            if (resolving || stopped) return
            val next = resolveQueue.removeFirstOrNull() ?: return
            resolving = true
            val done = { main.post { resolving = false; resolveNext() } }
            try {
                nsd.resolveService(next, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {
                        done()
                    }
                    override fun onServiceResolved(info: NsdServiceInfo) {
                        val host = (info.host as? Inet4Address)?.hostAddress
                        report(info, listOfNotNull(host))
                        done()
                    }
                })
            } catch (_: RuntimeException) {
                done()
            }
        }

        private fun report(info: NsdServiceInfo, hosts: List<String>) {
            if (hosts.isEmpty()) return
            val txt = info.attributes.mapKeys { it.key.lowercase() }.mapValues { (_, bytes) -> bytes?.decodeToString().orEmpty() }
            val service = ResolvedService(info.serviceName, hosts, info.port, txt)
            main.post { if (!stopped) listener.onFound(service) }
        }

        @androidx.annotation.RequiresApi(34)
        private fun unfollowApi34(name: String) {
            val callback = followers.remove(name) as? NsdManager.ServiceInfoCallback ?: return
            try {
                nsd.unregisterServiceInfoCallback(callback)
            } catch (_: IllegalArgumentException) {
            }
        }

        private fun unfollow(name: String) {
            if (Build.VERSION.SDK_INT >= 34) unfollowApi34(name)
        }

        private fun stopDiscovery() {
            main.removeCallbacks(rebrowse)
            discovery?.let { listener ->
                try {
                    nsd.stopServiceDiscovery(listener)
                } catch (_: IllegalArgumentException) {
                }
            }
            discovery = null
        }

        fun stop() {
            if (stopped) return
            stopped = true
            stopDiscovery()
            followers.keys.toList().forEach(::unfollow)
            resolveQueue.clear()
            try {
                lock?.takeIf { it.isHeld }?.release()
            } catch (_: RuntimeException) {
            }
        }
    }

    private fun failure(errorCode: Int): MdnsFailure = when (errorCode) {
        FAILURE_PERMISSION_DENIED -> MdnsFailure.PermissionDenied
        else -> MdnsFailure.Other
    }

    private companion object {
        /** `NsdManager.FAILURE_PERMISSION_DENIED`, new in API 37; the value is used so older SDK stubs still compile. */
        const val FAILURE_PERMISSION_DENIED = 7
    }
}
