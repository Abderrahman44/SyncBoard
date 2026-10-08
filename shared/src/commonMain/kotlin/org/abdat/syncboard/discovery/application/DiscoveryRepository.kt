package org.abdat.syncboard.discovery.application

import kotlinx.coroutines.flow.Flow
import org.abdat.syncboard.discovery.domain.NearbySessions

/** mDNS discovery of `_syncboard._tcp` services (SRS REQ-3.1.3, REQ-3.1.4). Browses only while collected. */
interface DiscoveryRepository {
    fun nearbySessions(): Flow<NearbySessions>
}
