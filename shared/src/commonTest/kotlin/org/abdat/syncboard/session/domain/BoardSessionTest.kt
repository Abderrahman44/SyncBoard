package org.abdat.syncboard.session.domain

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.HostAddress
import org.abdat.syncboard.kernel.SessionId
import org.abdat.syncboard.session.domain.SyncTestPeers.name
import org.abdat.syncboard.session.domain.SyncTestPeers.student

class BoardSessionTest {

    private val me = student("me", canDraw = true).copy(isLocal = true)
    private val session = Session(
        id = SessionId("s"),
        name = SessionName.parse("Physics").getOrThrow(),
        hostName = name("Host"),
        participantCount = 2,
        address = HostAddress.parse("192.168.1.2:8765")!!,
        boardId = BoardId("b"),
    )

    private fun boardSession(reason: ReadOnlyReason?, role: SessionRole = SessionRole.Student) =
        BoardSession(session, role, me.id, ConnectionStatus.Live(2), listOf(me), readOnlyReason = reason)

    @Test
    fun `a student with permission can draw`() = assertTrue(boardSession(null).canDraw)

    @Test
    fun `a read-only reason wins over permission`() {
        assertFalse(boardSession(ReadOnlyReason.OutboxFull).canDraw)
        assertFalse(boardSession(ReadOnlyReason.HostGone).canDraw)
        assertFalse(boardSession(ReadOnlyReason.HostGone, SessionRole.Host).canDraw)
    }
}
