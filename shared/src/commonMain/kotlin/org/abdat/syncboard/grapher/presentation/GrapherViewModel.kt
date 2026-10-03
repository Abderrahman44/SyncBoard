package org.abdat.syncboard.grapher.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.abdat.syncboard.board.application.EditContext
import org.abdat.syncboard.board.domain.BoardEdit
import org.abdat.syncboard.board.domain.BoardLimits
import org.abdat.syncboard.board.domain.GraphCurve
import org.abdat.syncboard.board.domain.GraphViewport
import org.abdat.syncboard.grapher.application.InsertGraphUseCase
import org.abdat.syncboard.grapher.application.ParseExpressionUseCase
import org.abdat.syncboard.grapher.domain.MathExpression
import org.abdat.syncboard.grapher.domain.ParseResult
import org.abdat.syncboard.kernel.InkColor
import org.abdat.syncboard.kernel.Point

data class ExpressionRowUi(
    val id: Int,
    val source: String,
    val ink: InkColor,
    /** Compiled function, or `null` while the row is empty or invalid. */
    val expression: MathExpression? = null,
    val error: String? = null,
)

data class GrapherUiState(
    val rows: ImmutableList<ExpressionRowUi> = persistentListOf(),
    val viewport: GraphViewport = GraphViewport(),
    val isInserting: Boolean = false,
    /** One row per graph curve, so the row count follows [BoardLimits.maxGraphCurves]. */
    val maxRows: Int = BoardLimits().maxGraphCurves,
) {
    val canAddRow: Boolean get() = rows.size < maxRows
    val canInsert: Boolean get() = !isInserting && rows.any { it.expression != null }
}

sealed interface GrapherEvent {
    data class Inserted(val edit: BoardEdit.Added) : GrapherEvent
}

sealed interface GrapherAction {
    data object AddRow : GrapherAction
    data class RemoveRow(val id: Int) : GrapherAction
    data class ChangeSource(val id: Int, val source: String) : GrapherAction
    data object ZoomIn : GrapherAction
    data object ZoomOut : GrapherAction
    data object ResetView : GrapherAction
    data class Insert(val context: EditContext, val center: Point) : GrapherAction
}

class GrapherViewModel(
    private val parse: ParseExpressionUseCase,
    private val insertGraph: InsertGraphUseCase,
    limits: BoardLimits = BoardLimits(),
) : ViewModel() {

    private var nextId = 0

    private val mutableState = MutableStateFlow(
        GrapherUiState(rows = persistentListOf(row("x^2 + 1", InkColor.Red)), maxRows = limits.maxGraphCurves),
    )
    val state: StateFlow<GrapherUiState> = mutableState.asStateFlow()

    private val eventChannel = Channel<GrapherEvent>(Channel.BUFFERED)
    val events: Flow<GrapherEvent> = eventChannel.receiveAsFlow()

    fun onAction(action: GrapherAction) {
        when (action) {
            GrapherAction.AddRow -> mutableState.update { state ->
                if (!state.canAddRow) state
                else state.copy(rows = (state.rows + row("", nextInk(state.rows))).toImmutableList())
            }
            is GrapherAction.RemoveRow -> mutableState.update { state ->
                state.copy(rows = state.rows.filterNot { it.id == action.id }.toImmutableList())
            }
            is GrapherAction.ChangeSource -> mutableState.update { state ->
                state.copy(rows = state.rows.map { if (it.id == action.id) compile(it.copy(source = action.source)) else it }.toImmutableList())
            }
            GrapherAction.ZoomIn -> mutableState.update { it.copy(viewport = it.viewport.zoom(0.8)) }
            GrapherAction.ZoomOut -> mutableState.update { it.copy(viewport = it.viewport.zoom(1.25)) }
            GrapherAction.ResetView -> mutableState.update { it.copy(viewport = GraphViewport()) }
            is GrapherAction.Insert -> insert(action)
        }
    }

    private fun insert(action: GrapherAction.Insert) {
        val current = mutableState.value
        if (!current.canInsert) return
        mutableState.update { it.copy(isInserting = true) }
        viewModelScope.launch {
            val curves = current.rows.map { GraphCurve(it.source, it.ink) }
            insertGraph(action.context, curves, current.viewport, action.center)
                .onSuccess { edit -> eventChannel.send(GrapherEvent.Inserted(edit)) }
            mutableState.update { it.copy(isInserting = false) }
        }
    }

    private fun row(source: String, ink: InkColor) = compile(ExpressionRowUi(nextId++, source, ink))

    /** A bad row shows its own error while the other curves keep plotting (app-screens spec). */
    private fun compile(row: ExpressionRowUi): ExpressionRowUi {
        if (row.source.isBlank()) return row.copy(expression = null, error = null)
        return when (val result = parse(row.source)) {
            is ParseResult.Success -> row.copy(expression = result.expression, error = null)
            is ParseResult.Failure -> row.copy(expression = null, error = "${result.message} at position ${result.position}")
        }
    }

    private fun nextInk(rows: List<ExpressionRowUi>): InkColor =
        CURVE_INKS.firstOrNull { ink -> rows.none { it.ink == ink } } ?: CURVE_INKS[rows.size % CURVE_INKS.size]

    private companion object {
        val CURVE_INKS = listOf(InkColor.Red, InkColor.Blue, InkColor.Purple, InkColor.Green, InkColor.Amber, InkColor.Black)
    }
}
