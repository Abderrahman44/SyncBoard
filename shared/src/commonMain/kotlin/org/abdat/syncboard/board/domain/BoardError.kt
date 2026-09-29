package org.abdat.syncboard.board.domain

import org.abdat.syncboard.kernel.SyncBoardError

sealed class BoardError : SyncBoardError() {
    /** The local user may not edit (a view-only student). */
    class ReadOnly : BoardError()
}
