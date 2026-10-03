package org.abdat.syncboard.latex.presentation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.abdat.syncboard.board.application.AddItemUseCase
import org.abdat.syncboard.board.data.InMemoryBoardRepository
import org.abdat.syncboard.latex.application.InsertFormulaUseCase
import org.abdat.syncboard.latex.application.ValidateLatexUseCase
import org.abdat.syncboard.latex.domain.LatexIssue

class LatexEditorViewModelTest {

    private val validate = ValidateLatexUseCase()
    private val viewModel = LatexEditorViewModel(
        validate,
        InsertFormulaUseCase(validate, AddItemUseCase(InMemoryBoardRepository(now = { 0L }, seed = false))),
    )

    private fun type(text: String) = viewModel.onAction(LatexEditorAction.TextChanged(text, text.length, text.length))

    @Test
    fun `a source over the length limit disables Insert and shows the issue`() {
        type("x".repeat(5_000))
        assertTrue(viewModel.state.value.canInsert)
        type("x".repeat(5_001))
        assertEquals(LatexIssue.TooLong(5_000), viewModel.state.value.visibleIssue)
        assertFalse(viewModel.state.value.canInsert)
    }
}
