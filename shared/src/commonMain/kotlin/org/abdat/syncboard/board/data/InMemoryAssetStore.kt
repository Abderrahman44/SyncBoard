package org.abdat.syncboard.board.data

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.abdat.syncboard.board.application.AssetStore
import org.abdat.syncboard.board.domain.Asset
import org.abdat.syncboard.board.domain.MediaType
import org.abdat.syncboard.kernel.AssetId

/** Assets in memory, for previews, the fakes and tests. */
class InMemoryAssetStore : AssetStore {
    private val lock = Mutex()
    private val assets = HashMap<AssetId, Asset>()

    override suspend fun put(bytes: ByteArray, type: MediaType): AssetId {
        require(type.isStored) { "$type is not a stored media type" }
        val id = AssetId.of(bytes)
        lock.withLock { assets.getOrPut(id) { Asset(id, type, bytes.copyOf()) } }
        return id
    }

    override suspend fun get(id: AssetId): Asset? = lock.withLock { assets[id] }

    override suspend fun has(id: AssetId): Boolean = lock.withLock { id in assets }

    override suspend fun sizes(ids: Set<AssetId>): Map<AssetId, Long> = lock.withLock {
        ids.mapNotNull { id -> assets[id]?.let { id to it.size } }.toMap()
    }

    override suspend fun retainOnly(referenced: Set<AssetId>): Int = lock.withLock {
        val gone = assets.keys - referenced
        gone.forEach(assets::remove)
        gone.size
    }
}
