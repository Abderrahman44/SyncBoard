package org.abdat.syncboard.discovery.domain

import org.abdat.syncboard.session.domain.Session

/** Snapshot of mDNS discovery on the current network. */
data class NearbySessions(
    val networkName: String?,
    val isScanning: Boolean,
    val sessions: List<Session>,
)
