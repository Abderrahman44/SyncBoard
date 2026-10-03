package org.abdat.syncboard.board.application

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.abdat.syncboard.board.data.InMemoryBoardRepository
import org.abdat.syncboard.board.domain.BoardEdit
import org.abdat.syncboard.board.domain.CanvasItem
import org.abdat.syncboard.board.domain.EditHistory
import org.abdat.syncboard.board.domain.TextItem
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.Bounds
import org.abdat.syncboard.kernel.InkColor
import org.abdat.syncboard.kernel.Point

/** Another user's edits are simulated by writing to the repository directly, without recording them. */
class ApplyEditUseCaseTest {

    private val boards = InMemoryBoardRepository(now = { 0L }, seed = false)
    private val board = BoardId("test")
    private val context = EditContext(board, canEdit = true)
    private val addItem = AddItemUseCase(boards)
    private val updateItem = UpdateItemUseCase(boards)
    private val applyEdit = ApplyEditUseCase(boards)
    private val history = EditHistory()

    private suspend fun items(): List<CanvasItem> = boards.observeBoard(board).first().items

    private suspend fun add(x: Float): CanvasItem {
        val edit = addItem(context) { TextItem(it, "t", Bounds(x, 0f, x + 10f, 10f), InkColor.Black) }.getOrThrow()
        history.record(edit)
        return edit.item
    }

    private suspend fun change(before: CanvasItem, after: CanvasItem): CanvasItem {
        updateItem(context, after).getOrThrow()
        history.record(BoardEdit.Changed(before, after))
        return after
    }

    private suspend fun undo() = applyEdit.undo(context, history.undo()!!)

    private suspend fun redo() = applyEdit.redo(context, history.redo()!!)

    @Test
    fun `undo a move nobody else touched`() = runTest {
        val item = add(0f)
        change(item, item.translate(50f, 0f))
        undo().getOrThrow()
        assertEquals(listOf(item), items())
    }

    @Test
    fun `redo a move nobody else touched`() = runTest {
        val item = add(0f)
        val moved = change(item, item.translate(50f, 0f))
        undo().getOrThrow()
        redo().getOrThrow()
        assertEquals(listOf(moved), items())
    }

    @Test
    fun `undo keeps a version someone else made since and then moves on`() = runTest {
        val item = add(0f)
        val recolored = change(item, item.recolor(InkColor.Red))
        val theirs = recolored.translate(0f, 30f)
        boards.upsert(board, theirs)

        assertTrue(undo().isSuccess)
        assertEquals(listOf(theirs), items())
        assertIs<BoardEdit.Added>(history.undo(), "the next undo is the earlier step")
    }

    @Test
    fun `undo an add after someone else deleted the item`() = runTest {
        val item = add(0f)
        val other = add(20f)
        boards.remove(board, item.id)

        assertTrue(applyEdit.undo(context, BoardEdit.Added(item)).isSuccess)
        assertEquals(listOf(other), items())
    }

    @Test
    fun `undo an erase restores only the items still missing`() = runTest {
        val first = add(0f)
        val second = add(20f)
        val third = add(40f)
        val erased = EraseItemsUseCase(boards)(context, items(), listOf(Point(5f, 5f), Point(25f, 5f), Point(45f, 5f)), radius = 1f)
            .getOrThrow()!!
        history.record(erased)
        assertTrue(items().isEmpty())
        val readded = second.recolor(InkColor.Green)
        boards.upsert(board, readded)

        undo().getOrThrow()
        assertEquals(setOf(first, readded, third), items().toSet())
    }

    @Test
    fun `redo keeps a change someone else made after the undo`() = runTest {
        val item = add(0f)
        change(item, item.translate(50f, 0f))
        undo().getOrThrow()
        val theirs = item.recolor(InkColor.Blue)
        boards.upsert(board, theirs)

        assertTrue(redo().isSuccess)
        assertEquals(listOf(theirs), items())
    }
}
