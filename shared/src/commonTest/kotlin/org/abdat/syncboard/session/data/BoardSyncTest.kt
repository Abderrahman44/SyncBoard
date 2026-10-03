package org.abdat.syncboard.session.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import org.abdat.syncboard.board.domain.BoardChange
import org.abdat.syncboard.board.domain.CanvasItem
import org.abdat.syncboard.board.domain.ChangeId
import org.abdat.syncboard.board.domain.TestItems.stroke
import org.abdat.syncboard.board.domain.TestItems.text
import org.abdat.syncboard.kernel.InkColor
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.session.domain.ErrorCode
import org.abdat.syncboard.session.domain.SyncMessage

/** The board-sync scenarios (task 6.3) and the undo against a remote edit (task 6.6). */
open class BoardSyncTest {

    /** True in [FramedBoardSyncTest]: the same scenarios through the real codec (task 4.3). */
    protected open val framed: Boolean = false

    /** A host with one item every device has, plus [students] connected students. */
    private suspend fun kotlinx.coroutines.test.TestScope.setUp(students: Int = 2): Pair<SyncHarness, CanvasItem> {
        val h = SyncHarness(this, seed = 11, framed = framed)
        h.startHost()
        repeat(students) { h.addStudent() }
        val x = h.hostDevice.add { text(it.value) }!!
        h.awaitQuiescence()
        return h to x
    }

    @Test
    fun `two students move the same item and the later one at the host wins`() = runTest {
        val (h, x) = setUp()
        val a = h.student("s1"); val b = h.student("s2")
        a.update(x, x.translate(100f, 0f))
        h.advance(200) // A's move reaches the host first
        b.update(x, x.translate(0f, 100f))
        h.awaitQuiescence()
        h.assertConverged()
        assertEquals(x.translate(0f, 100f), h.hostDevice.items().single())
    }

    @Test
    fun `a move of an item someone else deleted leaves it deleted`() = runTest {
        val (h, x) = setUp()
        h.net.latencyMillis = 50L..50L
        h.student("s1").remove(x)
        h.advance(60) // the delete is at the host, but s2 hasn't seen it yet
        h.student("s2").update(x, x.translate(5f, 5f))
        h.awaitQuiescence()
        h.assertConverged()
        assertEquals(emptyList(), h.hostDevice.items())
        assertTrue(h.events.any { "ChangeRefused(code=NOT_APPLICABLE" in it })
    }

    @Test
    fun `a drag that goes on after a remote delete does not bring the item back`() = runTest {
        val (h, x) = setUp()
        h.student("s1").remove(x)
        h.advance(500) // s2 has seen the delete
        h.student("s2").drag(x, frames = 20, dx = 40f)
        h.awaitQuiescence()
        h.assertConverged()
        assertEquals(emptyList(), h.hostDevice.items())
    }

    @Test
    fun `a delete after a move also leaves the item deleted`() = runTest {
        val (h, x) = setUp()
        h.student("s2").update(x, x.translate(5f, 5f))
        h.advance(200)
        h.student("s1").remove(x)
        h.awaitQuiescence()
        h.assertConverged()
        assertEquals(emptyList(), h.hostDevice.items())
    }

    @Test
    fun `permission turned off mid-drag falls back to the host's version`() = runTest {
        val (h, x) = setUp(students = 1)
        val s = h.student("s1")
        h.net.latencyMillis = 40L..40L
        s.drag(x, frames = 10, dx = 50f)
        h.host.setCanDraw(s.peerId, false)
        s.drag(x.translate(50f, 0f), frames = 30, dx = 50f) // refused locally once the permission lands
        h.awaitQuiescence()
        h.assertConverged()
        assertTrue(h.events.any { "ChangeRefused(code=LOCKED" in it }, "an in-flight update should have been refused")
    }

    @Test
    fun `a change in another peer's name is refused as invalid`() = runTest {
        val (h, _) = setUp(students = 1)
        val raw = h.RawPeer("mallory").connect().hello()
        raw.send(SyncMessage.Op(BoardChange.Add(ChangeId(PeerId("s1"), 99), text("forged"), null), null))
        assertEquals(ErrorCode.INVALID, raw.last<SyncMessage.Error>()?.code)
        assertEquals(1, h.hostDevice.items().size)
    }

    @Test
    fun `a ten million point stroke is refused and the session carries on`() = runTest {
        val (h, _) = setUp(students = 1)
        val raw = h.RawPeer("big").connect().hello()
        raw.send(SyncMessage.Op(BoardChange.Add(ChangeId(PeerId("big"), 1), stroke("huge", points = 10_000_000), null), null))
        assertEquals(ErrorCode.TOO_LARGE, raw.last<SyncMessage.Error>()?.code)
        h.student("s1").add { text(it.value) }
        h.awaitQuiescence()
        assertEquals(2, h.hostDevice.items().size)
    }

    @Test
    fun `a student's change during a host drag wins`() = runTest {
        val (h, x) = setUp(students = 1)
        h.net.latencyMillis = 1L..1L
        val studentMove = x.translate(0f, 77f)
        h.hostDevice.update(x, x.translate(10f, 0f)) // pending for up to 33 ms
        h.student("s1").update(x, studentMove)
        h.advance(10)
        h.awaitQuiescence()
        h.assertConverged()
        assertEquals(studentMove, h.hostDevice.items().single())
    }

    @Test
    fun `a clear from a student is refused`() = runTest {
        val (h, _) = setUp(students = 0)
        val raw = h.RawPeer("kid").connect().hello()
        raw.send(SyncMessage.Op(BoardChange.Clear(ChangeId(PeerId("kid"), 1)), null))
        assertEquals(ErrorCode.LOCKED, raw.last<SyncMessage.Error>()?.code)
        assertEquals(1, h.hostDevice.items().size)
    }

    @Test
    fun `the host's clear reaches every student and its undo restores the board`() = runTest {
        val (h, x) = setUp()
        val y = h.hostDevice.add { text(it.value) }!!
        h.awaitQuiescence()
        val undo = h.hostBoards.clear()!!
        h.awaitQuiescence()
        h.assertConverged()
        assertEquals(emptyList(), h.student("s1").items())
        h.hostDevice.history.record(undo)
        h.hostDevice.undo()
        h.awaitQuiescence()
        h.assertConverged()
        assertEquals(listOf(x, y), h.student("s2").items())
    }

    @Test
    fun `undo after a remote edit is skipped`() = runTest {
        val (h, x) = setUp(students = 1)
        val s = h.student("s1")
        val recolored = x.recolor(InkColor.Red)
        s.update(x, recolored)
        h.awaitQuiescence()
        val moved = recolored.translate(30f, 0f)
        h.hostDevice.update(recolored, moved)
        h.awaitQuiescence()
        s.undo()
        h.awaitQuiescence()
        h.assertConverged()
        assertEquals(moved, h.hostDevice.items().single())
    }

    @Test
    fun `a refused add disappears from the student's board`() = runTest {
        val (h, _) = setUp(students = 1)
        val s = h.student("s1")
        h.net.latencyMillis = 100L..100L
        h.host.setCanDraw(s.peerId, false)
        s.add { text(it.value) } // the permission change hasn't arrived yet
        assertEquals(2, s.items().size)
        h.awaitQuiescence()
        h.assertConverged()
        assertEquals(1, s.items().size)
    }
}
