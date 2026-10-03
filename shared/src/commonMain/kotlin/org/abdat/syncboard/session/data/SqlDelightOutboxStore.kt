package org.abdat.syncboard.session.data

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import org.abdat.syncboard.board.data.ItemMapper
import org.abdat.syncboard.board.domain.BoardChange
import org.abdat.syncboard.board.domain.ChangeId
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.ItemId
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.session.application.OutboxStore
import org.abdat.syncboard.storage.Outbox
import org.abdat.syncboard.storage.SyncBoardDatabase

/**
 * [OutboxStore] in the `outbox` table. Rows are read through [ItemMapper], so a corrupt row is
 * skipped (and logged by code) instead of crashing the student session.
 */
class SqlDelightOutboxStore(
    private val db: SyncBoardDatabase,
    private val mapper: ItemMapper = ItemMapper(),
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val log: (String) -> Unit = {},
) : OutboxStore {

    override suspend fun append(boardId: BoardId, change: BoardChange) = withContext(io) {
        val item = when (change) {
            is BoardChange.Add -> mapper.encode(change.item)
            is BoardChange.Update -> mapper.encode(change.item)
            else -> null
        }
        val (kind, itemId, layer, toFront) = when (change) {
            is BoardChange.Add -> Row(ADD, change.item.id.value, change.index?.toLong(), null)
            is BoardChange.Update -> Row(UPDATE, change.item.id.value, null, null)
            is BoardChange.Remove -> Row(REMOVE, change.itemId.value, null, null)
            is BoardChange.Reorder -> Row(REORDER, change.itemId.value, null, if (change.toFront) 1L else 0L)
            is BoardChange.Clear -> Row(CLEAR, null, null, null)
        }
        db.transaction {
            db.outboxQueries.insert(boardId.value, change.id.peer.value, change.id.n, kind, itemId, layer, toFront, item?.type, item?.json)
            db.outboxQueries.ensureMark(boardId.value)
            db.outboxQueries.raiseMark(n = change.id.n, boardId = boardId.value)
        }
    }

    override suspend fun remove(boardId: BoardId, id: ChangeId) = withContext(io) {
        db.outboxQueries.delete(boardId.value, id.peer.value, id.n)
        Unit
    }

    override suspend fun load(boardId: BoardId): List<BoardChange> = withContext(io) {
        db.outboxQueries.forBoard(boardId.value).executeAsList().mapNotNull { row ->
            decode(row).onFailure { log("OutboxRowSkipped(board=${boardId.value}, n=${row.n}, error=${it::class.simpleName})") }.getOrNull()
        }
    }

    override suspend fun highestNumber(boardId: BoardId): Long = withContext(io) {
        db.outboxQueries.mark(boardId.value).executeAsOneOrNull() ?: 0L
    }

    private fun decode(row: Outbox): Result<BoardChange> {
        val id = ChangeId(PeerId(row.peer), row.n)
        val itemId = row.itemId?.takeIf(mapper::isValidId)?.let(::ItemId)
        fun item() = if (row.type != null && row.json != null) mapper.decode(row.type, row.json) else Result.failure(CorruptRow())
        return when (row.kind) {
            ADD -> item().map { BoardChange.Add(id, it, row.layer?.toInt()) }
            UPDATE -> item().map { BoardChange.Update(id, it) }
            REMOVE -> itemId?.let { Result.success(BoardChange.Remove(id, it)) } ?: Result.failure(CorruptRow())
            REORDER -> itemId?.let { Result.success(BoardChange.Reorder(id, it, row.toFront == 1L)) } ?: Result.failure(CorruptRow())
            CLEAR -> Result.success(BoardChange.Clear(id))
            else -> Result.failure(CorruptRow())
        }
    }

    private data class Row(val kind: String, val itemId: String?, val layer: Long?, val toFront: Long?)

    private class CorruptRow : IllegalStateException()

    private companion object {
        const val ADD = "add"
        const val UPDATE = "update"
        const val REMOVE = "remove"
        const val REORDER = "reorder"
        const val CLEAR = "clear"
    }
}
