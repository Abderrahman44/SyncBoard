package org.abdat.syncboard.domain.history

import org.abdat.syncboard.domain.model.CanvasItem

/** A reversible change to a board, recorded after it has been applied. */
sealed interface BoardEdit {
    data class Added(val item: CanvasItem) : BoardEdit
    data class Removed(val item: CanvasItem, val index: Int) : BoardEdit
    data class Changed(val before: CanvasItem, val after: CanvasItem) : BoardEdit
    /** Several edits undone and redone as one step (e.g. an eraser pass). */
    data class Batch(val edits: List<BoardEdit>) : BoardEdit
}

/** Local undo/redo stacks. Only the user's own edits are recorded, never remote ones. */
class EditHistory(private val limit: Int = 100) {
    private val undoStack = ArrayDeque<BoardEdit>()
    private val redoStack = ArrayDeque<BoardEdit>()

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    fun record(edit: BoardEdit) {
        undoStack.addLast(edit)
        if (undoStack.size > limit) undoStack.removeFirst()
        redoStack.clear()
    }

    /** Pops the edit to revert; the caller applies its inverse. */
    fun undo(): BoardEdit? = undoStack.removeLastOrNull()?.also(redoStack::addLast)

    /** Pops the edit to re-apply. */
    fun redo(): BoardEdit? = redoStack.removeLastOrNull()?.also(undoStack::addLast)

    fun clear() {
        undoStack.clear()
        redoStack.clear()
    }
}
