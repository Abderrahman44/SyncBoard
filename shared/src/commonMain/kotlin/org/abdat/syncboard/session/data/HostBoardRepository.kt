package org.abdat.syncboard.session.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.abdat.syncboard.board.application.BoardRepository
import org.abdat.syncboard.board.domain.BoardChange
import org.abdat.syncboard.board.domain.BoardContent
import org.abdat.syncboard.board.domain.BoardEdit
import org.abdat.syncboard.board.domain.BoardSummary
import org.abdat.syncboard.board.domain.BoardTitle
import org.abdat.syncboard.board.domain.CanvasItem
import org.abdat.syncboard.board.domain.ChangeId
import org.abdat.syncboard.board.domain.IndexedItem
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.ItemId
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.session.domain.ChangeLog
import org.abdat.syncboard.session.domain.ChangeSize
import org.abdat.syncboard.session.domain.SessionLimits
import org.abdat.syncboard.session.domain.SyncMessage

/**
 * The host's view of the session board (domain_design §6.2): a decorator over the local repository
 * that applies every write, gives it the next `Seq`, logs it and hands it to [onLogged] for the ack
 * and the relay, all in one writer turn. Writes to other boards pass straight through.
 *
 * A write carries the student's [ChangeId] when it runs under a [ChangeOrigin]; otherwise it is the
 * host's own edit. The host's own drag updates are applied at once but logged at most every
 * [SessionLimits.coalesceMillis], and always before any other write, so the log order equals the
 * order the board changed in (design D7).
 */
class HostBoardRepository(
    private val local: BoardRepository,
    val boardId: BoardId,
    private val host: PeerId,
    val log: ChangeLog<SyncMessage.Op>,
    private val writer: SessionWriter,
    private val scope: CoroutineScope,
    private val limits: SessionLimits = SessionLimits(),
    private val sizeOf: (BoardChange) -> Int = ChangeSize::estimate,
) : BoardRepository {

    /** Called inside the writer turn, after the change is in the board and the log. [origin] is null for host edits. */
    var onLogged: (op: SyncMessage.Op, origin: ChangeId?) -> Unit = { _, _ -> }

    private var nextHostNumber = 1L
    private val pending = LinkedHashMap<ItemId, CanvasItem>()
    private var flushJob: Job? = null

    /** The session board now. Call inside the writer for a consistent read. */
    suspend fun current(): BoardContent = local.observeBoard(boardId).first()

    override fun observeBoards(): Flow<List<BoardSummary>> = local.observeBoards()

    override fun observeBoard(boardId: BoardId): Flow<BoardContent> = local.observeBoard(boardId)

    override suspend fun createBoard(title: BoardTitle): BoardId = local.createBoard(title)

    override fun newItemId(): ItemId = local.newItemId()

    override suspend fun upsert(boardId: BoardId, item: CanvasItem) {
        if (boardId != this.boardId) return local.upsert(boardId, item)
        writer.run {
            val origin = currentCoroutineContext()[ChangeOrigin]?.id
            val exists = current().items.any { it.id == item.id }
            if (exists && origin == null) {
                local.upsert(boardId, item)
                pending[item.id] = item
                scheduleFlush()
            } else {
                flushPending()
                local.upsert(boardId, item)
                record(if (exists) BoardChange.Update(idFor(origin), item) else BoardChange.Add(idFor(origin), item, null))
            }
        }
    }

    override suspend fun insert(boardId: BoardId, item: CanvasItem, index: Int) {
        if (boardId != this.boardId) return local.insert(boardId, item, index)
        writer.run {
            flushPending()
            val origin = currentCoroutineContext()[ChangeOrigin]?.id
            local.insert(boardId, item, index)
            record(BoardChange.Add(idFor(origin), item, index))
        }
    }

    override suspend fun remove(boardId: BoardId, itemId: ItemId): IndexedItem? {
        if (boardId != this.boardId) return local.remove(boardId, itemId)
        return writer.run {
            flushPending()
            val origin = currentCoroutineContext()[ChangeOrigin]?.id
            local.remove(boardId, itemId)?.also { record(BoardChange.Remove(idFor(origin), itemId)) }
        }
    }

    override suspend fun moveToEdge(boardId: BoardId, itemId: ItemId, toFront: Boolean) {
        if (boardId != this.boardId) return local.moveToEdge(boardId, itemId, toFront)
        writer.run {
            flushPending()
            if (current().items.none { it.id == itemId }) return@run
            val origin = currentCoroutineContext()[ChangeOrigin]?.id
            local.moveToEdge(boardId, itemId, toFront)
            record(BoardChange.Reorder(idFor(origin), itemId, toFront))
        }
    }

    /**
     * The host's "Clear board": removes every item as one logged `Clear`. Returns the edit that
     * undoes it (re-adding each item in place), or null when the board was already empty.
     */
    suspend fun clear(): BoardEdit.Batch? = writer.run {
        flushPending()
        val items = current().items
        if (items.isEmpty()) return@run null
        // Remove front to back of the list; each recorded index is the one at removal time,
        // so undoing the batch in reverse re-inserts every item where it was.
        val removed = items.mapNotNull { local.remove(boardId, it.id) }.map { BoardEdit.Removed(it.item, it.index) }
        record(BoardChange.Clear(idFor(null)))
        BoardEdit.Batch(removed)
    }

    /** Logs the host's pending drag updates now. Called before any other write and on the coalescing tick. */
    suspend fun flushPending() = writer.run {
        flushJob?.cancel()
        flushJob = null
        if (pending.isEmpty()) return@run
        val board = current().items.associateBy { it.id }
        val updates = pending.values.toList()
        pending.clear()
        // An item that was removed since is no longer on the board: its update is moot.
        updates.filter { board[it.id] == it }.forEach { record(BoardChange.Update(idFor(null), it)) }
    }

    private fun scheduleFlush() {
        if (flushJob?.isActive == true) return
        flushJob = scope.launch {
            delay(limits.coalesceMillis)
            writer.run {
                flushJob = null // so flushPending doesn't cancel the coroutine it runs in
                flushPending()
            }
        }
    }

    private fun idFor(origin: ChangeId?): ChangeId = origin ?: ChangeId(host, nextHostNumber++)

    private fun record(change: BoardChange) {
        val op = SyncMessage.Op(change, log.last.inc())
        log.append(change.id, op, sizeOf(change))
        onLogged(op, change.id.takeIf { it.peer != host })
    }
}
