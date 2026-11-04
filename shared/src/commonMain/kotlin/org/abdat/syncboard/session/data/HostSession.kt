package org.abdat.syncboard.session.data

import kotlin.coroutines.cancellation.CancellationException
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import org.abdat.syncboard.board.application.AddItemUseCase
import org.abdat.syncboard.board.application.ApplyEditUseCase
import org.abdat.syncboard.board.application.AssetStore
import org.abdat.syncboard.board.application.BoardRepository
import org.abdat.syncboard.board.application.DeleteItemUseCase
import org.abdat.syncboard.board.application.EditContext
import org.abdat.syncboard.board.application.ReorderItemUseCase
import org.abdat.syncboard.board.application.UpdateItemUseCase
import org.abdat.syncboard.board.domain.AssetLimits
import org.abdat.syncboard.board.domain.BoardChange
import org.abdat.syncboard.board.domain.BoardContent
import org.abdat.syncboard.board.domain.BoardEdit
import org.abdat.syncboard.board.domain.BoardError
import org.abdat.syncboard.board.domain.BoardLimits
import org.abdat.syncboard.board.domain.ChangeId
import org.abdat.syncboard.board.domain.FreehandStroke
import org.abdat.syncboard.board.domain.itemId
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.session.application.AssetAccess
import org.abdat.syncboard.session.application.CloseCode
import org.abdat.syncboard.session.application.HostGameHooks
import org.abdat.syncboard.session.application.HostQuizHooks
import org.abdat.syncboard.session.application.HostedGame
import org.abdat.syncboard.session.application.HostedQuiz
import org.abdat.syncboard.session.application.SyncLink
import org.abdat.syncboard.session.application.SyncServer
import org.abdat.syncboard.session.domain.ChangeVerdict
import org.abdat.syncboard.session.domain.ErrorCode
import org.abdat.syncboard.session.domain.FloodGuard
import org.abdat.syncboard.session.domain.GameMessage
import org.abdat.syncboard.session.domain.HostRules
import org.abdat.syncboard.session.domain.LiveEvent
import org.abdat.syncboard.session.domain.LivePreviews
import org.abdat.syncboard.session.domain.LiveStroke
import org.abdat.syncboard.session.domain.PROTOCOL_VERSION
import org.abdat.syncboard.session.domain.Peer
import org.abdat.syncboard.session.domain.PeerCursor
import org.abdat.syncboard.session.domain.PeerLaser
import org.abdat.syncboard.session.domain.PinGuard
import org.abdat.syncboard.session.domain.PresenceSlots
import org.abdat.syncboard.session.domain.QuizMessage
import org.abdat.syncboard.session.domain.RejectReason
import org.abdat.syncboard.session.domain.SessionKind
import org.abdat.syncboard.session.domain.SessionLimits
import org.abdat.syncboard.session.domain.SessionPin
import org.abdat.syncboard.session.domain.SessionRole
import org.abdat.syncboard.session.domain.SyncMessage
import org.abdat.syncboard.session.domain.SyncMessage.ControlAction
import org.abdat.syncboard.session.domain.TaggedLiveEvent

/** The board use cases the host replays students' changes through (design D4). */
class HostUseCases(
    val add: AddItemUseCase,
    val update: UpdateItemUseCase,
    val delete: DeleteItemUseCase,
    val reorder: ReorderItemUseCase,
    val applyEdit: ApplyEditUseCase,
) {
    companion object {
        /** Use cases over [boards], which must be the session's [HostBoardRepository] so every write is logged. */
        fun over(boards: BoardRepository, limits: BoardLimits = BoardLimits(), assets: AssetStore? = null) = HostUseCases(
            // With the host's assets, a student's media must name an asset the host holds, within the budget.
            add = AddItemUseCase(boards, limits, assets),
            update = UpdateItemUseCase(boards, limits, assets),
            delete = DeleteItemUseCase(boards),
            reorder = ReorderItemUseCase(boards),
            applyEdit = ApplyEditUseCase(boards),
        )
    }
}

/**
 * The host side of one session (system_design §6.4). It admits students, runs [HostRules] on
 * every change, replays accepted changes through the board use cases with a [ChangeOrigin], and
 * answers with an ack, a relay or an error. It also keeps the per-peer lanes, the heartbeat and
 * the live relay. All state is confined to [writer]; a slow peer never blocks it (design D5).
 */
class HostSession(
    private val server: SyncServer,
    private val boards: HostBoardRepository,
    private val host: Peer,
    studentsCanDraw: Boolean,
    private val pin: SessionPin?,
    private val writer: SessionWriter,
    private val scope: CoroutineScope,
    private val now: () -> Long,
    private val limits: SessionLimits = SessionLimits(),
    boardLimits: BoardLimits = BoardLimits(),
    private val useCases: HostUseCases = HostUseCases.over(boards, boardLimits),
    val kind: SessionKind = SessionKind.Board,
    private val rules: HostRules = HostRules(limits, boardLimits, kind),
    private val pinGuard: PinGuard = PinGuard(limits, now),
    private val log: (String) -> Unit = {},
    private val assetLimits: AssetLimits = AssetLimits(),
    hooks: HostGameHooks? = null,
    quizHooks: HostQuizHooks? = null,
) {

    var hooks: HostGameHooks? = hooks
    var quizHooks: HostQuizHooks? = quizHooks

    /** One link: its lanes and liveness. A peer gets one after a valid `hello`. */
    private inner class Conn(val link: SyncLink) {
        var peerId: PeerId? = null
        var closed = false
        var closeCode: CloseCode? = null
        var lastSeen = now()
        var lastRateLimitReply: Long? = null
        /** Set by the welcome; dies with this link (asset-transfer spec). */
        var assetToken: String? = null
        val flood = FloodGuard(limits.messagesPerSecond, now)
        val reliable = Channel<SyncMessage>(limits.peerQueueFrames)
        val lossy = Channel<SyncMessage>(limits.lossyQueueFrames, BufferOverflow.DROP_OLDEST)
        var pump: Job? = null
    }

    /** A peer seen in this session. Kept after it disconnects, for rejoin identity. */
    private class Entry(var peer: Peer, var conn: Conn? = null, var highestApplied: Long = 0)

    private val entries = LinkedHashMap<PeerId, Entry>()
    private val uploads = HashMap<PeerId, FloodGuard>()
    private val banned = HashSet<PeerId>()
    private var ending = false
    private val liveBuffer = mutableListOf<TaggedLiveEvent>()

    /** Whether Follow me is on, and the host's latest viewport, for peers admitted meanwhile (spotlight spec). */
    private val _spotlight = MutableStateFlow(false)
    val spotlight: StateFlow<Boolean> = _spotlight.asStateFlow()
    private var lastViewport: LiveEvent.Viewport? = null

    /** Students who may use the laser pointer; empty by default (spotlight spec). Touched only inside writer turns. */
    private val pointers = mutableSetOf<PeerId>()
    private var liveTick: Job? = null
    private var lastHeartbeat = 0L
    private val jobs = mutableListOf<Job>()

    private val _studentsCanDraw = MutableStateFlow(studentsCanDraw)

    /** The permission later joiners get; "drawing for everyone" changes it (session-moderation spec). */
    val studentsCanDraw: StateFlow<Boolean> = _studentsCanDraw.asStateFlow()

    private val _peers = MutableStateFlow(listOf(host))

    /** The host and every connected student. */
    val peers: StateFlow<List<Peer>> = _peers.asStateFlow()

    private val _live = MutableSharedFlow<TaggedLiveEvent>(extraBufferCapacity = 256, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Students' live events as they arrive, for the host's own canvas. Never stored. */
    val live: SharedFlow<TaggedLiveEvent> = _live.asSharedFlow()

    /** Students' live events folded into previews; touched only inside writer turns. */
    private val previews = LivePreviews(limits.livePreviewStaleMillis)
    private val _liveStrokes = MutableStateFlow<List<LiveStroke>>(emptyList())
    private val _cursors = MutableStateFlow<List<PeerCursor>>(emptyList())
    private val _lasers = MutableStateFlow<List<PeerLaser>>(emptyList())

    /** Students' laser pointers, for the host's laser layer (spotlight spec). */
    val lasers: StateFlow<List<PeerLaser>> = _lasers.asStateFlow()

    /** Students' strokes in progress, for the host's live-ink layer (live-canvas spec). */
    val liveStrokes: StateFlow<List<LiveStroke>> = _liveStrokes.asStateFlow()

    /** Students' cursors. */
    val cursors: StateFlow<List<PeerCursor>> = _cursors.asStateFlow()

    fun start() {
        boards.onLogged = ::relay
        jobs += scope.launch { server.connections.collect { accept(it) } }
        jobs += scope.launch {
            while (true) {
                delay(LIVENESS_TICK_MILLIS)
                writer.run { liveness() }
            }
        }
    }

    /** Changes one student's drawing permission. The host never changes its own. */
    suspend fun setCanDraw(peerId: PeerId, canDraw: Boolean) = writer.run {
        if (peerId == host.id) return@run
        val entry = entries[peerId] ?: return@run
        entry.peer = entry.peer.copy(canDraw = canDraw)
        entry.conn?.let { send(it, SyncMessage.Control(ControlAction.Permission(canDraw))) }
        peersChanged()
    }

    /**
     * Sets every student's permission at once, connected or reconnecting, and makes it the default
     * for later joiners (design D2). Single students can be changed again afterwards.
     */
    suspend fun setEveryoneCanDraw(canDraw: Boolean) = writer.run {
        _studentsCanDraw.value = canDraw
        var changed = false
        entries.values.filter { it.peer.canDraw != canDraw }.forEach { entry ->
            entry.peer = entry.peer.copy(canDraw = canDraw)
            entry.conn?.let { send(it, SyncMessage.Control(ControlAction.Permission(canDraw))) }
            changed = true
        }
        if (changed) peersChanged()
    }

    /**
     * Removes a student for the rest of the session (design D3): banned, told, and disconnected once
     * the `removed` message has gone out. What the host already applied from them stays.
     */
    suspend fun remove(peerId: PeerId) = writer.run {
        if (peerId == host.id) return@run
        val entry = entries[peerId] ?: return@run
        banned += peerId
        log("PeerRemoved(peer=${peerId.value})")
        entry.conn?.let { conn ->
            send(conn, SyncMessage.Control(ControlAction.Removed))
            close(conn, CloseCode.NORMAL) // drains first; detach forgets previews and announces presence
        }
        entries.remove(peerId)
        uploads.remove(peerId)
        hooks?.removed(peerId)
        quizHooks?.removed(peerId)
    }

    /** Sends [message] to one player on the reliable lane; one writer turn. */
    suspend fun sendGame(to: PeerId, message: GameMessage) = writer.run {
        val entry = entries[to] ?: return@run
        val conn = entry.conn ?: return@run
        send(conn, SyncMessage.Game(message))
    }

    /** Broadcasts [message] to every connected player on the reliable lane; one writer turn. */
    suspend fun broadcastGame(message: GameMessage) = writer.run {
        val msg = SyncMessage.Game(message)
        entries.values.forEach { entry ->
            val conn = entry.conn ?: return@forEach
            send(conn, msg)
        }
    }

    /**
     * Sets only [drawer] (or nobody if null) as having drawing permission, with default false for
     * later joiners; sends Permission only to entries that change; one writer turn (design D3).
     */
    suspend fun setOnlyDrawer(drawer: PeerId?) = writer.run {
        _studentsCanDraw.value = false
        var changed = false
        entries.values.forEach { entry ->
            val canDraw = (entry.peer.id == drawer)
            if (entry.peer.canDraw != canDraw) {
                entry.peer = entry.peer.copy(canDraw = canDraw)
                entry.conn?.let { send(it, SyncMessage.Control(ControlAction.Permission(canDraw))) }
                changed = true
            }
        }
        if (changed) peersChanged()
    }

    /** Clears the session board for everyone as one logged Clear; one writer turn (design D3). */
    suspend fun clearDrawing() = writer.run {
        boards.clear()
    }

    /** A [HostedGame] port instance for game referee attachment (design D3). */
    fun asHostedGame(): HostedGame = object : HostedGame {
        override val hostPeer: Peer get() = host
        override val scope: CoroutineScope get() = this@HostSession.scope
        override suspend fun send(to: PeerId, message: GameMessage) = this@HostSession.sendGame(to, message)
        override suspend fun broadcast(message: GameMessage) = this@HostSession.broadcastGame(message)
        override suspend fun setOnlyDrawer(drawer: PeerId?) = this@HostSession.setOnlyDrawer(drawer)
        override suspend fun clearDrawing() { this@HostSession.clearDrawing() }
    }

    /** Sends [message] to one player on the reliable lane; one writer turn. */
    suspend fun sendQuiz(to: PeerId, message: QuizMessage) = writer.run {
        val entry = entries[to] ?: return@run
        val conn = entry.conn ?: return@run
        send(conn, SyncMessage.Quiz(message))
    }

    /** Broadcasts [message] to every connected player on the reliable lane; one writer turn. */
    suspend fun broadcastQuiz(message: QuizMessage) = writer.run {
        val msg = SyncMessage.Quiz(message)
        entries.values.forEach { entry ->
            val conn = entry.conn ?: return@forEach
            send(conn, msg)
        }
    }

    /** A [HostedQuiz] port instance for quiz referee attachment (add-quiz-game spec). */
    fun asHostedQuiz(): HostedQuiz = object : HostedQuiz {
        override val hostPeer: Peer get() = host
        override val scope: CoroutineScope get() = this@HostSession.scope
        override suspend fun send(to: PeerId, message: QuizMessage) = this@HostSession.sendQuiz(to, message)
        override suspend fun broadcast(message: QuizMessage) = this@HostSession.broadcastQuiz(message)
    }

    /** Turns Follow me on or off for every connected student (reliable); only the host may. */
    suspend fun setSpotlight(on: Boolean) = writer.run {
        if (_spotlight.value == on) return@run
        _spotlight.value = on
        if (!on) lastViewport = null
        val message = SyncMessage.Control(ControlAction.Spotlight(on))
        entries.values.forEach { entry -> entry.conn?.let { send(it, message) } }
    }

    /** Allows or blocks one student's laser pointer. The host's own is always allowed. */
    suspend fun setCanPoint(peerId: PeerId, canPoint: Boolean) = writer.run {
        if (peerId == host.id || entries[peerId] == null) return@run
        if (canPoint) pointers += peerId else pointers -= peerId
        entries[peerId]?.conn?.let { send(it, SyncMessage.Control(ControlAction.Pointer(canPoint))) }
    }

    /** The host's own live event (stroke in progress, cursor, viewport, laser), relayed with the next tick. */
    suspend fun sendLive(event: LiveEvent) = writer.run {
        if (event is LiveEvent.Viewport) {
            if (!_spotlight.value) return@run
            lastViewport = event
            liveBuffer.removeAll { it.from == host.id && it.event is LiveEvent.Viewport }
        }
        if (event is LiveEvent.Laser) {
            val tagged = TaggedLiveEvent(host.id, event)
            previews.onEvent(tagged, now())
            publishPreviews()
        }
        liveBuffer += TaggedLiveEvent(host.id, event)
        scheduleLiveTick()
    }

    /** Ends the session: every student is told, every link closes, and the server stops. */
    suspend fun end() {
        writer.run {
            ending = true
            boards.flushPending()
            entries.values.mapNotNull { it.conn }.forEach { conn ->
                send(conn, SyncMessage.Control(ControlAction.Ended))
                close(conn, CloseCode.GOING_AWAY)
            }
            peersChanged()
        }
        jobs.forEach { it.cancel() }
        server.stop()
    }

    // ---- assets (asset-transfer spec) ----

    /** Who holds [token] on an open link right now; a closed link's token is worthless. */
    suspend fun assetAccess(token: String): AssetAccess? = writer.run {
        entries.values.firstOrNull { entry -> entry.conn?.let { !it.closed && it.assetToken == token } == true }
            ?.let { AssetAccess(it.peer.id, it.peer.canDraw) }
    }

    /** One upload from [peer] against its per-minute budget. */
    suspend fun tryUpload(peer: PeerId): Boolean = writer.run {
        uploads.getOrPut(peer) { FloodGuard(assetLimits.uploadsPerMinute, now, MINUTE_MILLIS) }.tryAcquire()
    }

    // ---- links ----

    private fun accept(link: SyncLink) {
        val conn = Conn(link)
        conn.pump = scope.launch { pump(conn) }
        scope.launch {
            try {
                link.incoming.collect { message -> writer.run { if (!conn.closed) handle(conn, message) } }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // A bug while handling one link closes only that link (domain_design §9.4).
                log("ConnectionFailed(peer=${conn.peerId?.value}, error=${e::class.simpleName})")
                writer.run { close(conn, CloseCode.INTERNAL, drain = false) }
            }
            writer.run { linkEnded(conn) }
        }
        scope.launch {
            delay(limits.handshakeTimeoutMillis)
            writer.run { if (conn.peerId == null) close(conn, CloseCode.HANDSHAKE_TIMEOUT) }
        }
    }

    /** Sends queued messages, reliable ones first (biased select), then closes the link once its lane closes. */
    private suspend fun pump(conn: Conn) {
        while (true) {
            val message = select<SyncMessage?> {
                conn.reliable.onReceiveCatching { it.getOrNull() }
                conn.lossy.onReceiveCatching { it.getOrNull() }
            } ?: break
            conn.link.send(message)
        }
        conn.link.close(conn.closeCode ?: CloseCode.NORMAL)
    }

    /** Queues a reliable message; a full lane means the peer is lagging, and it is dropped. */
    private fun send(conn: Conn, message: SyncMessage) {
        if (conn.closed) return
        if (!conn.reliable.trySend(message).isSuccess) {
            log("PeerLagging(peer=${conn.peerId?.value})")
            close(conn, CloseCode.LAGGING, drain = false)
        }
    }

    /** Closes [conn]: with [drain], what is queued still goes out first. */
    private fun close(conn: Conn, code: CloseCode, drain: Boolean = true) {
        if (conn.closed) return
        conn.closed = true
        conn.closeCode = code
        if (drain) {
            conn.reliable.close()
        } else {
            // The pump may be stuck sending to this very peer, so close the link around it.
            conn.reliable.cancel()
            conn.lossy.cancel()
            conn.pump?.cancel()
            scope.launch { conn.link.close(code) }
        }
        detach(conn)
    }

    private fun linkEnded(conn: Conn) {
        if (!conn.closed) {
            // The peer went away on its own.
            conn.closed = true
            conn.pump?.cancel()
        }
        detach(conn)
    }

    private fun detach(conn: Conn) {
        val entry = conn.peerId?.let(entries::get) ?: return
        if (entry.conn === conn) {
            entry.conn = null
            previews.forget(entry.peer.id)
            publishPreviews()
            peersChanged()
            hooks?.left(entry.peer.id)
            quizHooks?.left(entry.peer.id)
        }
    }

    private suspend fun liveness() {
        val t = now()
        if (previews.prune(t)) publishPreviews()
        val heartbeat = t - lastHeartbeat >= limits.heartbeatMillis
        if (heartbeat) lastHeartbeat = t
        entries.values.mapNotNull { it.conn }.forEach { conn ->
            when {
                t - conn.lastSeen >= limits.silenceTimeoutMillis -> close(conn, CloseCode.GOING_AWAY, drain = false)
                heartbeat -> send(conn, SyncMessage.Heartbeat)
            }
        }
    }

    // ---- messages ----

    private suspend fun handle(conn: Conn, message: SyncMessage) {
        conn.lastSeen = now()
        val peerId = conn.peerId
        if (peerId == null) {
            // Only hello before admission (domain_design §9.3, origin).
            if (message is SyncMessage.Hello) hello(conn, message)
            return
        }
        if (!conn.flood.tryAcquire()) {
            if (conn.lastRateLimitReply.let { it == null || now() - it >= 1_000 }) {
                conn.lastRateLimitReply = now()
                log("RateLimited(peer=${peerId.value})")
                send(conn, SyncMessage.Error(ErrorCode.RATE_LIMITED, null, null, null))
            }
            return
        }
        val entry = entries.getValue(peerId)
        when (message) {
            is SyncMessage.Op -> change(entry, conn, message.change)
            is SyncMessage.Live -> live(entry, message.event)
            is SyncMessage.Game -> hooks?.received(entry.peer, message.message)
            is SyncMessage.Quiz -> quizHooks?.received(entry.peer, message.message)
            else -> Unit // heartbeats only refresh lastSeen; students send nothing else
        }
    }

    @OptIn(ExperimentalUuidApi::class)
    private suspend fun hello(conn: Conn, hello: SyncMessage.Hello) {
        fun reject(reason: RejectReason) {
            send(conn, SyncMessage.Reject(reason))
            close(conn, CloseCode.NORMAL)
        }
        val address = conn.link.peerAddress
        if (hello.pv != PROTOCOL_VERSION) return reject(RejectReason.VERSION_MISMATCH)
        if (hello.peerId.value.isBlank() || hello.peerId.value.length > limits.maxIdLength || hello.peerId == host.id) {
            send(conn, SyncMessage.Error(ErrorCode.INVALID, null, null, null))
            return close(conn, CloseCode.NORMAL)
        }
        if (hello.peerId in banned) return reject(RejectReason.REMOVED)
        if (pin != null) {
            if (pinGuard.isLockedOut(address)) return reject(RejectReason.BAD_PIN)
            if (hello.pin != pin.value) {
                pinGuard.failed(address)
                return reject(RejectReason.BAD_PIN)
            }
            pinGuard.succeeded(address)
        }
        val connected = entries.values.count { it.conn != null && it.peer.id != hello.peerId }
        if (connected >= limits.capacity) return reject(RejectReason.SESSION_FULL)
        if (ending) return reject(RejectReason.SESSION_ENDED)

        val existing = entries[hello.peerId]
        existing?.conn?.let { close(it, CloseCode.REPLACED) }
        val entry = existing?.also { it.peer = it.peer.copy(name = hello.name) }
            ?: Entry(Peer(hello.peerId, hello.name, SessionRole.Student, _studentsCanDraw.value, PresenceSlots.next(usedSlots())))
        entries[hello.peerId] = entry
        entry.conn = conn
        conn.peerId = hello.peerId

        // Board and Seq are captured in this one writer turn; relays queued after the welcome follow it in order.
        boards.flushPending()
        val board = boards.current()
        val catchUp = hello.lastSeq?.let(boards.log::after)?.let { SyncMessage.CatchUp.Changes(it) }
            ?: SyncMessage.CatchUp.FullBoard(board.items)
        // A fresh key to /asset for this link only (asset-transfer spec).
        conn.assetToken = Uuid.random().toHexString()
        send(conn, SyncMessage.Welcome(SessionRole.Student, entry.peer.canDraw, entry.peer.presenceSlot, wirePeers(), board.title, boards.log.last, catchUp, conn.assetToken!!, kind = kind, spotlight = _spotlight.value))
        // A student admitted while Follow me is on gets the current view at once.
        lastViewport?.takeIf { _spotlight.value }?.let { conn.lossy.trySend(SyncMessage.LiveBatch(listOf(TaggedLiveEvent(host.id, it)))) }
        if (hello.peerId in pointers) send(conn, SyncMessage.Control(ControlAction.Pointer(true)))
        peersChanged()
        hooks?.admitted(entry.peer)
        quizHooks?.admitted(entry.peer)
    }

    private suspend fun change(entry: Entry, conn: Conn, change: BoardChange) {
        val board = boards.current()
        when (val verdict = rules.check(entry.peer, change, board, boards.log::seqOf) { entry.highestApplied }) {
            ChangeVerdict.Accept -> apply(entry, conn, change)
            is ChangeVerdict.Duplicate -> send(conn, SyncMessage.Ack(change.id, verdict.seq))
            is ChangeVerdict.Refuse -> refuse(conn, change, verdict.code, board)
        }
    }

    /** Replays [change] through the same use case a local edit uses; [relay] sends the ack (design D4). */
    private suspend fun apply(entry: Entry, conn: Conn, change: BoardChange) {
        val context = EditContext(boards.boardId, canEdit = true) // permission passed HostRules step 2
        val result: Result<Any?> = withContext(ChangeOrigin(change.id)) {
            when (change) {
                is BoardChange.Add -> if (change.index == null) {
                    useCases.add(context) { change.item }
                } else {
                    useCases.applyEdit.undo(context, BoardEdit.Removed(change.item, change.index))
                }
                is BoardChange.Update -> useCases.update(context, change.item)
                is BoardChange.Remove -> useCases.delete(context, change.itemId)
                is BoardChange.Reorder -> useCases.reorder(context, change.itemId, change.toFront)
                is BoardChange.Clear -> Result.success(boards.clear())
            }
        }
        val failure = result.exceptionOrNull()
        when {
            failure != null -> refuse(conn, change, codeFor(failure), boards.current())
            boards.log.seqOf(change.id) == null -> refuse(conn, change, ErrorCode.NOT_APPLICABLE, boards.current())
            else -> entry.highestApplied = maxOf(entry.highestApplied, change.id.n)
        }
    }

    private fun refuse(conn: Conn, change: BoardChange, code: ErrorCode, board: BoardContent) {
        log("ChangeRefused(code=$code, peer=${change.id.peer.value})")
        val itemId = change.itemId
        val current = itemId?.let { id -> board.items.firstOrNull { it.id == id } }
        send(conn, SyncMessage.Error(code, change.id, itemId, current))
    }

    /** Called by [HostBoardRepository] inside the writer turn that logged [op]. */
    private fun relay(op: SyncMessage.Op, origin: ChangeId?) {
        val change = op.change
        if (change is BoardChange.Add && change.item is FreehandStroke && change.id.peer != host.id) {
            // The committed stroke replaces its live preview (live-relay spec).
            previews.onCommitted(change.id.peer)
            publishPreviews()
        }
        entries.values.forEach { entry ->
            val conn = entry.conn ?: return@forEach
            send(conn, if (origin != null && entry.peer.id == origin.peer) SyncMessage.Ack(origin, op.seq) else op)
        }
    }

    private fun live(entry: Entry, event: LiveEvent) {
        if (event is LiveEvent.StrokeProgress && !entry.peer.canDraw) return
        // Only the host moves everyone's view; a student's laser needs permission (spotlight spec).
        if (event is LiveEvent.Viewport) return
        if (event is LiveEvent.Laser && entry.peer.id !in pointers) return
        val tagged = TaggedLiveEvent(entry.peer.id, event)
        liveBuffer += tagged
        _live.tryEmit(tagged)
        previews.onEvent(tagged, now())
        publishPreviews()
        scheduleLiveTick()
    }

    private fun publishPreviews() {
        _liveStrokes.value = previews.strokes
        _cursors.value = previews.cursors
        _lasers.value = previews.lasers
    }

    private fun scheduleLiveTick() {
        if (liveTick?.isActive == true) return
        liveTick = scope.launch {
            delay(limits.liveTickMillis)
            writer.run {
                liveTick = null
                if (liveBuffer.isEmpty()) return@run
                val batch = SyncMessage.LiveBatch(liveBuffer.toList())
                liveBuffer.clear()
                entries.values.forEach { entry -> entry.conn?.takeUnless { it.closed }?.lossy?.trySend(batch) }
            }
        }
    }

    // ---- peers ----

    private fun usedSlots(): Set<Int> = entries.values.map { it.peer.presenceSlot }.toSet() + host.presenceSlot

    private fun connectedPeers(): List<Peer> = listOf(host) + entries.values.filter { it.conn != null }.map { it.peer }

    private fun wirePeers(): List<Peer> = connectedPeers().map { it.copy(isLocal = false) }

    private fun peersChanged() {
        _peers.value = connectedPeers()
        val presence = SyncMessage.Presence(wirePeers())
        entries.values.forEach { entry -> entry.conn?.let { send(it, presence) } }
    }

    private fun codeFor(error: Throwable): ErrorCode = when (error) {
        is BoardError.ReadOnly -> ErrorCode.LOCKED
        is BoardError.TooLarge -> ErrorCode.TOO_LARGE
        is BoardError.MissingAsset -> ErrorCode.NOT_APPLICABLE
        else -> ErrorCode.INVALID
    }

    private companion object {
        /** How often silence is checked; heartbeats go out every `heartbeatMillis`. */
        const val LIVENESS_TICK_MILLIS = 1_000L
        const val MINUTE_MILLIS = 60_000L
    }
}
