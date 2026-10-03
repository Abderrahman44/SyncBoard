package org.abdat.syncboard.board.data

import org.abdat.syncboard.board.domain.CanvasItem

/** Library thumbnails draw at most this many items, the top-most ones, so large boards stay cheap. */
internal const val PREVIEW_ITEMS = 300

internal fun List<CanvasItem>.preview(): List<CanvasItem> = if (size <= PREVIEW_ITEMS) this else takeLast(PREVIEW_ITEMS)
