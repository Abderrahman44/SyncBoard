package org.abdat.syncboard.session.data

import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.abdat.syncboard.board.application.AssetFetchState
import org.abdat.syncboard.board.application.AssetStore
import org.abdat.syncboard.board.domain.BoardChange
import org.abdat.syncboard.board.domain.FreehandStroke
import org.abdat.syncboard.board.domain.assetId
import org.abdat.syncboard.kernel.AssetId
import org.abdat.syncboard.kernel.HostAddress
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.session.application.AssetClient
import org.abdat.syncboard.session.application.CloseCode
import org.abdat.syncboard.session.application.SyncClientTransport
import org.abdat.syncboard.session.application.SyncLink
import org.abdat.syncboard.session.application.UploadResult
import org.abdat.syncboard.session.data.SessionBoardRepository.Outcome
import org.abdat.syncboard.session.domain.ConnectionStatus
import org.abdat.syncboard.session.domain.DisplayName
import org.abdat.syncboard.session.domain.ErrorCode
import org.abdat.syncboard.session.domain.FloodGuard
import org.abdat.syncboard.session.domain.GameMessage
import org.abdat.syncboard.session.domain.LiveEvent
import org.abdat.syncboard.session.domain.LivePreviews
import org.abdat.syncboard.session.domain.LiveStroke
import org.abdat.syncboard.session.domain.ObjectPicture
import org.abdat.syncboard.session.domain.PROTOCOL_VERSION
import org.abdat.syncboard.session.domain.Peer
import org.abdat.syncboard.session.domain.PeerCursor
import org.abdat.syncboard.session.domain.PeerLaser
import org.abdat.syncboard.session.domain.QuizAnswerKeyWire
import org.abdat.syncboard.session.domain.QuizBankWire
import org.abdat.syncboard.session.domain.QuizMessage
import org.abdat.syncboard.session.domain.ReadOnlyReason
import org.abdat.syncboard.session.domain.ReconnectPolicy
import org.abdat.syncboard.session.domain.RejectReason
import org.abdat.syncboard.session.domain.SessionKind
import org.abdat.syncboard.session.domain.SessionLimits
import org.abdat.syncboard.session.domain.SessionNotice
import org.abdat.syncboard.session.domain.SyncMessage
import org.abdat.syncboard.session.domain.SyncMessage.ControlAction
import org.abdat.syncboard.session.domain.TaggedLiveEvent

/**
 * The student side of one session (system_design §6.5): connect, `hello`, `welcome`, resend the
 * outbox, then exchange changes until the link drops; reconnect with [policy] until the host
 * rejects us or ends the session. Drawing never waits for the network: edits go through [boards].
 */
class StudentSession(
    private val transport: SyncClientTransport,
    private val address: HostAddress,
    private val me: PeerId,
    private val name: DisplayName,
    private val pin: String?,
    private val boards: SessionBoardRepository,
    private val policy: ReconnectPolicy,
    private val scope: CoroutineScope,
    private val now: () -> Long,
    private val limits: SessionLimits = SessionLimits(),
    private val connectTimeoutMillis: Long = 5_000,
    /**
     * Where else the host may be, asked before each reconnect (design D7): discovery's current
     * addresses for this session, so a host whose address changed is found again.
     */
    private val alternates: suspend () -> List<HostAddress> = { emptyList() },
    /** The device's images and sounds; with [assetClient], media goes up before its change and comes down when missing. */
    private val assets: AssetStore? = null,
    private val assetClient: AssetClient? = null,
) {
    /** How one connection ended. */
    private enum class End { Dropped, Rejected, Ended, Removed }

    private val _status = MutableStateFlow<ConnectionStatus>(ConnectionStatus.Connecting)
    val status: StateFlow<ConnectionStatus> = _status.asStateFlow()

    private val _peers = MutableStateFlow<List<Peer>>(emptyList())

    /** Connected peers, as the host last announced them; ours is marked `isLocal`. */
    val peers: StateFlow<List<Peer>> = _peers.asStateFlow()

    private val hostGone = MutableStateFlow(false)

    /** Why the board is read-only although permission may allow drawing (design D13). */
    val readOnlyReason: StateFlow<ReadOnlyReason?> = combine(hostGone, boards.outboxFull) { gone, full ->
        when {
            gone -> ReadOnlyReason.HostGone
            full -> ReadOnlyReason.OutboxFull
            else -> null
        }
    }.stateIn(scope, SharingStarted.Eagerly, null)

    private val _rejectReason = MutableStateFlow<RejectReason?>(null)
    val rejectReason: StateFlow<RejectReason?> = _rejectReason.asStateFlow()

    private val _notices = MutableSharedFlow<SessionNotice>(extraBufferCapacity = 16, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /**
     * One-shot events for the board (live-canvas spec): a refused edit worth explaining, the session
     * ending, being removed. `NOT_APPLICABLE` stays silent: it is the normal end of a lost race.
     */
    val notices: SharedFlow<SessionNotice> = _notices.asSharedFlow()

    private val previewLock = Mutex()
    private val previews = LivePreviews(limits.livePreviewStaleMillis)
    private val _liveStrokes = MutableStateFlow<List<LiveStroke>>(emptyList())
    private val _cursors = MutableStateFlow<List<PeerCursor>>(emptyList())
    private val _lasers = MutableStateFlow<List<PeerLaser>>(emptyList())
    private val _spotlight = MutableStateFlow(false)
    private val _canPoint = MutableStateFlow(false)

    /** Whether the host allows this student's laser pointer. */
    val canPoint: StateFlow<Boolean> = _canPoint.asStateFlow()
    private val _viewport = MutableStateFlow<LiveEvent.Viewport?>(null)

    /** Other peers' laser pointers, with their trails (spotlight spec). */
    val lasers: StateFlow<List<PeerLaser>> = _lasers.asStateFlow()

    /** Whether the host's Follow me is on. */
    val spotlight: StateFlow<Boolean> = _spotlight.asStateFlow()

    /** The host's latest viewport while Follow me is on. */
    val viewport: StateFlow<LiveEvent.Viewport?> = _viewport.asStateFlow()

    /** Other peers' strokes in progress (live-relay spec). */
    val liveStrokes: StateFlow<List<LiveStroke>> = _liveStrokes.asStateFlow()

    /** Other peers' cursors. */
    val cursors: StateFlow<List<PeerCursor>> = _cursors.asStateFlow()

    private val fetcher = if (assets != null && assetClient != null) AssetFetcher(assets, assetClient) else null

    /** Media being downloaded, or given up on until the next reconnect (asset-transfer spec). */
    val assetFetches: StateFlow<Map<AssetId, AssetFetchState>> = fetcher?.states ?: MutableStateFlow(emptyMap())

    private val _kind = MutableStateFlow(SessionKind.Board)
    val kind: StateFlow<SessionKind> = _kind.asStateFlow()

    private val _gameState = MutableStateFlow<GameMessage.State?>(null)
    val gameState: StateFlow<GameMessage.State?> = _gameState.asStateFlow()

    private val _gameSecret = MutableStateFlow<GameMessage.Secret?>(null)
    val gameSecret: StateFlow<GameMessage.Secret?> = _gameSecret.asStateFlow()

    private val _gameEvents = MutableSharedFlow<GameMessage>(extraBufferCapacity = 64, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    val gameMessages: Flow<GameMessage> = merge(
        _gameState.filterNotNull(),
        _gameSecret.filterNotNull(),
        _gameEvents,
    )

    @kotlin.concurrent.Volatile private var link: SyncLink? = null

    /** Sends a game message (guess, clear) directly to the link, never through the outbox (design D6). */
    suspend fun sendGame(message: GameMessage) {
        link?.send(SyncMessage.Game(message))
    }

    private val _quizBank = MutableStateFlow<QuizBankWire?>(null)
    val quizBank: StateFlow<QuizBankWire?> = _quizBank.asStateFlow()

    private val _quizState = MutableStateFlow<QuizMessage.State?>(null)
    val quizState: StateFlow<QuizMessage.State?> = _quizState.asStateFlow()

    private val _quizKey = MutableStateFlow<QuizAnswerKeyWire?>(null)
    val quizKey: StateFlow<QuizAnswerKeyWire?> = _quizKey.asStateFlow()

    val quizMessages: Flow<QuizMessage> = merge(
        _quizBank.filterNotNull().map { QuizMessage.Bank(it) },
        _quizState.filterNotNull(),
        _quizKey.filterNotNull().map { QuizMessage.Key(it) },
    )

    /** Sends a quiz message (answer) directly to the link (add-quiz-game spec). */
    suspend fun sendQuiz(message: QuizMessage) {
        link?.send(SyncMessage.Quiz(message))
    }

    private val outgoingLive = mutableListOf<LiveEvent>()
    private val liveLock = Mutex()
    private var job: Job? = null

    fun start() {
        if (job != null) return
        job = scope.launch {
            boards.open()
            run()
        }
    }

    /** Leaves for good: the link closes and the board stays as it is. */
    suspend fun leave() {
        job?.cancel()
        link?.close(CloseCode.NORMAL)
        link = null
        _status.value = ConnectionStatus.Offline
    }

    /** Queues one of our live events; it leaves with the next tick, and only while `Live`. */
    suspend fun sendLive(event: LiveEvent) = liveLock.withLock {
        if (_status.value is ConnectionStatus.Live) outgoingLive += event
    }

    // ---- connection loop ----

    private suspend fun run() {
        var attempt = 0
        var offlineSince: Long? = null
        while (true) {
            if (offlineSince != null) {
                _status.value = ConnectionStatus.Reconnecting(now() - offlineSince)
                delay(policy.delayMillis(attempt++))
            }
            val connected = connectAny(reconnecting = offlineSince != null)
            if (connected == null) {
                if (offlineSince == null) offlineSince = now()
                continue
            }
            link = connected
            val end = connection(connected)
            link = null
            when (end) {
                End.Dropped -> {
                    _gameSecret.value = null
                    offlineSince = offlineSince ?: now()
                    if (_status.value is ConnectionStatus.Live) {
                        offlineSince = now()
                        attempt = 0
                    }
                }
                End.Rejected, End.Ended, End.Removed -> {
                    hostGone.value = true
                    _status.value = ConnectionStatus.Offline
                    return
                }
            }
        }
    }

    /** The address that last worked; reconnects try it first, then [alternates]. */
    private var lastAddress: HostAddress = address

    private suspend fun connectAny(reconnecting: Boolean): SyncLink? {
        val candidates = if (!reconnecting) listOf(lastAddress) else {
            val others = try {
                alternates()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
            (listOf(lastAddress) + others).distinct()
        }
        for (candidate in candidates) {
            val link = transport.connect(candidate, connectTimeoutMillis).getOrNull() ?: continue
            lastAddress = candidate
            return link
        }
        return null
    }

    /** One link, from `hello` until it ends. */
    private suspend fun connection(link: SyncLink): End = coroutineScope {
        var end = End.Dropped
        var welcomed = false
        var lastHeard = now()
        link.send(SyncMessage.Hello(PROTOCOL_VERSION, me, name, pin, boards.lastSeq))

        // Heartbeat and silence watchdog (session-admission: liveness by heartbeat).
        launch {
            var lastBeat = now()
            while (true) {
                delay(WATCH_TICK_MILLIS)
                if (now() - lastHeard >= limits.silenceTimeoutMillis) {
                    link.close(CloseCode.GOING_AWAY)
                    return@launch
                }
                if (now() - lastBeat >= limits.heartbeatMillis) {
                    lastBeat = now()
                    link.send(SyncMessage.Heartbeat)
                }
                if (pruneLive()) publishLive()
            }
        }

        link.incoming.takeWhile { message ->
            lastHeard = now()
            val keepGoing = when (message) {
                is SyncMessage.Welcome -> {
                    if (boards.applyWelcome(message) == Outcome.Ok) {
                        welcomed = true
                        _kind.value = message.kind
                        _spotlight.value = message.spotlight
                        _peers.value = message.peers.map { it.copy(isLocal = it.id == me) }
                        _status.value = ConnectionStatus.Live(message.peers.size)
                        val token = message.assetToken
                        val address = lastAddress
                        launch { sendChanges(link, address, token) }
                        launch { sendLiveTicks(link) }
                        fetcher?.let {
                            val wanted = combine(
                                boards.observeBoard(boards.boardId).map { board -> board.items.mapNotNullTo(LinkedHashSet()) { it.assetId } },
                                _gameSecret.map { it?.picture?.let { p -> (p as? ObjectPicture.Asset)?.id } },
                            ) { boardAssets, secretAsset ->
                                if (secretAsset != null) boardAssets + secretAsset else boardAssets
                            }
                            launch { it.run(address, token, wanted) }
                        }
                        true
                    } else {
                        false
                    }
                }
                is SyncMessage.Reject -> {
                    _rejectReason.value = message.reason
                    end = End.Rejected
                    false
                }
                is SyncMessage.Control -> when (val action = message.action) {
                    is ControlAction.Permission -> {
                        _peers.value = _peers.value.map { if (it.id == me) it.copy(canDraw = action.canDraw) else it }
                        true
                    }
                    is ControlAction.Pointer -> {
                        _canPoint.value = action.canPoint
                        true
                    }
                    is ControlAction.Spotlight -> {
                        _spotlight.value = action.on
                        if (!action.on) {
                            previewLock.withLock { previews.clearViewport() }
                            _viewport.value = null
                        }
                        true
                    }
                    ControlAction.Ended -> { end = End.Ended; _notices.tryEmit(SessionNotice.Ended); false }
                    ControlAction.Removed -> { end = End.Removed; _notices.tryEmit(SessionNotice.Removed); false }
                }
                else -> !welcomed || answer(message)
            }
            keepGoing
        }.collect {}

        if (end == End.Dropped) link.close(CloseCode.NORMAL)
        coroutineContext.cancelChildren()
        end
    }

    /** Handles one message after the welcome; false when the link must resync. */
    private suspend fun answer(message: SyncMessage): Boolean = when (message) {
        is SyncMessage.Op -> {
            val change = message.change
            if (change is BoardChange.Add && change.item is FreehandStroke) {
                previewLock.withLock { previews.onCommitted(change.id.peer) }
                publishLive()
            }
            boards.applyRemote(message) == Outcome.Ok
        }
        is SyncMessage.Ack -> boards.applyAck(message.id, message.seq) == Outcome.Ok
        is SyncMessage.Error -> when {
            message.id != null -> {
                boards.applyRefusal(message.id, message.itemId, message.current)
                if (message.code == ErrorCode.LOCKED || message.code == ErrorCode.TOO_LARGE) _notices.tryEmit(SessionNotice.EditRefused(message.code))
                true
            }
            // The host dropped messages it didn't answer; reconnecting resends everything unacknowledged.
            message.code == ErrorCode.RATE_LIMITED -> false
            else -> true
        }
        is SyncMessage.Presence -> {
            _peers.value = message.peers.map { it.copy(isLocal = it.id == me) }
            _status.value = ConnectionStatus.Live(message.peers.size)
            val connected = message.peers.map { it.id }.toSet()
            previewLock.withLock { (previews.cursors.map { it.peerId } + previews.strokes.map { it.from }).filterNot { it in connected }.forEach(previews::forget) }
            publishLive()
            true
        }
        is SyncMessage.LiveBatch -> {
            val t = now()
            previewLock.withLock { message.events.filter { it.from != me }.forEach { previews.onEvent(it, t) } }
            publishLive()
            true
        }
        is SyncMessage.Game -> {
            when (val gm = message.message) {
                is GameMessage.State -> _gameState.value = gm
                is GameMessage.Secret -> _gameSecret.value = gm
                is GameMessage.Feed, is GameMessage.Close -> _gameEvents.tryEmit(gm)
                is GameMessage.Guess, is GameMessage.ChooseWord, is GameMessage.ClearRequest -> Unit
            }
            true
        }
        is SyncMessage.Quiz -> {
            when (val qm = message.message) {
                is QuizMessage.Bank -> _quizBank.value = qm.bank
                is QuizMessage.State -> _quizState.value = qm
                is QuizMessage.Key -> _quizKey.value = qm.key
                is QuizMessage.Answer, QuizMessage.Finish -> Unit
            }
            true
        }
        else -> true
    }

    /**
     * Sends the outbox in order. Anything but drag updates leaves at once; updates only leave at
     * most every `coalesceMillis`, so a drag sends about 30 updates a second (design D7).
     */
    private suspend fun sendChanges(link: SyncLink, address: HostAddress, token: String) {
        var lastFlush = Long.MIN_VALUE / 2
        val pace = FloodGuard(limits.studentChangesPerSecond, now)
        val uploaded = HashSet<AssetId>()
        boards.unsentSignal.trySend(Unit)
        for (signal in boards.unsentSignal) {
            if (boards.unsentAreOnlyUpdates()) {
                val wait = lastFlush + limits.coalesceMillis - now()
                if (wait > 0) delay(wait)
            }
            for (change in boards.takeUnsent()) {
                when (upload(change, address, token, uploaded)) {
                    Upload.Ready -> Unit
                    Upload.Refused -> continue
                    // Taken changes count as sent; the reconnect resends them, in order.
                    Upload.Unreachable -> return link.close(CloseCode.GOING_AWAY)
                }
                // Stay under the host's flood limit, or the host drops changes (session-policies).
                while (!pace.tryAcquire()) delay(PACE_STEP_MILLIS)
                link.send(SyncMessage.Op(change, null))
            }
            lastFlush = now()
        }
    }

    private enum class Upload { Ready, Refused, Unreachable }

    /**
     * Puts the asset of [change]'s item on the host before the change leaves (asset-transfer spec):
     * once per link per asset. An asset this device lacks came from the host, so it needs no
     * upload. A refused upload refuses the change, as a host error would.
     */
    private suspend fun upload(change: BoardChange, address: HostAddress, token: String, uploaded: MutableSet<AssetId>): Upload {
        val item = when (change) {
            is BoardChange.Add -> change.item
            is BoardChange.Update -> change.item
            else -> return Upload.Ready
        }
        val id = item.assetId ?: return Upload.Ready
        if (id in uploaded || assetClient == null) return Upload.Ready
        val asset = assets?.get(id) ?: return Upload.Ready
        return when (val result = assetClient.upload(address, token, asset)) {
            UploadResult.Stored -> Upload.Ready.also { uploaded += id }
            is UploadResult.Refused -> {
                boards.applyRefusal(change.id, item.id, null)
                _notices.tryEmit(SessionNotice.EditRefused(if (result.status == FORBIDDEN) ErrorCode.LOCKED else ErrorCode.TOO_LARGE))
                Upload.Refused
            }
            UploadResult.Unreachable -> Upload.Unreachable
        }
    }

    /** Our live events, at most one stroke-progress per stroke and one cursor per tick. */
    private suspend fun sendLiveTicks(link: SyncLink) {
        while (true) {
            delay(limits.liveTickMillis)
            val events = liveLock.withLock { outgoingLive.toList().also { outgoingLive.clear() } }
            merge(events).forEach { link.send(SyncMessage.Live(it)) }
        }
    }

    private suspend fun pruneLive(): Boolean = previewLock.withLock { previews.prune(now()) }

    private suspend fun publishLive() = previewLock.withLock {
        _liveStrokes.value = previews.strokes
        _cursors.value = previews.cursors
        _lasers.value = previews.lasers
        _viewport.value = if (_spotlight.value) previews.viewport else null
    }

    private companion object {
        const val WATCH_TICK_MILLIS = 500L
        const val PACE_STEP_MILLIS = 5L
        const val FORBIDDEN = 403

        /** Joins the points of each stroke and keeps the latest cursor, laser and viewport events. */
        fun merge(events: List<LiveEvent>): List<LiveEvent> {
            if (events.isEmpty()) return events
            val strokes = events.filterIsInstance<LiveEvent.StrokeProgress>()
                .groupBy { it.strokeKey }
                .map { (_, parts) -> parts.last().copy(newPoints = parts.flatMap { it.newPoints }) }
            val cursor = events.filterIsInstance<LiveEvent.Cursor>().lastOrNull()
            val lasers = events.filterIsInstance<LiveEvent.Laser>()
            val laser = if (lasers.isEmpty()) {
                emptyList()
            } else {
                val lastDown = lasers.lastOrNull { it.down }
                val lastUp = lasers.lastOrNull { !it.down }
                if (lasers.last().down) listOfNotNull(lastDown) else listOfNotNull(lastDown, lastUp)
            }
            val viewport = events.filterIsInstance<LiveEvent.Viewport>().lastOrNull()
            return strokes + listOfNotNull(cursor) + laser + listOfNotNull(viewport)
        }
    }
}
