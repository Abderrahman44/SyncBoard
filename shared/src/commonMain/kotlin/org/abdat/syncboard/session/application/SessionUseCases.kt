package org.abdat.syncboard.session.application

import kotlinx.coroutines.flow.Flow
import org.abdat.syncboard.board.application.AssetFetchState
import org.abdat.syncboard.board.application.BoardRepository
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
import org.abdat.syncboard.session.domain.LocalDevice
import org.abdat.syncboard.session.domain.Session
import org.abdat.syncboard.session.domain.SessionError
import org.abdat.syncboard.session.domain.SessionName
import org.abdat.syncboard.session.domain.SessionNotice
import org.abdat.syncboard.session.domain.SessionRole

class GetLocalDeviceUseCase(private val devices: DeviceRepository) {
    operator fun invoke(): LocalDevice = devices.localDevice()
}

/**
 * Validates the name, creates a board when hosting from scratch, then starts the host.
 * An invalid name fails with [org.abdat.syncboard.kernel.InvalidText].
 */
class HostSessionUseCase(
    private val sessions: SessionRepository,
    private val boards: BoardRepository,
) {
    suspend operator fun invoke(name: String, studentsCanDraw: Boolean, boardId: BoardId? = null): Result<Session> {
        val sessionName = SessionName.parse(name).getOrElse { return Result.failure(it) }
        // A valid session name is always a valid board title (40 ≤ 80, same rules).
        val board = boardId ?: boards.createBoard(BoardTitle.parse(sessionName.value).getOrDefault(BoardTitle.UNTITLED))
        return sessions.host(sessionName, studentsCanDraw, board)
    }
}

class JoinSessionUseCase(private val sessions: SessionRepository) {
    suspend operator fun invoke(sessionId: SessionId): Result<Session> = sessions.join(sessionId)
}

/** Manual-join fallback: validates `ipv4:port` before any connection attempt. */
class JoinByAddressUseCase(private val sessions: SessionRepository) {
    suspend operator fun invoke(input: String): Result<Session> {
        val address = HostAddress.parse(input) ?: return Result.failure(SessionError.InvalidAddress(input))
        return sessions.joinByAddress(address)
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
