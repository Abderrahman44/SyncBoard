package org.abdat.syncboard.grapher.application

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlinx.coroutines.test.runTest
import org.abdat.syncboard.board.application.AddItemUseCase
import org.abdat.syncboard.board.application.EditContext
import org.abdat.syncboard.board.data.InMemoryBoardRepository
import org.abdat.syncboard.board.domain.FunctionGraph
import org.abdat.syncboard.board.domain.GraphCurve
import org.abdat.syncboard.board.domain.GraphViewport
import org.abdat.syncboard.grapher.domain.GraphError
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.InkColor
import org.abdat.syncboard.kernel.Point

class GrapherUseCasesTest {

    private val boards = InMemoryBoardRepository(now = { 0L }, seed = false)
    private val context = EditContext(BoardId("test"), canEdit = true)
    private val insertGraph = InsertGraphUseCase(ParseExpressionUseCase(), AddItemUseCase(boards))

    @Test
    fun `a graph with no valid curve is not inserted`() = runTest {
        val curves = listOf(GraphCurve("", InkColor.Red), GraphCurve("x^^2", InkColor.Blue))
        val error = insertGraph(context, curves, GraphViewport(), Point(0f, 0f)).exceptionOrNull()
        assertIs<GraphError.NothingToInsert>(error)
    }

    @Test
    fun `a graph keeps only the valid curves`() = runTest {
        val curves = listOf(GraphCurve("x^2", InkColor.Red), GraphCurve("x^^2", InkColor.Blue), GraphCurve(" ", InkColor.Green))
        val graph = assertIs<FunctionGraph>(insertGraph(context, curves, GraphViewport(), Point(0f, 0f)).getOrThrow().item)
        assertEquals(listOf(GraphCurve("x^2", InkColor.Red)), graph.curves)
    }
}
