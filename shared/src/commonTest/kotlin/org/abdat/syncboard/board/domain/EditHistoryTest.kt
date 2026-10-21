package org.abdat.syncboard.board.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.abdat.syncboard.kernel.Bounds
import org.abdat.syncboard.kernel.InkColor
import org.abdat.syncboard.kernel.ItemId

class EditHistoryTest {

    private fun added(n: Int) = BoardEdit.Added(TextItem(ItemId("$n"), "$n", Bounds(0f, 0f, 1f, 1f), InkColor.Black))

    @Test
    fun `undo and redo follow stack order`() {
        val history = EditHistory()
        history.record(added(1))
        history.record(added(2))
        assertEquals(added(2), history.undo())
        assertEquals(added(1), history.undo())
        assertNull(history.undo())
        assertEquals(added(1), history.redo())
        assertEquals(added(2), history.redo())
        assertNull(history.redo())
    }

    @Test
    fun `a new edit clears redo`() {
        val history = EditHistory()
        history.record(added(1))
        history.undo()
        assertTrue(history.canRedo)
        history.record(added(2))
        assertFalse(history.canRedo)
    }

    @Test
    fun `limit drops the oldest edit`() {
        val history = EditHistory(limit = 2)
        (1..3).forEach { history.record(added(it)) }
        assertEquals(added(3), history.undo())
        assertEquals(added(2), history.undo())
        assertNull(history.undo())
    }

    @Test
    fun `the default history keeps the last 100 of 101 edits`() {
        val history = EditHistory()
        (1..101).forEach { history.record(added(it)) }
        (101 downTo 2).forEach { assertEquals(added(it), history.undo()) }
        assertNull(history.undo())
    }

    @Test
    fun `flags reflect the stacks`() {
        val history = EditHistory()
        assertFalse(history.canUndo)
        assertFalse(history.canRedo)
        history.record(added(1))
        assertTrue(history.canUndo)
        history.undo()
        assertFalse(history.canUndo)
        assertTrue(history.canRedo)
        history.clear()
        assertFalse(history.canRedo)
    }

    @Test
    fun `grouped edits merge into one step until another edit closes the group`() {
        val history = EditHistory()
        history.recordGrouped(added(1), group = 7)
        history.recordGrouped(added(2), group = 7)
        history.record(added(3))
        history.recordGrouped(added(4), group = 7)
        assertEquals(added(4), history.undo())
        assertEquals(added(3), history.undo())
        assertEquals(BoardEdit.Batch(listOf(added(1), added(2))), history.undo())
        assertNull(history.undo())
    }

    @Test
    fun `a new group starts a new step and a batch is flattened when merged`() {
        val history = EditHistory()
        history.recordGrouped(BoardEdit.Batch(listOf(added(1), added(2))), group = 1)
        history.recordGrouped(added(3), group = 1)
        history.recordGrouped(added(4), group = 2)
        assertEquals(added(4), history.undo())
        assertEquals(BoardEdit.Batch(listOf(added(1), added(2), added(3))), history.undo())
    }

    @Test
    fun `undo closes the group and grouped steps count toward the depth`() {
        val history = EditHistory(limit = 2)
        history.recordGrouped(added(1), group = 1)
        history.undo()
        history.recordGrouped(added(2), group = 1)
        assertEquals(added(2), history.undo())
        history.recordGrouped(added(3), group = 1)
        history.recordGrouped(added(4), group = 2)
        history.recordGrouped(added(5), group = 3)
        assertEquals(added(5), history.undo())
        assertEquals(added(4), history.undo())
        assertNull(history.undo())
    }
}
