package org.abdat.syncboard.session.data

import kotlin.coroutines.cancellation.CancellationException
import kotlin.random.Random
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import org.abdat.syncboard.board.application.AssetFetchState
import org.abdat.syncboard.board.application.AssetStore
import org.abdat.syncboard.board.application.BoardRepository
import org.abdat.syncboard.board.data.InMemoryBoardRepository
import org.abdat.syncboard.board.domain.BoardEdit
import org.abdat.syncboard.board.domain.MediaType
import org.abdat.syncboard.kernel.AssetId
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.HostAddress
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.kernel.SessionId
import org.abdat.syncboard.session.application.Advertisement
import org.abdat.syncboard.session.application.AssetClient
import org.abdat.syncboard.session.application.AssetGate
import org.abdat.syncboard.session.application.DeviceRepository
import org.abdat.syncboard.session.application.EmptySessionDirectory
import org.abdat.syncboard.session.application.HostGameHooks
import org.abdat.syncboard.session.application.HostQuizHooks
import org.abdat.syncboard.session.application.HostedGame
import org.abdat.syncboard.session.application.HostedQuiz
import org.abdat.syncboard.session.application.HostingKeepAlive
import org.abdat.syncboard.session.application.NoAdvertising
import org.abdat.syncboard.session.application.OutboxStore
import org.abdat.syncboard.session.application.SessionAdvertiser
import org.abdat.syncboard.session.application.SessionDirectory
import org.abdat.syncboard.session.application.SessionRepository
import org.abdat.syncboard.session.application.SettingsStore
import org.abdat.syncboard.session.application.SyncClientTransport
import org.abdat.syncboard.session.application.SyncHostTransport
import org.abdat.syncboard.session.domain.BoardSession
import org.abdat.syncboard.session.domain.ChangeLog
import org.abdat.syncboard.session.domain.ConnectionStatus
import org.abdat.syncboard.session.domain.DisplayName
import org.abdat.syncboard.session.domain.GameMessage
import org.abdat.syncboard.session.domain.HostPreview
import org.abdat.syncboard.session.domain.LiveEvent
import org.abdat.syncboard.session.domain.PeerLaser
import org.abdat.syncboard.session.domain.SpotlightState
import org.abdat.syncboard.session.domain.LiveStroke
import org.abdat.syncboard.session.domain.PROTOCOL_VERSION
import org.abdat.syncboard.session.domain.Peer
import org.abdat.syncboard.session.domain.QuizMessage
import org.abdat.syncboard.session.domain.ReconnectPolicy
import org.abdat.syncboard.session.domain.RejectReason
import org.abdat.syncboard.session.domain.Session
import org.abdat.syncboard.session.domain.SessionError
import org.abdat.syncboard.session.domain.SessionKind
import org.abdat.syncboard.session.domain.SessionLimits
import org.abdat.syncboard.session.domain.SessionName
import org.abdat.syncboard.session.domain.SessionNotice
import org.abdat.syncboard.session.domain.SessionPin
import org.abdat.syncboard.session.domain.SessionRole

/**
 * Hosting and joining over the LAN (live-session spec): `HostSession` and `StudentSession` behind
 * the `SessionRepository` port, with the board routed to their sync repositories (design D1–D5).
 * At most one session is active; starting another leaves the first. Transports are injected, so
 * tests run this class over the in-memory frame network and the app over Ktor.
 */
class LanSessionRepository(
    private val devices: DeviceRepository,
    private val settings: SettingsStore,
    /** Where the host's board lives (the library store): its edits keep autosaving. */
    private val local: BoardRepository,
    private val outbox: OutboxStore,
    private val hostTransport: (HealthInfo) -> SyncHostTransport,
    private val clientTransport: SyncClientTransport,
    private val probe: HostProbe,
    private val router: SessionBoardRouter,
    private val scope: CoroutineScope,
    private val now: () -> Long,
    private val limits: SessionLimits = SessionLimits(),
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val random: Random = Random.Default,
    private val probeTimeoutMillis: Long = 3_000,
    private val joinTimeoutMillis: Long = 10_000,
    /** Runs once at the end of [shutdown], to release the transports' resources. */
    private val onShutdown: () -> Unit = {},
    /** Advertises hosted sessions over mDNS (session-discovery spec). */
    private val advertiser: SessionAdvertiser = NoAdvertising,
    /** Where discovery sees sessions: joining by id and reconnecting (design D6, D7). */
    private val directory: SessionDirectory = EmptySessionDirectory,
    private val keepAlive: HostingKeepAlive = HostingKeepAlive.None,
    /** Each discovered address gets this long to answer `/health` when joining by id. */
    private val joinProbeTimeoutMillis: Long = 1_500,
    /** The device's images and sounds; null runs sessions without media (asset-transfer spec). */
    private val assets: AssetStore? = null,
    /** A student's HTTP side of `/asset`; null never uploads or fetches. */
    private val assetClient: AssetClient? = null,
) : SessionRepository {

    private sealed interface Active {
        val session: Session
        val me: PeerId
        val scope: CoroutineScope
    }

    private class Hosting(
        override val session: Session,
        override val me: PeerId,
        override val scope: CoroutineScope,
        val host: HostSession,
        val boards: HostBoardRepository,
        val advertisement: Advertisement,
        val pin: SessionPin?,
    ) : Active

    private class Joined(
        override val session: Session,
        override val me: PeerId,
        override val scope: CoroutineScope,
        val student: StudentSession,
    ) : Active

    private val active = MutableStateFlow<Active?>(null)
    private val lifecycle = Mutex()

    // ---- hosting ----

    @OptIn(ExperimentalUuidApi::class)
    override suspend fun host(name: SessionName, studentsCanDraw: Boolean, boardId: BoardId, pin: SessionPin?): Result<Session> = lifecycle.withLock {
        leaveActive()
        val sessionId = SessionId(Uuid.random().toString())
        val me = settings.peerId()
        val device = devices.localDevice()
        val sessionScope = childScope()
        val writer = SessionWriter(dispatcher)
        val boards = HostBoardRepository(local, boardId, me, ChangeLog(limits), writer, sessionScope, limits)
        var host: HostSession? = null
        // The routes start with the server, before the session exists, so they reach it late.
        val gate = assets?.let { store ->
            object : AssetGate {
                override suspend fun access(token: String) = host?.assetAccess(token)
                override suspend fun tryUpload(peer: PeerId) = host?.tryUpload(peer) ?: false
                override suspend fun read(id: AssetId) = store.get(id)
                override suspend fun store(bytes: ByteArray, type: MediaType) {
                    store.put(bytes, type)
                }
            }
        }
        val health = object : HealthInfo {
            override val sessionId = sessionId.value
            override val sessionName = name.value
            override fun participants(): Int = host?.peers?.value?.size ?: 1
            override val pinRequired = pin != null
            override val assets: AssetGate? = gate
        }
        val server = try {
            hostTransport(health).start(limits)
        } catch (e: CancellationException) {
            sessionScope.cancel()
            throw e
        } catch (e: Exception) {
            sessionScope.cancel()
            return@withLock Result.failure(e)
        }
        val hostPeer = Peer(me, device.name, SessionRole.Host, canDraw = true, presenceSlot = 0, isLocal = true)
        host = HostSession(
            server, boards, hostPeer, studentsCanDraw, pin, writer, sessionScope, now, limits,
            useCases = HostUseCases.over(boards, assets = assets),
        )
        host.start()
        router.activate(boardId, boards)
        val session = Session(
            id = sessionId,
            name = name,
            hostName = device.name,
            participantCount = 0,
            address = device.address.copy(port = server.port),
            boardId = boardId,
            studentsCanDraw = studentsCanDraw,
            otherAddresses = device.otherAddresses.map { it.copy(port = server.port) },
        )
        val advertisement = advertiser.advertise(session, pinRequired = pin != null)
        val students = host.peers.map { (it.size - 1).coerceAtLeast(0) }.stateIn(sessionScope, SharingStarted.Eagerly, 0)
        keepAlive.start(name, students) { scope.launch { leave(sessionId) } }
        active.value = Hosting(session, me, sessionScope, host, boards, advertisement, pin)
        Result.success(session)
    }

    @OptIn(ExperimentalUuidApi::class)
    override suspend fun hostGame(name: SessionName, pin: SessionPin?, attach: (HostedGame) -> HostGameHooks): Result<Session> = lifecycle.withLock {
        if (active.value is Joined) return@withLock Result.failure(SessionError.NotHost())
        leaveActive()
        val sessionId = SessionId(Uuid.random().toString())
        val me = settings.peerId()
        val device = devices.localDevice()
        val sessionScope = childScope()
        val writer = SessionWriter(dispatcher)
        val boardId = BoardId(InMemoryBoardRepository.SESSION_BOARD_PREFIX + sessionId.value)
        val gameBoardRepo = InMemoryBoardRepository(now, seed = false)
        val boards = HostBoardRepository(gameBoardRepo, boardId, me, ChangeLog(limits), writer, sessionScope, limits)
        var host: HostSession? = null
        val gate = assets?.let { store ->
            object : AssetGate {
                override suspend fun access(token: String) = host?.assetAccess(token)
                override suspend fun tryUpload(peer: PeerId) = host?.tryUpload(peer) ?: false
                override suspend fun read(id: AssetId) = store.get(id)
                override suspend fun store(bytes: ByteArray, type: MediaType) {
                    store.put(bytes, type)
                }
            }
        }
        val health = object : HealthInfo {
            override val sessionId = sessionId.value
            override val sessionName = name.value
            override fun participants(): Int = host?.peers?.value?.size ?: 1
            override val pinRequired = pin != null
            override val assets: AssetGate? = gate
        }
        val server = try {
            hostTransport(health).start(limits)
        } catch (e: CancellationException) {
            sessionScope.cancel()
            throw e
        } catch (e: Exception) {
            sessionScope.cancel()
            return@withLock Result.failure(e)
        }
        val hostPeer = Peer(me, device.name, SessionRole.Host, canDraw = true, presenceSlot = 0, isLocal = true)
        host = HostSession(
            server, boards, hostPeer, studentsCanDraw = false, pin = pin, writer = writer, scope = sessionScope, now = now, limits = limits,
            useCases = HostUseCases.over(boards, assets = assets),
            kind = SessionKind.Game,
        )
        val hooks = attach(host.asHostedGame())
        host.hooks = hooks
        host.start()
        router.activate(boardId, boards)
        val session = Session(
            id = sessionId,
            name = name,
            hostName = device.name,
            participantCount = 0,
            address = device.address.copy(port = server.port),
            boardId = boardId,
            studentsCanDraw = false,
            kind = SessionKind.Game,
            otherAddresses = device.otherAddresses.map { it.copy(port = server.port) },
        )
        val advertisement = advertiser.advertise(session, pinRequired = pin != null)
        val students = host.peers.map { (it.size - 1).coerceAtLeast(0) }.stateIn(sessionScope, SharingStarted.Eagerly, 0)
        keepAlive.start(name, students) { scope.launch { leave(sessionId) } }
        active.value = Hosting(session, me, sessionScope, host, boards, advertisement, pin)
        Result.success(session)
    }

    @OptIn(ExperimentalUuidApi::class)
    override suspend fun hostQuiz(name: SessionName, pin: SessionPin?, attach: (HostedQuiz) -> HostQuizHooks): Result<Session> = lifecycle.withLock {
        if (active.value is Joined) return@withLock Result.failure(SessionError.NotHost())
        leaveActive()
        val sessionId = SessionId(Uuid.random().toString())
        val me = settings.peerId()
        val device = devices.localDevice()
        val sessionScope = childScope()
        val writer = SessionWriter(dispatcher)
        val boardId = BoardId(InMemoryBoardRepository.SESSION_BOARD_PREFIX + sessionId.value)
        val quizBoardRepo = InMemoryBoardRepository(now, seed = false)
        val boards = HostBoardRepository(quizBoardRepo, boardId, me, ChangeLog(limits), writer, sessionScope, limits)
        var host: HostSession? = null
        val gate = assets?.let { store ->
            object : AssetGate {
                override suspend fun access(token: String) = host?.assetAccess(token)
                override suspend fun tryUpload(peer: PeerId) = host?.tryUpload(peer) ?: false
                override suspend fun read(id: AssetId) = store.get(id)
                override suspend fun store(bytes: ByteArray, type: MediaType) {
                    store.put(bytes, type)
                }
            }
        }
        val health = object : HealthInfo {
            override val sessionId = sessionId.value
            override val sessionName = name.value
            override fun participants(): Int = host?.peers?.value?.size ?: 1
            override val pinRequired = pin != null
            override val assets: AssetGate? = gate
        }
        val server = try {
            hostTransport(health).start(limits)
        } catch (e: CancellationException) {
            sessionScope.cancel()
            throw e
        } catch (e: Exception) {
            sessionScope.cancel()
            return@withLock Result.failure(e)
        }
        val hostPeer = Peer(me, device.name, SessionRole.Host, canDraw = true, presenceSlot = 0, isLocal = true)
        host = HostSession(
            server, boards, hostPeer, studentsCanDraw = false, pin = pin, writer = writer, scope = sessionScope, now = now, limits = limits,
            useCases = HostUseCases.over(boards, assets = assets),
            kind = SessionKind.Quiz,
        )
        val hooks = attach(host.asHostedQuiz())
        host.quizHooks = hooks
        host.start()
        router.activate(boardId, boards)
        val session = Session(
            id = sessionId,
            name = name,
            hostName = device.name,
            participantCount = 0,
            address = device.address.copy(port = server.port),
            boardId = boardId,
            studentsCanDraw = false,
            kind = SessionKind.Quiz,
            otherAddresses = device.otherAddresses.map { it.copy(port = server.port) },
        )
        val advertisement = advertiser.advertise(session, pinRequired = pin != null)
        val students = host.peers.map { (it.size - 1).coerceAtLeast(0) }.stateIn(sessionScope, SharingStarted.Eagerly, 0)
        keepAlive.start(name, students) { scope.launch { leave(sessionId) } }
        active.value = Hosting(session, me, sessionScope, host, boards, advertisement, pin)
        Result.success(session)
    }

    // ---- joining ----

    /**
     * Joins a discovered session (design D6): each address discovery knows, best first, must
     * answer `/health` with this session's id; the first that does is joined like an address.
     */
    override suspend fun join(sessionId: SessionId, pin: SessionPin?): Result<Session> = lifecycle.withLock {
        leaveActive()
        val addresses = directory.addresses(sessionId)
        if (addresses.isEmpty()) return@withLock Result.failure(SessionError.SessionGone(sessionId))
        for (address in addresses) {
            val health = probe.probe(address, joinProbeTimeoutMillis).getOrNull() ?: continue
            if (health.sessionId != sessionId.value) continue
            return@withLock connect(address, health, pin)
        }
        Result.failure(SessionError.HostUnreachable(addresses.first()))
    }

    override suspend fun joinByAddress(address: HostAddress, pin: SessionPin?): Result<Session> = lifecycle.withLock {
        leaveActive()
        val health = probe.probe(address, probeTimeoutMillis).getOrElse { return@withLock Result.failure(it) }
        connect(address, health, pin)
    }

    override suspend fun previewHost(address: HostAddress): Result<HostPreview> =
        probe.probe(address, probeTimeoutMillis).map { health ->
            HostPreview(SessionId(health.sessionId), SessionName.parse(health.sessionName).getOrNull(), health.participants, health.pv)
        }

    /**
     * The common end of both joins, under [lifecycle]: version check, PIN check, `hello`, wait for
     * `welcome`. A host that needs a PIN we don't have hears nothing from us, so no blank PIN counts
     * against the lockout (design D6).
     */
    private suspend fun connect(address: HostAddress, health: HostHealth, pin: SessionPin?): Result<Session> {
        if (health.pv != PROTOCOL_VERSION) return Result.failure(SessionError.Rejected(RejectReason.VERSION_MISMATCH))
        if (health.pinRequired && pin == null) return Result.failure(SessionError.PinRequired())

        val me = settings.peerId()
        val device = devices.localDevice()
        val boardId = BoardId(InMemoryBoardRepository.SESSION_BOARD_PREFIX + health.sessionId)
        val sessionScope = childScope()
        // The joined board is a session cache in memory; the outbox is persisted under the same board id.
        val boards = SessionBoardRepository(InMemoryBoardRepository(now, seed = false), boardId, me, outbox, SessionWriter(dispatcher), limits)
        val sessionId = SessionId(health.sessionId)
        val student = StudentSession(
            clientTransport, address, me, device.name, pin?.value, boards,
            ReconnectPolicy(random, limits), sessionScope, now, limits,
            alternates = { directory.addresses(sessionId) },
            assets = assets,
            assetClient = assetClient,
        )
        student.start()

        val admitted = withTimeoutOrNull(joinTimeoutMillis) {
            combine(student.status, student.rejectReason) { status, reject -> status to reject }
                .first { (status, reject) -> status is ConnectionStatus.Live || reject != null }
        }
        val reject = admitted?.second
        if (admitted == null || reject != null) {
            student.leave()
            sessionScope.cancel()
            return Result.failure(if (reject != null) SessionError.Rejected(reject) else SessionError.HostUnreachable(address))
        }
        router.activate(boardId, boards)
        val peers = student.peers.value
        val session = Session(
            id = sessionId,
            name = SessionName.parse(health.sessionName).getOrElse { FALLBACK_NAME },
            hostName = peers.firstOrNull { it.role == SessionRole.Host }?.name ?: DisplayName.fromDevice(""),
            participantCount = (peers.size - 1).coerceAtLeast(0),
            address = address,
            boardId = boardId,
            studentsCanDraw = peers.firstOrNull { it.id == me }?.canDraw ?: true,
            kind = student.kind.value,
        )
        active.value = Joined(session, me, sessionScope, student)
        return Result.success(session)
    }

    // ---- observing ----

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeActiveSession(): Flow<Session?> = active.map { it?.session }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeBoardSession(sessionId: SessionId): Flow<BoardSession> = active.flatMapLatest { current ->
        when {
            current == null || current.session.id != sessionId -> emptyFlow()
            current is Hosting -> combine(current.host.peers, current.host.cursors, current.host.studentsCanDraw) { peers, cursors, canDraw ->
                val students = peers.size - 1
                BoardSession(
                    session = current.session.copy(participantCount = students, studentsCanDraw = canDraw),
                    role = SessionRole.Host,
                    localPeerId = current.me,
                    connection = ConnectionStatus.Hosting(students),
                    peers = peers,
                    cursors = cursors,
                    pin = current.pin,
                )
            }
            current is Joined -> combine(
                current.student.status, current.student.peers, current.student.cursors, current.student.readOnlyReason,
            ) { status, peers, cursors, readOnly ->
                BoardSession(
                    session = current.session.copy(participantCount = (peers.size - 1).coerceAtLeast(0)),
                    role = SessionRole.Student,
                    localPeerId = current.me,
                    connection = status,
                    peers = peers,
                    cursors = cursors,
                    readOnlyReason = readOnly,
                )
            }
            else -> emptyFlow()
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeLiveStrokes(sessionId: SessionId): Flow<List<LiveStroke>> = active.flatMapLatest { current ->
        when {
            current == null || current.session.id != sessionId -> flowOf(emptyList())
            current is Hosting -> current.host.liveStrokes
            current is Joined -> current.student.liveStrokes
            else -> flowOf(emptyList())
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeSpotlight(sessionId: SessionId): Flow<SpotlightState> = active.flatMapLatest { current ->
        when {
            current == null || current.session.id != sessionId -> flowOf(SpotlightState())
            current is Hosting -> current.host.spotlight.map { SpotlightState(on = it, canPoint = true) }
            current is Joined -> combine(current.student.spotlight, current.student.viewport, current.student.canPoint) { on, viewport, canPoint ->
                SpotlightState(on, viewport, canPoint)
            }
            else -> flowOf(SpotlightState())
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeLasers(sessionId: SessionId): Flow<List<PeerLaser>> = active.flatMapLatest { current ->
        when {
            current == null || current.session.id != sessionId -> flowOf(emptyList())
            current is Hosting -> current.host.lasers
            current is Joined -> current.student.lasers
            else -> flowOf(emptyList())
        }
    }

    override suspend fun setSpotlight(sessionId: SessionId, on: Boolean) {
        hosting(sessionId)?.host?.setSpotlight(on)
    }

    override suspend fun setCanPoint(sessionId: SessionId, peerId: PeerId, canPoint: Boolean) {
        hosting(sessionId)?.host?.setCanPoint(peerId, canPoint)
    }

    override suspend fun sendLive(sessionId: SessionId, event: LiveEvent) {
        when (val current = active.value?.takeIf { it.session.id == sessionId }) {
            is Hosting -> current.host.sendLive(event)
            is Joined -> current.student.sendLive(event)
            null -> Unit
        }
    }

    override suspend fun sendGame(sessionId: SessionId, message: GameMessage) {
        val current = (active.value as? Joined)?.takeIf { it.session.id == sessionId } ?: return
        current.student.sendGame(message)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeGame(sessionId: SessionId): Flow<GameMessage> = active.flatMapLatest { current ->
        if (current is Joined && current.session.id == sessionId) current.student.gameMessages else emptyFlow()
    }

    override suspend fun sendQuiz(sessionId: SessionId, message: QuizMessage) {
        val current = (active.value as? Joined)?.takeIf { it.session.id == sessionId } ?: return
        current.student.sendQuiz(message)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeQuiz(sessionId: SessionId): Flow<QuizMessage> = active.flatMapLatest { current ->
        if (current is Joined && current.session.id == sessionId) current.student.quizMessages else emptyFlow()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeNotices(sessionId: SessionId): Flow<SessionNotice> = active.flatMapLatest { current ->
        if (current is Joined && current.session.id == sessionId) current.student.notices else emptyFlow()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeAssetFetches(sessionId: SessionId): Flow<Map<AssetId, AssetFetchState>> = active.flatMapLatest { current ->
        if (current is Joined && current.session.id == sessionId) current.student.assetFetches else flowOf(emptyMap())
    }

    override suspend fun setPeerCanDraw(sessionId: SessionId, peerId: PeerId, canDraw: Boolean) {
        hosting(sessionId)?.host?.setCanDraw(peerId, canDraw)
    }

    override suspend fun setEveryoneCanDraw(sessionId: SessionId, canDraw: Boolean) {
        hosting(sessionId)?.host?.setEveryoneCanDraw(canDraw)
    }

    override suspend fun removePeer(sessionId: SessionId, peerId: PeerId) {
        hosting(sessionId)?.host?.remove(peerId)
    }

    /** One logged `Clear`; the returned batch is the host's undo for it (design D4). */
    override suspend fun clearBoard(sessionId: SessionId): BoardEdit.Batch? = hosting(sessionId)?.boards?.clear()

    private fun hosting(sessionId: SessionId): Hosting? = (active.value as? Hosting)?.takeIf { it.session.id == sessionId }

    // ---- leaving ----

    /** A host's leave ends the session for everyone; a student's closes its link and drops the cached board. */
    override suspend fun leave(sessionId: SessionId) = lifecycle.withLock {
        if (active.value?.session?.id == sessionId) leaveActive()
    }

    /** The app is closing: end or leave the active session, then release the transports (design D10). */
    suspend fun shutdown() {
        lifecycle.withLock { leaveActive() }
        onShutdown()
    }

    private suspend fun leaveActive() {
        val current = active.value ?: return
        active.value = null
        when (current) {
            is Hosting -> {
                // Stop being discoverable first, so nobody new tries to join a session that is ending.
                current.advertisement.stop()
                keepAlive.stop()
                current.host.end()
            }
            is Joined -> current.student.leave()
        }
        router.deactivate()
        current.scope.cancel()
    }

    private fun childScope() = CoroutineScope(scope.coroutineContext + SupervisorJob(scope.coroutineContext[Job]))

    private companion object {
        val FALLBACK_NAME: SessionName = SessionName.parse("SyncBoard session").getOrThrow()
    }
}
