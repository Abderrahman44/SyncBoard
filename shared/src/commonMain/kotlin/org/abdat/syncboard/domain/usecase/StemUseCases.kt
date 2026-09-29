package org.abdat.syncboard.domain.usecase

import org.abdat.syncboard.domain.history.BoardEdit
import org.abdat.syncboard.domain.math.LatexValidator
import org.abdat.syncboard.domain.math.MathExpressionParser
import org.abdat.syncboard.domain.math.ParseResult
import org.abdat.syncboard.domain.model.Bounds
import org.abdat.syncboard.domain.model.FunctionGraph
import org.abdat.syncboard.domain.model.GraphCurve
import org.abdat.syncboard.domain.model.GraphViewport
import org.abdat.syncboard.domain.model.InkColor
import org.abdat.syncboard.domain.model.LatexFormula
import org.abdat.syncboard.domain.model.LatexIssue
import org.abdat.syncboard.domain.model.Point
import org.abdat.syncboard.domain.model.SyncBoardError

class ValidateLatexUseCase {
    operator fun invoke(source: String): LatexIssue? = LatexValidator.validate(source)
}

class ParseExpressionUseCase {
    operator fun invoke(source: String): ParseResult = MathExpressionParser.parse(source)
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
        validate(source)?.let { return Result.failure(SyncBoardError.InvalidFormula(it)) }
        return addItem(context) { id -> LatexFormula(id, source.trim(), Bounds.of(center, width, height), ink) }
    }
}

/** Inserts the grapher's current plot as one scalable object; invalid rows are left out. */
class InsertGraphUseCase(
    private val parse: ParseExpressionUseCase,
    private val addItem: AddItemUseCase,
) {
    suspend operator fun invoke(
        context: EditContext,
        curves: List<GraphCurve>,
        viewport: GraphViewport,
        center: Point,
        width: Float = 360f,
        height: Float = 270f,
    ): Result<BoardEdit.Added> {
        val valid = curves.filter { it.source.isNotBlank() && parse(it.source) is ParseResult.Success }
        if (valid.isEmpty()) return Result.failure(SyncBoardError.NothingToInsert())
        return addItem(context) { id -> FunctionGraph(id, valid, viewport, Bounds.of(center, width, height)) }
    }
}
