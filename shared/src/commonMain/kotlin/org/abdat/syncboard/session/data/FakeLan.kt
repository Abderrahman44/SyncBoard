package org.abdat.syncboard.session.data

import org.abdat.syncboard.board.data.InMemoryBoardRepository
import org.abdat.syncboard.kernel.HostAddress
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.SessionId
import org.abdat.syncboard.session.domain.DisplayName
import org.abdat.syncboard.session.domain.Session
import org.abdat.syncboard.session.domain.SessionName

/**
 * A pretend classroom network. Each entry exercises one UI path: a normal join, a slow join,
 * a view-only session, an unreachable host and a session behind a PIN.
 */
internal object FakeLan {

    const val NETWORK_NAME = "ESI-Lab-5G"

    data class RemoteSession(
        val session: Session,
        val studentNames: List<DisplayName>,
        val joinDelayMillis: Long = 1_200,
        val reachable: Boolean = true,
        /** The PIN a student must give; null joins without one. */
        val pin: String? = null,
    )

    /** Names here are constants, so a typo fails at startup (design D2). */
    fun displayName(raw: String) = DisplayName.parse(raw).getOrThrow()

    fun displayNames(vararg raw: String) = raw.map(::displayName)

    private fun session(id: String, name: String, host: String, count: Int, ip: String, canDraw: Boolean = true) = Session(
        id = SessionId(id),
        name = SessionName.parse(name).getOrThrow(),
        hostName = displayName(host),
        participantCount = count,
        address = HostAddress(ip, HostAddress.DEFAULT_PORT),
        boardId = BoardId(InMemoryBoardRepository.SESSION_BOARD_PREFIX + id),
        studentsCanDraw = canDraw,
    )

    val sessions: List<RemoteSession> = listOf(
        RemoteSession(
            session("physics-2b", "Physics 2B — Mr. Haddad", "Galaxy Tab S9", 12, "192.168.1.31"),
            studentNames = displayNames("Amina", "Yacine", "Lina", "Karim"),
        ),
        RemoteSession(
            session("calculus-group", "Calculus study group", "Sara's Pixel 8", 4, "192.168.1.44"),
            studentNames = displayNames("Sara", "Nour"),
            joinDelayMillis = 2_400,
        ),
        RemoteSession(
            session("linear-algebra", "Linear Algebra — TD 3", "Lab-PC-07", 21, "192.168.1.57", canDraw = false),
            studentNames = displayNames("Imane", "Walid", "Rania"),
        ),
        RemoteSession(
            session("chemistry-lab", "Chemistry lab", "Rami's laptop", 6, "192.168.1.62"),
            studentNames = emptyList(),
            reachable = false,
        ),
        RemoteSession(
            session("robotics-club", "Robotics club", "Ms. Amel's iPad", 8, "192.168.1.73"),
            studentNames = displayNames("Adam", "Meriem"),
            pin = "2468",
        ),
    )

    fun find(id: SessionId): RemoteSession? = sessions.firstOrNull { it.session.id == id }

    fun find(address: HostAddress): RemoteSession? = sessions.firstOrNull { it.session.address == address }
}
