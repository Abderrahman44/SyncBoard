package org.abdat.syncboard.board.data

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import org.abdat.syncboard.storage.SyncBoardDatabase

/**
 * Writes the demo boards on the first launch only (design D10). The flag survives the user
 * deleting every demo, so deleted demos never come back.
 */
class DemoSeeder(
    private val db: SyncBoardDatabase,
    private val now: () -> Long,
    private val mapper: ItemMapper = ItemMapper(),
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    suspend fun seedOnce() = withContext(io) {
        db.transaction {
            if (db.settingQueries.get(SEEDED_KEY).executeAsOneOrNull() != null) return@transaction
            DemoContent.boards(now()).forEach { board ->
                db.boardQueries.insertIfAbsent(board.id.value, board.title.value, BOARD_SCHEMA_VERSION, board.editedAt, board.editedAt)
                board.items.forEachIndexed { layer, item ->
                    val encoded = mapper.encode(item)
                    db.itemQueries.upsert(board.id.value, item.id.value, layer.toLong(), encoded.type, encoded.json)
                }
            }
            db.settingQueries.put(SEEDED_KEY, "1")
        }
    }

    private companion object {
        const val SEEDED_KEY = "board.demoSeeded"
    }
}
