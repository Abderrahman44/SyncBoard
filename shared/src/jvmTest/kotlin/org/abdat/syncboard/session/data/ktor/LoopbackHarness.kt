package org.abdat.syncboard.session.data.ktor

import kotlin.random.Random
import kotlin.test.fail
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import org.abdat.syncboard.board.application.AddItemUseCase
import org.abdat.syncboard.board.application.BoardRepository
import org.abdat.syncboard.board.application.DeleteItemUseCase
import org.abdat.syncboard.board.application.EditContext
import org.abdat.syncboard.board.application.UpdateItemUseCase
import org.abdat.syncboard.board.data.InMemoryBoardRepository
import org.abdat.syncboard.board.domain.BoardContent
import org.abdat.syncboard.board.domain.CanvasItem
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.HostAddress
import org.abdat.syncboard.kernel.ItemId
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.session.application.ClientTransport
import org.abdat.syncboard.session.application.Connection
import org.abdat.syncboard.session.data.HealthInfo
import org.abdat.syncboard.session.data.HostBoardRepository
import org.abdat.syncboard.session.data.HostSession
import org.abdat.syncboard.session.data.InMemoryOutboxStore
import org.abdat.syncboard.session.data.SessionBoardRepository
import org.abdat.syncboard.session.data.SessionWriter
import org.abdat.syncboard.session.data.StudentSession
import org.abdat.syncboard.session.data.wire.FramedSyncClientTransport
import org.abdat.syncboard.session.data.wire.FramedSyncHostTransport
import org.abdat.syncboard.session.application.HostGameHooks
import org.abdat.syncboard.session.domain.ChangeLog
import org.abdat.syncboard.session.domain.ConnectionStatus
import org.abdat.syncboard.session.domain.DisplayName
import org.abdat.syncboard.session.domain.Peer
import org.abdat.syncboard.session.domain.ReconnectPolicy
import org.abdat.syncboard.session.domain.SessionKind
import org.abdat.syncboard.session.domain.SessionLimits
import org.abdat.syncboard.session.domain.SessionPin
import org.abdat.syncboard.session.domain.SessionRole

/**
 * A real Ktor host on the loopback interface and real `StudentSession`s over [KtorClientTransport]
 * (task 6.1). Real sockets, real dispatchers, real time: tests wait with [awaitUntil] for a
 * condition and never assert on timing.
 */
class LoopbackHarness(
    private val preferredPort: Int = 0,
    val limits: SessionLimits = SessionLimits(),
    /** The session PIN; students added with [addStudent] give it. */
    val pin: String? = null,
    val studentsCanDraw: Boolean = true,
    val kind: SessionKind = SessionKind.Board,
    var hooks: HostGameHooks? = null,
) {
    val now: () -> Long = { System.currentTimeMillis() }
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val boardId = BoardId("live")
    val hostPeer = Peer(PeerId("host"), name("Host"), SessionRole.Host, canDraw = true, presenceSlot = 0, isLocal = true)

    private val hostWriter = SessionWriter(Dispatchers.Default)
    val hostBoards = HostBoardRepository(InMemoryBoardRepository(now, seed = false), boardId, hostPeer.id, ChangeLog(limits), hostWriter, scope, limits)
    lateinit var host: HostSession
        private set
    var port: Int = 0
        private set
    val address: HostAddress get() = HostAddress("127.0.0.1", port)

    val health = object : HealthInfo {
        override val sessionId = "sid-1"
        override val sessionName = "Algebra"
        override fun participants(): Int = if (::host.isInitialized) host.peers.value.size else 1
        override val pinRequired = pin != null
    }

    /** One device: its board and its use cases. */
    inner class Device(val label: String, val boards: BoardRepository, val session: StudentSession?) {
        val peerId: PeerId get() = PeerId(label)
        private val context get() = EditContext(boardId, canEdit = true)
        private val addItem = AddItemUseCase(boards)
        private val updateItem = UpdateItemUseCase(boards)
        private val deleteItem = DeleteItemUseCase(boards)

        suspend fun board(): BoardContent = boards.observeBoard(boardId).first()
        suspend fun add(build: (ItemId) -> CanvasItem): CanvasItem? = addItem(context, build).getOrNull()?.item
        suspend fun update(item: CanvasItem) = updateItem(context, item)
        suspend fun remove(item: CanvasItem) = deleteItem(context, item.id)
        suspend fun pending(): Int = (boards as? SessionBoardRepository)?.pendingCount() ?: 0
    }

    val hostDevice = Device("host", hostBoards, null)
    val students = mutableListOf<Device>()
    private val clients = mutableListOf<KtorClientTransport>()

    /** The last connection each student opened, so a test can drop it. */
    val lastConnection = java.util.concurrent.ConcurrentHashMap<String, KtorConnection>()

    suspend fun startHost() {
        val ktor = KtorHostTransport(health, host = "127.0.0.1", onEngineError = { engineErrors += it })
        val server = FramedSyncHostTransport(ktor, preferredPort, decodeContext = Dispatchers.Default)
            .start(limits)
        port = server.port
        host = HostSession(
            server, hostBoards, hostPeer, studentsCanDraw = studentsCanDraw, pin = pin?.let { SessionPin.parse(it).getOrThrow() }, writer = hostWriter, scope = scope, now = now, limits = limits,
            log = { events += "t=${now()} $it" }, kind = kind, hooks = hooks,
        )
        host.start()
    }

    fun addStudent(label: String = "s${students.size + 1}"): Device {
        val peerId = PeerId(label)
        val ktor = KtorClientTransport(limits).also { clients += it }
        val recording = object : ClientTransport {
            override suspend fun connect(address: HostAddress, timeoutMillis: Long): Result<Connection> =
                ktor.connect(address, timeoutMillis).onSuccess { lastConnection[label] = it as KtorConnection }
        }
        val repo = SessionBoardRepository(
            InMemoryBoardRepository(now, seed = false), boardId, peerId, InMemoryOutboxStore(), SessionWriter(Dispatchers.Default), limits,
        )
        val session = StudentSession(
            FramedSyncClientTransport(recording, limits, decodeContext = Dispatchers.Default),
            address, peerId, name("Student $label"), pin, repo, ReconnectPolicy(Random(label.hashCode()), limits), scope, now, limits,
        )
        session.start()
        return Device(label, repo, session).also { students += it }
    }

    /** Polls [condition] until it holds; fails with [message] after [timeoutMillis]. */
    suspend fun awaitUntil(message: String, timeoutMillis: Long = 30_000, condition: suspend () -> Boolean) {
        val deadline = now() + timeoutMillis
        while (now() < deadline) {
            if (condition()) return
            delay(50)
        }
        fail("Timed out after $timeoutMillis ms: $message\n${describe()}")
    }

    /** Statuses, outbox sizes and board sizes, plus the host's last log lines: ids and codes only. */
    suspend fun describe(): String {
        val hostItems = hostDevice.board().items
        val lines = mutableListOf<String>()
        for (s in students) {
            val items = s.board().items
            lines += "${s.label}: ${s.session?.status?.value} pending=${s.pending()} items=${items.size} sameAsHost=${items == hostItems}"
        }
        lines += "host: items=${hostItems.size} seq=${hostBoards.log.last.value}"
        return (lines + events.toList().takeLast(30)).joinToString("\n")
    }

    val events = java.util.concurrent.ConcurrentLinkedQueue<String>()

    /** Errors the Ktor engine reported to the transport instead of the platform's crash handler. */
    val engineErrors = java.util.concurrent.ConcurrentLinkedQueue<Throwable>()

    /** Every student is live with an empty outbox and the host's board. */
    suspend fun converged(): Boolean {
        hostBoards.flushPending()
        val expected = hostDevice.board()
        return students.all { s ->
            s.session?.status?.value is ConnectionStatus.Live && s.pending() == 0 && s.board() == expected
        }
    }

    suspend fun close() {
        runCatching { if (::host.isInitialized) host.end() }
        students.forEach { runCatching { it.session?.leave() } }
        clients.forEach { it.close() }
        scope.cancel()
    }

    companion object {
        fun name(raw: String): DisplayName = DisplayName.parse(raw).getOrThrow()
    }
}
