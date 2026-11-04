package org.abdat.syncboard.session.data

import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.abdat.syncboard.board.application.BoardRepository
import org.abdat.syncboard.board.domain.BoardEdit
import org.abdat.syncboard.kernel.HostAddress
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.kernel.Point
import org.abdat.syncboard.kernel.SessionId
import org.abdat.syncboard.session.application.DeviceRepository
import org.abdat.syncboard.session.application.HostGameHooks
import org.abdat.syncboard.session.application.HostQuizHooks
import org.abdat.syncboard.session.application.HostedGame
import org.abdat.syncboard.session.application.HostedQuiz
import org.abdat.syncboard.session.application.SessionRepository
import org.abdat.syncboard.session.domain.BoardSession
import org.abdat.syncboard.session.domain.PROTOCOL_VERSION
import org.abdat.syncboard.session.domain.HostPreview
import org.abdat.syncboard.session.domain.ConnectionStatus
import org.abdat.syncboard.session.domain.DisplayName
import org.abdat.syncboard.session.domain.GameMessage
import org.abdat.syncboard.session.domain.QuizMessage
import org.abdat.syncboard.session.domain.LiveEvent
import org.abdat.syncboard.session.domain.LiveStroke
import org.abdat.syncboard.session.domain.Peer
import org.abdat.syncboard.session.domain.PeerCursor
import org.abdat.syncboard.session.domain.PeerLaser
import org.abdat.syncboard.session.domain.ReadOnlyReason
import org.abdat.syncboard.session.domain.RejectReason
import org.abdat.syncboard.session.domain.Session
import org.abdat.syncboard.session.domain.SessionError
import org.abdat.syncboard.session.domain.SessionKind
import org.abdat.syncboard.session.domain.SessionName
import org.abdat.syncboard.session.domain.SessionNotice
import org.abdat.syncboard.session.domain.SessionPin
import org.abdat.syncboard.session.domain.SessionRole
import org.abdat.syncboard.session.domain.SpotlightState
import kotlinx.coroutines.flow.combine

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
    /** The board store a fake host clears; null makes "Clear board" do nothing. */
    private val boards: BoardRepository? = null,
    private val hostScope: CoroutineScope? = null,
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
        val pin: SessionPin? = null,
    )

    private val active = MutableStateFlow<Map<SessionId, ActiveSession>>(emptyMap())
    private val localPeerId = PeerId("local")

    override suspend fun host(name: SessionName, studentsCanDraw: Boolean, boardId: BoardId, pin: SessionPin?): Result<Session> {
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
                pin = pin,
            ))
        }
        return Result.success(session)
    }

    private val scriptedGameMessages = MutableSharedFlow<GameMessage>(extraBufferCapacity = 64)
    val scriptedGame: MutableSharedFlow<GameMessage> get() = scriptedGameMessages

    private val _sentGame = MutableStateFlow<List<Pair<SessionId, GameMessage>>>(emptyList())
    val sentGame: StateFlow<List<Pair<SessionId, GameMessage>>> get() = _sentGame.asStateFlow()

    override suspend fun hostGame(name: SessionName, pin: SessionPin?, attach: (HostedGame) -> HostGameHooks): Result<Session> {
        if (active.value.values.any { it.role == SessionRole.Student }) return Result.failure(SessionError.NotHost())
        delay(timing.hostStartMillis)
        val device = devices.localDevice()
        val session = Session(
            id = SessionId("hosted-game-${now()}"),
            name = name,
            hostName = device.name,
            participantCount = 0,
            address = device.address,
            boardId = BoardId("game-board-${now()}"),
            studentsCanDraw = false,
            kind = SessionKind.Game,
        )
        val me = Peer(localPeerId, device.name, SessionRole.Host, canDraw = true, presenceSlot = 0, isLocal = true)
        val hostedGame = object : HostedGame {
            override val hostPeer: Peer get() = me
            override val scope: CoroutineScope get() = hostScope ?: CoroutineScope(Dispatchers.Default)
            override suspend fun send(to: PeerId, message: GameMessage) { scriptedGameMessages.tryEmit(message) }
            override suspend fun broadcast(message: GameMessage) { scriptedGameMessages.tryEmit(message) }
            override suspend fun setOnlyDrawer(drawer: PeerId?) {
                setEveryoneCanDraw(session.id, false)
                if (drawer != null) setPeerCanDraw(session.id, drawer, true)
            }
            override suspend fun clearDrawing() { clearBoard(session.id) }
        }
        val hooks = attach(hostedGame)
        active.update {
            it + (session.id to ActiveSession(
                session, SessionRole.Host, listOf(me), ConnectionStatus.Hosting(0),
                studentPool = FakeLan.displayNames("Amina", "Yacine", "Lina", "Karim", "Sara"),
                pin = pin,
            ))
        }
        return Result.success(session)
    }

    override suspend fun hostQuiz(
        name: SessionName,
        pin: SessionPin?,
        attach: (HostedQuiz) -> HostQuizHooks,
    ): Result<Session> {
        if (active.value.values.any { it.role == SessionRole.Student }) return Result.failure(SessionError.NotHost())
        delay(timing.hostStartMillis)
        val device = devices.localDevice()
        val session = Session(
            id = SessionId("hosted-quiz-${now()}"),
            name = name,
            hostName = device.name,
            participantCount = 0,
            address = device.address,
            boardId = BoardId("quiz-board-${now()}"),
            studentsCanDraw = false,
            kind = SessionKind.Quiz,
        )
        val me = Peer(localPeerId, device.name, SessionRole.Host, canDraw = true, presenceSlot = 0, isLocal = true)
        val hostedQuiz = object : HostedQuiz {
            override val hostPeer: Peer get() = me
            override val scope: CoroutineScope get() = hostScope ?: CoroutineScope(Dispatchers.Default)
            override suspend fun send(to: PeerId, message: QuizMessage) {}
            override suspend fun broadcast(message: QuizMessage) {}
        }
        val hooks = attach(hostedQuiz)
        active.update {
            it + (session.id to ActiveSession(
                session, SessionRole.Host, listOf(me), ConnectionStatus.Hosting(0),
                studentPool = FakeLan.displayNames("Amina", "Yacine", "Lina", "Karim", "Sara"),
                pin = pin,
            ))
        }
        return Result.success(session)
    }

    override suspend fun join(sessionId: SessionId, pin: SessionPin?): Result<Session> {
        val remote = FakeLan.find(sessionId) ?: return Result.failure(SessionError.SessionNotFound(sessionId))
        if (remote.pin != null && pin == null) return Result.failure(SessionError.PinRequired())
        delay(remote.joinDelayMillis)
        if (!remote.reachable) return Result.failure(SessionError.HostUnreachable(remote.session.address))
        if (remote.pin != null && pin?.value != remote.pin) return Result.failure(SessionError.Rejected(RejectReason.BAD_PIN))
        if (sessionId in removedFrom) return Result.failure(SessionError.Rejected(RejectReason.REMOVED))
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

    override suspend fun joinByAddress(address: HostAddress, pin: SessionPin?): Result<Session> {
        val remote = FakeLan.find(address)
        if (remote == null) {
            delay(1_000)
            return Result.failure(SessionError.HostUnreachable(address))
        }
        return join(remote.session.id, pin)
    }

    override suspend fun previewHost(address: HostAddress): Result<HostPreview> {
        val remote = FakeLan.find(address)?.session ?: return Result.failure(SessionError.HostUnreachable(address))
        return Result.success(HostPreview(remote.id, remote.name, remote.participantCount + 1, PROTOCOL_VERSION))
    }

    override fun observeActiveSession(): Flow<Session?> = active.map { it.values.firstOrNull()?.session }.distinctUntilChanged()

    override fun observeBoardSession(sessionId: SessionId): Flow<BoardSession> = channelFlow {
        val role = active.value[sessionId]?.role
        if (role == SessionRole.Host) launch { simulateStudentsJoining(sessionId) }
        if (role == SessionRole.Student) {
            launch { simulateCursors(sessionId) }
            launch { simulateWifiDrop(sessionId) }
        }
        active.map { it[sessionId] }
            .filterNotNull()
            .map { BoardSession(it.session, it.role, localPeerId, it.connection, it.peers, it.cursors, it.readOnlyReason, it.pin) }
            .distinctUntilChanged()
            .collect { send(it) }
    }

    override suspend fun setPeerCanDraw(sessionId: SessionId, peerId: PeerId, canDraw: Boolean) = mutate(sessionId) { s ->
        s.copy(peers = s.peers.map { if (it.id == peerId) it.copy(canDraw = canDraw) else it })
    }

    override suspend fun setEveryoneCanDraw(sessionId: SessionId, canDraw: Boolean) = mutate(sessionId) { s ->
        if (s.role != SessionRole.Host) return@mutate s
        s.copy(
            session = s.session.copy(studentsCanDraw = canDraw),
            peers = s.peers.map { if (it.role == SessionRole.Student) it.copy(canDraw = canDraw) else it },
        )
    }

    override suspend fun removePeer(sessionId: SessionId, peerId: PeerId) = mutate(sessionId) { s ->
        if (s.role != SessionRole.Host || peerId == localPeerId) return@mutate s
        val peers = s.peers.filterNot { it.id == peerId }
        s.copy(peers = peers, connection = ConnectionStatus.Hosting(peers.size - 1), session = s.session.copy(participantCount = peers.size - 1))
    }

    /** Removes every item from [boards], like the real host's clear, and returns the undo. */
    override suspend fun clearBoard(sessionId: SessionId): BoardEdit.Batch? {
        val store = boards ?: return null
        val boardId = active.value[sessionId]?.takeIf { it.role == SessionRole.Host }?.session?.boardId ?: return null
        val removed = store.observeBoard(boardId).first().items
            .mapNotNull { store.remove(boardId, it.id) }
            .map { BoardEdit.Removed(it.item, it.index) }
        return removed.takeIf { it.isNotEmpty() }?.let(BoardEdit::Batch)
    }

    /** Sessions this device was "removed" from, for UI tests of the rejoin message. */
    private val removedFrom = mutableSetOf<SessionId>()

    /** Removes this device from a joined fake session, as a host would: view only, with a notice. */
    fun removeLocal(sessionId: SessionId) {
        removedFrom += sessionId
        setReadOnlyReason(sessionId, ReadOnlyReason.HostGone)
        emitNotice(SessionNotice.Removed)
    }

    override suspend fun leave(sessionId: SessionId) = active.update { it - sessionId }

    /** The fake LAN has no remote strokes in progress; its peers only move cursors. */
    override fun observeLiveStrokes(sessionId: SessionId): Flow<List<LiveStroke>> = flowOf(emptyList())

    private val spotlights = MutableStateFlow<Map<SessionId, SpotlightState>>(emptyMap())
    private val remoteLasers = MutableStateFlow<Map<SessionId, List<PeerLaser>>>(emptyMap())
    private val _pointerPeers = MutableStateFlow<Map<SessionId, Set<PeerId>>>(emptyMap())
    val pointerPeers: StateFlow<Map<SessionId, Set<PeerId>>> = _pointerPeers.asStateFlow()

    override fun observeSpotlight(sessionId: SessionId): Flow<SpotlightState> = combine(active, spotlights) { all, states ->
        val current = all[sessionId] ?: return@combine SpotlightState()
        val stored = states[sessionId]
        if (current.role == SessionRole.Host) {
            SpotlightState(on = stored?.on == true, canPoint = true)
        } else {
            stored ?: SpotlightState()
        }
    }.distinctUntilChanged()

    override fun observeLasers(sessionId: SessionId): Flow<List<PeerLaser>> =
        remoteLasers.map { it[sessionId].orEmpty() }.distinctUntilChanged()

    override suspend fun setSpotlight(sessionId: SessionId, on: Boolean) {
        if (active.value[sessionId]?.role != SessionRole.Host) return
        spotlights.update { all ->
            val prev = all[sessionId] ?: SpotlightState(canPoint = true)
            all + (sessionId to prev.copy(on = on, viewport = if (on) prev.viewport else null, canPoint = true))
        }
    }

    override suspend fun setCanPoint(sessionId: SessionId, peerId: PeerId, canPoint: Boolean) {
        if (active.value[sessionId]?.role != SessionRole.Host) return
        _pointerPeers.update { all ->
            val current = all[sessionId].orEmpty()
            all + (sessionId to if (canPoint) current + peerId else current - peerId)
        }
    }

    /** Test helper: simulates the host turning Follow me on or off on a joined session. */
    fun setRemoteSpotlight(sessionId: SessionId, on: Boolean, viewport: LiveEvent.Viewport? = spotlights.value[sessionId]?.viewport) {
        spotlights.update { all ->
            val prev = all[sessionId] ?: SpotlightState()
            all + (sessionId to prev.copy(on = on, viewport = if (on) viewport else null))
        }
    }

    /** Test helper: simulates the host sending a viewport live event on a joined session. */
    fun setRemoteViewport(sessionId: SessionId, viewport: LiveEvent.Viewport) {
        spotlights.update { all ->
            val prev = all[sessionId] ?: SpotlightState()
            if (!prev.on) all else all + (sessionId to prev.copy(viewport = viewport))
        }
    }

    /** Test helper: simulates the host allowing or blocking this student's laser pointer. */
    fun setLocalCanPoint(sessionId: SessionId, canPoint: Boolean) {
        spotlights.update { all ->
            val prev = all[sessionId] ?: SpotlightState()
            all + (sessionId to prev.copy(canPoint = canPoint))
        }
    }

    /** Test helper: simulates remote laser pointers on a session. */
    fun setRemoteLasers(sessionId: SessionId, lasers: List<PeerLaser>) {
        remoteLasers.update { it + (sessionId to lasers) }
    }

    private val _sentLive = MutableStateFlow<List<LiveEvent>>(emptyList())

    /** Every live event sent, in order, so tests can check what the board shares. */
    val sentLive: StateFlow<List<LiveEvent>> = _sentLive.asStateFlow()

    override suspend fun sendLive(sessionId: SessionId, event: LiveEvent) {
        if (sessionId in active.value) _sentLive.update { it + event }
    }

    override suspend fun sendGame(sessionId: SessionId, message: GameMessage) {
        val current = active.value[sessionId]
        if (current?.role == SessionRole.Student) {
            _sentGame.update { it + (sessionId to message) }
        }
    }

    override fun observeGame(sessionId: SessionId): Flow<GameMessage> = scriptedGameMessages

    private val scriptedQuizMessages = MutableSharedFlow<QuizMessage>(extraBufferCapacity = 64)
    val scriptedQuiz: MutableSharedFlow<QuizMessage> get() = scriptedQuizMessages

    private val _sentQuiz = MutableStateFlow<List<Pair<SessionId, QuizMessage>>>(emptyList())
    val sentQuiz: StateFlow<List<Pair<SessionId, QuizMessage>>> get() = _sentQuiz.asStateFlow()

    override suspend fun sendQuiz(sessionId: SessionId, message: QuizMessage) {
        val current = active.value[sessionId]
        if (current?.role == SessionRole.Student) {
            _sentQuiz.update { it + (sessionId to message) }
        }
    }

    override fun observeQuiz(sessionId: SessionId): Flow<QuizMessage> = scriptedQuizMessages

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
