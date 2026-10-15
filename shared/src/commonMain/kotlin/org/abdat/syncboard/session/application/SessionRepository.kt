package org.abdat.syncboard.session.application

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.abdat.syncboard.board.application.AssetFetchState
import org.abdat.syncboard.board.domain.BoardEdit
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
import org.abdat.syncboard.session.domain.SessionName
import org.abdat.syncboard.session.domain.SessionPin
import org.abdat.syncboard.session.domain.SessionNotice

interface DeviceRepository {
    fun localDevice(): LocalDevice
}

/** Hosting, joining and observing a LAN session (SRS §3.1, §3.4). */
interface SessionRepository {
    /** With a [pin], students must give it to join; the PIN lives only as long as the session. */
    suspend fun host(name: SessionName, studentsCanDraw: Boolean, boardId: BoardId, pin: SessionPin? = null): Result<Session>

    /** Both joins fail with `SessionError.PinRequired`, sending nothing, when the host needs a PIN and [pin] is null. */
    suspend fun join(sessionId: SessionId, pin: SessionPin? = null): Result<Session>
    suspend fun joinByAddress(address: HostAddress, pin: SessionPin? = null): Result<Session>

    /** Asks the host at [address] who it is, without joining (join-link confirmation). Fails like a join by address. */
    suspend fun previewHost(address: HostAddress): Result<HostPreview>
    fun observeBoardSession(sessionId: SessionId): Flow<BoardSession>
    suspend fun setPeerCanDraw(sessionId: SessionId, peerId: PeerId, canDraw: Boolean)

    /** Host only: every student's permission, and the default for later joiners (session-moderation spec). */
    suspend fun setEveryoneCanDraw(sessionId: SessionId, canDraw: Boolean)

    /** Host only: disconnects [peerId] and bans it for the rest of the session. */
    suspend fun removePeer(sessionId: SessionId, peerId: PeerId)

    /** Host only: clears the board for everyone. Returns the edit that undoes it, or null when nothing was cleared. */
    suspend fun clearBoard(sessionId: SessionId): BoardEdit.Batch?
    suspend fun leave(sessionId: SessionId)

    /** Other peers' strokes in progress. Changes at the live tick, so it is kept apart from [observeBoardSession]. */
    fun observeLiveStrokes(sessionId: SessionId): Flow<List<LiveStroke>>

    /** Sends one of our live events (a stroke in progress or the cursor); merged and sent on the next live tick. */
    suspend fun sendLive(sessionId: SessionId, event: LiveEvent)

    /** One-shot events the board shows once: a refused edit, the session ending, being removed. */
    fun observeNotices(sessionId: SessionId): Flow<SessionNotice>

    /** A student's media downloads (asset-transfer spec); always empty for a host or a fake. */
    fun observeAssetFetches(sessionId: SessionId): Flow<Map<AssetId, AssetFetchState>> = flowOf(emptyMap())

    /** The session this device hosts or has joined, or null; board tools act on its board (board-tools spec). */
    fun observeActiveSession(): Flow<Session?> = flowOf(null)
}
