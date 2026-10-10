package org.abdat.syncboard.session.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import org.abdat.syncboard.board.domain.BoardChange
import org.abdat.syncboard.board.domain.ChangeId
import org.abdat.syncboard.board.domain.TestItems.text
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.session.domain.ConnectionStatus
import org.abdat.syncboard.session.domain.ReadOnlyReason
import org.abdat.syncboard.session.domain.RejectReason
import org.abdat.syncboard.session.domain.SyncMessage
import org.abdat.syncboard.session.domain.SyncMessage.ControlAction

/** The host's moderation actions (session-moderation spec). */
class ModerationTest {

    private fun SyncHarness.hostPeer(label: String) = host.peers.value.first { it.id == PeerId(label) }

    // ---- drawing for everyone ----

    @Test
    fun `everyone off reaches every student and becomes the default`() = runTest {
        val h = SyncHarness(this, seed = 1).apply { startHost() }
        val students = listOf(h.addStudent("a"), h.addStudent("b"), h.addStudent("c"))
        val raw = h.RawPeer("raw").connect().hello()
        h.advance(1_000)

        h.host.setEveryoneCanDraw(false)
        h.advance(500)

        assertFalse(h.host.studentsCanDraw.value)
        students.forEach { assertFalse(it.canEdit, it.label) }
        assertEquals(SyncMessage.Control(ControlAction.Permission(false)), raw.last<SyncMessage.Control>())
        assertTrue(h.host.peers.value.filter { it.id != h.hostPeer.id }.none { it.canDraw })
    }

    @Test
    fun `an edit after everyone off is refused`() = runTest {
        val h = SyncHarness(this, seed = 1).apply { startHost() }
        val raw = h.RawPeer("raw").connect().hello()
        h.host.setEveryoneCanDraw(false)
        h.advance(500)
        raw.send(SyncMessage.Op(BoardChange.Add(ChangeId(PeerId("raw"), 1), text("x"), null), null))
        assertEquals(emptyList(), h.hostDevice.items())
        assertEquals(org.abdat.syncboard.session.domain.ErrorCode.LOCKED, raw.last<SyncMessage.Error>()?.code)
    }

    @Test
    fun `a later joiner gets the new default`() = runTest {
        val h = SyncHarness(this, seed = 1).apply { startHost() }
        h.host.setEveryoneCanDraw(false)
        val late = h.addStudent("late")
        h.advance(1_000)
        assertFalse(h.hostPeer("late").canDraw)
        assertFalse(late.canEdit)
    }

    @Test
    fun `a reconnecting student gets the new value`() = runTest {
        val h = SyncHarness(this, seed = 1).apply { startHost() }
        val b = h.addStudent("b")
        h.advance(1_000)
        h.net.disconnect("b")
        h.advance(100)
        h.host.setEveryoneCanDraw(false)
        h.advance(6_000)
        assertIs<ConnectionStatus.Live>(b.session!!.status.value)
        assertFalse(h.hostPeer("b").canDraw)
        assertFalse(b.canEdit)
    }

    @Test
    fun `one student can be let back in after everyone off`() = runTest {
        val h = SyncHarness(this, seed = 1).apply { startHost() }
        val a = h.addStudent("a")
        val b = h.addStudent("b")
        h.advance(1_000)
        h.host.setEveryoneCanDraw(false)
        h.host.setCanDraw(a.peerId, true)
        h.advance(500)
        assertTrue(a.canEdit)
        assertFalse(b.canEdit)
        assertFalse(h.host.studentsCanDraw.value)
    }

    // ---- remove ----

    @Test
    fun `a removed student is told and disconnected and the others see her go`() = runTest {
        val h = SyncHarness(this, seed = 1).apply { startHost() }
        val ada = h.addStudent("ada")
        val b = h.addStudent("b")
        h.addStudent("c")
        h.advance(1_000)

        h.host.remove(ada.peerId)
        h.advance(1_000)

        assertEquals(3, h.host.peers.value.size) // the host and 2 students
        assertTrue(b.session!!.peers.value.none { it.id == ada.peerId })
        assertEquals(ReadOnlyReason.HostGone, ada.session!!.readOnlyReason.value)
        assertIs<ConnectionStatus.Offline>(ada.session.status.value)
    }

    @Test
    fun `a removed student keeps her board`() = runTest {
        val h = SyncHarness(this, seed = 1).apply { startHost() }
        val ada = h.addStudent("ada")
        repeat(3) { h.hostDevice.add { id -> text(id.value) } }
        h.awaitQuiescence()
        h.host.remove(ada.peerId)
        h.advance(1_000)
        assertEquals(3, ada.items().size)
    }

    @Test
    fun `a change that arrives after the removal is not applied`() = runTest {
        val h = SyncHarness(this, seed = 1).apply { startHost() }
        val raw = h.RawPeer("ada").connect().hello()
        val watcher = h.RawPeer("watcher").connect().hello()
        h.host.remove(PeerId("ada"))
        runCatching { raw.link.send(SyncMessage.Op(BoardChange.Add(ChangeId(PeerId("ada"), 1), text("late"), null), null)) }
        h.advance(500)
        assertEquals(emptyList(), h.hostDevice.items())
        assertTrue(watcher.received.none { it is SyncMessage.Op })
        assertEquals(SyncMessage.Control(ControlAction.Removed), raw.last<SyncMessage.Control>())
    }

    @Test
    fun `a removed student cannot rejoin and learns nothing about the pin`() = runTest {
        val h = SyncHarness(this, seed = 1, pin = "4821").apply { startHost() }
        h.RawPeer("ada").connect().hello(pin = "4821")
        h.host.remove(PeerId("ada"))
        h.advance(500)
        val again = h.RawPeer("ada").connect().hello(pin = "0000")
        assertEquals(SyncMessage.Reject(RejectReason.REMOVED), again.last<SyncMessage.Reject>())
        val right = h.RawPeer("ada").connect().hello(pin = "4821")
        assertEquals(SyncMessage.Reject(RejectReason.REMOVED), right.last<SyncMessage.Reject>())
    }

    @Test
    fun `a removed student's asset token stops working`() = runTest {
        val h = SyncHarness(this, seed = 1).apply { startHost() }
        val raw = h.RawPeer("ada").connect().hello()
        val token = raw.received.filterIsInstance<SyncMessage.Welcome>().single().assetToken
        assertEquals(PeerId("ada"), h.host.assetAccess(token)?.peerId)
        h.host.remove(PeerId("ada"))
        h.advance(500)
        assertNull(h.host.assetAccess(token))
    }

    @Test
    fun `the removed student's presence slot goes to the next joiner`() = runTest {
        val h = SyncHarness(this, seed = 1).apply { startHost() }
        h.addStudent("ada")
        h.advance(1_000)
        val slot = h.hostPeer("ada").presenceSlot
        h.host.remove(PeerId("ada"))
        h.advance(500)
        h.addStudent("next")
        h.advance(1_000)
        assertEquals(slot, h.hostPeer("next").presenceSlot)
    }

    @Test
    fun `the host cannot remove itself`() = runTest {
        val h = SyncHarness(this, seed = 1).apply { startHost() }
        val s = h.addStudent()
        h.advance(1_000)
        h.host.remove(h.hostPeer.id)
        h.advance(500)
        assertEquals(2, h.host.peers.value.size)
        assertIs<ConnectionStatus.Live>(s.session!!.status.value)
    }
}
