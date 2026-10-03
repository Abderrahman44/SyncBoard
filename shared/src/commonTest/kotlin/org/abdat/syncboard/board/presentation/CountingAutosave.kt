package org.abdat.syncboard.board.presentation

import org.abdat.syncboard.board.application.AutosaveCoordinator
import org.abdat.syncboard.kernel.BoardId

/** Counts flush requests, so presentation tests can check when a screen saves. */
class CountingAutosave : AutosaveCoordinator {
    var flushes = 0
        private set

    override fun onChanged(boardId: BoardId) = Unit
    override suspend fun flushNow() {
        flushes++
    }
}
