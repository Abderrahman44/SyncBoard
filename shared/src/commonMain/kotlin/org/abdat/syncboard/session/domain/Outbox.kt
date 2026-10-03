package org.abdat.syncboard.session.domain

import org.abdat.syncboard.board.domain.BoardChange
import org.abdat.syncboard.board.domain.ChangeId
import org.abdat.syncboard.board.domain.itemId

/**
 * A student's changes the host has not acknowledged yet, in the order they were made. Bounded by
 * count and bytes; full ⇒ the board turns read-only. Sent entries always form a prefix.
 * Confined to the session writer.
 */
class Outbox(private val limits: SessionLimits = SessionLimits()) {

    private class Entry(val change: BoardChange, val bytes: Int, var sent: Boolean)

    sealed interface Enqueued {
        /** Queued; [replaced] is the unsent update it superseded, which must leave the store too. */
        data class Queued(val replaced: ChangeId?) : Enqueued

        /** No room; nothing changed. */
        data object Full : Enqueued
    }

    private val entries = ArrayList<Entry>()
    private var bytes = 0L

    val size: Int get() = entries.size

    val isFull: Boolean get() = entries.size >= limits.outboxMaxChanges || bytes >= limits.outboxMaxBytes

    /**
     * Adds [change] at the end. An `Update` first removes the unsent `Update` for the same item
     * (one update per drag, design D7); a sent one is never replaced.
     */
    fun enqueue(change: BoardChange, bytes: Int): Enqueued {
        val replacedAt = if (change is BoardChange.Update) {
            entries.indexOfLast { !it.sent && it.change is BoardChange.Update && it.change.itemId == change.itemId }
        } else {
            -1
        }
        val replaced = entries.getOrNull(replacedAt)
        val count = entries.size + 1 - (if (replaced != null) 1 else 0)
        val total = this.bytes + bytes - (replaced?.bytes ?: 0)
        if (count > limits.outboxMaxChanges || total > limits.outboxMaxBytes) return Enqueued.Full
        if (replaced != null) entries.removeAt(replacedAt)
        entries += Entry(change, bytes, sent = false)
        this.bytes = total
        return Enqueued.Queued(replaced?.change?.id)
    }

    /** Puts back changes loaded from the store, in order, as unsent. Ignores the bounds: nothing stored is ever dropped. */
    fun restore(changes: List<BoardChange>, sizeOf: (BoardChange) -> Int) {
        changes.forEach { entries += Entry(it, sizeOf(it), sent = false); bytes += sizeOf(it) }
    }

    /** Marks every entry up to and including [id] as sent. */
    fun markSent(id: ChangeId) {
        val until = entries.indexOfFirst { it.change.id == id }
        for (i in 0..until) entries[i].sent = true
    }

    /** After a reconnect everything is sent again. */
    fun markAllUnsent() = entries.forEach { it.sent = false }

    /** Removes an acknowledged or refused change; null if it is not here. */
    fun acknowledge(id: ChangeId): BoardChange? {
        val index = entries.indexOfFirst { it.change.id == id }
        if (index < 0) return null
        val entry = entries.removeAt(index)
        bytes -= entry.bytes
        return entry.change
    }

    operator fun contains(id: ChangeId): Boolean = entries.any { it.change.id == id }

    fun pending(): List<BoardChange> = entries.map { it.change }

    fun unsent(): List<BoardChange> = entries.filterNot { it.sent }.map { it.change }

    /** The highest change number queued, or 0. */
    val highestNumber: Long get() = entries.maxOfOrNull { it.change.id.n } ?: 0L
}
