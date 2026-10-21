package org.abdat.syncboard.session.data

import kotlin.random.Random
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import org.abdat.syncboard.board.application.AddItemUseCase
import org.abdat.syncboard.board.application.EditContext
import org.abdat.syncboard.board.data.InMemoryAssetStore
import org.abdat.syncboard.board.data.InMemoryBoardRepository
import org.abdat.syncboard.board.domain.Asset
import org.abdat.syncboard.board.domain.BoardContent
import org.abdat.syncboard.board.domain.BoardTitle
import org.abdat.syncboard.board.domain.CanvasItem
import org.abdat.syncboard.discovery.data.FakeMdnsPlatform
import org.abdat.syncboard.discovery.data.MdnsSessionAdvertiser
import org.abdat.syncboard.kernel.AssetId
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.HostAddress
import org.abdat.syncboard.kernel.ItemId
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.kernel.SessionId
import org.abdat.syncboard.session.application.AssetClient
import org.abdat.syncboard.session.application.DeviceRepository
import org.abdat.syncboard.session.application.DownloadResult
import org.abdat.syncboard.session.application.HostGameHooks
import org.abdat.syncboard.session.application.HostedGame
import org.abdat.syncboard.session.application.OutboxStore
import org.abdat.syncboard.session.application.SessionDirectory
import org.abdat.syncboard.session.application.SettingsStore
import org.abdat.syncboard.session.application.UploadResult
import org.abdat.syncboard.session.data.wire.FramedSyncClientTransport
import org.abdat.syncboard.session.data.wire.FramedSyncHostTransport
import org.abdat.syncboard.session.domain.DisplayName
import org.abdat.syncboard.session.domain.GameMessage
import org.abdat.syncboard.session.domain.LocalDevice
import org.abdat.syncboard.session.domain.PROTOCOL_VERSION
import org.abdat.syncboard.session.domain.Peer
import org.abdat.syncboard.session.domain.SessionError
import org.abdat.syncboard.session.domain.SessionLimits
import org.abdat.syncboard.session.domain.SessionName
import org.abdat.syncboard.session.domain.SessionPin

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

    /** Each host's `/asset` routes, reached by [AssetHttp] as if over HTTP. */
    private val assetRoutes = HashMap<HostAddress, AssetRoutes>()

    /** Devices whose asset requests get no answer, like a dropped Wi-Fi. */
    val assetOffline = HashSet<String>()

    /** Every upload and download, in order, as "put|get label asset". */
    val assetLog = mutableListOf<String>()

    /** `/asset` over no network: the host's real [AssetRoutes], unless the device is [assetOffline]. */
    inner class AssetHttp(private val label: String) : AssetClient {
        override suspend fun upload(address: HostAddress, token: String, asset: Asset): UploadResult {
            val routes = assetRoutes[address]
            if (label in assetOffline || routes == null) return UploadResult.Unreachable
            assetLog += "put $label ${asset.id.value.take(8)}"
            val reply = routes.put(asset.id.value, token, asset.size) { max -> asset.bytes.copyOf(minOf(max, asset.bytes.size)) }
            return if (reply.status == 204) UploadResult.Stored else UploadResult.Refused(reply.status)
        }

        override suspend fun download(address: HostAddress, token: String, id: AssetId): DownloadResult {
            val routes = assetRoutes[address]
            if (label in assetOffline || routes == null) return DownloadResult.Failed
            assetLog += "get $label ${id.value.take(8)}"
            val reply = routes.get(id.value, token)
            return reply.bytes?.takeIf { reply.status == 200 }?.let { DownloadResult.Fetched(it) } ?: DownloadResult.Failed
        }
    }

    /** Reported protocol version per address, to fake an older or newer host. */
    val versions = HashMap<HostAddress, Int>()

    /** What "discovery" knows, shared by every device: the addresses of each session, best first. */
    val directory = HashMap<SessionId, List<HostAddress>>()

    private val probe = HostProbe { address, _ ->
        val health = healths[address]
        when {
            address in notSyncBoard -> Result.failure(SessionError.NotSyncBoard(address))
            health == null -> Result.failure(SessionError.HostUnreachable(address))
            else -> Result.success(HostHealth(versions[address] ?: PROTOCOL_VERSION, health.sessionId, health.sessionName, health.participants(), health.pinRequired))
        }
    }

    inner class Device(
        val label: String,
        val ip: String,
        val settings: SettingsStore = InMemorySettingsStore(DisplayName.parse("Device $label").getOrThrow()),
        val outbox: OutboxStore = InMemoryOutboxStore(),
    ) {
        var address = HostAddress(ip, 8080)
        val mdns = FakeMdnsPlatform()
        val keepAlive = RecordingKeepAlive()
        val local = InMemoryBoardRepository(now, seed = false)
        val router = SessionBoardRouter(local)
        val assets = InMemoryAssetStore()
        private val devices = object : DeviceRepository {
            override fun localDevice() = LocalDevice(settings.displayName.value!!, address, null, listOf(HostAddress("172.17.0.1", 8080)))
        }
        val sessions = LanSessionRepository(
            devices = devices,
            settings = settings,
            local = local,
            outbox = outbox,
            hostTransport = { health ->
                val bound = address
                healths[bound] = health
                health.assets?.let { assetRoutes[bound] = AssetRoutes(it) }
                FramedSyncHostTransport(net.hostTransport(bound), bound.port)
            },
            clientTransport = FramedSyncClientTransport(net.clientTransport(label), limits),
            probe = probe,
            router = router,
            scope = test.backgroundScope,
            now = now,
            limits = limits,
            dispatcher = StandardTestDispatcher(test.testScheduler),
            random = Random(label.hashCode()),
            advertiser = MdnsSessionAdvertiser(mdns),
            directory = SessionDirectory { directory[it].orEmpty() },
            keepAlive = keepAlive,
            assets = assets,
            assetClient = AssetHttp(label),
        )
        private val addItem = AddItemUseCase(router, assets = assets)

        suspend fun newBoard(): BoardId = router.createBoard(BoardTitle.UNTITLED)

        suspend fun host(board: BoardId? = null, pin: String? = null) = sessions.host(
            SessionName.parse("Algebra").getOrThrow(), studentsCanDraw = true, boardId = board ?: newBoard(),
            pin = pin?.let { SessionPin.parse(it).getOrThrow() },
        )

        suspend fun hostGame(pin: String? = null, attach: (HostedGame) -> HostGameHooks = { object : HostGameHooks {
            override fun admitted(peer: Peer) {}
            override fun left(peerId: PeerId) {}
            override fun removed(peerId: PeerId) {}
            override fun received(from: Peer, message: GameMessage) {}
        } }) = sessions.hostGame(
            SessionName.parse("Game").getOrThrow(),
            pin = pin?.let { SessionPin.parse(it).getOrThrow() },
            attach = attach,
        )

        suspend fun board(id: BoardId): BoardContent = router.observeBoard(id).first()

        /** Adds an item through the same use case the board screen uses. */
        suspend fun add(board: BoardId, item: (ItemId) -> CanvasItem): CanvasItem? =
            addItem(EditContext(board, canEdit = true), item).getOrNull()?.item
    }

    fun device(label: String, ip: String, settings: SettingsStore? = null, outbox: OutboxStore? = null) =
        Device(label, ip, settings ?: InMemorySettingsStore(DisplayName.parse("Device $label").getOrThrow()), outbox ?: InMemoryOutboxStore())

    /** [host] gets a new address, as after a new DHCP lease; its open links drop. */
    fun moveHost(host: Device, to: HostAddress) {
        val from = host.address
        healths.remove(from)?.let { healths[to] = it }
        net.moveServer(from, to)
        host.address = to
    }

    fun advance(millis: Long) {
        test.advanceTimeBy(millis)
        test.runCurrent()
    }
}
