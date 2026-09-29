package org.abdat.syncboard.grapher.application

import org.abdat.syncboard.board.application.AddItemUseCase
import org.abdat.syncboard.board.application.EditContext
import org.abdat.syncboard.board.domain.BoardEdit
import org.abdat.syncboard.board.domain.FunctionGraph
import org.abdat.syncboard.board.domain.GraphCurve
import org.abdat.syncboard.board.domain.GraphViewport
import org.abdat.syncboard.grapher.domain.GraphError
import org.abdat.syncboard.grapher.domain.MathExpressionParser
import org.abdat.syncboard.grapher.domain.ParseResult
import org.abdat.syncboard.kernel.Bounds
import org.abdat.syncboard.kernel.Point

class ParseExpressionUseCase {
    operator fun invoke(source: String): ParseResult = MathExpressionParser.parse(source)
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
        if (valid.isEmpty()) return Result.failure(GraphError.NothingToInsert())
        return addItem(context) { id -> FunctionGraph(id, valid, viewport, Bounds.of(center, width, height)) }
    }
}
