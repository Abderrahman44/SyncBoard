package org.abdat.syncboard.board.data

import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import org.abdat.syncboard.board.application.BoardRepository
import org.abdat.syncboard.board.domain.BoardContent
import org.abdat.syncboard.board.domain.BoardSummary
import org.abdat.syncboard.board.domain.BoardTitle
import org.abdat.syncboard.board.domain.CanvasItem
import org.abdat.syncboard.board.domain.IndexedItem
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.ItemId
import org.abdat.syncboard.session.data.FakeLan

/**
 * Board storage kept in memory. It is replaced by a SQLDelight-backed repository in the persistence
 * change, behind the same [BoardRepository] port.
 */
class InMemoryBoardRepository(
    private val now: () -> Long,
    seed: Boolean = true,
) : BoardRepository {

    private data class StoredBoard(
        val id: BoardId,
        val title: BoardTitle,
        val editedAt: Long,
        val isLive: Boolean,
        val items: List<CanvasItem>,
    )

    private val boards = MutableStateFlow(if (seed) seedBoards(now()) else emptyMap())

    override fun observeBoards(): Flow<List<BoardSummary>> = boards.map { all ->
        all.values
            .filterNot { it.id.value.startsWith(SESSION_BOARD_PREFIX) }
            .sortedByDescending { it.editedAt }
            .map { BoardSummary(it.id, it.title, it.editedAt, it.isLive, it.items) }
    }

    override fun observeBoard(boardId: BoardId): Flow<BoardContent> = boards
        .onStart { ensureExists(boardId) }
        .map { all -> all[boardId]?.let { BoardContent(it.id, it.title, it.items) } ?: BoardContent(boardId, BoardTitle.UNTITLED, emptyList()) }
        .distinctUntilChanged()

    override suspend fun createBoard(title: BoardTitle): BoardId {
        val id = BoardId("board-${newToken()}")
        boards.update { it + (id to StoredBoard(id, title, now(), isLive = false, items = emptyList())) }
        return id
    }

    /** A random UUID in canonical form, so ids made on different devices never collide. */
    @OptIn(ExperimentalUuidApi::class)
    override fun newItemId(): ItemId = ItemId(Uuid.random().toString())

    override suspend fun upsert(boardId: BoardId, item: CanvasItem) = edit(boardId) { items ->
        val index = items.indexOfFirst { it.id == item.id }
        if (index >= 0) items.toMutableList().also { it[index] = item } else items + item
    }

    override suspend fun insert(boardId: BoardId, item: CanvasItem, index: Int) = edit(boardId) { items ->
        items.toMutableList().also { it.add(index.coerceIn(0, it.size), item) }
    }

    override suspend fun remove(boardId: BoardId, itemId: ItemId): IndexedItem? {
        var removed: IndexedItem? = null
        edit(boardId) { items ->
            val index = items.indexOfFirst { it.id == itemId }
            if (index < 0) items else {
                removed = IndexedItem(index, items[index])
                items.toMutableList().also { it.removeAt(index) }
            }
        }
        return removed
    }

    override suspend fun moveToEdge(boardId: BoardId, itemId: ItemId, toFront: Boolean) = edit(boardId) { items ->
        val item = items.firstOrNull { it.id == itemId } ?: return@edit items
        val rest = items.filterNot { it.id == itemId }
        if (toFront) rest + item else listOf(item) + rest
    }

    private fun ensureExists(boardId: BoardId) = boards.update { all ->
        if (boardId in all) all else all + (boardId to StoredBoard(boardId, BoardTitle.UNTITLED, now(), false, emptyList()))
    }

    private fun edit(boardId: BoardId, transform: (List<CanvasItem>) -> List<CanvasItem>) = boards.update { all ->
        val board = all[boardId] ?: StoredBoard(boardId, BoardTitle.UNTITLED, now(), false, emptyList())
        all + (boardId to board.copy(items = transform(board.items), editedAt = now()))
    }

    @OptIn(ExperimentalUuidApi::class)
    private fun newToken(): String = Uuid.random().toHexString().take(12)

    companion object {
        /** Boards that belong to a remote session are hidden from "My boards". */
        const val SESSION_BOARD_PREFIX = "session-board-"

        private const val HOUR = 3_600_000L
        private const val DAY = 24 * HOUR

        /** Seed titles are constants, so a typo fails at startup (design D2). */
        private fun title(raw: String) = BoardTitle.parse(raw).getOrThrow()

        private fun seedBoards(now: Long): Map<BoardId, StoredBoard> = listOf(
            StoredBoard(BoardId("calculus"), title("Calculus — Limits"), now - 2 * HOUR, true, DemoContent.calculus("calculus")),
            StoredBoard(BoardId("kinematics"), title("Kinematics lab"), now - DAY, false, DemoContent.kinematics("kinematics")),
            StoredBoard(BoardId("vectors"), title("Vectors revision"), now - 3 * DAY, false, DemoContent.vectors("vectors")),
            StoredBoard(BoardId("solids"), title("Solids & volumes"), now - 7 * DAY, false, DemoContent.solids("solids")),
            StoredBoard(BoardId("quadratics"), title("Quadratics"), now - 14 * DAY, false, DemoContent.quadratics("quadratics")),
            StoredBoard(BoardId("trig"), title("Trigonometry"), now - 21 * DAY, false, DemoContent.trigonometry("trig")),
        ).plus(
            FakeLan.sessions.map { remote ->
                StoredBoard(remote.session.boardId, title(remote.session.name.value), now, true, DemoContent.kinematics(remote.session.boardId.value))
            },
        ).associateBy { it.id }
    }
}
