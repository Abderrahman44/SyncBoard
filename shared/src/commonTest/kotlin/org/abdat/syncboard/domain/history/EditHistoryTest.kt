package org.abdat.syncboard.domain.history

import org.abdat.syncboard.domain.model.Bounds
import org.abdat.syncboard.domain.model.InkColor
import org.abdat.syncboard.domain.model.ItemId
import org.abdat.syncboard.domain.model.TextItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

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
}
