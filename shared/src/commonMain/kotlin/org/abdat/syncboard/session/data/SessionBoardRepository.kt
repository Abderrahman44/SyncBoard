package org.abdat.syncboard.session.data

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import org.abdat.syncboard.board.application.BoardRepository
import org.abdat.syncboard.board.domain.BoardChange
import org.abdat.syncboard.board.domain.BoardContent
import org.abdat.syncboard.board.domain.BoardSummary
import org.abdat.syncboard.board.domain.BoardTitle
import org.abdat.syncboard.board.domain.CanvasItem
import org.abdat.syncboard.board.domain.ChangeId
import org.abdat.syncboard.board.domain.ChangeRules
import org.abdat.syncboard.board.domain.IndexedItem
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.ItemId
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.session.application.OutboxStore
import org.abdat.syncboard.session.domain.ChangeSize
import org.abdat.syncboard.session.domain.Outbox
import org.abdat.syncboard.session.domain.SessionLimits
import org.abdat.syncboard.session.domain.Seq
import org.abdat.syncboard.session.domain.SyncMessage

/**
 * A student's view of the session board (domain_design §6.2, design D6). It keeps:
 * - the **confirmed** board: the host's changes in `Seq` order, up to [lastSeq];
 * - the [Outbox]: this student's changes the host has not answered yet, persisted in [store];
 * - the **displayed** board: confirmed + pending changes replayed. [observeBoard] serves it.
 *
 * Local writes become changes, are queued and shown at once. [applyWelcome], [applyRemote],
 * [applyAck] and [applyRefusal] take the host's answers. Every method runs in [writer].
 * Writes to other boards pass straight through to [local].
 */
class SessionBoardRepository(
    private val local: BoardRepository,
    val boardId: BoardId,
    private val me: PeerId,
    private val store: OutboxStore,
    private val writer: SessionWriter,
    limits: SessionLimits = SessionLimits(),
    private val sizeOf: (BoardChange) -> Int = ChangeSize::estimate,
) : BoardRepository {

    /** What the host's answer did to the local state. Anything but [Ok] means the link must resync. */
    enum class Outcome { Ok, SeqGap, UnknownAck }

    private val outbox = Outbox(limits)
    private var confirmed = BoardContent(boardId, BoardTitle.UNTITLED, emptyList())
    private val displayed = MutableStateFlow(confirmed)
    private var nextNumber = 1L
    private var opened = false

    /** The last `Seq` folded into the confirmed board; null before the first welcome. */
    var lastSeq: Seq? = null
        private set

    private val _outboxFull = MutableStateFlow(false)

    /** True while new edits cannot be queued (sync-recovery: the outbox is bounded). */
    val outboxFull: StateFlow<Boolean> = _outboxFull.asStateFlow()

    /** Signals the sender that unsent changes are waiting. */
    val unsentSignal = Channel<Unit>(Channel.CONFLATED)

    /** Loads the persisted outbox. Call once, before the first write or welcome. */
    suspend fun open() = writer.run {
        if (opened) return@run
        opened = true
        outbox.restore(store.load(boardId), sizeOf)
        nextNumber = maxOf(store.highestNumber(boardId), outbox.highestNumber) + 1
        _outboxFull.value = outbox.isFull
        rebuild()
        if (outbox.size > 0) unsentSignal.trySend(Unit)
    }

    // ---- BoardRepository ----

    override fun observeBoards(): Flow<List<BoardSummary>> = local.observeBoards()

    override fun observeBoard(boardId: BoardId): Flow<BoardContent> =
        if (boardId == this.boardId) displayed.asStateFlow() else local.observeBoard(boardId).distinctUntilChanged()

    override suspend fun createBoard(title: BoardTitle): BoardId = local.createBoard(title)

    override fun newItemId(): ItemId = local.newItemId()

    override suspend fun upsert(boardId: BoardId, item: CanvasItem) {
        if (boardId != this.boardId) return local.upsert(boardId, item)
        writer.run {
            val exists = displayed.value.items.any { it.id == item.id }
            queue(if (exists) BoardChange.Update(nextId(), item) else BoardChange.Add(nextId(), item, null))
        }
    }

    override suspend fun insert(boardId: BoardId, item: CanvasItem, index: Int) {
        if (boardId != this.boardId) return local.insert(boardId, item, index)
        writer.run { queue(BoardChange.Add(nextId(), item, index)) }
    }

    override suspend fun remove(boardId: BoardId, itemId: ItemId): IndexedItem? {
        if (boardId != this.boardId) return local.remove(boardId, itemId)
        return writer.run {
            val items = displayed.value.items
            val index = items.indexOfFirst { it.id == itemId }
            if (index < 0) return@run null
            if (queue(BoardChange.Remove(nextId(), itemId))) IndexedItem(index, items[index]) else null
        }
    }

    override suspend fun moveToEdge(boardId: BoardId, itemId: ItemId, toFront: Boolean) {
        if (boardId != this.boardId) return local.moveToEdge(boardId, itemId, toFront)
        writer.run {
            if (displayed.value.items.any { it.id == itemId }) queue(BoardChange.Reorder(nextId(), itemId, toFront))
        }
    }

    // ---- the host's answers ----

    /** A welcome: the catch-up goes into the confirmed board, our own changes in it count as acks. */
    suspend fun applyWelcome(welcome: SyncMessage.Welcome): Outcome = writer.run {
        when (val catchUp = welcome.catchUp) {
            is SyncMessage.CatchUp.FullBoard -> {
                confirmed = BoardContent(boardId, welcome.title, catchUp.items)
                lastSeq = welcome.seq
            }
            is SyncMessage.CatchUp.Changes -> {
                confirmed = confirmed.copy(title = welcome.title)
                if (lastSeq == null) lastSeq = Seq.ZERO
                for (op in catchUp.ops) {
                    if (fold(op) != Outcome.Ok) return@run Outcome.SeqGap
                }
                if (lastSeq != welcome.seq) return@run Outcome.SeqGap
            }
        }
        outbox.markAllUnsent()
        rebuild()
        if (outbox.size > 0) unsentSignal.trySend(Unit)
        Outcome.Ok
    }

    /** A change relayed by the host. One of ours (seen again in a catch-up or a relay) counts as its ack. */
    suspend fun applyRemote(op: SyncMessage.Op): Outcome = writer.run {
        val outcome = fold(op)
        if (outcome == Outcome.Ok) rebuild()
        outcome
    }

    /** The host applied our change [id] as [seq]; null [seq] means an old duplicate already in our board. */
    suspend fun applyAck(id: ChangeId, seq: Seq?): Outcome = writer.run {
        val last = lastSeq ?: Seq.ZERO
        when {
            seq == null || seq <= last -> {
                // Already folded in (a full-board catch-up or an earlier copy): just forget it.
                if (outbox.acknowledge(id) != null) {
                    store.remove(boardId, id)
                    afterOutboxShrank()
                    rebuild()
                }
                Outcome.Ok
            }
            seq.value != last.value + 1 -> Outcome.SeqGap
            else -> {
                val change = outbox.acknowledge(id) ?: return@run Outcome.UnknownAck
                store.remove(boardId, id)
                confirmed = ChangeRules.apply(change, confirmed)
                lastSeq = seq
                afterOutboxShrank()
                // Acks arrive in send order, so the acked change was the first pending one and the
                // displayed board is unchanged.
                Outcome.Ok
            }
        }
    }

    /** The host refused our change [id]: drop it, take the host's copy, and show the result. */
    suspend fun applyRefusal(id: ChangeId, itemId: ItemId?, current: CanvasItem?): Outcome = writer.run {
        if (outbox.acknowledge(id) != null) store.remove(boardId, id)
        if (itemId != null) {
            val items = confirmed.items
            confirmed = confirmed.copy(
                items = when {
                    current == null -> items.filterNot { it.id == itemId }
                    items.any { it.id == itemId } -> items.map { if (it.id == itemId) current else it }
                    else -> items + current
                },
            )
        }
        afterOutboxShrank()
        rebuild()
        Outcome.Ok
    }

    /** The unsent changes, in order, now marked as sent. */
    suspend fun takeUnsent(): List<BoardChange> = writer.run {
        val unsent = outbox.unsent()
        unsent.lastOrNull()?.let { outbox.markSent(it.id) }
        unsent
    }

    /** True when every unsent change is an `Update`, so the sender may wait for the coalescing interval. */
    suspend fun unsentAreOnlyUpdates(): Boolean = writer.run { outbox.unsent().all { it is BoardChange.Update } }

    suspend fun pendingCount(): Int = writer.run { outbox.size }

    // ---- internals ----

    private fun nextId(): ChangeId = ChangeId(me, nextNumber++)

    /** Queues a local change and shows it; false (and nothing changes) when the outbox is full. */
    private suspend fun queue(change: BoardChange): Boolean {
        if (!opened) error("SessionBoardRepository.open() was not called")
        when (val result = outbox.enqueue(change, sizeOf(change))) {
            Outbox.Enqueued.Full -> {
                _outboxFull.value = true
                return false
            }
            is Outbox.Enqueued.Queued -> {
                store.append(boardId, change)
                result.replaced?.let { store.remove(boardId, it) }
            }
        }
        _outboxFull.value = outbox.isFull
        displayed.value = ChangeRules.apply(change, displayed.value)
        unsentSignal.trySend(Unit)
        return true
    }

    /** Folds one host change into the confirmed board; checks that `Seq`s stay contiguous. */
    private suspend fun fold(op: SyncMessage.Op): Outcome {
        val seq = op.seq ?: return Outcome.SeqGap
        val last = lastSeq ?: Seq.ZERO
        if (seq <= last) return Outcome.Ok // already have it
        if (seq.value != last.value + 1) return Outcome.SeqGap
        if (outbox.acknowledge(op.change.id) != null) {
            store.remove(boardId, op.change.id)
            afterOutboxShrank()
        }
        confirmed = ChangeRules.apply(op.change, confirmed)
        lastSeq = seq
        return Outcome.Ok
    }

    private fun afterOutboxShrank() {
        _outboxFull.value = outbox.isFull
    }

    /** Displayed = confirmed + every pending change that still applies. */
    private fun rebuild() {
        displayed.value = outbox.pending().fold(confirmed) { board, change -> ChangeRules.apply(change, board) }
    }
}
