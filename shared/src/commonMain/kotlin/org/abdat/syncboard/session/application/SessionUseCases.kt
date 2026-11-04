package org.abdat.syncboard.session.application

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import org.abdat.syncboard.board.application.AssetFetchState
import org.abdat.syncboard.board.application.BoardLibrary
import org.abdat.syncboard.board.application.BoardRepository
import org.abdat.syncboard.board.domain.BoardEdit
import org.abdat.syncboard.board.domain.BoardTitle
import org.abdat.syncboard.kernel.AssetId
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.HostAddress
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.kernel.SessionId
import org.abdat.syncboard.session.domain.BoardSession
import org.abdat.syncboard.session.domain.HostPreview
import org.abdat.syncboard.session.domain.LiveEvent
import org.abdat.syncboard.session.domain.LiveStroke
import org.abdat.syncboard.session.domain.PeerLaser
import org.abdat.syncboard.session.domain.SpotlightState
import org.abdat.syncboard.session.domain.LocalDevice
import org.abdat.syncboard.session.domain.Session
import org.abdat.syncboard.session.domain.SessionError
import org.abdat.syncboard.session.domain.SessionName
import org.abdat.syncboard.session.domain.SessionNotice
import org.abdat.syncboard.session.domain.SessionPin
import org.abdat.syncboard.session.domain.SessionRole

class GetLocalDeviceUseCase(private val devices: DeviceRepository) {
    operator fun invoke(): LocalDevice = devices.localDevice()
}

/**
 * Validates the name and the optional PIN, creates a board when hosting from scratch, then starts
 * the host. An invalid name fails with [org.abdat.syncboard.kernel.InvalidText], an invalid PIN
 * with [org.abdat.syncboard.session.domain.InvalidPin]; neither creates a board.
 */
class HostSessionUseCase(
    private val sessions: SessionRepository,
    private val boards: BoardRepository,
) {
    suspend operator fun invoke(name: String, studentsCanDraw: Boolean, boardId: BoardId? = null, pin: String? = null): Result<Session> {
        val sessionName = SessionName.parse(name).getOrElse { return Result.failure(it) }
        val sessionPin = pin?.let { SessionPin.parse(it).getOrElse { error -> return Result.failure(error) } }
        // A valid session name is always a valid board title (40 ≤ 80, same rules).
        val board = boardId ?: boards.createBoard(BoardTitle.parse(sessionName.value).getOrDefault(BoardTitle.UNTITLED))
        return sessions.host(sessionName, studentsCanDraw, board, sessionPin)
    }
}

/** Fails with [SessionError.PinRequired] when the host needs a PIN and [pin] is null. */
class JoinSessionUseCase(private val sessions: SessionRepository) {
    suspend operator fun invoke(sessionId: SessionId, pin: SessionPin? = null): Result<Session> = sessions.join(sessionId, pin)
}

/** Manual-join fallback: validates `ipv4:port` or `syncboard://join` link before any connection attempt. */
class JoinByAddressUseCase(private val sessions: SessionRepository) {
    suspend operator fun invoke(input: String, pin: SessionPin? = null): Result<Session> {
        val link = org.abdat.syncboard.discovery.domain.JoinLink.parse(input.trim())
        val address = link?.address ?: HostAddress.parse(input.trim()) ?: return Result.failure(SessionError.InvalidAddress(input))
        return sessions.joinByAddress(address, pin)
    }
}

class ObserveBoardSessionUseCase(private val sessions: SessionRepository) {
    operator fun invoke(sessionId: SessionId): Flow<BoardSession> = sessions.observeBoardSession(sessionId)
}

/** Only the host may change who can draw, and never their own permission. */
class SetPeerDrawingPermissionUseCase(private val sessions: SessionRepository) {
    suspend operator fun invoke(session: BoardSession, peerId: PeerId, canDraw: Boolean): Result<Unit> {
        if (session.role != SessionRole.Host) return Result.failure(SessionError.NotHost())
        if (peerId == session.localPeerId) return Result.success(Unit)
        sessions.setPeerCanDraw(session.session.id, peerId, canDraw)
        return Result.success(Unit)
    }
}

/** Host only: drawing off or on for every student, and for later joiners (session-moderation spec). */
class SetEveryoneCanDrawUseCase(private val sessions: SessionRepository) {
    suspend operator fun invoke(session: BoardSession, canDraw: Boolean): Result<Unit> {
        if (session.role != SessionRole.Host) return Result.failure(SessionError.NotHost())
        sessions.setEveryoneCanDraw(session.session.id, canDraw)
        return Result.success(Unit)
    }
}

/** Host only: disconnects a student and bans it for the rest of the session. The host never removes itself. */
class RemovePeerUseCase(private val sessions: SessionRepository) {
    suspend operator fun invoke(session: BoardSession, peerId: PeerId): Result<Unit> {
        if (session.role != SessionRole.Host) return Result.failure(SessionError.NotHost())
        if (peerId == session.localPeerId) return Result.success(Unit)
        sessions.removePeer(session.session.id, peerId)
        return Result.success(Unit)
    }
}

/**
 * Host only: clears the board for everyone as one change. The result is the edit that undoes it,
 * for the host's undo history, or null when the board was already empty.
 */
class ClearBoardUseCase(private val sessions: SessionRepository) {
    suspend operator fun invoke(session: BoardSession): Result<BoardEdit.Batch?> {
        if (session.role != SessionRole.Host) return Result.failure(SessionError.NotHost())
        return Result.success(sessions.clearBoard(session.session.id))
    }
}

/**
 * Saves the session board as it stands on this device into the library, named after the session
 * (participant-copy spec). The copy gets fresh item ids and never changes with the session again.
 */
class SaveSessionCopyUseCase(
    /** The board store the session board is read from (the app's router). */
    private val boards: BoardRepository,
    private val library: BoardLibrary,
) {
    suspend operator fun invoke(session: BoardSession): BoardId {
        val items = boards.observeBoard(session.session.boardId).first().items
        // A valid session name is always a valid board title (40 ≤ 80, same rules).
        val title = BoardTitle.parse(session.session.name.value).getOrDefault(BoardTitle.UNTITLED)
        return library.importBoard(title, items)
    }
}

class LeaveSessionUseCase(private val sessions: SessionRepository) {
    suspend operator fun invoke(sessionId: SessionId) = sessions.leave(sessionId)
}

/** Other peers' strokes in progress, for the live-ink layer. */
class ObserveLiveStrokesUseCase(private val sessions: SessionRepository) {
    operator fun invoke(sessionId: SessionId): Flow<List<LiveStroke>> = sessions.observeLiveStrokes(sessionId)
}

/** Shares our stroke in progress or our cursor; never stored. */
class SendLiveEventUseCase(private val sessions: SessionRepository) {
    suspend operator fun invoke(sessionId: SessionId, event: LiveEvent) = sessions.sendLive(sessionId, event)
}

/** Follow me and the laser pointer (spotlight spec): what this device sees, and what the host can switch. */
class SpotlightUseCases(private val sessions: SessionRepository) {
    fun observe(sessionId: SessionId): Flow<SpotlightState> = sessions.observeSpotlight(sessionId)
    fun observeLasers(sessionId: SessionId): Flow<List<PeerLaser>> = sessions.observeLasers(sessionId)
    suspend fun setSpotlight(sessionId: SessionId, on: Boolean) = sessions.setSpotlight(sessionId, on)
    suspend fun setCanPoint(sessionId: SessionId, peerId: PeerId, canPoint: Boolean) = sessions.setCanPoint(sessionId, peerId, canPoint)
}

class ObserveSessionNoticesUseCase(private val sessions: SessionRepository) {
    operator fun invoke(sessionId: SessionId): Flow<SessionNotice> = sessions.observeNotices(sessionId)
}

class ObserveAssetFetchesUseCase(private val sessions: SessionRepository) {
    operator fun invoke(sessionId: SessionId): Flow<Map<AssetId, AssetFetchState>> = sessions.observeAssetFetches(sessionId)
}

/** Asks a host from a join link who it is, before the user confirms (join-link spec). */
class PreviewHostUseCase(private val sessions: SessionRepository) {
    suspend operator fun invoke(address: HostAddress): Result<HostPreview> = sessions.previewHost(address)
}
