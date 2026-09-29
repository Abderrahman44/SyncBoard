package org.abdat.syncboard.domain.usecase

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.abdat.syncboard.data.fake.InMemoryBoardRepository
import org.abdat.syncboard.domain.history.BoardEdit
import org.abdat.syncboard.domain.model.BoardId
import org.abdat.syncboard.domain.model.Bounds
import org.abdat.syncboard.domain.model.CanvasItem
import org.abdat.syncboard.domain.model.InkColor
import org.abdat.syncboard.domain.model.ItemId
import org.abdat.syncboard.domain.model.Point
import org.abdat.syncboard.domain.model.SyncBoardError
import org.abdat.syncboard.domain.model.TextItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class BoardUseCasesTest {

    private val boards = InMemoryBoardRepository(now = { 0L }, seed = false)
    private val board = BoardId("test")
    private val editable = EditContext(board, canEdit = true)
    private val readOnly = EditContext(board, canEdit = false)
    private val addItem = AddItemUseCase(boards)

    private fun label(id: ItemId, x: Float) = TextItem(id, "t", Bounds(x, 0f, x + 10f, 10f), InkColor.Black)

    private suspend fun items(): List<CanvasItem> = boards.observeBoard(board).first().items

    private suspend fun add(x: Float): CanvasItem = addItem(editable) { label(it, x) }.getOrThrow().item

    @Test
    fun `read-only students cannot add items`() = runTest {
        val error = addItem(readOnly) { label(it, 0f) }.exceptionOrNull()
        assertIs<SyncBoardError.ReadOnly>(error)
        assertTrue(items().isEmpty())
    }

    @Test
    fun `adding assigns a repository id`() = runTest {
        val item = addItem(editable) { label(it, 0f) }.getOrThrow().item
        assertNotEquals("", item.id.value)
        assertEquals(listOf(item), items())
    }

    @Test
    fun `delete reports the removed item and its index`() = runTest {
        add(0f)
        val second = add(20f)
        add(40f)
        val removed = DeleteItemUseCase(boards)(editable, second.id).getOrThrow()
        assertEquals(BoardEdit.Removed(second, 1), removed)
        assertEquals(2, items().size)
    }

    @Test
    fun `the eraser removes every touched item as one batch`() = runTest {
        val a = add(0f)
        val b = add(20f)
        val c = add(100f)
        val batch = EraseItemsUseCase(boards)(editable, items(), listOf(Point(5f, 5f), Point(25f, 5f)), radius = 1f).getOrThrow()
        assertEquals(BoardEdit.Batch(listOf(BoardEdit.Removed(a, 0), BoardEdit.Removed(b, 0))), batch)
        assertEquals(listOf(c), items())
    }

    @Test
    fun `undo and redo an added item`() = runTest {
        val edit = addItem(editable) { label(it, 0f) }.getOrThrow()
        val apply = ApplyEditUseCase(boards)
        apply.undo(editable, edit)
        assertTrue(items().isEmpty())
        apply.redo(editable, edit)
        assertEquals(listOf(edit.item), items())
    }

    @Test
    fun `undo a removal restores the item at its index`() = runTest {
        val a = add(0f)
        val b = add(20f)
        val c = add(40f)
        val edit = DeleteItemUseCase(boards)(editable, b.id).getOrThrow()!!
        val apply = ApplyEditUseCase(boards)
        apply.undo(editable, edit)
        assertEquals(listOf(a, b, c), items())
        apply.redo(editable, edit)
        assertEquals(listOf(a, c), items())
    }

    @Test
    fun `undo and redo a change`() = runTest {
        val before = add(0f)
        val after = before.translate(50f, 0f)
        UpdateItemUseCase(boards)(editable, after).getOrThrow()
        val edit = BoardEdit.Changed(before, after)
        val apply = ApplyEditUseCase(boards)
        apply.undo(editable, edit)
        assertEquals(listOf(before), items())
        apply.redo(editable, edit)
        assertEquals(listOf(after), items())
    }

    @Test
    fun `undo an eraser batch restores the original order`() = runTest {
        val a = add(0f)
        val b = add(20f)
        val c = add(40f)
        val batch = EraseItemsUseCase(boards)(editable, items(), listOf(Point(5f, 5f), Point(45f, 5f)), 1f).getOrThrow()!!
        assertEquals(listOf(b), items())
        ApplyEditUseCase(boards).undo(editable, batch)
        assertEquals(listOf(a, b, c), items())
    }

    @Test
    fun `duplicate offsets the copy by 24`() = runTest {
        val original = add(0f)
        val copy = DuplicateItemUseCase(addItem)(editable, original).getOrThrow().item
        assertNotEquals(original.id, copy.id)
        assertEquals(original.bounds.translate(24f, 24f), copy.bounds)
    }
}
