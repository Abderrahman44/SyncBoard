package org.abdat.syncboard.board.data

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import org.abdat.syncboard.board.application.AssetStore
import org.abdat.syncboard.board.domain.Asset
import org.abdat.syncboard.board.domain.MediaType
import org.abdat.syncboard.kernel.AssetId
import org.abdat.syncboard.storage.SyncBoardDatabase

/**
 * [AssetStore] in the `asset` table. Each write commits at once, so an asset is on disk before any
 * item that references it is flushed. Reads check the hash again (board-assets spec).
 */
class SqlDelightAssetStore(
    private val db: SyncBoardDatabase,
    private val now: () -> Long,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    /** Receives ids and codes only, never content (domain_design §9.6). */
    private val log: (String) -> Unit = {},
) : AssetStore {

    override suspend fun put(bytes: ByteArray, type: MediaType): AssetId {
        require(type.isStored) { "$type is not a stored media type" }
        val id = AssetId.of(bytes)
        withContext(io) { db.assetQueries.insertIfAbsent(id.value, type.mime, bytes, bytes.size.toLong(), now()) }
        return id
    }

    override suspend fun get(id: AssetId): Asset? = withContext(io) {
        val row = db.assetQueries.byHash(id.value).executeAsOneOrNull() ?: return@withContext null
        val type = MediaType.ofMime(row.mime)?.takeIf { it.isStored }
        if (type == null || AssetId.of(row.bytes) != id) {
            log("asset unreadable id=${id.value}")
            return@withContext null
        }
        Asset(id, type, row.bytes)
    }

    override suspend fun has(id: AssetId): Boolean = withContext(io) {
        db.assetQueries.exists(id.value).executeAsOne() > 0
    }

    override suspend fun sizes(ids: Set<AssetId>): Map<AssetId, Long> {
        if (ids.isEmpty()) return emptyMap()
        return withContext(io) {
            ids.map { it.value }.chunked(SQL_VARIABLES).flatMap { chunk ->
                db.assetQueries.sizes(chunk).executeAsList().mapNotNull { row -> AssetId.parse(row.hash)?.let { it to row.size } }
            }.toMap()
        }
    }

    override suspend fun retainOnly(referenced: Set<AssetId>): Int = withContext(io) {
        val keep = referenced.mapTo(HashSet()) { it.value }
        db.transactionWithResult {
            val gone = db.assetQueries.allHashes().executeAsList().filter { it !in keep }
            gone.forEach(db.assetQueries::delete)
            gone.size
        }
    }

    private companion object {
        /** Stays under SQLite's oldest default limit on bound variables (999). */
        const val SQL_VARIABLES = 500
    }
}
