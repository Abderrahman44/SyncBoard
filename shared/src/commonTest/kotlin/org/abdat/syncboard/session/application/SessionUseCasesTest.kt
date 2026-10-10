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
import org.abdat.syncboard.board.domain.TestItems.text
import org.abdat.syncboard.board.domain.TextItem
import org.abdat.syncboard.kernel.InvalidText
import org.abdat.syncboard.kernel.SessionId
import org.abdat.syncboard.session.data.FakeDeviceRepository
import org.abdat.syncboard.session.data.FakeSessionRepository
import org.abdat.syncboard.session.domain.BoardSession
import org.abdat.syncboard.session.domain.InvalidPin
import org.abdat.syncboard.session.domain.RejectReason
import org.abdat.syncboard.session.domain.SessionError
import org.abdat.syncboard.session.domain.SessionPin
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

    // ---- PIN ----

    @Test
    fun `hosting with an invalid pin fails and creates no board`() = runTest {
        val error = HostSessionUseCase(sessions, boards)("Physics 2B", studentsCanDraw = true, pin = "48").exceptionOrNull()
        assertEquals(InvalidPin.Reason.TooShort, assertIs<InvalidPin>(error).reason)
        assertTrue(boards.observeBoards().first().isEmpty())
    }

    @Test
    fun `hosting with a pin shows it to the host`() = runTest {
        val hosted = HostSessionUseCase(sessions, boards)("Physics 2B", studentsCanDraw = true, pin = "0042").getOrThrow()
        assertEquals("0042", sessions.observeBoardSession(hosted.id).first().pin?.value)
    }

    @Test
    fun `joining a pin session asks for the pin and checks it`() = runTest {
        val join = JoinSessionUseCase(sessions)
        val robotics = SessionId("robotics-club")
        assertIs<SessionError.PinRequired>(join(robotics).exceptionOrNull())
        val wrong = join(robotics, SessionPin.parse("0000").getOrThrow()).exceptionOrNull()
        assertEquals(RejectReason.BAD_PIN, assertIs<SessionError.Rejected>(wrong).reason)
        assertEquals(robotics, join(robotics, SessionPin.parse("2468").getOrThrow()).getOrThrow().id)
    }

    // ---- moderation ----

    @Test
    fun `students cannot moderate`() = runTest {
        val joined = JoinSessionUseCase(sessions)(SessionId("physics-2b")).getOrThrow()
        val student = sessions.observeBoardSession(joined.id).first()
        val other = student.peers.first { !it.isLocal && it.role == SessionRole.Student }
        assertIs<SessionError.NotHost>(SetEveryoneCanDrawUseCase(sessions)(student, false).exceptionOrNull())
        assertIs<SessionError.NotHost>(RemovePeerUseCase(sessions)(student, other.id).exceptionOrNull())
        assertIs<SessionError.NotHost>(ClearBoardUseCase(sessions)(student).exceptionOrNull())
        assertTrue(sessions.observeBoardSession(joined.id).first().peers.any { it.id == other.id })
    }

    @Test
    fun `the host turns drawing off for everyone`() = runTest {
        val hosted = HostSessionUseCase(sessions, boards)("Physics 2B", studentsCanDraw = true).getOrThrow()
        val latest = observe(hosted.id)
        advanceTimeBy(250)
        runCurrent()
        SetEveryoneCanDrawUseCase(sessions)(latest.value!!, canDraw = false).getOrThrow()
        runCurrent()
        assertFalse(latest.value!!.session.studentsCanDraw)
        assertTrue(latest.value!!.peers.filter { it.role == SessionRole.Student }.none { it.canDraw })
    }

    @Test
    fun `the host removes a student but never itself`() = runTest {
        val hosted = HostSessionUseCase(sessions, boards)("Physics 2B", studentsCanDraw = true).getOrThrow()
        val latest = observe(hosted.id)
        advanceTimeBy(150)
        runCurrent()
        val student = latest.value!!.peers.first { it.role == SessionRole.Student }
        RemovePeerUseCase(sessions)(latest.value!!, latest.value!!.localPeerId).getOrThrow()
        RemovePeerUseCase(sessions)(latest.value!!, student.id).getOrThrow()
        runCurrent()
        assertTrue(latest.value!!.peers.none { it.id == student.id })
        assertTrue(latest.value!!.peers.any { it.id == latest.value!!.localPeerId })
    }

    // ---- participant copy ----

    @Test
    fun `a saved copy has the same items with new ids and stays independent`() = runTest {
        val joined = JoinSessionUseCase(sessions)(SessionId("physics-2b")).getOrThrow()
        val student = sessions.observeBoardSession(joined.id).first()
        listOf("a", "b", "c").forEach { boards.upsert(joined.boardId, text(it, text = "item $it")) }
        val save = SaveSessionCopyUseCase(boards, boards)

        val copyId = save(student)
        val copy = boards.observeBoard(copyId).first()
        assertEquals(joined.name.value, copy.title.value)
        assertEquals(listOf("item a", "item b", "item c"), copy.items.map { (it as TextItem).text })
        assertTrue(copy.items.map { it.id.value }.none { it in setOf("a", "b", "c") })

        boards.upsert(joined.boardId, text("d"))
        assertEquals(3, boards.observeBoard(copyId).first().items.size)
        save(student)
        assertEquals(2, boards.observeBoards().first().size)
    }

    private fun TestScope.observe(id: SessionId): MutableStateFlow<BoardSession?> {
        val latest = MutableStateFlow<BoardSession?>(null)
        backgroundScope.launch { sessions.observeBoardSession(id).collect { latest.value = it } }
        return latest
    }
}
