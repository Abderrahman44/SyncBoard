package org.abdat.syncboard.session.data

import kotlin.random.Random
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import org.abdat.syncboard.board.application.AddItemUseCase
import org.abdat.syncboard.board.application.EditContext
import org.abdat.syncboard.board.data.InMemoryBoardRepository
import org.abdat.syncboard.board.domain.BoardContent
import org.abdat.syncboard.board.domain.BoardTitle
import org.abdat.syncboard.board.domain.CanvasItem
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.HostAddress
import org.abdat.syncboard.kernel.ItemId
import org.abdat.syncboard.session.application.DeviceRepository
import org.abdat.syncboard.session.application.OutboxStore
import org.abdat.syncboard.session.application.SettingsStore
import org.abdat.syncboard.session.data.wire.FramedSyncClientTransport
import org.abdat.syncboard.session.data.wire.FramedSyncHostTransport
import org.abdat.syncboard.session.domain.DisplayName
import org.abdat.syncboard.session.domain.LocalDevice
import org.abdat.syncboard.session.domain.SessionError
import org.abdat.syncboard.session.domain.SessionLimits
import org.abdat.syncboard.session.domain.SessionName

/**
 * Several devices, each with its own `LanSessionRepository`, router and local store, on one
 * [InMemoryFrameNetwork] through the real codec (task 5.6). `/health` is answered from a registry
 * filled by the hosts themselves; [notSyncBoard] addresses answer like a foreign web server.
 */
class LanTestbed(private val test: TestScope, val limits: SessionLimits = SessionLimits()) {
    val now: () -> Long = { test.testScheduler.currentTime }
    val net = InMemoryFrameNetwork(test.backgroundScope, Random(11), now)
    private val healths = HashMap<HostAddress, HealthInfo>()
    val notSyncBoard = HashSet<HostAddress>()

    /** Reported protocol version per address, to fake an older or newer host. */
    val versions = HashMap<HostAddress, Int>()

    private val probe = HostProbe { address, _ ->
        val health = healths[address]
        when {
            address in notSyncBoard -> Result.failure(SessionError.NotSyncBoard(address))
            health == null -> Result.failure(SessionError.HostUnreachable(address))
            else -> Result.success(HostHealth(versions[address] ?: 1, health.sessionId, health.sessionName, health.participants()))
        }
    }

    inner class Device(
        val label: String,
        val ip: String,
        val settings: SettingsStore = InMemorySettingsStore(DisplayName.parse("Device $label").getOrThrow()),
        val outbox: OutboxStore = InMemoryOutboxStore(),
    ) {
        val address = HostAddress(ip, 8080)
        val local = InMemoryBoardRepository(now, seed = false)
        val router = SessionBoardRouter(local)
        private val devices = object : DeviceRepository {
            override fun localDevice() = LocalDevice(settings.displayName.value!!, address, null, listOf(HostAddress("172.17.0.1", 8080)))
        }
        val sessions = LanSessionRepository(
            devices = devices,
            settings = settings,
            local = local,
            outbox = outbox,
            hostTransport = { health ->
                healths[address] = health
                FramedSyncHostTransport(net.hostTransport(address), address.port)
            },
            clientTransport = FramedSyncClientTransport(net.clientTransport(label), limits),
            probe = probe,
            router = router,
            scope = test.backgroundScope,
            now = now,
            limits = limits,
            dispatcher = StandardTestDispatcher(test.testScheduler),
            random = Random(label.hashCode()),
        )
        private val addItem = AddItemUseCase(router)

        suspend fun newBoard(): BoardId = router.createBoard(BoardTitle.UNTITLED)

        suspend fun host(board: BoardId? = null) =
            sessions.host(SessionName.parse("Algebra").getOrThrow(), studentsCanDraw = true, boardId = board ?: newBoard())

        suspend fun board(id: BoardId): BoardContent = router.observeBoard(id).first()

        /** Adds an item through the same use case the board screen uses. */
        suspend fun add(board: BoardId, item: (ItemId) -> CanvasItem): CanvasItem? =
            addItem(EditContext(board, canEdit = true), item).getOrNull()?.item
    }

    fun device(label: String, ip: String, settings: SettingsStore? = null, outbox: OutboxStore? = null) =
        Device(label, ip, settings ?: InMemorySettingsStore(DisplayName.parse("Device $label").getOrThrow()), outbox ?: InMemoryOutboxStore())

    fun advance(millis: Long) {
        test.advanceTimeBy(millis)
        test.runCurrent()
    }
}
