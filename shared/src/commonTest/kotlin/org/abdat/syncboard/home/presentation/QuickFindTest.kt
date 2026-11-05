package org.abdat.syncboard.home.presentation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.collections.immutable.toImmutableList
import org.abdat.syncboard.board.domain.BoardSummary
import org.abdat.syncboard.board.domain.BoardTitle
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.HostAddress
import org.abdat.syncboard.kernel.SessionId
import org.abdat.syncboard.session.domain.DisplayName
import org.abdat.syncboard.session.domain.LocalDevice
import org.abdat.syncboard.session.domain.Session
import org.abdat.syncboard.session.domain.SessionName

class QuickFindTest {

    private fun board(title: String, at: Long) = BoardSummary(BoardId(title), BoardTitle.parse(title).getOrThrow(), at, isLive = false, preview = emptyList())

    private fun session(name: String, host: String) = NearbySessionUi(
        Session(
            id = SessionId(name),
            name = SessionName.parse(name).getOrThrow(),
            hostName = DisplayName.parse(host).getOrThrow(),
            participantCount = 3,
            address = HostAddress("192.168.1.30", 8080),
            boardId = BoardId("b-$name"),
        ),
        JoinStatus.Idle,
    )

    private val state = HomeUiState(
        device = LocalDevice(DisplayName.parse("Tablet").getOrThrow(), HostAddress("192.168.1.24", 8080), null),
        boards = listOf(board("Kinematics lab", 1), board("Organic chem", 3), board("Kinetic energy", 2)).toImmutableList(),
        sessions = listOf(session("Physics 2B", "Ms. Haddad"), session("Chem 1A", "Mr. Kinsey")).toImmutableList(),
    )

    @Test
    fun `boards match case-insensitively newest first`() =
        assertEquals(listOf("Kinetic energy", "Kinematics lab"), quickFind(state, "KIN").boards.map { it.title.value })

    @Test
    fun `sessions match by session or host name`() {
        assertEquals(listOf("Chem 1A"), quickFind(state, "kins").sessions.map { it.session.name.value })
        assertEquals(listOf("Physics 2B"), quickFind(state, "haddad").sessions.map { it.session.name.value })
    }

    @Test
    fun `a blank query lists newest boards and every session`() {
        val all = quickFind(state, "  ")
        assertEquals("Organic chem", all.boards.first().title.value)
        assertEquals(2, all.sessions.size)
    }

    @Test
    fun `no match is empty`() = assertTrue(quickFind(state, "zzz").isEmpty)
}
