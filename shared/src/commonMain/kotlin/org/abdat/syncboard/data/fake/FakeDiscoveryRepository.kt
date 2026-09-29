package org.abdat.syncboard.data.fake

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import org.abdat.syncboard.domain.model.NearbySessions
import org.abdat.syncboard.domain.repository.DiscoveryRepository

/** Emits sessions one by one, like mDNS answers trickling in. Replaced by an mDNS adapter later. */
class FakeDiscoveryRepository(
    private val stepMillis: Long = 700,
) : DiscoveryRepository {

    override fun nearbySessions(): Flow<NearbySessions> = flow {
        val found = FakeLan.sessions.map { it.session }
        emit(NearbySessions(FakeLan.NETWORK_NAME, isScanning = true, sessions = emptyList()))
        for (count in 1..found.size) {
            delay(stepMillis)
            emit(NearbySessions(FakeLan.NETWORK_NAME, isScanning = true, sessions = found.take(count)))
        }
    }
}
