package org.abdat.syncboard.session.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.abdat.syncboard.board.application.ApplyEditUseCase
import org.abdat.syncboard.board.application.EditContext
import org.abdat.syncboard.board.domain.TestItems.stroke
import org.abdat.syncboard.board.domain.TestItems.text
import org.abdat.syncboard.session.domain.ConnectionStatus
import org.abdat.syncboard.session.domain.RejectReason
import org.abdat.syncboard.session.domain.SessionError
import org.abdat.syncboard.session.domain.SessionPin

/** PIN and moderation through `LanSessionRepository` over the in-memory frame network (session-pin, session-moderation specs). */
class LanModerationTest {

    private fun pin(raw: String) = SessionPin.parse(raw).getOrThrow()

    private suspend fun TestScope.awaitUntil(bed: LanTestbed, what: String, condition: suspend () -> Boolean) {
        repeat(600) {
            if (condition()) return
            bed.advance(100)
        }
        fail("Timed out: $what")
    }

    // ---- PIN ----

    @Test
    fun `a join without the pin opens no connection`() = runTest {
        val bed = LanTestbed(this)
        val hosted = bed.device("laptop", "10.0.0.1").host(pin = "4821").getOrThrow()
        bed.directory[hosted.id] = listOf(hosted.address)
        val student = bed.device("phone", "10.0.0.2")

        assertIs<SessionError.PinRequired>(student.sessions.joinByAddress(hosted.address).exceptionOrNull())
        assertIs<SessionError.PinRequired>(student.sessions.join(hosted.id).exceptionOrNull())
        assertEquals(0, bed.net.openLinks)
    }

    @Test
    fun `a wrong pin is refused and the right one joins`() = runTest {
        val bed = LanTestbed(this)
        val hosted = bed.device("laptop", "10.0.0.1").host(pin = "4821").getOrThrow()
        val student = bed.device("phone", "10.0.0.2")

        val wrong = student.sessions.joinByAddress(hosted.address, pin("0000")).exceptionOrNull()
        assertEquals(RejectReason.BAD_PIN, assertIs<SessionError.Rejected>(wrong).reason)
        val joined = student.sessions.joinByAddress(hosted.address, pin("4821")).getOrThrow()
        assertEquals(hosted.id, joined.id)
    }

    @Test
    fun `the pin is advertised as needed and shown only to the host`() = runTest {
        val bed = LanTestbed(this)
        val host = bed.device("laptop", "10.0.0.1")
        val hosted = host.host(pin = "4821").getOrThrow()
        assertEquals("1", host.mdns.active.single().service.txt["pin"])
        assertEquals(pin("4821"), host.sessions.observeBoardSession(hosted.id).first().pin)

        val student = bed.device("phone", "10.0.0.2")
        val joined = student.sessions.joinByAddress(hosted.address, pin("4821")).getOrThrow()
        assertNull(student.sessions.observeBoardSession(joined.id).first().pin)
    }

    @Test
    fun `a dropped link reconnects with the pin it joined with`() = runTest {
        val bed = LanTestbed(this)
        val hosted = bed.device("laptop", "10.0.0.1").host(pin = "4821").getOrThrow()
        val student = bed.device("phone", "10.0.0.2")
        val joined = student.sessions.joinByAddress(hosted.address, pin("4821")).getOrThrow()
        bed.advance(500)

        bed.net.disconnect("phone")
        awaitUntil(bed, "the student notices the drop") {
            student.sessions.observeBoardSession(joined.id).first().connection is ConnectionStatus.Reconnecting
        }
        awaitUntil(bed, "the student is back") {
            student.sessions.observeBoardSession(joined.id).first().connection is ConnectionStatus.Live
        }
    }

    // ---- moderation ----

    @Test
    fun `everyone off is the default the host sees`() = runTest {
        val bed = LanTestbed(this)
        val host = bed.device("laptop", "10.0.0.1")
        val hosted = host.host().getOrThrow()
        val student = bed.device("phone", "10.0.0.2")
        val joined = student.sessions.joinByAddress(hosted.address).getOrThrow()
        bed.advance(500)

        host.sessions.setEveryoneCanDraw(hosted.id, false)
        awaitUntil(bed, "drawing off for the student") { !student.sessions.observeBoardSession(joined.id).first().canDraw }
        assertFalse(host.sessions.observeBoardSession(hosted.id).first().session.studentsCanDraw)
    }

    @Test
    fun `a removed student can join the host's next session`() = runTest {
        val bed = LanTestbed(this)
        val host = bed.device("laptop", "10.0.0.1")
        val first = host.host().getOrThrow()
        val student = bed.device("phone", "10.0.0.2")
        val joined = student.sessions.joinByAddress(first.address).getOrThrow()
        bed.advance(500)
        val me = student.sessions.observeBoardSession(joined.id).first().localPeerId

        host.sessions.removePeer(first.id, me)
        bed.advance(1_000)
        val again = student.sessions.joinByAddress(first.address).exceptionOrNull()
        assertEquals(RejectReason.REMOVED, assertIs<SessionError.Rejected>(again).reason)

        host.sessions.leave(first.id)
        val second = host.host().getOrThrow()
        assertEquals(second.id, student.sessions.joinByAddress(second.address).getOrThrow().id)
    }

    @Test
    fun `clear and undo reach the student`() = runTest {
        val bed = LanTestbed(this)
        val host = bed.device("laptop", "10.0.0.1")
        val board = host.newBoard()
        val hosted = host.host(board).getOrThrow()
        val student = bed.device("phone", "10.0.0.2")
        val joined = student.sessions.joinByAddress(hosted.address).getOrThrow()
        repeat(3) { n -> host.add(board) { text(it.value, x = n * 10f) } }
        student.add(joined.boardId) { stroke(it.value) }
        awaitUntil(bed, "4 items everywhere") { student.board(joined.boardId).items.size == 4 && host.board(board).items.size == 4 }
        val before = host.board(board).items

        val undo = host.sessions.clearBoard(hosted.id)
        awaitUntil(bed, "an empty board everywhere") { student.board(joined.boardId).items.isEmpty() }
        assertTrue(host.board(board).items.isEmpty())

        ApplyEditUseCase(host.router).undo(EditContext(board, canEdit = true), undo!!).getOrThrow()
        awaitUntil(bed, "the items are back in order") { student.board(joined.boardId).items == before }
        assertEquals(before, host.board(board).items)
    }

    @Test
    fun `clearing an empty board does nothing`() = runTest {
        val bed = LanTestbed(this)
        val hosted = bed.device("laptop", "10.0.0.1").host().getOrThrow()
        assertNull(bed.device("laptop2", "10.0.0.5").sessions.clearBoard(hosted.id)) // not this device's session
        val host = bed.device("host", "10.0.0.3")
        val mine = host.host().getOrThrow()
        assertNull(host.sessions.clearBoard(mine.id))
    }
}
