package org.abdat.syncboard.session.domain

import org.abdat.syncboard.board.domain.ChangeId

/**
 * The host's accepted changes in `Seq` order, bounded by count and by bytes; the oldest go first.
 * [P] is whatever the host keeps per change (the relay message, or later its encoded frame).
 * Confined to the session writer.
 */
class ChangeLog<P>(private val limits: SessionLimits = SessionLimits()) {

    private class Entry<P>(val id: ChangeId, val seq: Seq, val payload: P, val bytes: Int)

    private val entries = ArrayDeque<Entry<P>>()
    private val seqs = HashMap<ChangeId, Seq>()
    private var bytes = 0L

    /** The last `Seq` given out; [Seq.ZERO] before the first change. */
    var last: Seq = Seq.ZERO
        private set

    val size: Int get() = entries.size

    fun append(id: ChangeId, payload: P, bytes: Int): Seq {
        val seq = last.inc()
        last = seq
        entries.addLast(Entry(id, seq, payload, bytes))
        seqs[id] = seq
        this.bytes += bytes
        // Always keep the newest entry, even when it alone is over the byte budget.
        while (entries.size > 1 && (entries.size > limits.logMaxChanges || this.bytes > limits.logMaxBytes)) {
            val old = entries.removeFirst()
            seqs.remove(old.id)
            this.bytes -= old.bytes
        }
        return seq
    }

    fun seqOf(id: ChangeId): Seq? = seqs[id]

    /**
     * The payloads after [after], oldest first. Null when the log no longer reaches back that far,
     * or when [after] is newer than [last] (the student saw another log), so the caller sends the full board.
     */
    fun after(after: Seq): List<P>? {
        if (after > last) return null
        val first = entries.firstOrNull()?.seq ?: return if (after == last) emptyList() else null
        if (after.value < first.value - 1) return null
        // Seqs in the log are contiguous, so the first wanted entry is at a known index.
        val start = (after.value - first.value + 1).toInt()
        return (start until entries.size).map { entries[it].payload }
    }
}
