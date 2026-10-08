package org.abdat.syncboard.board.application

import org.abdat.syncboard.board.domain.Asset
import org.abdat.syncboard.board.domain.MediaType
import org.abdat.syncboard.kernel.AssetId

/**
 * The device's images and sounds, stored once by content and shared by every board. Items only
 * reference an [AssetId]; nothing here knows about boards.
 */
interface AssetStore {
    /** Stores [bytes] as [type], which must be a stored type. Storing bytes already held is a no-op. */
    suspend fun put(bytes: ByteArray, type: MediaType): AssetId

    /** The asset, or null when it is absent or its bytes no longer match its id. */
    suspend fun get(id: AssetId): Asset?

    suspend fun has(id: AssetId): Boolean

    /** The byte size of each of [ids] that is stored; absent ones are left out. */
    suspend fun sizes(ids: Set<AssetId>): Map<AssetId, Long>

    /** Deletes every asset that is not in [referenced] and returns how many went. */
    suspend fun retainOnly(referenced: Set<AssetId>): Int
}
