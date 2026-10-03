package org.abdat.syncboard.session.data

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import org.abdat.syncboard.board.application.BoardRepository
import org.abdat.syncboard.board.domain.BoardContent
import org.abdat.syncboard.board.domain.BoardSummary
import org.abdat.syncboard.board.domain.BoardTitle
import org.abdat.syncboard.board.domain.CanvasItem
import org.abdat.syncboard.board.domain.IndexedItem
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.ItemId

/**
 * Sends the live board's reads and writes to the active session's sync repository, and everything
 * else to [local] (design D2). The board use cases sit on top and never know a session exists.
 * Observers of a board follow activation and deactivation, so an open board screen switches over.
 */
class SessionBoardRouter(private val local: BoardRepository) : BoardRepository {

    private class Route(val boardId: BoardId, val boards: BoardRepository)

    private val active = MutableStateFlow<Route?>(null)

    /** The session board from now on: [boardId] goes to [boards]. */
    fun activate(boardId: BoardId, boards: BoardRepository) {
        active.value = Route(boardId, boards)
    }

    fun deactivate() {
        active.value = null
    }

    private fun target(boardId: BoardId): BoardRepository = active.value?.takeIf { it.boardId == boardId }?.boards ?: local

    /** The library lists local boards only; a joined board is a session cache (live-session spec). */
    override fun observeBoards(): Flow<List<BoardSummary>> = local.observeBoards()

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeBoard(boardId: BoardId): Flow<BoardContent> = active
        .map { route -> route?.takeIf { it.boardId == boardId }?.boards ?: local }
        .distinctUntilChanged { a, b -> a === b }
        .flatMapLatest { it.observeBoard(boardId) }

    override suspend fun createBoard(title: BoardTitle): BoardId = local.createBoard(title)

    override fun newItemId(): ItemId = local.newItemId()

    override suspend fun upsert(boardId: BoardId, item: CanvasItem) = target(boardId).upsert(boardId, item)

    override suspend fun insert(boardId: BoardId, item: CanvasItem, index: Int) = target(boardId).insert(boardId, item, index)

    override suspend fun remove(boardId: BoardId, itemId: ItemId): IndexedItem? = target(boardId).remove(boardId, itemId)

    override suspend fun moveToEdge(boardId: BoardId, itemId: ItemId, toFront: Boolean) = target(boardId).moveToEdge(boardId, itemId, toFront)
}
