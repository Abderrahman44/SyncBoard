package org.abdat.syncboard.grapher.domain

import org.abdat.syncboard.kernel.SyncBoardError

sealed class GraphError : SyncBoardError() {
    /** No row holds a valid function. */
    class NothingToInsert : GraphError()
}
