package org.abdat.syncboard.board.domain

import org.abdat.syncboard.kernel.BoardId

/** A board saved on this device (Room persistence arrives in a later change). */
data class BoardSummary(
    val id: BoardId,
    val title: String,
    val editedAtEpochMillis: Long,
    val isLive: Boolean,
    val preview: List<CanvasItem>,
)

/** The live content of one board, as observed by the board screen. */
data class BoardContent(
    val id: BoardId,
    val title: String,
    val items: List<CanvasItem>,
)

/** An item together with its z-order position, so removals can be undone in place. */
data class IndexedItem(val index: Int, val item: CanvasItem)
