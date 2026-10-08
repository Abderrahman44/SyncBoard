package org.abdat.syncboard.session.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import org.abdat.syncboard.board.domain.BoardChange
import org.abdat.syncboard.board.domain.TestItems.text
import org.abdat.syncboard.session.application.CloseCode
import org.abdat.syncboard.session.domain.ConnectionStatus
import org.abdat.syncboard.session.domain.ReadOnlyReason
import org.abdat.syncboard.session.domain.Seq
import org.abdat.syncboard.session.domain.SessionLimits
import org.abdat.syncboard.session.domain.SyncMessage
import org.abdat.syncboard.session.domain.SyncMessage.CatchUp

/** The sync-recovery scenarios (task 6.4). */
open class SyncRecoveryTest {

    /** True in [FramedSyncRecoveryTest]: the same scenarios through the real codec (task 4.3). */
    protected open val framed: Boolean = false

    @Test
    fun `an ack lost in a disconnect is recovered from the catch-up`() = runTest {
        val h = SyncHarness(this, seed = 5, framed = framed).apply { startHost() }
        val s = h.addStudent()
        h.awaitQuiescence()
        h.net.latencyMillis = 100L..100L
        s.add { text(it.value) }
        h.advance(150) // applied at the host; the ack is still on its way
        assertEquals(1, h.hostDevice.items().size)
        h.net.disconnect(s.label)
        h.awaitQuiescence()
        h.assertConverged()
        assertEquals(1, h.hostDevice.items().size)
        assertEquals(1L, h.hostBoards.log.last.value) // applied once, never twice
    }

    @Test
    fun `offline edits land after the host's and win`() = runTest {
        val h = SyncHarness(this, seed = 5, framed = framed).apply { startHost() }
        val s = h.addStudent()
        val x = h.hostDevice.add { text(it.value) }!!
        h.awaitQuiescence()
        h.net.partition(s.label)
        h.hostDevice.update(x, x.translate(0f, 50f))
        val mine = x.translate(70f, 0f)
        s.update(x, mine)
        h.advance(30_000)
        h.awaitQuiescence()
        h.assertConverged()
        assertEquals(mine, h.hostDevice.items().single())
    }

    @Test
    fun `catch-up comes from the log when it reaches back`() = runTest {
        val h = SyncHarness(this, seed = 5, framed = framed).apply { startHost() }
        repeat(15) { h.hostDevice.add { text(it.value) } }
        h.hostBoards.flushPending()
        val raw = h.RawPeer("back").connect().hello(lastSeq = Seq(10))
        val catchUp = assertIs<CatchUp.Changes>(raw.last<SyncMessage.Welcome>()!!.catchUp)
        assertEquals((11L..15L).map(::Seq), catchUp.ops.map { it.seq })
    }

    @Test
    fun `catch-up is the full board once the log no longer reaches back`() = runTest {
        val h = SyncHarness(this, seed = 5, limits = SessionLimits(logMaxChanges = 5), framed = framed).apply { startHost() }
        repeat(20) { h.hostDevice.add { text(it.value) } }
        val raw = h.RawPeer("late").connect().hello(lastSeq = Seq(3))
        val welcome = raw.last<SyncMessage.Welcome>()!!
        assertEquals(20, assertIs<CatchUp.FullBoard>(welcome.catchUp).items.size)
        assertEquals(Seq(20), welcome.seq)
    }

    @Test
    fun `a student ahead of the log gets the full board`() = runTest {
        val h = SyncHarness(this, seed = 5, framed = framed).apply { startHost() }
        repeat(12) { h.hostDevice.add { text(it.value) } }
        val raw = h.RawPeer("future").connect().hello(lastSeq = Seq(900))
        assertIs<CatchUp.FullBoard>(raw.last<SyncMessage.Welcome>()!!.catchUp)
    }

    @Test
    fun `a full-board catch-up after a long absence converges`() = runTest {
        val h = SyncHarness(this, seed = 5, limits = SessionLimits(logMaxChanges = 5), framed = framed).apply { startHost() }
        val s = h.addStudent()
        h.awaitQuiescence()
        h.net.partition(s.label)
        repeat(20) { h.hostDevice.add { text(it.value) } }
        s.add { text(it.value) }
        h.advance(5_000)
        h.awaitQuiescence()
        h.assertConverged()
        assertEquals(21, s.items().size)
    }

    @Test
    fun `a full outbox makes the board read-only until the host answers`() = runTest {
        val h = SyncHarness(this, seed = 5, limits = SessionLimits(outboxMaxChanges = 5), framed = framed).apply { startHost() }
        val s = h.addStudent()
        h.awaitQuiescence()
        h.net.partition(s.label)
        repeat(7) { s.add { text(it.value) } }
        h.advance(100)
        assertEquals(ReadOnlyReason.OutboxFull, s.session!!.readOnlyReason.value)
        assertFalse(s.canEdit)
        assertEquals(5, s.items().size)
        h.awaitQuiescence()
        assertNull(s.session.readOnlyReason.value)
        h.assertConverged()
        assertEquals(5, h.hostDevice.items().size)
    }

    @Test
    fun `the student reconnects on its own when the host is back`() = runTest {
        val h = SyncHarness(this, seed = 5, framed = framed).apply { startHost() }
        val s = h.addStudent()
        h.awaitQuiescence()
        h.net.partition(s.label)
        h.advance(1_000)
        assertIs<ConnectionStatus.Reconnecting>(s.session!!.status.value)
        s.add { text(it.value) } // drawing goes on while offline
        h.advance(29_000)
        h.net.heal()
        h.advance(15_000)
        assertIs<ConnectionStatus.Live>(s.session.status.value)
        h.awaitQuiescence()
        h.assertConverged()
    }

    @Test
    fun `a silent host is detected and the student reconnects`() = runTest {
        val h = SyncHarness(this, seed = 5, framed = framed).apply { startHost() }
        val s = h.addStudent()
        h.awaitQuiescence()
        h.net.latencyMillis = 20_000L..20_000L // the link stays up but nothing gets through in time
        h.advance(16_000)
        h.net.latencyMillis = 1L..20L
        h.advance(500)
        assertTrue(h.net.closeLog.any { it.second == CloseCode.GOING_AWAY }, "15 s of silence should close the link")
        assertTrue(s.session!!.status.value !is ConnectionStatus.Connecting)
        h.awaitQuiescence()
        h.assertConverged()
    }

    @Test
    fun `when the session ends the board stays read-only`() = runTest {
        val h = SyncHarness(this, seed = 5, framed = framed).apply { startHost() }
        val s = h.addStudent()
        h.hostDevice.add { text(it.value) }
        h.awaitQuiescence()
        h.host.end()
        h.advance(1_000)
        assertEquals(ConnectionStatus.Offline, s.session!!.status.value)
        assertEquals(ReadOnlyReason.HostGone, s.session.readOnlyReason.value)
        assertEquals(1, s.items().size)
    }

    @Test
    fun `a restarted student never reuses a change number`() = runTest {
        val h = SyncHarness(this, seed = 5, framed = framed).apply { startHost() }
        val first = h.addStudent("kim")
        h.advance(1_000)
        repeat(3) { first.add { text(it.value) } }
        h.awaitQuiescence()
        first.session!!.leave()
        h.advance(1_000)
        val again = h.addStudent("kim") // same outbox store, as after a process restart
        h.advance(2_000)
        again.add { text(it.value) }
        h.awaitQuiescence()
        h.assertConverged()
        assertEquals(4, h.hostDevice.items().size)
        val numbers = h.hostBoards.log.after(Seq.ZERO)!!.map { it.change.id }.filter { it.peer == again.peerId }.map { it.n }
        assertEquals(listOf(1L, 2L, 3L, 4L), numbers)
    }

    @Test
    fun `a resent change is acknowledged and never applied twice`() = runTest {
        val h = SyncHarness(this, seed = 5, framed = framed).apply { startHost() }
        val raw = h.RawPeer("twice").connect().hello()
        val add = SyncMessage.Op(BoardChange.Add(org.abdat.syncboard.board.domain.ChangeId(org.abdat.syncboard.kernel.PeerId("twice"), 1), text("a"), null), null)
        raw.send(add)
        raw.send(add)
        val acks = raw.received.filterIsInstance<SyncMessage.Ack>()
        assertEquals(listOf(Seq(1), Seq(1)), acks.map { it.seq })
        assertEquals(1, h.hostDevice.items().size)
    }
}
