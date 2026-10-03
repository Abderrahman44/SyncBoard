package org.abdat.syncboard.board.domain

import kotlin.jvm.JvmInline
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.TextLimits
import org.abdat.syncboard.kernel.TextRules

/** A board saved on this device (SQLDelight persistence arrives in a later change). */
data class BoardSummary(
    val id: BoardId,
    val title: BoardTitle,
    val editedAtEpochMillis: Long,
    val isLive: Boolean,
    val preview: List<CanvasItem>,
)

/** The live content of one board, as observed by the board screen. */
data class BoardContent(
    val id: BoardId,
    val title: BoardTitle,
    val items: List<CanvasItem>,
)

/** An item together with its z-order position, so removals can be undone in place. */
data class IndexedItem(val index: Int, val item: CanvasItem)

/** A valid board title: one line, 1…[TextLimits.boardTitle] characters. [toString] is redacted. */
@JvmInline
value class BoardTitle private constructor(val value: String) {

    override fun toString(): String = "BoardTitle(len=${value.length})"

    companion object {
        val UNTITLED: BoardTitle = parse("Untitled board").getOrThrow()

        /** Fails with [org.abdat.syncboard.kernel.InvalidText]. */
        fun parse(raw: String, limits: TextLimits = TextLimits()): Result<BoardTitle> =
            TextRules.singleLine(raw, limits.boardTitle).map(::BoardTitle)
    }
}
