package org.abdat.syncboard.discovery.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.abdat.syncboard.discovery.application.DiscoveryRepository
import org.abdat.syncboard.discovery.domain.NearbySessions

/**
 * Discovery until mDNS exists (P6): always scanning, never finding anything, so Home leads to
 * "Enter IP manually" instead of listing sessions that cannot be joined.
 */
class EmptyDiscoveryRepository : DiscoveryRepository {
    override fun nearbySessions(): Flow<NearbySessions> = flowOf(NearbySessions(networkName = null, isScanning = true, sessions = emptyList()))
}
