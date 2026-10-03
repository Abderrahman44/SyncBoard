package org.abdat.syncboard.board.application

import org.abdat.syncboard.board.domain.BoardContent
import org.abdat.syncboard.board.domain.BoardTitle
import org.abdat.syncboard.board.domain.CanvasItem
import org.abdat.syncboard.kernel.BoardId

/** Library management beyond [BoardRepository.observeBoards] (REQ-3.9.2). */
interface BoardLibrary {
    suspend fun rename(id: BoardId, title: BoardTitle)

    /** Copies the board with fresh item ids, under [title]. Returns the new board's id. */
    suspend fun duplicate(id: BoardId, title: BoardTitle): BoardId

    /** Removes the board, its items and any unsaved edits. The UI confirms first. */
    suspend fun delete(id: BoardId)

    /** The board as the user sees it now, including unsaved edits; null if it doesn't exist. */
    suspend fun content(id: BoardId): BoardContent?

    /** Stores a new board with a new id and fresh item ids, in one write. */
    suspend fun importBoard(title: BoardTitle, items: List<CanvasItem>): BoardId
}

/**
 * Saves board edits in the background (REQ-3.9.1). The repository reports each changed board;
 * the coordinator decides when to write. [flushNow] writes everything pending immediately.
 */
interface AutosaveCoordinator {
    fun onChanged(boardId: BoardId)
    suspend fun flushNow()
}

/** Writes every unsaved edit now: on background, board close, session end and window close. */
class FlushBoardsUseCase(private val autosave: AutosaveCoordinator) {
    suspend operator fun invoke() = autosave.flushNow()
}

/** Fails with [org.abdat.syncboard.kernel.InvalidText] when [rawTitle] breaks the title rules. */
class RenameBoardUseCase(private val library: BoardLibrary) {
    suspend operator fun invoke(id: BoardId, rawTitle: String): Result<BoardTitle> {
        val title = BoardTitle.parse(rawTitle).getOrElse { return Result.failure(it) }
        library.rename(id, title)
        return Result.success(title)
    }
}

class DuplicateBoardUseCase(private val library: BoardLibrary) {
    suspend operator fun invoke(id: BoardId, title: BoardTitle): BoardId = library.duplicate(id, title)
}

class DeleteBoardUseCase(private val library: BoardLibrary) {
    suspend operator fun invoke(id: BoardId) = library.delete(id)
}
