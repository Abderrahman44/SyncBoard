package org.abdat.syncboard.session.data

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.abdat.syncboard.board.domain.BoardChange
import org.abdat.syncboard.board.domain.ChangeId
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.session.application.OutboxStore

/** [OutboxStore] kept in memory, for tests and previews. Survives a new student session, not a new process. */
class InMemoryOutboxStore : OutboxStore {

    private val lock = Mutex()
    private val changes = HashMap<BoardId, MutableList<BoardChange>>()
    private val highest = HashMap<BoardId, Long>()

    override suspend fun append(boardId: BoardId, change: BoardChange) = lock.withLock {
        changes.getOrPut(boardId) { mutableListOf() } += change
        highest[boardId] = maxOf(highest[boardId] ?: 0L, change.id.n)
    }

    override suspend fun remove(boardId: BoardId, id: ChangeId) = lock.withLock {
        changes[boardId]?.removeAll { it.id == id }
        Unit
    }

    override suspend fun load(boardId: BoardId): List<BoardChange> = lock.withLock {
        changes[boardId].orEmpty().sortedBy { it.id.n }
    }

    override suspend fun highestNumber(boardId: BoardId): Long = lock.withLock { highest[boardId] ?: 0L }
}
