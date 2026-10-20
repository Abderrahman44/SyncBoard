package org.abdat.syncboard.session.data

import org.abdat.syncboard.session.domain.PROTOCOL_VERSION
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import org.abdat.syncboard.board.domain.TestItems.stroke
import org.abdat.syncboard.board.domain.TestItems.text
import org.abdat.syncboard.kernel.HostAddress
import org.abdat.syncboard.session.domain.ConnectionStatus
import org.abdat.syncboard.session.domain.DisplayName
import org.abdat.syncboard.session.domain.ReadOnlyReason
import org.abdat.syncboard.session.domain.RejectReason
import org.abdat.syncboard.session.domain.SessionError
import org.abdat.syncboard.session.domain.SessionLimits
import org.abdat.syncboard.session.domain.SessionNotice
import org.abdat.syncboard.session.domain.SessionRole
import org.abdat.syncboard.session.domain.SessionKind

/** `LanSessionRepository` over the in-memory frame network, through the real codec (task 5.6). */
class LanSessionRepositoryTest {

    private suspend fun TestScope.awaitUntil(bed: LanTestbed, what: String, condition: suspend () -> Boolean) {
        repeat(600) {
            if (condition()) return
            bed.advance(100)
        }
        fail("Timed out: $what")
    }

    @Test
    fun `a host and two students edit through the use cases and converge`() = runTest {
        val bed = LanTestbed(this)
        val host = bed.device("laptop", "10.0.0.1")
        val board = host.newBoard()
        val hosted = host.host(board).getOrThrow()
        assertEquals(HostAddress("10.0.0.1", 8080), hosted.address)
        assertEquals(listOf(HostAddress("172.17.0.1", 8080)), hosted.otherAddresses)

        val students = listOf(bed.device("phone", "10.0.0.2"), bed.device("tablet", "10.0.0.3"))
        val joined = students.map { it.sessions.joinByAddress(hosted.address).getOrThrow() }
        joined.forEach { assertEquals(hosted.id, it.id); assertEquals("Algebra", it.name.value); assertEquals("Device laptop", it.hostName.value) }

        host.add(board) { text(it.value) }
        students.forEachIndexed { i, s -> s.add(joined[i].boardId) { stroke(it.value, x = i * 10f) } }
        awaitUntil(bed, "everyone has the host's board") {
            val expected = host.board(board).items
            expected.size == 3 && students.indices.all { i -> students[i].board(joined[i].boardId).items == expected }
        }
        val observed = host.sessions.observeBoardSession(hosted.id).first()
        assertEquals(ConnectionStatus.Hosting(2), observed.connection)
        assertEquals(3, observed.peers.size)
        // The joined board is a session cache: it never appears in the student's library.
        assertEquals(emptyList(), students[0].router.observeBoards().first())
    }

    @Test
    fun `the host's permission and leave reach the students`() = runTest {
        val bed = LanTestbed(this)
        val host = bed.device("laptop", "10.0.0.1")
        val hosted = host.host().getOrThrow()
        val student = bed.device("phone", "10.0.0.2")
        val joined = student.sessions.joinByAddress(hosted.address).getOrThrow()
        val notices = mutableListOf<SessionNotice>()
        backgroundScope.launch { student.sessions.observeNotices(joined.id).collect { notices += it } }
        bed.advance(500)

        val me = student.sessions.observeBoardSession(joined.id).first().localPeerId
        host.sessions.setPeerCanDraw(hosted.id, me, false)
        awaitUntil(bed, "drawing turned off") { !student.sessions.observeBoardSession(joined.id).first().canDraw }

        host.sessions.leave(hosted.id)
        awaitUntil(bed, "the student sees the end") {
            student.sessions.observeBoardSession(joined.id).first().readOnlyReason == ReadOnlyReason.HostGone
        }
        assertEquals(listOf<SessionNotice>(SessionNotice.Ended), notices)
        assertNull(withTimeoutOrNull(500) { host.sessions.observeBoardSession(hosted.id).first() })
    }

    @Test
    fun `join failures say why and leave nothing running`() = runTest {
        val bed = LanTestbed(this, SessionLimits(capacity = 1))
        val host = bed.device("laptop", "10.0.0.1")
        val hosted = host.host().getOrThrow()
        bed.device("first", "10.0.0.2").sessions.joinByAddress(hosted.address).getOrThrow()

        val late = bed.device("late", "10.0.0.3")
        assertEquals(RejectReason.SESSION_FULL, (late.sessions.joinByAddress(hosted.address).exceptionOrNull() as SessionError.Rejected).reason)

        val web = HostAddress("10.0.0.50", 8080)
        bed.notSyncBoard += web
        assertIs<SessionError.NotSyncBoard>(late.sessions.joinByAddress(web).exceptionOrNull())

        bed.versions[hosted.address] = PROTOCOL_VERSION + 1
        assertEquals(RejectReason.VERSION_MISMATCH, (late.sessions.joinByAddress(hosted.address).exceptionOrNull() as SessionError.Rejected).reason)

        // This test bed's discovery has never seen the session.
        assertIs<SessionError.SessionGone>(late.sessions.join(hosted.id).exceptionOrNull())
        // No failed attempt left a link open: the host still counts one student.
        bed.advance(2_000)
        assertEquals(ConnectionStatus.Hosting(1), host.sessions.observeBoardSession(hosted.id).first().connection)
    }

    @Test
    fun `hosting while joined leaves the joined session first`() = runTest {
        val bed = LanTestbed(this)
        val teacher = bed.device("laptop", "10.0.0.1")
        val hosted = teacher.host().getOrThrow()
        val student = bed.device("phone", "10.0.0.2")
        val joined = student.sessions.joinByAddress(hosted.address).getOrThrow()
        val own = student.host().getOrThrow()

        assertNull(withTimeoutOrNull(500) { student.sessions.observeBoardSession(joined.id).first() })
        assertEquals(SessionRole.Host, student.sessions.observeBoardSession(own.id).first().role)
        awaitUntil(bed, "the teacher sees the student leave") {
            teacher.sessions.observeBoardSession(hosted.id).first().connection == ConnectionStatus.Hosting(0)
        }
    }

    @Test
    fun `an edit lost with the app is sent once when the student joins again`() = runTest {
        val bed = LanTestbed(this)
        val host = bed.device("laptop", "10.0.0.1")
        val board = host.newBoard()
        val hosted = host.host(board).getOrThrow()
        val settings = InMemorySettingsStore(DisplayName.parse("Phone").getOrThrow())
        val outbox = InMemoryOutboxStore()

        val before = bed.device("phone", "10.0.0.2", settings, outbox)
        val joined = before.sessions.joinByAddress(hosted.address).getOrThrow()
        bed.net.partition("phone") // the network drops before the stroke leaves
        before.add(joined.boardId) { stroke(it.value) }
        before.sessions.shutdown() // the app is closed; the outbox survives

        bed.net.heal()
        val after = bed.device("phone", "10.0.0.2", settings, outbox)
        val again = after.sessions.joinByAddress(hosted.address).getOrThrow()
        assertEquals(joined.boardId, again.boardId)
        awaitUntil(bed, "the stroke reaches the host") { host.board(board).items.size == 1 }
        bed.advance(3_000)
        assertEquals(1, host.board(board).items.size)
        assertEquals(after.board(again.boardId).items, host.board(board).items)
        assertTrue(outbox.load(again.boardId).isEmpty())
    }

    @Test
    fun `game board stays out of the library`() = runTest {
        val bed = LanTestbed(this)
        val host = bed.device("laptop", "10.0.0.1")
        val hosted = host.hostGame().getOrThrow()
        val student = bed.device("phone", "10.0.0.2")
        val joined = student.sessions.joinByAddress(hosted.address).getOrThrow()
        bed.advance(500)

        assertEquals(emptyList(), host.router.observeBoards().first())
        assertEquals(emptyList(), student.router.observeBoards().first())
    }

    @Test
    fun `student joins a game`() = runTest {
        val bed = LanTestbed(this)
        val host = bed.device("laptop", "10.0.0.1")
        val hosted = host.hostGame().getOrThrow()
        assertEquals(SessionKind.Game, hosted.kind)

        val student = bed.device("phone", "10.0.0.2")
        val joined = student.sessions.joinByAddress(hosted.address).getOrThrow()
        assertEquals(SessionKind.Game, joined.kind)
    }

    @Test
    fun `older host defaults to board kind`() = runTest {
        val bed = LanTestbed(this)
        val host = bed.device("laptop", "10.0.0.1")
        val board = host.newBoard()
        val hosted = host.host(board).getOrThrow()
        assertEquals(SessionKind.Board, hosted.kind)

        val student = bed.device("phone", "10.0.0.2")
        val joined = student.sessions.joinByAddress(hosted.address).getOrThrow()
        assertEquals(SessionKind.Board, joined.kind)
    }
}
