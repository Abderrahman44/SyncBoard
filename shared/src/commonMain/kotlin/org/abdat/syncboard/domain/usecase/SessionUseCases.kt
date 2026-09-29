package org.abdat.syncboard.domain.usecase

import kotlinx.coroutines.flow.Flow
import org.abdat.syncboard.domain.model.BoardId
import org.abdat.syncboard.domain.model.BoardSession
import org.abdat.syncboard.domain.model.HostAddress
import org.abdat.syncboard.domain.model.LocalDevice
import org.abdat.syncboard.domain.model.NearbySessions
import org.abdat.syncboard.domain.model.PeerId
import org.abdat.syncboard.domain.model.Session
import org.abdat.syncboard.domain.model.SessionId
import org.abdat.syncboard.domain.model.SessionRole
import org.abdat.syncboard.domain.model.SyncBoardError
import org.abdat.syncboard.domain.repository.BoardRepository
import org.abdat.syncboard.domain.repository.DeviceRepository
import org.abdat.syncboard.domain.repository.DiscoveryRepository
import org.abdat.syncboard.domain.repository.SessionRepository

class ObserveNearbySessionsUseCase(private val discovery: DiscoveryRepository) {
    operator fun invoke(): Flow<NearbySessions> = discovery.nearbySessions()
}

class GetLocalDeviceUseCase(private val devices: DeviceRepository) {
    operator fun invoke(): LocalDevice = devices.localDevice()
}

/** Validates the name, creates a board when hosting from scratch, then starts the host. */
class HostSessionUseCase(
    private val sessions: SessionRepository,
    private val boards: BoardRepository,
) {
    suspend operator fun invoke(name: String, studentsCanDraw: Boolean, boardId: BoardId? = null): Result<Session> {
        val trimmed = name.trim()
        return when {
            trimmed.isEmpty() -> Result.failure(SyncBoardError.InvalidSessionName(SyncBoardError.InvalidSessionName.Reason.Blank))
            trimmed.length > MAX_NAME_LENGTH -> Result.failure(SyncBoardError.InvalidSessionName(SyncBoardError.InvalidSessionName.Reason.TooLong))
            else -> sessions.host(trimmed, studentsCanDraw, boardId ?: boards.createBoard(trimmed))
        }
    }

    companion object {
        const val MAX_NAME_LENGTH = 40
    }
}

class JoinSessionUseCase(private val sessions: SessionRepository) {
    suspend operator fun invoke(sessionId: SessionId): Result<Session> = sessions.join(sessionId)
}

/** Manual-join fallback: validates `ipv4:port` before any connection attempt. */
class JoinByAddressUseCase(private val sessions: SessionRepository) {
    suspend operator fun invoke(input: String): Result<Session> {
        val address = HostAddress.parse(input) ?: return Result.failure(SyncBoardError.InvalidAddress(input))
        return sessions.joinByAddress(address)
    }
}

class ObserveBoardSessionUseCase(private val sessions: SessionRepository) {
    operator fun invoke(sessionId: SessionId): Flow<BoardSession> = sessions.observeBoardSession(sessionId)
}

/** Only the host may change who can draw, and never their own permission. */
class SetPeerDrawingPermissionUseCase(private val sessions: SessionRepository) {
    suspend operator fun invoke(session: BoardSession, peerId: PeerId, canDraw: Boolean): Result<Unit> {
        if (session.role != SessionRole.Host) return Result.failure(SyncBoardError.NotHost())
        if (peerId == session.localPeerId) return Result.success(Unit)
        sessions.setPeerCanDraw(session.session.id, peerId, canDraw)
        return Result.success(Unit)
    }
}

class LeaveSessionUseCase(private val sessions: SessionRepository) {
    suspend operator fun invoke(sessionId: SessionId) = sessions.leave(sessionId)
}
