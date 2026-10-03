package org.abdat.syncboard.session.application

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.abdat.syncboard.board.data.InMemoryBoardRepository
import org.abdat.syncboard.kernel.InvalidText
import org.abdat.syncboard.kernel.SessionId
import org.abdat.syncboard.session.data.FakeDeviceRepository
import org.abdat.syncboard.session.data.FakeSessionRepository
import org.abdat.syncboard.session.domain.BoardSession
import org.abdat.syncboard.session.domain.SessionError
import org.abdat.syncboard.session.domain.SessionRole

class SessionUseCasesTest {

    private val boards = InMemoryBoardRepository(now = { 0L }, seed = false)
    private val sessions = FakeSessionRepository(
        FakeDeviceRepository("Test device"),
        now = { 0L },
        FakeSessionRepository.Timing(hostStartMillis = 10, studentJoinEveryMillis = 100, dropAfterMillis = 1_000_000_000),
    )

    @Test
    fun `hosting with a blank name fails`() = runTest {
        val error = HostSessionUseCase(sessions, boards)("   ", studentsCanDraw = true).exceptionOrNull()
        assertEquals(InvalidText.Reason.Blank, assertIs<InvalidText>(error).reason)
    }

    @Test
    fun `hosting with a name over 40 characters fails`() = runTest {
        val error = HostSessionUseCase(sessions, boards)("x".repeat(41), studentsCanDraw = true).exceptionOrNull()
        assertEquals(InvalidText.Reason.TooLong, assertIs<InvalidText>(error).reason)
    }

    @Test
    fun `hosting with a line break in the name fails`() = runTest {
        val error = HostSessionUseCase(sessions, boards)("Physics\n2B", studentsCanDraw = true).exceptionOrNull()
        assertEquals(InvalidText.Reason.BadCharacter, assertIs<InvalidText>(error).reason)
        assertTrue(boards.observeBoards().first().isEmpty(), "no board is created for an invalid name")
    }

    @Test
    fun `hosting creates a board then starts the session`() = runTest {
        val session = HostSessionUseCase(sessions, boards)("  Physics 2B ", studentsCanDraw = false).getOrThrow()
        assertEquals("Physics 2B", session.name.value)
        assertFalse(session.studentsCanDraw)
        val created = boards.observeBoards().first().single()
        assertEquals(session.boardId, created.id)
        assertEquals("Physics 2B", created.title.value)
    }

    @Test
    fun `manual join validates the address first`() = runTest {
        val error = JoinByAddressUseCase(sessions)("192.168.1.").exceptionOrNull()
        assertIs<SessionError.InvalidAddress>(error)
    }

    @Test
    fun `manual join to an unknown address is unreachable`() = runTest {
        val error = JoinByAddressUseCase(sessions)("10.1.2.3:8080").exceptionOrNull()
        assertIs<SessionError.HostUnreachable>(error)
    }

    @Test
    fun `joining an unreachable host fails`() = runTest {
        val error = JoinSessionUseCase(sessions)(SessionId("chemistry-lab")).exceptionOrNull()
        assertIs<SessionError.HostUnreachable>(error)
    }

    @Test
    fun `students cannot change drawing permission`() = runTest {
        val joined = JoinSessionUseCase(sessions)(SessionId("physics-2b")).getOrThrow()
        val boardSession = sessions.observeBoardSession(joined.id).first()
        assertEquals(SessionRole.Student, boardSession.role)
        val peer = boardSession.peers.first { !it.isLocal && it.role == SessionRole.Student }
        val error = SetPeerDrawingPermissionUseCase(sessions)(boardSession, peer.id, false).exceptionOrNull()
        assertIs<SessionError.NotHost>(error)
    }

    @Test
    fun `the host can revoke a student's drawing`() = runTest {
        val hosted = HostSessionUseCase(sessions, boards)("Physics 2B", studentsCanDraw = true).getOrThrow()
        val latest = observe(hosted.id)
        advanceTimeBy(150)
        runCurrent()
        val student = latest.value!!.peers.first { it.role == SessionRole.Student }
        assertTrue(student.canDraw)

        SetPeerDrawingPermissionUseCase(sessions)(latest.value!!, student.id, canDraw = false).getOrThrow()
        runCurrent()
        assertFalse(latest.value!!.peers.first { it.id == student.id }.canDraw)
    }

    private fun TestScope.observe(id: SessionId): MutableStateFlow<BoardSession?> {
        val latest = MutableStateFlow<BoardSession?>(null)
        backgroundScope.launch { sessions.observeBoardSession(id).collect { latest.value = it } }
        return latest
    }
}
