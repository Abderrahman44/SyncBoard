package org.abdat.syncboard.domain.model

enum class SessionRole { Host, Student }

/** A collaborative session advertised on the LAN. One session edits exactly one board. */
data class Session(
    val id: SessionId,
    val name: String,
    val hostName: String,
    val participantCount: Int,
    val address: HostAddress,
    val boardId: BoardId,
    val studentsCanDraw: Boolean = true,
)

/** Snapshot of mDNS discovery on the current network. */
data class NearbySessions(
    val networkName: String?,
    val isScanning: Boolean,
    val sessions: List<Session>,
)

/** Identity of this device on the LAN. */
data class LocalDevice(
    val name: String,
    val address: HostAddress,
    val networkName: String?,
)

data class Peer(
    val id: PeerId,
    val name: String,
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
