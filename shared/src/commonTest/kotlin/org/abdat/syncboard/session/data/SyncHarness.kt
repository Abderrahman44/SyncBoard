package org.abdat.syncboard.session.data

import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.fail
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import org.abdat.syncboard.board.application.AddItemUseCase
import org.abdat.syncboard.board.application.ApplyEditUseCase
import org.abdat.syncboard.board.application.BoardRepository
import org.abdat.syncboard.board.application.DeleteItemUseCase
import org.abdat.syncboard.board.application.EditContext
import org.abdat.syncboard.board.application.ReorderItemUseCase
import org.abdat.syncboard.board.application.UpdateItemUseCase
import org.abdat.syncboard.board.data.InMemoryBoardRepository
import org.abdat.syncboard.board.domain.BoardContent
import org.abdat.syncboard.board.domain.BoardEdit
import org.abdat.syncboard.board.domain.CanvasItem
import org.abdat.syncboard.board.domain.EditHistory
import org.abdat.syncboard.board.domain.TestItems
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.HostAddress
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.session.application.OutboxStore
import org.abdat.syncboard.session.application.HostGameHooks
import org.abdat.syncboard.session.application.HostQuizHooks
import org.abdat.syncboard.session.application.SyncClientTransport
import org.abdat.syncboard.session.application.SyncHostTransport
import org.abdat.syncboard.session.data.wire.FramedSyncClientTransport
import org.abdat.syncboard.session.data.wire.FramedSyncHostTransport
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
 * One host and N students on an [InMemorySyncNetwork], or with [framed] on an [InMemoryFrameNetwork]
 * through the real codec, each with real board use cases and its own
 * [EditHistory], all on the test's virtual time (task 6.1). Every random choice comes from [seed].
 */
class SyncHarness(
    private val test: TestScope,
    val seed: Int,
    val limits: SessionLimits = SessionLimits(),
    private val pin: String? = null,
    private val studentsCanDraw: Boolean = true,
    hostRepository: BoardRepository? = null,
    /** Connect the sessions through the real codec, gate and mapper over a frame network (task 4.2). */
    val framed: Boolean = false,
    val kind: SessionKind = SessionKind.Board,
    var hooks: HostGameHooks? = null,
    var quizHooks: HostQuizHooks? = null,
) {
    val random = Random(seed)
    val now: () -> Long = { test.testScheduler.currentTime }
    private val syncNet = InMemorySyncNetwork(test.backgroundScope, Random(seed * 7919 + 1), now)
    private val frameNet = InMemoryFrameNetwork(test.backgroundScope, Random(seed * 7919 + 1), now)
    val net: InMemoryNetwork<*> = if (framed) frameNet else syncNet
    val address = HostAddress("10.0.0.1", 8765)
    val boardId = BoardId("live")
    val hostPeer = Peer(PeerId("host"), name("Host"), SessionRole.Host, canDraw = true, presenceSlot = 0, isLocal = true)

    private val hostLocal: BoardRepository = hostRepository ?: InMemoryBoardRepository(now, seed = false)
    private val hostWriter = SessionWriter(StandardTestDispatcher(test.testScheduler))
    val hostBoards = HostBoardRepository(hostLocal, boardId, hostPeer.id, ChangeLog(limits), hostWriter, test.backgroundScope, limits)
    lateinit var host: HostSession
        private set

    /** What a test does to a device: its board, its use cases and its own undo history. */
    inner class Device(val label: String, val peerId: PeerId, val boards: BoardRepository, val session: StudentSession?) {
        val history = EditHistory()
        private val add = AddItemUseCase(boards)
        private val update = UpdateItemUseCase(boards)
        private val delete = DeleteItemUseCase(boards)
        private val reorder = ReorderItemUseCase(boards)
        private val applyEdit = ApplyEditUseCase(boards)

        val canEdit: Boolean
            get() = session == null || (session.readOnlyReason.value == null && session.peers.value.firstOrNull { it.id == peerId }?.canDraw == true)

        private val context get() = EditContext(boardId, canEdit)

        suspend fun board(): BoardContent = boards.observeBoard(boardId).first()
        suspend fun items(): List<CanvasItem> = board().items

        suspend fun add(item: (org.abdat.syncboard.kernel.ItemId) -> CanvasItem): CanvasItem? =
            add(context, item).getOrNull()?.also { history.record(it) }?.item

        suspend fun update(before: CanvasItem, after: CanvasItem): Boolean =
            update(context, after).isSuccess.also { if (it) history.record(BoardEdit.Changed(before, after)) }

        /** A drag: an update on every 120 Hz frame, recorded as one step, like the board screen. */
        suspend fun drag(item: CanvasItem, frames: Int, dx: Float) {
            var last = item
            repeat(frames) { f ->
                last = item.translate(dx * (f + 1) / frames, 0f)
                if (update(context, last).isFailure) return
                test.advanceTimeBy(8)
            }
            history.record(BoardEdit.Changed(item, last))
        }

        suspend fun remove(item: CanvasItem): Boolean =
            delete(context, item.id).getOrNull()?.also { history.record(it) } != null

        suspend fun reorder(item: CanvasItem, toFront: Boolean) = reorder(context, item.id, toFront)

        suspend fun undo() = history.undo()?.let { applyEdit.undo(context, it) }
        suspend fun redo() = history.redo()?.let { applyEdit.redo(context, it) }

        suspend fun pending(): Int = (boards as? SessionBoardRepository)?.pendingCount() ?: 0
    }

    fun hostTransport(): SyncHostTransport =
        if (framed) FramedSyncHostTransport(frameNet.hostTransport(address), address.port) else syncNet.hostTransport(address)

    fun clientTransport(label: String): SyncClientTransport =
        if (framed) FramedSyncClientTransport(frameNet.clientTransport(label), limits) else syncNet.clientTransport(label)

    val hostDevice = Device("host", hostPeer.id, hostBoards, null)
    val students = mutableListOf<Device>()
    val stores = HashMap<String, OutboxStore>()
    val events = mutableListOf<String>()

    suspend fun startHost() {
        val server = hostTransport().start(limits)
        host = HostSession(
            server, hostBoards, hostPeer, studentsCanDraw, pin?.let { SessionPin.parse(it).getOrThrow() },
            hostWriter, test.backgroundScope, now, limits, log = ::note,
            kind = kind, hooks = hooks, quizHooks = quizHooks,
        )
        host.start()
    }

    /** Adds and starts a student. A [label] seen before reuses its outbox store, like a restarted app. */
    fun addStudent(label: String = "s${students.size + 1}", pin: String? = this.pin): Device {
        val peerId = PeerId(label)
        val store = stores.getOrPut(label) { InMemoryOutboxStore() }
        val writer = SessionWriter(StandardTestDispatcher(test.testScheduler))
        val repo = SessionBoardRepository(InMemoryBoardRepository(now, seed = false), boardId, peerId, store, writer, limits)
        val session = StudentSession(
            clientTransport(label), address, peerId, name("Student $label"), pin, repo,
            ReconnectPolicy(Random(seed * 31 + label.hashCode()), limits), test.backgroundScope, now, limits,
        )
        session.start()
        return Device(label, peerId, repo, session).also { students.removeAll { s -> s.label == label }; students += it }
    }

    /** A hand-driven link, for messages a real student never sends. Collect [received] by calling [listen]. */
    inner class RawPeer(val label: String) {
        lateinit var link: org.abdat.syncboard.session.application.SyncLink
        val received = mutableListOf<org.abdat.syncboard.session.domain.SyncMessage>()

        suspend fun connect(listen: Boolean = true): RawPeer {
            link = clientTransport(label).connect(address, 5_000).getOrThrow()
            if (listen) test.backgroundScope.launch { link.incoming.collect { received += it } }
            advance(50)
            return this
        }

        suspend fun hello(lastSeq: org.abdat.syncboard.session.domain.Seq? = null, pv: Int = org.abdat.syncboard.session.domain.PROTOCOL_VERSION, pin: String? = null): RawPeer {
            link.send(org.abdat.syncboard.session.domain.SyncMessage.Hello(pv, PeerId(label), name("Raw $label"), pin, lastSeq))
            advance(100)
            return this
        }

        suspend fun send(message: org.abdat.syncboard.session.domain.SyncMessage) {
            link.send(message)
            advance(100)
        }

        inline fun <reified T : org.abdat.syncboard.session.domain.SyncMessage> last(): T? = received.filterIsInstance<T>().lastOrNull()
    }

    fun student(label: String): Device = students.first { it.label == label }

    fun advance(millis: Long) {
        test.advanceTimeBy(millis)
        test.runCurrent()
    }

    /**
     * Heals the network, then lets virtual time run until every student is live with an empty
     * outbox and nothing is in flight. Fails with the seed and the event log after [maxMillis].
     */
    suspend fun awaitQuiescence(maxMillis: Long = 180_000) {
        net.heal()
        net.latencyMillis = 1L..20L
        val deadline = now() + maxMillis
        while (now() < deadline) {
            advance(250)
            if (settled()) {
                advance(1_000) // let the last relays and acks land
                if (settled()) return
            }
        }
        fail("No quiescence for seed $seed. Statuses: ${students.map { it.label to it.session?.status?.value }}\n" + events.takeLast(60).joinToString("\n"))
    }

    private suspend fun settled(): Boolean {
        hostBoards.flushPending()
        if (!net.isIdle) return false
        val hostBoard = hostDevice.board()
        return students.all { s ->
            s.session?.status?.value is ConnectionStatus.Live && s.pending() == 0 && s.board() == hostBoard
        }
    }

    /** Every student's board equals the host's, and every outbox is empty. */
    suspend fun assertConverged() {
        val expected = hostDevice.board()
        students.forEach { s ->
            assertEquals(expected, s.board(), "seed $seed: ${s.label} differs from the host\n" + events.takeLast(60).joinToString("\n"))
            assertEquals(0, s.pending(), "seed $seed: ${s.label} still has pending changes")
        }
    }

    fun note(event: String) {
        events += "t=${now()} $event"
    }

    /** One random action by a random device (task 6.7). Logs ids and kinds only, never content. */
    suspend fun randomAction() {
        val device = (students + hostDevice).random(random)
        val items = device.items()
        val target = items.randomOrNull(random)
        when (random.nextInt(100)) {
            in 0..24 -> device.add { TestItems.random(random, it) }?.let { note("${device.label} add ${it.id.value.take(8)}") }
            in 25..44 -> target?.let { device.update(it, TestItems.mutate(random, it)); note("${device.label} update ${it.id.value.take(8)}") }
            in 45..49 -> target?.let { device.drag(it, random.nextInt(5, 40), random.nextInt(-80, 80).toFloat()); note("${device.label} drag ${it.id.value.take(8)}") }
            in 50..59 -> target?.let { device.remove(it); note("${device.label} remove ${it.id.value.take(8)}") }
            in 60..64 -> target?.let { device.reorder(it, random.nextBoolean()); note("${device.label} reorder ${it.id.value.take(8)}") }
            in 65..74 -> { device.undo(); note("${device.label} undo") }
            in 75..79 -> { device.redo(); note("${device.label} redo") }
            in 80..84 -> students.randomOrNull(random)?.let { s ->
                val allow = random.nextInt(3) != 0
                host.setCanDraw(s.peerId, allow); note("host canDraw ${s.label}=$allow")
            }
            in 85..88 -> students.randomOrNull(random)?.let { net.disconnect(it.label); note("disconnect ${it.label}") }
            in 89..90 -> students.randomOrNull(random)?.let { s ->
                net.partition(s.label); note("partition ${s.label}")
                advance(random.nextLong(1_000, 20_000))
                net.heal(); note("heal")
            }
            in 91..93 -> {
                net.latencyMillis = 50L..500L; note("jitter spike")
                advance(random.nextLong(500, 3_000))
                net.latencyMillis = 1L..20L
            }
            in 94..95 -> if (device === hostDevice && random.nextInt(4) == 0) {
                hostBoards.clear()?.let { device.history.record(it) }; note("host clear")
            }
            else -> Unit
        }
        advance(random.nextLong(0, 60))
    }

    companion object {
        fun name(raw: String): DisplayName = DisplayName.parse(raw).getOrThrow()
    }
}
