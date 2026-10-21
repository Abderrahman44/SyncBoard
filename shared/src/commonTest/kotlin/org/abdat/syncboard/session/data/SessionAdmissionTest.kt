package org.abdat.syncboard.session.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import org.abdat.syncboard.board.application.BoardRepository
import org.abdat.syncboard.board.data.InMemoryBoardRepository
import org.abdat.syncboard.board.domain.BoardChange
import org.abdat.syncboard.board.domain.CanvasItem
import org.abdat.syncboard.board.domain.ChangeId
import org.abdat.syncboard.board.domain.TestItems.text
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.session.application.CloseCode
import org.abdat.syncboard.session.domain.ConnectionStatus
import org.abdat.syncboard.session.domain.RejectReason
import org.abdat.syncboard.session.domain.SessionLimits
import org.abdat.syncboard.session.domain.SyncMessage

/** The session-admission scenarios (task 6.2). */
class SessionAdmissionTest {

    @Test
    fun `an op before hello is ignored`() = runTest {
        val h = SyncHarness(this, seed = 1).apply { startHost() }
        val raw = h.RawPeer("mallory").connect()
        raw.send(SyncMessage.Op(BoardChange.Add(ChangeId(PeerId("mallory"), 1), text("x"), null), null))
        assertEquals(emptyList(), h.hostDevice.items())
        assertTrue(raw.received.isEmpty())
    }

    @Test
    fun `a silent connection is closed after five seconds`() = runTest {
        val h = SyncHarness(this, seed = 1).apply { startHost() }
        h.RawPeer("quiet").connect()
        h.advance(4_900)
        assertTrue(h.net.closeLog.isEmpty())
        h.advance(200)
        assertEquals(listOf("quiet" to CloseCode.HANDSHAKE_TIMEOUT), h.net.closeLog)
    }

    @Test
    fun `a student from a protocol 1 build is rejected`() = runTest {
        val h = SyncHarness(this, seed = 1).apply { startHost() }
        val raw = h.RawPeer("old").connect().hello(pv = 1)
        assertEquals(SyncMessage.Reject(RejectReason.VERSION_MISMATCH), raw.received.single())
        assertEquals(0, h.net.openLinks)
    }

    @Test
    fun `a full session is rejected`() = runTest {
        val h = SyncHarness(this, seed = 1, limits = SessionLimits(capacity = 2)).apply { startHost() }
        h.addStudent(); h.addStudent()
        h.advance(1_000)
        val raw = h.RawPeer("third").connect().hello()
        assertEquals(SyncMessage.Reject(RejectReason.SESSION_FULL), raw.last<SyncMessage.Reject>())
    }

    @Test
    fun `a wrong pin is rejected and counted`() = runTest {
        val h = SyncHarness(this, seed = 1, pin = "4821").apply { startHost() }
        repeat(5) { h.RawPeer("guess").connect().hello(pin = "0000") }
        // Locked out: even the right PIN is refused for a minute.
        val locked = h.RawPeer("guess").connect().hello(pin = "4821")
        assertEquals(SyncMessage.Reject(RejectReason.BAD_PIN), locked.last<SyncMessage.Reject>())
        h.advance(61_000)
        val ok = h.RawPeer("guess").connect().hello(pin = "4821")
        assertIs<SyncMessage.Welcome>(ok.received.first())
    }

    @Test
    fun `a hello without a pin to a pin session is rejected`() = runTest {
        val h = SyncHarness(this, seed = 1, pin = "4821").apply { startHost() }
        val raw = h.RawPeer("nopin").connect().hello(pin = null)
        assertEquals(SyncMessage.Reject(RejectReason.BAD_PIN), raw.last<SyncMessage.Reject>())
    }

    @Test
    fun `the pin never reaches the log`() = runTest {
        val h = SyncHarness(this, seed = 1, pin = "4821").apply { startHost() }
        val s = h.addStudent("good")
        h.advance(1_000)
        h.RawPeer("guess").connect().hello(pin = "0000")
        h.net.disconnect("good")
        h.advance(6_000)
        assertIs<ConnectionStatus.Live>(s.session!!.status.value)
        h.host.remove(PeerId("good"))
        assertTrue(h.events.isNotEmpty())
        assertTrue(h.events.none { "4821" in it }, "the PIN was logged")
        assertTrue(h.events.none { "0000" in it }, "a wrong PIN was logged")
    }

    @Test
    fun `a student with the pin joins`() = runTest {
        val h = SyncHarness(this, seed = 1, pin = "4821").apply { startHost() }
        val s = h.addStudent()
        h.advance(1_000)
        assertIs<ConnectionStatus.Live>(s.session!!.status.value)
    }

    @Test
    fun `rejoin keeps the presence slot and the permission`() = runTest {
        val h = SyncHarness(this, seed = 1).apply { startHost() }
        h.addStudent("a"); val b = h.addStudent("b")
        h.advance(1_000)
        val slot = h.host.peers.value.first { it.id == b.peerId }.presenceSlot
        h.host.setCanDraw(b.peerId, false)
        h.net.disconnect("b")
        h.advance(500)
        assertFalse(h.host.peers.value.any { it.id == b.peerId })
        h.advance(5_000)
        val back = h.host.peers.value.first { it.id == b.peerId }
        assertEquals(slot, back.presenceSlot)
        assertFalse(back.canDraw)
        assertFalse(b.canEdit)
    }

    @Test
    fun `the same peer on a second link replaces the first`() = runTest {
        val h = SyncHarness(this, seed = 1).apply { startHost() }
        h.RawPeer("dup").connect().hello()
        val second = h.RawPeer("dup").connect().hello()
        assertTrue("dup" to CloseCode.REPLACED in h.net.closeLog)
        assertIs<SyncMessage.Welcome>(second.received.first())
        assertEquals(2, h.host.peers.value.size)
    }

    @Test
    fun `an edit during a join reaches the joiner exactly once`() = runTest {
        val h = SyncHarness(this, seed = 3).apply { startHost() }
        h.net.latencyMillis = 30L..60L
        repeat(5) { h.hostDevice.add { id -> text(id.value) } }
        val s = h.addStudent()
        repeat(20) {
            h.hostDevice.add { id -> text(id.value) }
            h.advance(7)
        }
        h.awaitQuiescence()
        h.assertConverged()
        assertEquals(25, s.items().size)
    }

    @Test
    fun `a stuck student is closed as lagging and the others keep up`() = runTest {
        val h = SyncHarness(this, seed = 1, limits = SessionLimits(peerQueueFrames = 16)).apply { startHost() }
        val ok = h.addStudent()
        h.advance(1_000)
        h.net.readerWindow = 8
        h.RawPeer("stuck").connect(listen = false).hello()
        repeat(100) {
            h.hostDevice.add { id -> text(id.value) }
            h.advance(5)
        }
        h.advance(2_000)
        assertTrue("stuck" to CloseCode.LAGGING in h.net.closeLog)
        h.awaitQuiescence()
        assertEquals(100, ok.items().size)
    }

    @Test
    fun `a crash while handling one link closes only that link`() = runTest {
        val local = ExplodingRepository(InMemoryBoardRepository({ 0L }, seed = false))
        val h = SyncHarness(this, seed = 1, hostRepository = local).apply { startHost() }
        val good = h.addStudent("good")
        val bad = h.RawPeer("bad").connect().hello()
        bad.send(SyncMessage.Op(BoardChange.Add(ChangeId(PeerId("bad"), 1), text("boom"), null), null))
        assertTrue("bad" to CloseCode.INTERNAL in h.net.closeLog)
        good.add { id -> text(id.value) }
        h.awaitQuiescence()
        assertEquals(1, h.hostDevice.items().size)
        assertNotNull(good.items().singleOrNull())
    }

    @Test
    fun `a flooding student is limited and the others are not`() = runTest {
        val h = SyncHarness(this, seed = 1).apply { startHost() }
        val good = h.addStudent("good")
        val flood = h.RawPeer("flood").connect().hello()
        h.net.latencyMillis = 1L..1L
        repeat(500) { n -> flood.link.send(SyncMessage.Op(BoardChange.Add(ChangeId(PeerId("flood"), n + 1L), text("f$n"), null), null)) }
        good.add { id -> text(id.value) }
        h.advance(900)
        // Flood items are "f0", "f1", …; the good student's id is a UUID, which may also start with "f".
        val floodId = Regex("f[0-9]+")
        val processed = h.hostDevice.items().count { floodId.matches(it.id.value) }
        assertTrue(processed <= 200, "processed $processed")
        assertEquals(1, flood.received.count { it is SyncMessage.Error && it.code == org.abdat.syncboard.session.domain.ErrorCode.RATE_LIMITED })
        h.awaitQuiescence()
        assertTrue(good.items().any { !floodId.matches(it.id.value) })
    }

    @Test
    fun `a student resending a big outbox stays under the flood limit`() = runTest {
        val h = SyncHarness(this, seed = 1).apply { startHost() }
        val s = h.addStudent()
        h.awaitQuiescence()
        h.net.partition(s.label)
        repeat(600) { s.add { id -> text(id.value) } }
        h.awaitQuiescence()
        h.assertConverged()
        assertTrue(h.events.none { "RateLimited" in it })
        assertEquals(600, h.hostDevice.items().size)
    }

    /** Throws on the item id "boom", standing in for a bug in the host's handling. */
    private class ExplodingRepository(private val delegate: BoardRepository) : BoardRepository by delegate {
        override suspend fun upsert(boardId: BoardId, item: CanvasItem) {
            check(item.id.value != "boom") { "boom" }
            delegate.upsert(boardId, item)
        }
    }
}
