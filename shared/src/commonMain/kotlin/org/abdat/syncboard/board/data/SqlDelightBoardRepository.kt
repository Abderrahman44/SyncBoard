package org.abdat.syncboard.board.data

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import kotlin.coroutines.cancellation.CancellationException
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.abdat.syncboard.board.application.AutosaveCoordinator
import org.abdat.syncboard.board.application.BoardLibrary
import org.abdat.syncboard.board.application.BoardRepository
import org.abdat.syncboard.board.domain.BoardContent
import org.abdat.syncboard.board.domain.BoardSummary
import org.abdat.syncboard.board.domain.BoardTitle
import org.abdat.syncboard.board.domain.CanvasItem
import org.abdat.syncboard.board.domain.IndexedItem
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.ItemId
import org.abdat.syncboard.storage.Board
import org.abdat.syncboard.storage.SyncBoardDatabase

/**
 * The storage format version written to every board row and file (SRS §5). 2 adds image and sound
 * items and the `assets` section of files; older builds report such files as newer.
 */
const val BOARD_SCHEMA_VERSION: Long = 2

/**
 * Boards in SQLite (design D4). Each opened board has an in-memory working copy, so edits show
 * at once; [autosave] decides when [flushDirty] writes them. A flush writes one board in one
 * transaction, so the database never holds a half-written board.
 */
class SqlDelightBoardRepository(
    private val db: SyncBoardDatabase,
    private val now: () -> Long,
    private val autosave: AutosaveCoordinator,
    private val mapper: ItemMapper = ItemMapper(),
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val cpu: CoroutineDispatcher = Dispatchers.Default,
    /** Receives ids and codes only, never content (domain_design §9.6). */
    private val log: (String) -> Unit = {},
    /** Test seam: encodes an item for writing. Runs inside the flush transaction. */
    private val encode: (CanvasItem) -> EncodedItem = mapper::encode,
) : BoardRepository, BoardLibrary {

    /** What the last successful flush wrote for one item. */
    private class Saved(val item: CanvasItem, val layer: Long)

    private data class WorkingBoard(
        val id: BoardId,
        val title: BoardTitle,
        val editedAt: Long,
        val items: List<CanvasItem>,
        /** Last written state by item id; items are immutable, so `===` means unchanged. */
        val saved: Map<ItemId, Saved>,
        val inDb: Boolean,
        /** Bumped on every edit, so a flush can tell whether edits arrived while it ran. */
        val version: Long = 0,
        val savedVersion: Long = 0,
    ) {
        val dirty: Boolean get() = version != savedVersion
        val content: BoardContent get() = BoardContent(id, title, items)
    }

    /** A board row plus its decoded preview, computed only when the `board` table changes. */
    private class StoredSummary(val row: Board, val preview: List<CanvasItem>)

    private val working = MutableStateFlow<Map<BoardId, WorkingBoard>>(emptyMap())
    private val loadLock = Mutex()
    private val flushLock = Mutex()

    // region Reads

    override fun observeBoards(): Flow<List<BoardSummary>> {
        val stored = db.boardQueries.allByEditedAt().asFlow().mapToList(io)
            .map { rows -> rows.filterNot { it.id.isSessionBoard() }.map { StoredSummary(it, loadPreview(it.id)) } }
            .flowOn(cpu)
        return combine(stored, working) { rows, open ->
            val fromDb = rows.map { stored ->
                val board = open[BoardId(stored.row.id)]
                if (board != null) board.summary() else BoardSummary(
                    id = BoardId(stored.row.id),
                    title = BoardTitle.parse(stored.row.title).getOrDefault(BoardTitle.UNTITLED),
                    editedAtEpochMillis = stored.row.editedAt,
                    isLive = false,
                    preview = stored.preview,
                )
            }
            val listedIds = rows.mapTo(HashSet()) { it.row.id }
            val unsavedNew = open.values
                .filter { !it.inDb && it.dirty && it.id.value !in listedIds && !it.id.value.isSessionBoard() }
                .map { it.summary() }
            (fromDb + unsavedNew).sortedByDescending { it.editedAtEpochMillis }
        }.distinctUntilChanged()
    }

    override fun observeBoard(boardId: BoardId): Flow<BoardContent> = flow {
        workingCopy(boardId)
        emitAll(working.map { it[boardId]?.content ?: BoardContent(boardId, BoardTitle.UNTITLED, emptyList()) })
    }.distinctUntilChanged()

    override suspend fun content(id: BoardId): BoardContent? = loaded(id)?.content

    // endregion

    // region Writes

    override suspend fun createBoard(title: BoardTitle): BoardId {
        val id = BoardId("board-${newToken()}")
        val at = now()
        withContext(io) { db.boardQueries.insertIfAbsent(id.value, title.value, BOARD_SCHEMA_VERSION, at, at) }
        return id
    }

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

    override suspend fun rename(id: BoardId, title: BoardTitle) {
        withContext(io) { db.boardQueries.rename(title.value, id.value) }
        working.update { all -> all[id]?.let { all + (id to it.copy(title = title)) } ?: all }
    }

    override suspend fun duplicate(id: BoardId, title: BoardTitle): BoardId =
        importBoard(title, content(id)?.items.orEmpty())

    override suspend fun delete(id: BoardId) {
        // Under the flush lock, so a flush in progress can't write the board back.
        flushLock.withLock {
            working.update { it - id }
            withContext(io) { db.boardQueries.delete(id.value) }
        }
    }

    override suspend fun importBoard(title: BoardTitle, items: List<CanvasItem>): BoardId {
        val id = BoardId("board-${newToken()}")
        val fresh = items.map { it.withId(newItemId()) }
        val at = now()
        withContext(io) {
            db.transaction {
                db.boardQueries.insertIfAbsent(id.value, title.value, BOARD_SCHEMA_VERSION, at, at)
                fresh.forEachIndexed { layer, item ->
                    val encoded = encode(item)
                    db.itemQueries.upsert(id.value, item.id.value, layer.toLong(), encoded.type, encoded.json)
                }
            }
        }
        return id
    }

    /**
     * Writes every board with unsaved edits, one transaction each. A board whose write fails stays
     * dirty and is retried by the next flush.
     */
    suspend fun flushDirty() = flushLock.withLock {
        working.value.values.filter { it.dirty }.forEach { flush(it) }
    }

    // endregion

    private suspend fun edit(boardId: BoardId, transform: (List<CanvasItem>) -> List<CanvasItem>) {
        workingCopy(boardId)
        val at = now()
        working.update { all ->
            // A delete can land between loading and editing; the edit then has no board to change.
            val board = all[boardId] ?: return@update all
            all + (boardId to board.copy(items = transform(board.items), editedAt = at, version = board.version + 1))
        }
        autosave.onChanged(boardId)
    }

    /** The working copy, loaded from the database on first use, or a new empty board. */
    private suspend fun workingCopy(id: BoardId): WorkingBoard = loaded(id) ?: run {
        val empty = WorkingBoard(id, BoardTitle.UNTITLED, now(), emptyList(), emptyMap(), inDb = false)
        working.update { all -> if (id in all) all else all + (id to empty) }
        working.value.getValue(id)
    }

    /** The working copy if open; otherwise loads it from the database. Null if the board doesn't exist. */
    private suspend fun loaded(id: BoardId): WorkingBoard? {
        working.value[id]?.let { return it }
        return loadLock.withLock {
            working.value[id]?.let { return@withLock it }
            val board = load(id) ?: return@withLock null
            working.update { all -> if (id in all) all else all + (id to board) }
            working.value[id]
        }
    }

    private suspend fun load(id: BoardId): WorkingBoard? {
        val (row, itemRows) = withContext(io) {
            val row = db.boardQueries.byId(id.value).executeAsOneOrNull() ?: return@withContext null
            row to db.itemQueries.forBoard(id.value).executeAsList()
        } ?: return null
        return withContext(cpu) {
            val saved = LinkedHashMap<ItemId, Saved>(itemRows.size)
            itemRows.forEach { r ->
                mapper.decode(r.type, r.json)
                    .onSuccess { saved[it.id] = Saved(it, r.layer) }
                    .onFailure { log("ItemSkipped(board=${id.value}, item=${r.itemId}, error=${it::class.simpleName})") }
            }
            WorkingBoard(
                id = id,
                title = BoardTitle.parse(row.title).getOrDefault(BoardTitle.UNTITLED),
                editedAt = row.editedAt,
                items = saved.values.map { it.item },
                saved = saved,
                inDb = true,
            )
        }
    }

    /** Decodes the top [PREVIEW_ITEMS] items of a board for its library thumbnail. */
    private fun loadPreview(id: String): List<CanvasItem> =
        db.itemQueries.topOfBoard(id, PREVIEW_ITEMS.toLong()).executeAsList()
            .asReversed()
            .mapNotNull { mapper.decode(it.type, it.json).getOrNull() }

    private suspend fun flush(snapshot: WorkingBoard) {
        val id = snapshot.id.value
        val written = HashMap<ItemId, Saved>(snapshot.items.size)
        try {
            withContext(io) {
                db.transaction {
                    db.boardQueries.insertIfAbsent(id, snapshot.title.value, BOARD_SCHEMA_VERSION, snapshot.editedAt, snapshot.editedAt)
                    snapshot.items.forEachIndexed { index, item ->
                        val layer = index.toLong()
                        val before = snapshot.saved[item.id]
                        when {
                            before == null || before.item !== item -> {
                                val encoded = encode(item)
                                db.itemQueries.upsert(id, item.id.value, layer, encoded.type, encoded.json)
                            }
                            before.layer != layer -> db.itemQueries.updateLayer(layer, id, item.id.value)
                        }
                        written[item.id] = Saved(item, layer)
                    }
                    snapshot.saved.keys.filterNot { it in written }.forEach { db.itemQueries.delete(id, it.value) }
                    db.boardQueries.touch(snapshot.editedAt, BOARD_SCHEMA_VERSION, id)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log("FlushFailed(board=$id, error=${e::class.simpleName})")
            return
        }
        working.update { all ->
            val current = all[snapshot.id] ?: return@update all
            all + (snapshot.id to current.copy(saved = written, inDb = true, savedVersion = snapshot.version))
        }
    }

    private fun WorkingBoard.summary() = BoardSummary(id, title, editedAt, isLive = false, preview = items.preview())

    private fun String.isSessionBoard() = startsWith(InMemoryBoardRepository.SESSION_BOARD_PREFIX)

    @OptIn(ExperimentalUuidApi::class)
    private fun newToken(): String = Uuid.random().toHexString().take(12)
}
