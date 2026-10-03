package org.abdat.syncboard.board.data

import org.abdat.syncboard.board.application.AutosaveCoordinator
import org.abdat.syncboard.kernel.BoardId

/** For [InMemoryBoardRepository] in tests and previews: there is nothing to save. */
object NoAutosave : AutosaveCoordinator {
    override fun onChanged(boardId: BoardId) = Unit
    override suspend fun flushNow() = Unit
}
