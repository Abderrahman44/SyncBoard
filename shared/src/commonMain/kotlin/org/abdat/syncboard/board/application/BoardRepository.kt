package org.abdat.syncboard.board.application

import kotlinx.coroutines.flow.Flow
import org.abdat.syncboard.board.domain.BoardContent
import org.abdat.syncboard.board.domain.BoardSummary
import org.abdat.syncboard.board.domain.BoardTitle
import org.abdat.syncboard.board.domain.CanvasItem
import org.abdat.syncboard.board.domain.IndexedItem
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.ItemId

/** Local board storage; every mutation becomes a delta for sync once networking lands. */
interface BoardRepository {
    fun observeBoards(): Flow<List<BoardSummary>>
    fun observeBoard(boardId: BoardId): Flow<BoardContent>
    suspend fun createBoard(title: BoardTitle): BoardId
    fun newItemId(): ItemId
    suspend fun upsert(boardId: BoardId, item: CanvasItem)
    suspend fun insert(boardId: BoardId, item: CanvasItem, index: Int)
    suspend fun remove(boardId: BoardId, itemId: ItemId): IndexedItem?
    suspend fun moveToEdge(boardId: BoardId, itemId: ItemId, toFront: Boolean)
}
