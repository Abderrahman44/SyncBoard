package org.abdat.syncboard.board.domain

import org.abdat.syncboard.kernel.SyncBoardError

/**
 * The content of a `.syncboard` file, before it becomes a board with its own ids. [assets] are the
 * images and sounds its media items show (board-assets spec).
 */
data class BoardFile(val title: BoardTitle, val items: List<CanvasItem>, val assets: List<Asset> = emptyList())

/** Why a `.syncboard` import failed. The whole import fails; nothing is saved. */
sealed class BoardFileError : SyncBoardError() {
    /** Over [FileLimits.maxBytes]; detected before reading. */
    class TooLarge : BoardFileError()

    /** Not UTF-8, nested too deep, not JSON, or not a SyncBoard file. */
    class Unreadable : BoardFileError()

    /** Written by a newer SyncBoard with a storage format this build doesn't know. */
    class NewerVersion : BoardFileError()

    /** A SyncBoard file whose items or assets break the item rules, [BoardLimits] or [AssetLimits]. */
    class InvalidContent : BoardFileError()
}
