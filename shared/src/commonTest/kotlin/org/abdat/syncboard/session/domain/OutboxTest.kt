package org.abdat.syncboard.session.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.abdat.syncboard.board.domain.BoardChange
import org.abdat.syncboard.board.domain.ChangeId
import org.abdat.syncboard.board.domain.TestItems.text
import org.abdat.syncboard.kernel.ItemId
import org.abdat.syncboard.kernel.PeerId

class OutboxTest {

    private var n = 0L
    private fun id() = ChangeId(PeerId("me"), ++n)
    private val x = text("x")

    private fun update(dx: Float) = BoardChange.Update(id(), x.translate(dx, 0f))

    @Test
    fun `keeps order`() {
        val outbox = Outbox()
        val a = BoardChange.Add(id(), text("a"), null)
        val b = BoardChange.Remove(id(), ItemId("q"))
        outbox.enqueue(a, 10); outbox.enqueue(b, 10)
        assertEquals(listOf(a, b), outbox.pending())
    }

    @Test
    fun `a newer update replaces the unsent one and moves to the end`() {
        val outbox = Outbox()
        val first = update(1f)
        val other = BoardChange.Add(id(), text("a"), null)
        val second = update(2f)
        outbox.enqueue(first, 10); outbox.enqueue(other, 10)
        assertEquals(Outbox.Enqueued.Queued(first.id), outbox.enqueue(second, 10))
        assertEquals(listOf(other, second), outbox.pending())
    }

    @Test
    fun `a sent update is never replaced`() {
        val outbox = Outbox()
        val first = update(1f)
        outbox.enqueue(first, 10)
        outbox.markSent(first.id)
        val second = update(2f)
        assertEquals(Outbox.Enqueued.Queued(null), outbox.enqueue(second, 10))
        assertEquals(listOf(first, second), outbox.pending())
        assertEquals(listOf(second), outbox.unsent())
        outbox.markAllUnsent()
        assertEquals(listOf(first, second), outbox.unsent())
    }

    @Test
    fun `full by count keeps every entry`() {
        val outbox = Outbox(SessionLimits(outboxMaxChanges = 2))
        outbox.enqueue(BoardChange.Add(id(), text("a"), null), 1)
        outbox.enqueue(BoardChange.Add(id(), text("b"), null), 1)
        assertTrue(outbox.isFull)
        assertIs<Outbox.Enqueued.Full>(outbox.enqueue(BoardChange.Add(id(), text("c"), null), 1))
        assertEquals(2, outbox.size)
    }

    @Test
    fun `full by bytes`() {
        val outbox = Outbox(SessionLimits(outboxMaxBytes = 100))
        assertIs<Outbox.Enqueued.Queued>(outbox.enqueue(BoardChange.Add(id(), text("a"), null), 60))
        assertIs<Outbox.Enqueued.Full>(outbox.enqueue(BoardChange.Add(id(), text("b"), null), 60))
        assertFalse(outbox.isFull)
    }

    @Test
    fun `replacing an update can fit where a new entry would not`() {
        val outbox = Outbox(SessionLimits(outboxMaxChanges = 1))
        outbox.enqueue(update(1f), 10)
        assertIs<Outbox.Enqueued.Queued>(outbox.enqueue(update(2f), 10))
        assertEquals(1, outbox.size)
    }

    @Test
    fun `acknowledge removes and returns the change`() {
        val outbox = Outbox()
        val a = BoardChange.Add(id(), text("a"), null)
        outbox.enqueue(a, 10)
        assertEquals(a, outbox.acknowledge(a.id))
        assertNull(outbox.acknowledge(a.id))
        assertEquals(0, outbox.size)
    }

    @Test
    fun `highest number`() {
        val outbox = Outbox()
        assertEquals(0, outbox.highestNumber)
        outbox.enqueue(update(1f), 1); outbox.enqueue(update(2f), 1)
        assertEquals(n, outbox.highestNumber)
    }
}
