package org.abdat.syncboard.session.domain

import org.abdat.syncboard.kernel.HostAddress
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.kernel.Point
import org.abdat.syncboard.kernel.SessionId

enum class SessionRole { Host, Student }

/** Board is the default session; Game opens the Draw & Guess screen; Quiz opens the Quiz screen. */
enum class SessionKind { Board, Game, Quiz }

/** A collaborative session advertised on the LAN. One session edits exactly one board. */
data class Session(
    val id: SessionId,
    val name: SessionName,
    val hostName: DisplayName,
    val participantCount: Int,
    val address: HostAddress,
    val boardId: BoardId,
    val studentsCanDraw: Boolean = true,
    val kind: SessionKind = SessionKind.Board,
    /** Other addresses of the host, in ranked order, for networks where [address] is not the reachable one. */
    val otherAddresses: List<HostAddress> = emptyList(),
)

/** Identity of this device on the LAN. */
data class LocalDevice(
    val name: DisplayName,
    val address: HostAddress,
    val networkName: String?,
    /** The device's other LAN addresses, ranked; [address] is the best candidate. */
    val otherAddresses: List<HostAddress> = emptyList(),
) {
    /** False when no LAN address was found and [address] is only the loopback fallback. */
    val isOnNetwork: Boolean get() = address.host != HostAddress.LOOPBACK
}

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

/**
 * What a peer sees of the host's Follow me (spotlight spec): whether it is on, the host's latest
 * viewport, and, on a student, whether its own laser is allowed.
 */
data class SpotlightState(
    val on: Boolean = false,
    val viewport: LiveEvent.Viewport? = null,
    val canPoint: Boolean = false,
)

/** A laser pointer in view: a short trail ending at the pointer; gone once it fades (spotlight spec). */
data class PeerLaser(val peerId: PeerId, val trail: List<Point>, val down: Boolean, val updatedAt: Long)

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
    /** Set while the board is read-only for a reason other than permission (design D13). */
    val readOnlyReason: ReadOnlyReason? = null,
    /** The session PIN, for the host's Session info only; always null for a student. */
    val pin: SessionPin? = null,
) {
    val localPeer: Peer? get() = peers.firstOrNull { it.id == localPeerId }

    val canDraw: Boolean get() = readOnlyReason == null && (role == SessionRole.Host || localPeer?.canDraw == true)
}

/** What a host says about itself on `/health`, shown before joining from a link (join-link spec). */
data class HostPreview(
    val sessionId: SessionId,
    /** Null when the host reported a name that breaks the text rules. */
    val name: SessionName?,
    /** Everyone connected, the host included. */
    val participants: Int,
    val protocolVersion: Int,
)
