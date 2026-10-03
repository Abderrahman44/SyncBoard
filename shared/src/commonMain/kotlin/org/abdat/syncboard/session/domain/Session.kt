package org.abdat.syncboard.session.domain

import org.abdat.syncboard.kernel.HostAddress
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.kernel.Point
import org.abdat.syncboard.kernel.SessionId

enum class SessionRole { Host, Student }

/** A collaborative session advertised on the LAN. One session edits exactly one board. */
data class Session(
    val id: SessionId,
    val name: SessionName,
    val hostName: DisplayName,
    val participantCount: Int,
    val address: HostAddress,
    val boardId: BoardId,
    val studentsCanDraw: Boolean = true,
)

/** Identity of this device on the LAN. */
data class LocalDevice(
    val name: DisplayName,
    val address: HostAddress,
    val networkName: String?,
)

data class Peer(
    val id: PeerId,
    val name: DisplayName,
    val role: SessionRole,
    val canDraw: Boolean,
    /** Index into the presence palette; stable for the lifetime of the session. */
    val presenceSlot: Int,
    val isLocal: Boolean = false,
)

/** Last known pointer position of a remote peer, in board (world) coordinates. */
data class PeerCursor(val peerId: PeerId, val position: Point)

sealed interface ConnectionStatus {
    data object Connecting : ConnectionStatus
    data class Hosting(val peerCount: Int) : ConnectionStatus
    data class Live(val peerCount: Int) : ConnectionStatus
    /** Socket dropped; local edits are buffered and a reconnect is in progress. */
    data class Reconnecting(val disconnectedForMillis: Long) : ConnectionStatus
    data object Offline : ConnectionStatus
}

/** Everything the board screen needs to know about the session it is attached to. */
data class BoardSession(
    val session: Session,
    val role: SessionRole,
    val localPeerId: PeerId,
    val connection: ConnectionStatus,
    val peers: List<Peer>,
    val cursors: List<PeerCursor> = emptyList(),
) {
    val localPeer: Peer? get() = peers.firstOrNull { it.id == localPeerId }

    val canDraw: Boolean get() = role == SessionRole.Host || localPeer?.canDraw == true
}
