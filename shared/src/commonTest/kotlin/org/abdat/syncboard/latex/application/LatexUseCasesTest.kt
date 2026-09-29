package org.abdat.syncboard.latex.application

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlinx.coroutines.test.runTest
import org.abdat.syncboard.board.application.AddItemUseCase
import org.abdat.syncboard.board.application.EditContext
import org.abdat.syncboard.board.data.InMemoryBoardRepository
import org.abdat.syncboard.board.domain.LatexFormula
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.Bounds
import org.abdat.syncboard.kernel.InkColor
import org.abdat.syncboard.kernel.Point
import org.abdat.syncboard.latex.domain.FormulaError
import org.abdat.syncboard.latex.domain.LatexIssue

class LatexUseCasesTest {

    private val boards = InMemoryBoardRepository(now = { 0L }, seed = false)
    private val context = EditContext(BoardId("test"), canEdit = true)
    private val insertFormula = InsertFormulaUseCase(ValidateLatexUseCase(), AddItemUseCase(boards))

    @Test
    fun `an invalid formula is not inserted`() = runTest {
        val error = insertFormula(context, "\\frac{1}{", InkColor.Black, Point(0f, 0f), 100f, 40f).exceptionOrNull()
        assertEquals(LatexIssue.MissingClosingBrace(1), assertIs<FormulaError.Invalid>(error).issue)
    }

    @Test
    fun `a formula is centred on the given point at the given size`() = runTest {
        val item = insertFormula(context, " x^2 ", InkColor.Blue, Point(100f, 50f), 80f, 40f).getOrThrow().item
        val formula = assertIs<LatexFormula>(item)
        assertEquals("x^2", formula.source)
        assertEquals(InkColor.Blue, formula.ink)
        assertEquals(Bounds(60f, 30f, 140f, 70f), formula.bounds)
    }
}
