package org.abdat.syncboard.domain.usecase

import kotlinx.coroutines.test.runTest
import org.abdat.syncboard.data.fake.InMemoryBoardRepository
import org.abdat.syncboard.domain.model.BoardId
import org.abdat.syncboard.domain.model.Bounds
import org.abdat.syncboard.domain.model.FunctionGraph
import org.abdat.syncboard.domain.model.GraphCurve
import org.abdat.syncboard.domain.model.GraphViewport
import org.abdat.syncboard.domain.model.InkColor
import org.abdat.syncboard.domain.model.LatexFormula
import org.abdat.syncboard.domain.model.LatexIssue
import org.abdat.syncboard.domain.model.Point
import org.abdat.syncboard.domain.model.SyncBoardError
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class StemUseCasesTest {

    private val boards = InMemoryBoardRepository(now = { 0L }, seed = false)
    private val context = EditContext(BoardId("test"), canEdit = true)
    private val addItem = AddItemUseCase(boards)
    private val insertFormula = InsertFormulaUseCase(ValidateLatexUseCase(), addItem)
    private val insertGraph = InsertGraphUseCase(ParseExpressionUseCase(), addItem)

    @Test
    fun `an invalid formula is not inserted`() = runTest {
        val error = insertFormula(context, "\\frac{1}{", InkColor.Black, Point(0f, 0f), 100f, 40f).exceptionOrNull()
        assertEquals(LatexIssue.MissingClosingBrace(1), assertIs<SyncBoardError.InvalidFormula>(error).issue)
    }

    @Test
    fun `a formula is centred on the given point at the given size`() = runTest {
        val item = insertFormula(context, " x^2 ", InkColor.Blue, Point(100f, 50f), 80f, 40f).getOrThrow().item
        val formula = assertIs<LatexFormula>(item)
        assertEquals("x^2", formula.source)
        assertEquals(InkColor.Blue, formula.ink)
        assertEquals(Bounds(60f, 30f, 140f, 70f), formula.bounds)
    }

    @Test
    fun `a graph with no valid curve is not inserted`() = runTest {
        val curves = listOf(GraphCurve("", InkColor.Red), GraphCurve("x^^2", InkColor.Blue))
        val error = insertGraph(context, curves, GraphViewport(), Point(0f, 0f)).exceptionOrNull()
        assertIs<SyncBoardError.NothingToInsert>(error)
    }

    @Test
    fun `a graph keeps only the valid curves`() = runTest {
        val curves = listOf(GraphCurve("x^2", InkColor.Red), GraphCurve("x^^2", InkColor.Blue), GraphCurve(" ", InkColor.Green))
        val graph = assertIs<FunctionGraph>(insertGraph(context, curves, GraphViewport(), Point(0f, 0f)).getOrThrow().item)
        assertEquals(listOf(GraphCurve("x^2", InkColor.Red)), graph.curves)
    }
}
