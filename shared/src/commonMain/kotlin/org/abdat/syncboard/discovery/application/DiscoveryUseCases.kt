package org.abdat.syncboard.discovery.application

import kotlinx.coroutines.flow.Flow
import org.abdat.syncboard.discovery.domain.NearbySessions

class ObserveNearbySessionsUseCase(private val discovery: DiscoveryRepository) {
    operator fun invoke(): Flow<NearbySessions> = discovery.nearbySessions()
}
