package org.abdat.syncboard.latex.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.collections.immutable.ImmutableList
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
import org.abdat.syncboard.kernel.InkColor
import org.abdat.syncboard.kernel.Point
import org.abdat.syncboard.latex.application.InsertFormulaUseCase
import org.abdat.syncboard.latex.application.ValidateLatexUseCase
import org.abdat.syncboard.latex.domain.LatexIssue
import org.abdat.syncboard.latex.domain.MathSymbol
import org.abdat.syncboard.latex.domain.MathSymbols
import org.abdat.syncboard.latex.domain.SymbolCategory

data class LatexEditorUiState(
    val text: String = "",
    val selectionStart: Int = 0,
    val selectionEnd: Int = 0,
    val ink: InkColor = InkColor.Black,
    val category: SymbolCategory = SymbolCategory.Greek,
    val symbols: ImmutableList<MathSymbol> = symbolsFor(SymbolCategory.Greek),
    /** `null` when the source is valid. [LatexIssue.Empty] is not shown as an error. */
    val issue: LatexIssue? = LatexIssue.Empty,
    /** The preview keeps showing the last valid source while the user fixes an error. */
    val previewSource: String = "",
    val isInserting: Boolean = false,
) {
    val canInsert: Boolean get() = issue == null && !isInserting
    val visibleIssue: LatexIssue? get() = issue.takeUnless { it == LatexIssue.Empty }
}

sealed interface LatexEditorAction {
    data class TextChanged(val text: String, val selectionStart: Int, val selectionEnd: Int) : LatexEditorAction
    data class InsertSymbol(val symbol: MathSymbol) : LatexEditorAction
    data class SelectCategory(val category: SymbolCategory) : LatexEditorAction
    data class SelectInk(val ink: InkColor) : LatexEditorAction
    /** [width]/[height] are the measured size of the rendered formula in board units. */
    data class Insert(val context: EditContext, val center: Point, val width: Float, val height: Float) : LatexEditorAction
}

sealed interface LatexEditorEvent {
    data class Inserted(val edit: BoardEdit.Added) : LatexEditorEvent
}

class LatexEditorViewModel(
    private val validate: ValidateLatexUseCase,
    private val insertFormula: InsertFormulaUseCase,
) : ViewModel() {

    private val mutableState = MutableStateFlow(LatexEditorUiState())
    val state: StateFlow<LatexEditorUiState> = mutableState.asStateFlow()

    private val eventChannel = Channel<LatexEditorEvent>(Channel.BUFFERED)
    val events: Flow<LatexEditorEvent> = eventChannel.receiveAsFlow()

    fun onAction(action: LatexEditorAction) {
        when (action) {
            is LatexEditorAction.TextChanged -> setText(action.text, action.selectionStart, action.selectionEnd)
            is LatexEditorAction.InsertSymbol -> insertSymbol(action.symbol)
            is LatexEditorAction.SelectCategory -> mutableState.update {
                it.copy(category = action.category, symbols = symbolsFor(action.category))
            }
            is LatexEditorAction.SelectInk -> mutableState.update { it.copy(ink = action.ink) }
            is LatexEditorAction.Insert -> insert(action)
        }
    }

    private fun setText(text: String, start: Int, end: Int) {
        val issue = validate(text)
        mutableState.update {
            it.copy(
                text = text,
                selectionStart = start,
                selectionEnd = end,
                issue = issue,
                previewSource = if (issue == null) text else it.previewSource,
            )
        }
    }

    /** Replaces the selection; commands with `{}` put the cursor inside the first pair of braces. */
    private fun insertSymbol(symbol: MathSymbol) {
        val current = mutableState.value
        val start = minOf(current.selectionStart, current.selectionEnd).coerceIn(0, current.text.length)
        val end = maxOf(current.selectionStart, current.selectionEnd).coerceIn(0, current.text.length)
        val text = current.text.replaceRange(start, end, symbol.latex)
        val braces = symbol.latex.indexOf("{}")
        val cursor = start + if (braces >= 0) braces + 1 else symbol.latex.length
        setText(text, cursor, cursor)
    }

    private fun insert(action: LatexEditorAction.Insert) {
        val current = mutableState.value
        if (!current.canInsert) return
        mutableState.update { it.copy(isInserting = true) }
        viewModelScope.launch {
            insertFormula(action.context, current.text, current.ink, action.center, action.width, action.height)
                .onSuccess { edit ->
                    mutableState.value = LatexEditorUiState(ink = current.ink, category = current.category, symbols = current.symbols)
                    eventChannel.send(LatexEditorEvent.Inserted(edit))
                }
                .onFailure { mutableState.update { it.copy(isInserting = false) } }
        }
    }
}

private fun symbolsFor(category: SymbolCategory): ImmutableList<MathSymbol> =
    MathSymbols.byCategory[category].orEmpty().toImmutableList()
