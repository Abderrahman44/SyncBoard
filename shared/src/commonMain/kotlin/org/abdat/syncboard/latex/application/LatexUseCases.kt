package org.abdat.syncboard.latex.application

import org.abdat.syncboard.board.application.AddItemUseCase
import org.abdat.syncboard.board.application.EditContext
import org.abdat.syncboard.board.domain.BoardEdit
import org.abdat.syncboard.board.domain.LatexFormula
import org.abdat.syncboard.kernel.Bounds
import org.abdat.syncboard.kernel.InkColor
import org.abdat.syncboard.kernel.Point
import org.abdat.syncboard.latex.domain.FormulaError
import org.abdat.syncboard.latex.domain.LatexIssue
import org.abdat.syncboard.latex.domain.LatexValidator

class ValidateLatexUseCase {
    operator fun invoke(source: String): LatexIssue? = LatexValidator.validate(source)
}

/** Inserts a validated formula centred on [center]; [width]/[height] come from the renderer's measurement. */
class InsertFormulaUseCase(
    private val validate: ValidateLatexUseCase,
    private val addItem: AddItemUseCase,
) {
    suspend operator fun invoke(
        context: EditContext,
        source: String,
        ink: InkColor,
        center: Point,
        width: Float,
        height: Float,
    ): Result<BoardEdit.Added> {
        validate(source)?.let { return Result.failure(FormulaError.Invalid(it)) }
        return addItem(context) { id -> LatexFormula(id, source.trim(), Bounds.of(center, width, height), ink) }
    }
}
