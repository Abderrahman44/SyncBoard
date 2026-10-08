package org.abdat.syncboard.session.data

import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.abdat.syncboard.kernel.HostAddress
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.kernel.Point
import org.abdat.syncboard.kernel.SessionId
import org.abdat.syncboard.session.application.DeviceRepository
import org.abdat.syncboard.session.application.SessionRepository
import org.abdat.syncboard.session.domain.BoardSession
import org.abdat.syncboard.session.domain.PROTOCOL_VERSION
import org.abdat.syncboard.session.domain.HostPreview
import org.abdat.syncboard.session.domain.ConnectionStatus
import org.abdat.syncboard.session.domain.DisplayName
import org.abdat.syncboard.session.domain.LiveEvent
import org.abdat.syncboard.session.domain.LiveStroke
import org.abdat.syncboard.session.domain.Peer
import org.abdat.syncboard.session.domain.PeerCursor
import org.abdat.syncboard.session.domain.ReadOnlyReason
import org.abdat.syncboard.session.domain.Session
import org.abdat.syncboard.session.domain.SessionError
import org.abdat.syncboard.session.domain.SessionName
import org.abdat.syncboard.session.domain.SessionNotice
import org.abdat.syncboard.session.domain.SessionRole

/**
 * Simulates hosting and joining so the UI can be built before the Ktor/WebSocket layer exists.
 * The simulation runs only while someone observes the session:
 * - hosting: students join one by one;
 * - joined: two peers move their cursors, and the Wi-Fi drops once and comes back.
 */
class FakeSessionRepository(
    private val devices: DeviceRepository,
    private val now: () -> Long,
    private val timing: Timing = Timing(),
) : SessionRepository {

    data class Timing(
        val hostStartMillis: Long = 400,
        val studentJoinEveryMillis: Long = 2_500,
        val cursorFrameMillis: Long = 100,
        val dropAfterMillis: Long = 30_000,
        val reconnectAfterMillis: Long = 6_000,
    )

    private data class ActiveSession(
        val session: Session,
        val role: SessionRole,
        val peers: List<Peer>,
        val connection: ConnectionStatus,
        val cursors: List<PeerCursor> = emptyList(),
        val studentPool: List<DisplayName> = emptyList(),
        val readOnlyReason: ReadOnlyReason? = null,
    )

    private val active = MutableStateFlow<Map<SessionId, ActiveSession>>(emptyMap())
    private val localPeerId = PeerId("local")

    override suspend fun host(name: SessionName, studentsCanDraw: Boolean, boardId: BoardId): Result<Session> {
        delay(timing.hostStartMillis)
        val device = devices.localDevice()
        val session = Session(
            id = SessionId("hosted-${now()}"),
            name = name,
            hostName = device.name,
            participantCount = 0,
            address = device.address,
            boardId = boardId,
            studentsCanDraw = studentsCanDraw,
        )
        val me = Peer(localPeerId, device.name, SessionRole.Host, canDraw = true, presenceSlot = 0, isLocal = true)
        active.update {
            it + (session.id to ActiveSession(
                session, SessionRole.Host, listOf(me), ConnectionStatus.Hosting(0),
                studentPool = FakeLan.displayNames("Amina", "Yacine", "Lina", "Karim", "Sara"),
            ))
        }
        return Result.success(session)
    }

    override suspend fun join(sessionId: SessionId): Result<Session> {
        val remote = FakeLan.find(sessionId) ?: return Result.failure(SessionError.SessionNotFound(sessionId))
        delay(remote.joinDelayMillis)
        if (!remote.reachable) return Result.failure(SessionError.HostUnreachable(remote.session.address))
        val session = remote.session
        val host = Peer(PeerId("host"), session.hostName, SessionRole.Host, canDraw = true, presenceSlot = 0)
        val students = remote.studentNames.mapIndexed { i, name ->
            Peer(PeerId("peer-$i"), name, SessionRole.Student, canDraw = session.studentsCanDraw, presenceSlot = i + 1)
        }
        val me = Peer(
            localPeerId, FakeLan.displayName("You"), SessionRole.Student, canDraw = session.studentsCanDraw,
            presenceSlot = students.size + 1, isLocal = true,
        )
        val peers = listOf(host) + students + me
        active.update { it + (session.id to ActiveSession(session, SessionRole.Student, peers, ConnectionStatus.Live(peers.size))) }
        return Result.success(session)
    }

    override suspend fun joinByAddress(address: HostAddress): Result<Session> {
        val remote = FakeLan.find(address)
        if (remote == null) {
            delay(1_000)
            return Result.failure(SessionError.HostUnreachable(address))
        }
        return join(remote.session.id)
    }

    override suspend fun previewHost(address: HostAddress): Result<HostPreview> {
        val remote = FakeLan.find(address)?.session ?: return Result.failure(SessionError.HostUnreachable(address))
        return Result.success(HostPreview(remote.id, remote.name, remote.participantCount + 1, PROTOCOL_VERSION))
    }

    override fun observeBoardSession(sessionId: SessionId): Flow<BoardSession> = channelFlow {
        val role = active.value[sessionId]?.role
        if (role == SessionRole.Host) launch { simulateStudentsJoining(sessionId) }
        if (role == SessionRole.Student) {
            launch { simulateCursors(sessionId) }
            launch { simulateWifiDrop(sessionId) }
        }
        active.map { it[sessionId] }
            .filterNotNull()
            .map { BoardSession(it.session, it.role, localPeerId, it.connection, it.peers, it.cursors, it.readOnlyReason) }
            .distinctUntilChanged()
            .collect { send(it) }
    }

    override suspend fun setPeerCanDraw(sessionId: SessionId, peerId: PeerId, canDraw: Boolean) = mutate(sessionId) { s ->
        s.copy(peers = s.peers.map { if (it.id == peerId) it.copy(canDraw = canDraw) else it })
    }

    override suspend fun leave(sessionId: SessionId) = active.update { it - sessionId }

    /** The fake LAN has no remote strokes in progress; its peers only move cursors. */
    override fun observeLiveStrokes(sessionId: SessionId): Flow<List<LiveStroke>> = flowOf(emptyList())

    private val _sentLive = MutableStateFlow<List<LiveEvent>>(emptyList())

    /** Every live event sent, in order, so tests can check what the board shares. */
    val sentLive: StateFlow<List<LiveEvent>> = _sentLive.asStateFlow()

    override suspend fun sendLive(sessionId: SessionId, event: LiveEvent) {
        if (sessionId in active.value) _sentLive.update { it + event }
    }

    private val notices = MutableSharedFlow<SessionNotice>(extraBufferCapacity = 16)

    override fun observeNotices(sessionId: SessionId): Flow<SessionNotice> = notices

    /** Makes a joined board read-only for [reason], as a real student session does when the host is gone. */
    fun setReadOnlyReason(sessionId: SessionId, reason: ReadOnlyReason?) = mutate(sessionId) { it.copy(readOnlyReason = reason) }

    /** Shows [notice] on the boards observing this fake, as the real session would. */
    fun emitNotice(notice: SessionNotice) {
        notices.tryEmit(notice)
    }

    private suspend fun simulateStudentsJoining(sessionId: SessionId) {
        while (true) {
            delay(timing.studentJoinEveryMillis)
            val current = active.value[sessionId] ?: return
            val name = current.studentPool.firstOrNull() ?: return
            mutate(sessionId) { s ->
                val peer = Peer(
                    PeerId("student-${s.peers.size}"), name, SessionRole.Student,
                    canDraw = s.session.studentsCanDraw, presenceSlot = s.peers.size,
                )
                val peers = s.peers + peer
                s.copy(
                    peers = peers,
                    studentPool = s.studentPool.drop(1),
                    connection = ConnectionStatus.Hosting(peers.size - 1),
                    session = s.session.copy(participantCount = peers.size - 1),
                )
            }
        }
    }

    private suspend fun simulateCursors(sessionId: SessionId) {
        var t = 0.0
        while (true) {
            delay(timing.cursorFrameMillis)
            t += timing.cursorFrameMillis / 1000.0
            mutate(sessionId) { s ->
                val remotes = s.peers.filter { !it.isLocal }.drop(1).take(2)
                s.copy(cursors = remotes.mapIndexed { i, peer ->
                    val phase = t * 0.6 + i * 2.1
                    PeerCursor(peer.id, Point((420 + 260 * cos(phase)).toFloat(), (300 + 160 * sin(phase * 1.3)).toFloat()))
                })
            }
        }
    }

    private suspend fun simulateWifiDrop(sessionId: SessionId) {
        delay(timing.dropAfterMillis)
        val droppedAt = now()
        mutate(sessionId) { it.copy(connection = ConnectionStatus.Reconnecting(0)) }
        while (now() - droppedAt < timing.reconnectAfterMillis) {
            delay(500)
            mutate(sessionId) { it.copy(connection = ConnectionStatus.Reconnecting(now() - droppedAt)) }
        }
        mutate(sessionId) { it.copy(connection = ConnectionStatus.Live(it.peers.size)) }
    }

    private fun mutate(sessionId: SessionId, transform: (ActiveSession) -> ActiveSession) = active.update { all ->
        val current = all[sessionId] ?: return@update all
        all + (sessionId to transform(current))
    }
}
