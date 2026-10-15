package org.abdat.syncboard.board.domain

/** A reversible change to a board, recorded after it has been applied. */
sealed interface BoardEdit {
    data class Added(val item: CanvasItem) : BoardEdit
    data class Removed(val item: CanvasItem, val index: Int) : BoardEdit
    data class Changed(val before: CanvasItem, val after: CanvasItem) : BoardEdit
    /** Several edits undone and redone as one step (e.g. an eraser pass). */
    data class Batch(val edits: List<BoardEdit>) : BoardEdit
}

/**
 * Local undo/redo stacks. Only the user's own edits are recorded, never remote ones. Edits from
 * the user's AI agent are the user's own and arrive grouped (board-undo spec, design D15).
 */
class EditHistory(private val limit: Int = BoardLimits().undoDepth) {
    private val undoStack = ArrayDeque<BoardEdit>()
    private val redoStack = ArrayDeque<BoardEdit>()

    /** The group of the top undo step while it may still grow; any other change closes it. */
    private var openGroup: Long? = null

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    fun record(edit: BoardEdit) {
        push(edit)
        openGroup = null
    }

    /** Merges [edit] into the top step when that step is the same open [group]; otherwise starts a step. */
    fun recordGrouped(edit: BoardEdit, group: Long) {
        val top = undoStack.lastOrNull()
        if (top != null && openGroup == group) {
            undoStack[undoStack.lastIndex] = BoardEdit.Batch(top.parts() + edit.parts())
            redoStack.clear()
        } else {
            push(edit)
        }
        openGroup = group
    }

    /** Pops the edit to revert; the caller applies its inverse. */
    fun undo(): BoardEdit? = undoStack.removeLastOrNull()?.also(redoStack::addLast).also { openGroup = null }

    /** Pops the edit to re-apply. */
    fun redo(): BoardEdit? = redoStack.removeLastOrNull()?.also(undoStack::addLast).also { openGroup = null }

    fun clear() {
        undoStack.clear()
        redoStack.clear()
        openGroup = null
    }

    private fun push(edit: BoardEdit) {
        undoStack.addLast(edit)
        if (undoStack.size > limit) undoStack.removeFirst()
        redoStack.clear()
    }

    private fun BoardEdit.parts(): List<BoardEdit> = if (this is BoardEdit.Batch) edits else listOf(this)
}
