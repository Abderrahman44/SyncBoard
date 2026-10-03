package org.abdat.syncboard.board.domain

import org.abdat.syncboard.kernel.ItemId
import org.abdat.syncboard.kernel.PeerId

/** Identifies one change from one sender; used for duplicates and acknowledgements. [n] only grows per sender and board. */
data class ChangeId(val peer: PeerId, val n: Long)

/** What travels to the host: always a whole item, never a property (domain_design §6.3). */
sealed interface BoardChange {
    val id: ChangeId

    /** Inserts [item] at [index] (an undone delete), or on top when [index] is null. Keeps the sender's item id. */
    data class Add(override val id: ChangeId, val item: CanvasItem, val index: Int?) : BoardChange

    /** Replaces the whole item with the same id. */
    data class Update(override val id: ChangeId, val item: CanvasItem) : BoardChange

    data class Remove(override val id: ChangeId, val itemId: ItemId) : BoardChange

    data class Reorder(override val id: ChangeId, val itemId: ItemId, val toFront: Boolean) : BoardChange

    /** Removes every item. Only the host may send it. */
    data class Clear(override val id: ChangeId) : BoardChange
}

/** The item a change targets, or null for [BoardChange.Clear]. */
val BoardChange.itemId: ItemId?
    get() = when (this) {
        is BoardChange.Add -> item.id
        is BoardChange.Update -> item.id
        is BoardChange.Remove -> itemId
        is BoardChange.Reorder -> itemId
        is BoardChange.Clear -> null
    }

/**
 * When a change applies, and what it does. [apply] has exactly the semantics of the board
 * repositories, so a student replaying the host's changes ends with the host's board.
 */
object ChangeRules {

    fun isApplicable(change: BoardChange, board: BoardContent): Boolean {
        val current = change.itemId?.let { id -> board.items.firstOrNull { it.id == id } }
        return when (change) {
            is BoardChange.Add -> current == null
            is BoardChange.Update -> current != null && current::class == change.item::class
            is BoardChange.Remove, is BoardChange.Reorder -> current != null
            is BoardChange.Clear -> true
        }
    }

    /** The board after [change]. A change that is not applicable leaves the board as it is. */
    fun apply(change: BoardChange, board: BoardContent): BoardContent {
        if (!isApplicable(change, board)) return board
        val items = board.items
        val next = when (change) {
            is BoardChange.Add -> {
                val at = (change.index ?: items.size).coerceIn(0, items.size)
                items.toMutableList().also { it.add(at, change.item) }
            }
            is BoardChange.Update -> items.map { if (it.id == change.item.id) change.item else it }
            is BoardChange.Remove -> items.filterNot { it.id == change.itemId }
            is BoardChange.Reorder -> {
                val item = items.first { it.id == change.itemId }
                val rest = items.filterNot { it.id == change.itemId }
                if (change.toFront) rest + item else listOf(item) + rest
            }
            is BoardChange.Clear -> emptyList()
        }
        return board.copy(items = next)
    }
}
