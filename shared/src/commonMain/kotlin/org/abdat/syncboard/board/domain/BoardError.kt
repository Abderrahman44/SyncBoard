package org.abdat.syncboard.board.domain

import org.abdat.syncboard.kernel.SyncBoardError

sealed class BoardError : SyncBoardError() {
    /** The local user may not edit (a view-only student). */
    class ReadOnly : BoardError()

    /** A [BoardLimits] value was exceeded; the board is left unchanged. */
    class TooLarge(val limit: Limit) : BoardError() {
        enum class Limit { Items, StrokePoints, TextLength, GraphCurves, Coordinates, FontSize, BoardAssets }
    }

    /** A media item references an asset that is not stored on this device. */
    class MissingAsset : BoardError()
}
