package org.abdat.syncboard.assistant.application

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import org.abdat.syncboard.board.application.BoardScreenLink
import org.abdat.syncboard.board.application.DelegatedEdit
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.Bounds
import org.abdat.syncboard.kernel.SessionId

/** The Board screen's side of the board tools: what is open and shown, and the AI's edits for undo. */
class AssistantScreenLink(private val active: ActiveBoard, private val journal: AiEditJournal) : BoardScreenLink {
    override fun shown(boardId: BoardId, sessionId: SessionId?) = active.show(boardId, sessionId)
    override fun viewed(boardId: BoardId, visibleArea: Bounds) = active.view(boardId, visibleArea)
    override fun hidden(boardId: BoardId) = active.hide(boardId)

    override fun delegatedEdits(boardId: BoardId): Flow<DelegatedEdit> =
        journal.edits.filter { it.boardId == boardId }.map { DelegatedEdit(it.edit, it.group) }
}
