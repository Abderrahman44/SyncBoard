package org.abdat.syncboard.session.data.ktor

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.http.HttpStatusCode
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.abdat.syncboard.board.application.AddItemUseCase
import org.abdat.syncboard.board.application.EditContext
import org.abdat.syncboard.board.application.UpdateItemUseCase
import org.abdat.syncboard.board.data.InMemoryAssetStore
import org.abdat.syncboard.board.data.InMemoryBoardRepository
import org.abdat.syncboard.board.domain.BoardTitle
import org.abdat.syncboard.board.domain.CanvasItem
import org.abdat.syncboard.board.domain.ImageItem
import org.abdat.syncboard.board.domain.MediaType
import org.abdat.syncboard.board.domain.TestItems
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.Bounds
import org.abdat.syncboard.kernel.HostAddress
import org.abdat.syncboard.kernel.ItemId
import org.abdat.syncboard.session.application.ASSET_TOKEN_HEADER
import org.abdat.syncboard.session.application.ClientTransport
import org.abdat.syncboard.session.application.Connection
import org.abdat.syncboard.session.application.DeviceRepository
import org.abdat.syncboard.session.data.InMemoryOutboxStore
import org.abdat.syncboard.session.data.InMemorySettingsStore
import org.abdat.syncboard.session.data.LanSessionRepository
import org.abdat.syncboard.session.data.SessionBoardRouter
import org.abdat.syncboard.session.data.wire.FramedSyncClientTransport
import org.abdat.syncboard.session.data.wire.FramedSyncHostTransport
import org.abdat.syncboard.session.domain.DisplayName
import org.abdat.syncboard.session.domain.LocalDevice
import org.abdat.syncboard.session.domain.ReadOnlyReason
import org.abdat.syncboard.session.domain.SessionName
import org.abdat.syncboard.session.domain.SessionNotice

/**
 * The app's own wiring over real sockets on 127.0.0.1 (task 9.1): `LanSessionRepository` with the
 * Ktor transports, a `SessionBoardRouter` and the board use cases, as `AppGraph` builds them.
 */
class LanLoopbackTest {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val connections = ConcurrentHashMap<String, KtorConnection>()

    private inner class Device(val label: String) {
        val local = InMemoryBoardRepository({ System.currentTimeMillis() }, seed = false)
        val router = SessionBoardRouter(local)
        val assets = InMemoryAssetStore()
        private val client = KtorClientTransport()
        private val recording = object : ClientTransport {
            override suspend fun connect(address: HostAddress, timeoutMillis: Long): Result<Connection> =
                client.connect(address, timeoutMillis).onSuccess { connections[label] = it as KtorConnection }
        }
        private val settings = InMemorySettingsStore(DisplayName.parse("Device $label").getOrThrow())
        private val devices = object : DeviceRepository {
            override fun localDevice() = LocalDevice(settings.displayName.value!!, HostAddress("127.0.0.1", 8080), null)
        }
        val sessions = LanSessionRepository(
            devices = devices,
            settings = settings,
            local = local,
            outbox = InMemoryOutboxStore(),
            hostTransport = { health ->
                FramedSyncHostTransport(KtorHostTransport(health, host = "127.0.0.1"), preferredPort = 0, decodeContext = Dispatchers.Default)
            },
            clientTransport = FramedSyncClientTransport(recording, decodeContext = Dispatchers.Default),
            probe = client,
            router = router,
            scope = scope,
            now = { System.currentTimeMillis() },
            random = Random(label.hashCode()),
            onShutdown = client::close,
            assets = assets,
            assetClient = client,
        )
        private val addItem = AddItemUseCase(router, assets = assets)
        private val updateItem = UpdateItemUseCase(router)

        suspend fun items(board: BoardId) = router.observeBoard(board).first().items
        suspend fun add(board: BoardId, build: (ItemId) -> CanvasItem) =
            addItem(EditContext(board, canEdit = true), build).getOrNull()?.item
        suspend fun update(board: BoardId, item: CanvasItem) = updateItem(EditContext(board, canEdit = true), item)
    }

    private suspend fun awaitUntil(what: String, condition: suspend () -> Boolean) {
        val deadline = System.currentTimeMillis() + 30_000
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return
            delay(50)
        }
        fail("Timed out: $what")
    }

    @Test
    fun `a student's picture travels over real HTTP to everyone`() = runBlocking<Unit> {
        val teacher = Device("teacher")
        val students = listOf(Device("s1"), Device("s2"))
        val outsider = HttpClient(CIO)
        try {
            withTimeout(60_000) {
                val board = teacher.router.createBoard(BoardTitle.UNTITLED)
                val hosted = teacher.sessions.host(SessionName.parse("Algebra").getOrThrow(), true, board).getOrThrow()
                val joined = students.map { it.sessions.joinByAddress(hosted.address).getOrThrow() }

                val bytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) + ByteArray(200_000) { (it % 251).toByte() }
                val asset = students[0].assets.put(bytes, MediaType.Png)
                students[0].add(joined[0].boardId) { ImageItem(it, asset, Bounds(0f, 0f, 300f, 200f)) }

                awaitUntil("everyone has the picture and its bytes") {
                    teacher.items(board).size == 1 &&
                        students[1].items(joined[1].boardId) == teacher.items(board) &&
                        teacher.assets.has(asset) && students[1].assets.has(asset)
                }
                assertContentEquals(bytes, students[1].assets.get(asset)?.bytes)

                // Someone who never passed admission gets nothing.
                val url = "http://127.0.0.1:${hosted.address.port}/asset/${asset.value}"
                assertEquals(HttpStatusCode.Unauthorized, outsider.get(url).status)
                assertEquals(HttpStatusCode.Unauthorized, outsider.get(url) { header(ASSET_TOKEN_HEADER, "0".repeat(32)) }.status)
            }
        } finally {
            outsider.close()
            (students + teacher).forEach { it.sessions.shutdown() }
        }
    }

    @Test
    fun `a classroom wired like the app converges and sees the end of the session`() = runBlocking<Unit> {
        val teacher = Device("teacher")
        val students = listOf(Device("s1"), Device("s2"))
        try {
            withTimeout(90_000) {
                val board = teacher.router.createBoard(BoardTitle.UNTITLED)
                val hosted = teacher.sessions.host(SessionName.parse("Algebra").getOrThrow(), true, board).getOrThrow()
                val joined = students.map { it.sessions.joinByAddress(hosted.address).getOrThrow() }
                val notices = mutableListOf<SessionNotice>()
                students.forEachIndexed { i, s -> launch { s.sessions.observeNotices(joined[i].id).collect { synchronized(notices) { notices += it } } } }

                // Everyone edits at once; halfway, s2's socket dies without a close handshake.
                val writers = (listOf(teacher to board) + students.mapIndexed { i, s -> s to joined[i].boardId }).mapIndexed { n, (device, id) ->
                    launch {
                        val random = Random(n)
                        val mine = mutableListOf<CanvasItem>()
                        repeat(30) { step ->
                            if (mine.isEmpty() || random.nextBoolean()) {
                                device.add(id) { TestItems.random(random, it) }?.let { mine += it }
                            } else {
                                val at = random.nextInt(mine.size)
                                val moved = TestItems.mutate(random, mine[at])
                                if (device.update(id, moved).isSuccess) mine[at] = moved
                            }
                            if (device.label == "s2" && step == 15) connections.getValue("s2").abort()
                            delay(random.nextLong(0, 10))
                        }
                    }
                }
                writers.forEach { it.join() }

                awaitUntil("everyone has the teacher's board") {
                    val expected = teacher.items(board)
                    students.indices.all { i -> students[i].items(joined[i].boardId) == expected }
                }
                assertTrue(teacher.items(board).size >= 30)

                teacher.sessions.leave(hosted.id)
                awaitUntil("both students see the end") {
                    students.indices.all { i ->
                        students[i].sessions.observeBoardSession(joined[i].id).first().readOnlyReason == ReadOnlyReason.HostGone
                    }
                }
                assertEquals(listOf<SessionNotice>(SessionNotice.Ended, SessionNotice.Ended), synchronized(notices) { notices.toList() })
                coroutineContext.cancelChildren() // the notice collectors
            }
        } finally {
            (students + teacher).forEach { it.sessions.shutdown() }
            scope.cancel()
        }
    }
}
