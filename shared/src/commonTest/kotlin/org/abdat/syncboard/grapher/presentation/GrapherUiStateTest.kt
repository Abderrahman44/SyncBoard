package org.abdat.syncboard.grapher.presentation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.collections.immutable.toImmutableList
import org.abdat.syncboard.board.domain.BoardLimits
import org.abdat.syncboard.kernel.InkColor

class GrapherUiStateTest {

    private fun state(rowCount: Int) = GrapherUiState(rows = List(rowCount) { ExpressionRowUi(it, "x", InkColor.Red) }.toImmutableList())

    @Test
    fun `the row limit is the graph curve limit`() {
        assertEquals(BoardLimits().maxGraphCurves, GrapherUiState().maxRows)
    }

    @Test
    fun `rows can be added up to the curve limit`() {
        assertTrue(state(5).canAddRow)
        assertFalse(state(6).canAddRow)
    }
}
