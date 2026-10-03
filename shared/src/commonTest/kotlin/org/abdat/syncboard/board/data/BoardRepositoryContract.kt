package org.abdat.syncboard.board.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.abdat.syncboard.board.application.BoardLibrary
import org.abdat.syncboard.board.application.BoardRepository
import org.abdat.syncboard.board.domain.BoardTitle
import org.abdat.syncboard.board.domain.CanvasItem
import org.abdat.syncboard.board.domain.FreehandStroke
import org.abdat.syncboard.board.domain.IndexedItem
import org.abdat.syncboard.board.domain.StrokeWidth
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.InkColor
import org.abdat.syncboard.kernel.ItemId
import org.abdat.syncboard.kernel.Point

/**
 * Behavior every [BoardRepository] + [BoardLibrary] adapter must share. Run by
 * [InMemoryBoardRepositoryTest] and [SqlDelightBoardRepositoryTest].
 */
abstract class BoardRepositoryContract {

    class Subject(val boards: BoardRepository, val library: BoardLibrary)

    /** A fresh, empty adapter whose clock is [now]. Called once per test, inside [runTest]. */
    abstract fun TestScope.subject(now: () -> Long): Subject

    private var clock = 1_000L

    private fun contract(block: suspend Subject.() -> Unit) = runTest {
        val subject = subject { clock }
        subject.block()
    }

    protected fun title(raw: String) = BoardTitle.parse(raw).getOrThrow()

    protected fun stroke(id: String, x: Float = 0f) =
        FreehandStroke(ItemId(id), listOf(Point(x, 0f), Point(x + 1f, 1f)), InkColor.Black, StrokeWidth.Thin)

    private suspend fun Subject.items(id: BoardId) = boards.observeBoard(id).first().items

    private suspend fun Subject.ids(id: BoardId) = items(id).map { it.id.value }

    @Test
    fun `a created board is listed with its title`() = contract {
        val id = boards.createBoard(title("Algebra"))
        val summary = boards.observeBoards().first().single { it.id == id }
        assertEquals("Algebra", summary.title.value)
        assertEquals(emptyList(), items(id))
    }

    @Test
    fun `boards are listed newest edit first`() = contract {
        val a = boards.createBoard(title("A"))
        clock += 10
        val b = boards.createBoard(title("B"))
        assertEquals(listOf(b, a), boards.observeBoards().first().map { it.id })
        clock += 10
        boards.upsert(a, stroke("s1"))
        assertEquals(listOf(a, b), boards.observeBoards().first().map { it.id })
    }

    @Test
    fun `upsert appends new items and replaces existing ones in place`() = contract {
        val id = boards.createBoard(title("B"))
        boards.upsert(id, stroke("s1"))
        boards.upsert(id, stroke("s2"))
        boards.upsert(id, stroke("s1", x = 50f))
        assertEquals(listOf("s1", "s2"), ids(id))
        assertEquals(stroke("s1", x = 50f), items(id).first())
    }

    @Test
    fun `insert puts an item at an index and clamps out-of-range indexes`() = contract {
        val id = boards.createBoard(title("B"))
        boards.upsert(id, stroke("a"))
        boards.upsert(id, stroke("c"))
        boards.insert(id, stroke("b"), 1)
        boards.insert(id, stroke("z"), 99)
        boards.insert(id, stroke("first"), -3)
        assertEquals(listOf("first", "a", "b", "c", "z"), ids(id))
    }

    @Test
    fun `remove returns the item and its index`() = contract {
        val id = boards.createBoard(title("B"))
        listOf("a", "b", "c").forEach { boards.upsert(id, stroke(it)) }
        assertEquals(IndexedItem(1, stroke("b")), boards.remove(id, ItemId("b")))
        assertNull(boards.remove(id, ItemId("missing")))
        assertEquals(listOf("a", "c"), ids(id))
    }

    @Test
    fun `move to edge reorders one item`() = contract {
        val id = boards.createBoard(title("B"))
        listOf("a", "b", "c").forEach { boards.upsert(id, stroke(it)) }
        boards.moveToEdge(id, ItemId("a"), toFront = true)
        assertEquals(listOf("b", "c", "a"), ids(id))
        boards.moveToEdge(id, ItemId("c"), toFront = false)
        assertEquals(listOf("c", "b", "a"), ids(id))
    }

    @Test
    fun `an unknown board observes as empty and untitled`() = contract {
        val content = boards.observeBoard(BoardId("nope")).first()
        assertEquals(BoardTitle.UNTITLED, content.title)
        assertTrue(content.items.isEmpty())
    }

    @Test
    fun `session boards are hidden from the library`() = contract {
        val session = BoardId(InMemoryBoardRepository.SESSION_BOARD_PREFIX + "x")
        boards.upsert(session, stroke("s1"))
        assertTrue(boards.observeBoards().first().none { it.id == session })
        assertEquals(listOf("s1"), ids(session))
    }

    @Test
    fun `previews keep only the top items of a large board`() = contract {
        val id = boards.createBoard(title("Big"))
        repeat(PREVIEW_ITEMS + 5) { boards.upsert(id, stroke("s$it")) }
        val preview = boards.observeBoards().first().single { it.id == id }.preview
        assertEquals(PREVIEW_ITEMS, preview.size)
        assertEquals("s${PREVIEW_ITEMS + 4}", preview.last().id.value)
        assertEquals("s5", preview.first().id.value)
    }

    @Test
    fun `rename changes the title everywhere`() = contract {
        val id = boards.createBoard(title("Old"))
        library.rename(id, title("New"))
        assertEquals("New", boards.observeBoards().first().single { it.id == id }.title.value)
        assertEquals("New", boards.observeBoard(id).first().title.value)
    }

    @Test
    fun `duplicate copies items under fresh ids and stays independent`() = contract {
        val id = boards.createBoard(title("Vectors"))
        listOf("a", "b").forEach { boards.upsert(id, stroke(it, x = it.length.toFloat())) }
        val copy = library.duplicate(id, title("Vectors (copy)"))
        assertNotEquals(id, copy)
        val copied = items(copy)
        assertEquals(items(id).map { it.withId(ItemId("x")) }, copied.map { it.withId(ItemId("x")) })
        assertTrue(copied.none { it.id.value in setOf("a", "b") })
        boards.upsert(copy, stroke("extra"))
        assertEquals(listOf("a", "b"), ids(id))
        assertEquals("Vectors (copy)", boards.observeBoards().first().single { it.id == copy }.title.value)
    }

    @Test
    fun `delete removes the board`() = contract {
        val keep = boards.createBoard(title("Keep"))
        val gone = boards.createBoard(title("Gone"))
        boards.upsert(gone, stroke("s1"))
        library.delete(gone)
        assertEquals(listOf(keep), boards.observeBoards().first().map { it.id })
        assertNull(library.content(gone))
    }

    @Test
    fun `content returns the current board or null`() = contract {
        val id = boards.createBoard(title("B"))
        boards.upsert(id, stroke("s1"))
        assertEquals(listOf<CanvasItem>(stroke("s1")), library.content(id)?.items)
        assertNull(library.content(BoardId("missing")))
    }

    @Test
    fun `import creates a new board with fresh item ids`() = contract {
        val first = library.importBoard(title("Imported"), listOf(stroke("dup"), stroke("dup", x = 9f)))
        val second = library.importBoard(title("Imported"), listOf(stroke("dup")))
        assertNotEquals(first, second)
        val imported = items(first)
        assertEquals(2, imported.size)
        assertEquals(2, imported.map { it.id }.toSet().size)
        assertTrue(imported.none { it.id.value == "dup" })
        assertEquals(9f, (imported[1] as FreehandStroke).points.first().x)
    }
}
