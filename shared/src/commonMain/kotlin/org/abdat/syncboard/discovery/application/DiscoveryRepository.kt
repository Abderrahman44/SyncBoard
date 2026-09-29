package org.abdat.syncboard.discovery.application

import kotlinx.coroutines.flow.Flow
import org.abdat.syncboard.discovery.domain.NearbySessions

/** mDNS discovery of `_whiteboard._tcp` services (SRS REQ-3.1.2, REQ-3.1.3). */
interface DiscoveryRepository {
    fun nearbySessions(): Flow<NearbySessions>
}
