package org.abdat.syncboard.session.application

import kotlinx.coroutines.flow.Flow
import org.abdat.syncboard.kernel.HostAddress
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.kernel.SessionId
import org.abdat.syncboard.session.domain.BoardSession
import org.abdat.syncboard.session.domain.LocalDevice
import org.abdat.syncboard.session.domain.Session
import org.abdat.syncboard.session.domain.SessionName

interface DeviceRepository {
    fun localDevice(): LocalDevice
}

/** Hosting, joining and observing a LAN session (SRS §3.1, §3.4). */
interface SessionRepository {
    suspend fun host(name: SessionName, studentsCanDraw: Boolean, boardId: BoardId): Result<Session>
    suspend fun join(sessionId: SessionId): Result<Session>
    suspend fun joinByAddress(address: HostAddress): Result<Session>
    fun observeBoardSession(sessionId: SessionId): Flow<BoardSession>
    suspend fun setPeerCanDraw(sessionId: SessionId, peerId: PeerId, canDraw: Boolean)
    suspend fun leave(sessionId: SessionId)
}
