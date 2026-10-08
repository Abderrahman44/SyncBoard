package org.abdat.syncboard.discovery.domain

import org.abdat.syncboard.session.domain.Session

/** Snapshot of mDNS discovery on the current network. */
data class NearbySessions(
    val networkName: String?,
    val isScanning: Boolean,
    val sessions: List<NearbySession>,
    /** Set when the platform refuses to browse; the list is then empty (session-discovery spec). */
    val blocked: DiscoveryBlock? = null,
)

/** One advertised session, as discovery currently sees it (design D5). */
data class NearbySession(
    val session: Session,
    /** The host's protocol version, compared with ours by [compatibility]. */
    val protocolVersion: Int,
    /** False after a failed `/health` probe, until a probe answers again or the entry is removed. */
    val reachable: Boolean = true,
    val requiresPin: Boolean = false,
) {
    fun compatibility(ourVersion: Int): Compatibility = when {
        protocolVersion == ourVersion -> Compatibility.Compatible
        protocolVersion > ourVersion -> Compatibility.NeedsNewerApp
        else -> Compatibility.NeedsOlderApp
    }

    enum class Compatibility { Compatible, NeedsNewerApp, NeedsOlderApp }
}

enum class DiscoveryBlock { PermissionDenied, Unavailable }
