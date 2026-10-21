package org.abdat.syncboard.session.data

import org.abdat.syncboard.kernel.HostAddress
import org.abdat.syncboard.session.application.AssetGate

/** What a running host serves on `/health`: no board content and no PIN, ever (lan-transport spec). */
interface HealthInfo {
    val sessionId: String
    val sessionName: String
    fun participants(): Int

    /** Whether joining needs a PIN; `/health` says so, never the PIN itself. */
    val pinRequired: Boolean get() = false

    /** The session behind `/asset/{hash}`; null serves no assets (404). */
    val assets: AssetGate? get() = null
}

/** What a SyncBoard host reports on `GET /health` (lan-transport spec). No board content, no PIN. */
data class HostHealth(
    val pv: Int,
    val sessionId: String,
    val sessionName: String,
    val participants: Int,
    /** False when an older host leaves the field out. */
    val pinRequired: Boolean = false,
)

/** Asks a host who it is before opening a WebSocket (design D4). */
fun interface HostProbe {
    /** Fails with `SessionError.HostUnreachable` when nothing answers, `SessionError.NotSyncBoard` when something else does. */
    suspend fun probe(address: HostAddress, timeoutMillis: Long): Result<HostHealth>
}
