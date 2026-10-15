package org.abdat.syncboard.assistant.application

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import org.abdat.syncboard.assistant.domain.AiPolicy
import org.abdat.syncboard.board.domain.BoardEdit
import org.abdat.syncboard.kernel.BoardId

/** One AI edit for the open board's undo history; edits with the same [group] form one step. */
data class AiEdit(val boardId: BoardId, val edit: BoardEdit, val group: Long)

/**
 * Groups AI edits into "answers" for undo (board-undo spec, design D15): a new group starts after
 * [AiPolicy.groupWindowMillis] without AI edits, or when the board changes.
 */
class AiEditJournal(private val policy: AiPolicy, private val now: () -> Long) {

    private val mutableEdits = MutableSharedFlow<AiEdit>(extraBufferCapacity = 64)
    val edits: SharedFlow<AiEdit> = mutableEdits.asSharedFlow()

    private var group = 0L
    private var lastBoard: BoardId? = null
    private var lastAt = Long.MIN_VALUE

    fun record(boardId: BoardId, edit: BoardEdit) {
        val t = now()
        if (boardId != lastBoard || t - lastAt > policy.groupWindowMillis) group++
        lastBoard = boardId
        lastAt = t
        mutableEdits.tryEmit(AiEdit(boardId, edit, group))
    }
}
