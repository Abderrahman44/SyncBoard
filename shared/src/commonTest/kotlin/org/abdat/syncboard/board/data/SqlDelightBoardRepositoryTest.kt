package org.abdat.syncboard.board.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.abdat.syncboard.board.domain.CanvasItem
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.ItemId
import org.abdat.syncboard.storage.SyncBoardDatabase
import org.abdat.syncboard.storage.createDatabase
import org.abdat.syncboard.storage.inMemoryDriver

class SqlDelightBoardRepositoryTest : BoardRepositoryContract() {

    override fun TestScope.subject(now: () -> Long): Subject =
        SqlDelightBoardRepository(createDatabase(inMemoryDriver()), now, NoAutosave).let { Subject(it, it) }

    private val db: SyncBoardDatabase = createDatabase(inMemoryDriver())
    private val logs = mutableListOf<String>()

    /** Encoding fails on this call number (1-based) when set; lets a test break a flush part-way. */
    private var failOnEncode: Int? = null
    private var encodes = 0

    private fun repository() = SqlDelightBoardRepository(
        db = db,
        now = { 1_000L },
        autosave = NoAutosave,
        log = { logs += it },
        encode = { item ->
            encodes++
            if (encodes == failOnEncode) error("disk full")
            ItemMapper().encode(item)
        },
    )

    private fun storedIds(board: BoardId) = db.itemQueries.forBoard(board.value).executeAsList().map { it.itemId }

    private suspend fun SqlDelightBoardRepository.items(board: BoardId): List<CanvasItem> = observeBoard(board).first().items

    @Test
    fun `a saved board reopens identically in a new repository`() = runTest {
        val first = repository()
        val id = first.createBoard(title("Saved"))
        listOf("a", "b", "c").forEach { first.upsert(id, stroke(it, x = it[0].code.toFloat())) }
        first.moveToEdge(id, ItemId("a"), toFront = true)
        first.flushDirty()

        val reopened = repository().observeBoard(id).first()
        assertEquals(first.observeBoard(id).first(), reopened)
        assertEquals(listOf("b", "c", "a"), reopened.items.map { it.id.value })
    }

    @Test
    fun `nothing is written until a flush`() = runTest {
        val repo = repository()
        val id = repo.createBoard(title("B"))
        repo.upsert(id, stroke("a"))
        assertEquals(emptyList(), storedIds(id))
        repo.flushDirty()
        assertEquals(listOf("a"), storedIds(id))
    }

    @Test
    fun `a flush writes only changed items`() = runTest {
        val repo = repository()
        val id = repo.createBoard(title("B"))
        listOf("a", "b", "c").forEach { repo.upsert(id, stroke(it)) }
        repo.flushDirty()
        encodes = 0
        repo.upsert(id, stroke("b", x = 7f))
        repo.moveToEdge(id, ItemId("a"), toFront = true)
        repo.remove(id, ItemId("c"))
        repo.flushDirty()
        assertEquals(1, encodes, "only b changed content; a only moved")
        assertEquals(listOf("b", "a"), storedIds(id))
    }

    @Test
    fun `an interrupted flush leaves the stored board unchanged and retries`() = runTest {
        val repo = repository()
        val id = repo.createBoard(title("B"))
        repo.upsert(id, stroke("first"))
        repo.flushDirty()

        repeat(10) { repo.upsert(id, stroke("s$it")) }
        encodes = 0
        failOnEncode = 5
        repo.flushDirty()
        assertEquals(listOf("first"), storedIds(id))
        assertTrue(logs.any { it.startsWith("FlushFailed(board=${id.value}") })

        failOnEncode = null
        repo.flushDirty()
        assertEquals(listOf("first") + List(10) { "s$it" }, storedIds(id))
    }

    @Test
    fun `a corrupt row is skipped and the rest of the board loads`() = runTest {
        val repo = repository()
        val id = repo.createBoard(title("B"))
        listOf("a", "b", "c").forEach { repo.upsert(id, stroke(it)) }
        repo.flushDirty()
        db.itemQueries.upsert(id.value, "b", 1, "stroke", """{"type":"stroke","id":"b","poi""")

        assertEquals(listOf("a", "c"), repository().items(id).map { it.id.value })
        assertTrue(logs.single().startsWith("ItemSkipped(board=${id.value}, item=b"))
        assertTrue(logs.none { "poi" in it }, "logs carry ids and codes only")
    }

    @Test
    fun `delete removes stored items and drops unsaved edits`() = runTest {
        val repo = repository()
        val id = repo.createBoard(title("B"))
        repo.upsert(id, stroke("a"))
        repo.flushDirty()
        repo.upsert(id, stroke("b"))
        repo.delete(id)
        repo.flushDirty()
        assertNull(db.boardQueries.byId(id.value).executeAsOneOrNull())
        assertEquals(emptyList(), storedIds(id))
    }

    @Test
    fun `a board first edited without createBoard is saved on flush`() = runTest {
        val repo = repository()
        val id = BoardId("board-direct")
        repo.upsert(id, stroke("a"))
        assertTrue(repo.observeBoards().first().any { it.id == id }, "unsaved new boards are listed")
        repo.flushDirty()
        assertEquals("Untitled board", db.boardQueries.byId(id.value).executeAsOne().title)
    }

    @Test
    fun `the library shows unsaved edits of open boards`() = runTest {
        val repo = repository()
        val id = repo.createBoard(title("B"))
        repo.upsert(id, stroke("a"))
        assertEquals(listOf("a"), repo.observeBoards().first().single { it.id == id }.preview.map { it.id.value })
    }

    @Test
    fun `rename and import are stored at once`() = runTest {
        val repo = repository()
        val id = repo.createBoard(title("Old"))
        repo.rename(id, title("New"))
        val imported = repo.importBoard(title("Imported"), listOf(stroke("x"), stroke("y")))
        assertEquals("New", db.boardQueries.byId(id.value).executeAsOne().title)
        assertEquals(2, storedIds(imported).size)
    }

    @Test
    fun `demo boards are seeded once and deleted demos stay deleted`() = runTest {
        val seeder = DemoSeeder(db, now = { 0L })
        seeder.seedOnce()
        val seeded = db.boardQueries.allByEditedAt().executeAsList().size
        assertEquals(DemoContent.boards(0L).size, seeded)

        repository().delete(BoardId("quadratics"))
        seeder.seedOnce()
        val ids = db.boardQueries.allByEditedAt().executeAsList().map { it.id }
        assertEquals(seeded - 1, ids.size)
        assertTrue("quadratics" !in ids)
    }

    @Test
    fun `every demo item survives storage`() = runTest {
        DemoSeeder(db, now = { 0L }).seedOnce()
        val repo = repository()
        DemoContent.boards(0L).forEach { demo -> assertEquals(demo.items, repo.items(demo.id), demo.id.value) }
        assertTrue(logs.isEmpty(), logs.toString())
    }
}
