package org.abdat.syncboard.session.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.HostAddress
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.kernel.SessionId
import org.abdat.syncboard.session.application.SessionRepository
import org.abdat.syncboard.session.domain.ConnectionStatus
import org.abdat.syncboard.session.domain.LiveEvent
import org.abdat.syncboard.session.domain.SessionError
import org.abdat.syncboard.session.domain.SessionName
import org.abdat.syncboard.session.domain.SessionPin
import org.abdat.syncboard.session.domain.SessionRole
import org.abdat.syncboard.kernel.Point

/** What every `SessionRepository` must do, run against the fake and the LAN repository (task 5.6). */
abstract class SessionRepositoryContract {

    /** A fresh repository and a board it may host. */
    protected abstract suspend fun TestScope.subject(): Pair<SessionRepository, BoardId>

    private val name = SessionName.parse("Algebra").getOrThrow()

    @Test
    fun `hosting gives a session the host observes`() = runTest {
        val (sessions, board) = subject()
        val session = sessions.host(name, studentsCanDraw = true, boardId = board).getOrThrow()
        assertEquals(name, session.name)
        assertEquals(board, session.boardId)
        val observed = sessions.observeBoardSession(session.id).first()
        assertEquals(SessionRole.Host, observed.role)
        assertIs<ConnectionStatus.Hosting>(observed.connection)
        assertTrue(observed.localPeer?.role == SessionRole.Host)
        assertTrue(observed.canDraw)
    }

    @Test
    fun `a left session is no longer observed`() = runTest {
        val (sessions, board) = subject()
        val session = sessions.host(name, studentsCanDraw = true, boardId = board).getOrThrow()
        sessions.leave(session.id)
        assertNull(withTimeoutOrNull(1_000) { sessions.observeBoardSession(session.id).first() })
        sessions.sendLive(session.id, LiveEvent.Cursor(Point(1f, 2f))) // nothing to send to; must not fail
    }

    @Test
    fun `hosting with a pin shows it to the host only`() = runTest {
        val (sessions, board) = subject()
        val pin = SessionPin.parse("4821").getOrThrow()
        val session = sessions.host(name, studentsCanDraw = true, boardId = board, pin = pin).getOrThrow()
        assertEquals(pin, sessions.observeBoardSession(session.id).first().pin)
    }

    @Test
    fun `moderation of a session this device does not host does nothing`() = runTest {
        val (sessions, _) = subject()
        val other = SessionId("not-hosted-here")
        sessions.setEveryoneCanDraw(other, false)
        sessions.removePeer(other, PeerId("someone"))
        assertNull(sessions.clearBoard(other))
    }

    @Test
    fun `joining where nobody listens fails as unreachable`() = runTest {
        val (sessions, _) = subject()
        val result = sessions.joinByAddress(HostAddress("10.9.9.9", 8080))
        assertIs<SessionError.HostUnreachable>(result.exceptionOrNull())
    }

    /** An active student session if the testbed can set one up. */
    protected open suspend fun TestScope.studentSubject(): SessionRepository? = null

    @Test
    fun `hostGame fails for a student session`() = runTest {
        val student = studentSubject() ?: return@runTest
        val result = student.hostGame(name) { error("should not attach") }
        assertIs<SessionError.NotHost>(result.exceptionOrNull())
    }

    @Test
    fun `sendGame is a no-op without an active student session`() = runTest {
        val (sessions, _) = subject()
        sessions.sendGame(SessionId("other"), org.abdat.syncboard.session.domain.GameMessage.ClearRequest)
    }
}

class FakeSessionRepositoryContractTest : SessionRepositoryContract() {
    override suspend fun TestScope.subject(): Pair<SessionRepository, BoardId> =
        FakeSessionRepository(FakeDeviceRepository("Laptop"), { testScheduler.currentTime }) to BoardId("board-1")

    override suspend fun TestScope.studentSubject(): SessionRepository {
        val repo = FakeSessionRepository(
            FakeDeviceRepository("Phone"),
            { testScheduler.currentTime },
            FakeSessionRepository.Timing(hostStartMillis = 10, studentJoinEveryMillis = 100),
        )
        repo.join(SessionId("physics-2b")).getOrThrow()
        return repo
    }
}

class LanSessionRepositoryContractTest : SessionRepositoryContract() {
    override suspend fun TestScope.subject(): Pair<SessionRepository, BoardId> {
        val device = LanTestbed(this).device("laptop", "10.0.0.1")
        return device.sessions to device.newBoard()
    }

    override suspend fun TestScope.studentSubject(): SessionRepository {
        val bed = LanTestbed(this)
        val host = bed.device("laptop", "10.0.0.1")
        val student = bed.device("phone", "10.0.0.2")
        val hosted = host.host().getOrThrow()
        student.sessions.joinByAddress(hosted.address).getOrThrow()
        return student.sessions
    }
}
