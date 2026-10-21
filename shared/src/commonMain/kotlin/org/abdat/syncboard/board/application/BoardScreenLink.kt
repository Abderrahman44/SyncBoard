package org.abdat.syncboard.board.application

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import org.abdat.syncboard.board.domain.BoardEdit
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.Bounds
import org.abdat.syncboard.kernel.SessionId

/** An edit made on the user's behalf; edits with the same [group] are one undo step (board-undo spec). */
data class DelegatedEdit(val edit: BoardEdit, val group: Long)

/**
 * What the Board screen tells other features, and what they hand back to it. Board tools need to
 * know which board is open and what part of it shows (board-tools spec), and their edits belong
 * in the user's undo history. The board feature knows nothing of who implements this.
 */
interface BoardScreenLink {
    fun shown(boardId: BoardId, sessionId: SessionId?)

    /** The world rectangle on screen; called at most every 250 ms while it changes. */
    fun viewed(boardId: BoardId, visibleArea: Bounds)

    fun hidden(boardId: BoardId)

    fun delegatedEdits(boardId: BoardId): Flow<DelegatedEdit>

    /** Nobody is listening: previews, tests, and platforms without board tools. */
    object None : BoardScreenLink {
        override fun shown(boardId: BoardId, sessionId: SessionId?) = Unit
        override fun viewed(boardId: BoardId, visibleArea: Bounds) = Unit
        override fun hidden(boardId: BoardId) = Unit
        override fun delegatedEdits(boardId: BoardId): Flow<DelegatedEdit> = emptyFlow()
    }
}
