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
import org.abdat.syncboard.session.application.SessionRepository
import org.abdat.syncboard.session.domain.ConnectionStatus
import org.abdat.syncboard.session.domain.LiveEvent
import org.abdat.syncboard.session.domain.SessionError
import org.abdat.syncboard.session.domain.SessionName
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
    fun `joining where nobody listens fails as unreachable`() = runTest {
        val (sessions, _) = subject()
        val result = sessions.joinByAddress(HostAddress("10.9.9.9", 8080))
        assertIs<SessionError.HostUnreachable>(result.exceptionOrNull())
    }
}

class FakeSessionRepositoryContractTest : SessionRepositoryContract() {
    override suspend fun TestScope.subject(): Pair<SessionRepository, BoardId> =
        FakeSessionRepository(FakeDeviceRepository("Laptop"), { testScheduler.currentTime }) to BoardId("board-1")
}

class LanSessionRepositoryContractTest : SessionRepositoryContract() {
    override suspend fun TestScope.subject(): Pair<SessionRepository, BoardId> {
        val device = LanTestbed(this).device("laptop", "10.0.0.1")
        return device.sessions to device.newBoard()
    }
}
