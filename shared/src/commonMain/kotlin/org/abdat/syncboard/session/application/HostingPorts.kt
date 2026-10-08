package org.abdat.syncboard.session.application

import kotlinx.coroutines.flow.StateFlow
import org.abdat.syncboard.kernel.HostAddress
import org.abdat.syncboard.kernel.SessionId
import org.abdat.syncboard.session.domain.Session
import org.abdat.syncboard.session.domain.SessionName

/**
 * Advertises a hosted session on the LAN (REQ-3.1.3). Implemented over mDNS by the discovery
 * feature, which may depend on the session feature but not the other way round (design D1).
 */
fun interface SessionAdvertiser {
    /**
     * Starts advertising [session] at the port of its address. Never throws: a refused
     * advertisement leaves manual and QR join working (session-discovery spec).
     */
    fun advertise(session: Session, pinRequired: Boolean): Advertisement
}

fun interface Advertisement {
    /** Stops the advertisement; safe to call more than once. */
    fun stop()
}

/** Where discovery sees a session (design D6, D7). */
fun interface SessionDirectory {
    /**
     * The session's reachable addresses, best first. If discovery is not browsing right now, it
     * browses briefly (a few seconds at most) to look. Empty if the session cannot be found.
     */
    suspend fun addresses(sessionId: SessionId): List<HostAddress>
}

/** Keeps a host alive while hosting: Android foreground service, iOS idle timer, nothing on desktop (design D10). */
interface HostingKeepAlive {
    /** Called once hosting runs. [onEndRequested] ends the session (the notification's "End session"). */
    fun start(sessionName: SessionName, participants: StateFlow<Int>, onEndRequested: () -> Unit)

    /** Called when the session ends; safe to call more than once, or without [start]. */
    fun stop()

    companion object {
        val None: HostingKeepAlive = object : HostingKeepAlive {
            override fun start(sessionName: SessionName, participants: StateFlow<Int>, onEndRequested: () -> Unit) = Unit
            override fun stop() = Unit
        }
    }
}

object NoAdvertising : SessionAdvertiser {
    override fun advertise(session: Session, pinRequired: Boolean) = Advertisement {}
}

object EmptySessionDirectory : SessionDirectory {
    override suspend fun addresses(sessionId: SessionId): List<HostAddress> = emptyList()
}
