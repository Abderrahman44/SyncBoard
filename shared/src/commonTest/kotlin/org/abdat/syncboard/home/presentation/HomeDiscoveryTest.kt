package org.abdat.syncboard.home.presentation

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.abdat.syncboard.app.navigation.Navigator
import org.abdat.syncboard.app.navigation.Route
import org.abdat.syncboard.board.application.CreateBoardUseCase
import org.abdat.syncboard.board.application.DeleteBoardUseCase
import org.abdat.syncboard.board.application.DuplicateBoardUseCase
import org.abdat.syncboard.board.application.ExportBoardUseCase
import org.abdat.syncboard.board.application.ImportBoardUseCase
import org.abdat.syncboard.board.application.ObserveBoardsUseCase
import org.abdat.syncboard.board.application.RenameBoardUseCase
import org.abdat.syncboard.board.data.InMemoryBoardRepository
import org.abdat.syncboard.board.data.JsonBoardFileCodec
import org.abdat.syncboard.discovery.application.DiscoveryRepository
import org.abdat.syncboard.discovery.application.NearbyPreferenceUseCases
import org.abdat.syncboard.discovery.application.ObserveNearbySessionsUseCase
import org.abdat.syncboard.discovery.domain.DiscoveryBlock
import org.abdat.syncboard.discovery.domain.NearbySession
import org.abdat.syncboard.discovery.domain.NearbySessions
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.HostAddress
import org.abdat.syncboard.kernel.SessionId
import org.abdat.syncboard.session.application.GetLocalDeviceUseCase
import org.abdat.syncboard.session.application.HostSessionUseCase
import org.abdat.syncboard.session.application.JoinByAddressUseCase
import org.abdat.syncboard.session.application.JoinSessionUseCase
import org.abdat.syncboard.session.application.PreviewHostUseCase
import org.abdat.syncboard.session.application.SessionRepository
import org.abdat.syncboard.session.data.FakeDeviceRepository
import org.abdat.syncboard.session.data.FakeSessionRepository
import org.abdat.syncboard.session.domain.DisplayName
import org.abdat.syncboard.session.domain.HostPreview
import org.abdat.syncboard.session.domain.PROTOCOL_VERSION
import org.abdat.syncboard.session.domain.Session
import org.abdat.syncboard.session.domain.SessionPin
import org.abdat.syncboard.session.domain.SessionError
import org.abdat.syncboard.session.domain.SessionName

/** Nearby states (task 7.6) and the join-link confirmation (task 8.5). */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeDiscoveryTest {

    private val navigator = Navigator()
    private val boards = InMemoryBoardRepository(now = { 0L })
    private val address = HostAddress("192.168.1.20", 8080)

    private val session = Session(
        id = SessionId("sid-1"),
        name = SessionName.parse("Physics 2B").getOrThrow(),
        hostName = DisplayName.parse("Ms. Amel").getOrThrow(),
        participantCount = 3,
        address = address,
        boardId = BoardId("session-board-sid-1"),
    )

    /** What discovery reports; browsing counts how often the flow was collected. */
    private val nearby = MutableStateFlow(NearbySessions(null, isScanning = true, sessions = emptyList()))
    private var browses = 0
    private val discovery = object : DiscoveryRepository {
        override fun nearbySessions(): Flow<NearbySessions> = nearby.onStart { browses++ }
    }

    private val nearbyEnabled = MutableStateFlow(false)
    private val deepLinks = MutableStateFlow<String?>(null)
    private val handledLinks = mutableListOf<String>()

    private var preview: Result<HostPreview> = Result.success(HostPreview(session.id, session.name, 4, PROTOCOL_VERSION))
    private var joinResult: Result<Session> = Result.success(session)
    /** What joining a Nearby card returns; null joins [session] by its id, as before. */
    private var cardJoinResult: Result<Session>? = null
    /** When set, joins need this PIN, like a host whose `/health` says `pin:true`. */
    private var requiredPin: String? = null

    private fun pinCheck(pin: SessionPin?): Result<Session>? = requiredPin?.let { required ->
        when {
            pin == null -> Result.failure(SessionError.PinRequired())
            pin.value != required -> Result.failure(SessionError.Rejected(org.abdat.syncboard.session.domain.RejectReason.BAD_PIN))
            else -> null
        }
    }
    private val joinedAddresses = mutableListOf<HostAddress>()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.viewModel(): HomeViewModel {
        val devices = FakeDeviceRepository("Test device")
        val fake = FakeSessionRepository(devices, now = { 0L }, FakeSessionRepository.Timing(dropAfterMillis = 1_000_000_000))
        val sessions = object : SessionRepository by fake {
            override suspend fun join(sessionId: SessionId, pin: SessionPin?) = pinCheck(pin) ?: cardJoinResult
                ?: if (sessionId == session.id) Result.success(session) else Result.failure(SessionError.SessionGone(sessionId))
            override suspend fun previewHost(address: HostAddress) = preview
            override suspend fun joinByAddress(address: HostAddress, pin: SessionPin?): Result<Session> {
                joinedAddresses += address
                return pinCheck(pin) ?: joinResult
            }
        }
        val files = JsonBoardFileCodec()
        val viewModel = HomeViewModel(
            observeNearbySessions = ObserveNearbySessionsUseCase(discovery),
            observeBoards = ObserveBoardsUseCase(boards),
            getLocalDevice = GetLocalDeviceUseCase(devices),
            hostSession = HostSessionUseCase(sessions, boards),
            joinSession = JoinSessionUseCase(sessions),
            joinByAddress = JoinByAddressUseCase(sessions),
            previewHost = PreviewHostUseCase(sessions),
            createBoard = CreateBoardUseCase(boards),
            library = LibraryUseCases(
                RenameBoardUseCase(boards), DuplicateBoardUseCase(boards), DeleteBoardUseCase(boards),
                ExportBoardUseCase(files, boards, cpu = Dispatchers.Main), ImportBoardUseCase(files, boards, cpu = Dispatchers.Main),
            ),
            navigator = navigator,
            nearby = NearbyPreferenceUseCases(nearbyEnabled) { nearbyEnabled.value = it },
            deepLinks = deepLinks,
            onDeepLinkHandled = { handledLinks += it; deepLinks.value = null },
        )
        backgroundScope.launch { viewModel.state.collect {} }
        runCurrent()
        return viewModel
    }

    // ---- Nearby ----

    @Test
    fun `nearby does not browse until turned on`() = runTest {
        val vm = viewModel()
        assertFalse(vm.state.value.nearbyEnabled)
        assertEquals(0, browses)
        advanceTimeBy(6_000); runCurrent()
        assertFalse(vm.state.value.scanFoundNothing, "no empty state before the user asked to look")

        vm.onAction(HomeAction.EnableNearby)
        runCurrent()
        assertTrue(nearbyEnabled.value, "the choice is saved")
        assertTrue(vm.state.value.nearbyEnabled)
        assertEquals(1, browses)
    }

    @Test
    fun `the empty state timer starts when browsing starts`() = runTest {
        val vm = viewModel()
        advanceTimeBy(10_000); runCurrent()
        vm.onAction(HomeAction.EnableNearby)
        runCurrent()
        assertFalse(vm.state.value.scanFoundNothing)
        advanceTimeBy(5_001); runCurrent()
        assertTrue(vm.state.value.scanFoundNothing)
    }

    @Test
    fun `a blocked discovery shows its reason instead of the empty state`() = runTest {
        nearbyEnabled.value = true
        val vm = viewModel()
        nearby.value = NearbySessions(null, isScanning = false, sessions = emptyList(), blocked = DiscoveryBlock.PermissionDenied)
        advanceTimeBy(6_000); runCurrent()
        assertEquals(DiscoveryBlock.PermissionDenied, vm.state.value.discoveryBlocked)
        assertFalse(vm.state.value.scanFoundNothing)
    }

    @Test
    fun `cards carry reachability and version`() = runTest {
        nearbyEnabled.value = true
        val vm = viewModel()
        val newer = session.copy(id = SessionId("sid-2"))
        nearby.value = NearbySessions(null, true, listOf(NearbySession(session, PROTOCOL_VERSION, reachable = false), NearbySession(newer, PROTOCOL_VERSION + 1)))
        runCurrent()
        val (silent, incompatible) = vm.state.value.sessions
        assertFalse(silent.reachable)
        assertEquals(NearbySession.Compatibility.Compatible, silent.compatibility)
        assertEquals(NearbySession.Compatibility.NeedsNewerApp, incompatible.compatibility)
    }

    @Test
    fun `joining from the list opens the board`() = runTest {
        nearbyEnabled.value = true
        val vm = viewModel()
        nearby.value = NearbySessions(null, true, listOf(NearbySession(session, PROTOCOL_VERSION)))
        runCurrent()
        vm.onAction(HomeAction.Join(session.id))
        runCurrent()
        assertEquals(Route.Board(session.boardId, session.id), navigator.current)
    }

    @Test
    fun `a session that is gone marks its card failed`() = runTest {
        nearbyEnabled.value = true
        val vm = viewModel()
        val gone = session.copy(id = SessionId("gone"))
        nearby.value = NearbySessions(null, true, listOf(NearbySession(gone, PROTOCOL_VERSION)))
        runCurrent()
        vm.onAction(HomeAction.Join(gone.id))
        runCurrent()
        assertEquals(JoinStatus.Failed, vm.state.value.sessions.single().status)
        assertEquals(Route.Home, navigator.current)
    }

    // ---- join links ----

    @Test
    fun `a link shows what the host reports and joins only on confirm`() = runTest {
        val vm = viewModel()
        deepLinks.value = "syncboard://join?h=192.168.1.20&p=8080&n=Something%20else"
        runCurrent()
        assertEquals(listOf("syncboard://join?h=192.168.1.20&p=8080&n=Something%20else"), handledLinks)
        val link = vm.state.value.joinLink!!
        assertEquals(JoinLinkPhase.Ready("Physics 2B", 3), link.phase, "the host's own name and student count, not the link's")
        assertTrue(joinedAddresses.isEmpty(), "nothing connects before Join")

        vm.onAction(HomeAction.ConfirmJoinLink)
        runCurrent()
        assertEquals(listOf(address), joinedAddresses)
        assertNull(vm.state.value.joinLink)
        assertEquals(Route.Board(session.boardId, session.id), navigator.current)
    }

    @Test
    fun `an unreachable host is explained and cannot be joined`() = runTest {
        preview = Result.failure(SessionError.HostUnreachable(address))
        val vm = viewModel()
        deepLinks.value = "syncboard://join?h=192.168.1.20&p=8080"
        runCurrent()
        assertEquals(JoinLinkPhase.Failed(ManualJoinError.Unreachable), vm.state.value.joinLink?.phase)
        vm.onAction(HomeAction.ConfirmJoinLink)
        runCurrent()
        assertTrue(joinedAddresses.isEmpty())
    }

    @Test
    fun `something that is not syncboard is named`() = runTest {
        preview = Result.failure(SessionError.NotSyncBoard(address))
        val vm = viewModel()
        deepLinks.value = "syncboard://join?h=192.168.1.20&p=8080"
        runCurrent()
        assertEquals(JoinLinkPhase.Failed(ManualJoinError.NotSyncBoard), vm.state.value.joinLink?.phase)
    }

    @Test
    fun `another protocol version is refused before joining`() = runTest {
        preview = Result.success(HostPreview(session.id, session.name, 2, PROTOCOL_VERSION + 1))
        val vm = viewModel()
        deepLinks.value = "syncboard://join?h=192.168.1.20&p=8080"
        runCurrent()
        assertEquals(JoinLinkPhase.Failed(ManualJoinError.VersionMismatch), vm.state.value.joinLink?.phase)
    }

    @Test
    fun `a malformed link is consumed and ignored`() = runTest {
        val vm = viewModel()
        deepLinks.value = "syncboard://join?h=999.1.1.1&p=8080"
        runCurrent()
        assertEquals(1, handledLinks.size)
        assertNull(vm.state.value.joinLink)
    }

    @Test
    fun `a link while in a session warns and cancel goes back to the board`() = runTest {
        val vm = viewModel()
        val inSession = Route.Board(BoardId("session-board-old"), SessionId("old"))
        navigator.navigate(inSession)
        deepLinks.value = "syncboard://join?h=192.168.1.20&p=8080"
        runCurrent()
        assertEquals(Route.Home, navigator.current, "the confirmation is on Home")
        assertTrue(vm.state.value.joinLink!!.leavesCurrentSession)

        vm.onAction(HomeAction.CancelJoinLink)
        runCurrent()
        assertNull(vm.state.value.joinLink)
        assertEquals(inSession, navigator.current)
    }

    @Test
    fun `a failed join keeps the dialog open with the reason`() = runTest {
        joinResult = Result.failure(SessionError.Rejected(org.abdat.syncboard.session.domain.RejectReason.SESSION_FULL))
        val vm = viewModel()
        deepLinks.value = "syncboard://join?h=192.168.1.20&p=8080"
        runCurrent()
        vm.onAction(HomeAction.ConfirmJoinLink)
        runCurrent()
        val link = vm.state.value.joinLink!!
        assertEquals(ManualJoinError.Full, assertIs<JoinLinkPhase.Failed>(link.phase).reason)
        assertFalse(link.isConnecting)
    }

    // ---- PIN and removal ----

    @Test
    fun `a removed device sees why on the card`() = runTest {
        cardJoinResult = Result.failure(SessionError.Rejected(org.abdat.syncboard.session.domain.RejectReason.REMOVED))
        nearbyEnabled.value = true
        nearby.value = NearbySessions(null, isScanning = true, sessions = listOf(NearbySession(session, PROTOCOL_VERSION)))
        val vm = viewModel()
        vm.onAction(HomeAction.Join(session.id))
        runCurrent()
        val card = vm.state.value.sessions.single()
        assertEquals(JoinStatus.Failed, card.status)
        assertEquals(ManualJoinError.Removed, card.failure)
        assertEquals(Route.Home, navigator.current)
    }

    @Test
    fun `a link to a pin session asks for the pin after confirm`() = runTest {
        requiredPin = "4821"
        val vm = viewModel()
        deepLinks.value = "syncboard://join?h=192.168.1.20&p=8080"
        runCurrent()
        vm.onAction(HomeAction.ConfirmJoinLink)
        runCurrent()
        val prompt = vm.state.value.pinPrompt!!
        assertEquals(JoinTarget.Link(address), prompt.target)
        assertEquals("Physics 2B", prompt.sessionName)

        vm.onAction(HomeAction.PromptPinChanged("4821"))
        vm.onAction(HomeAction.SubmitPin)
        runCurrent()
        assertNull(vm.state.value.pinPrompt)
        assertNull(vm.state.value.joinLink)
        assertEquals(Route.Board(session.boardId, session.id), navigator.current)
    }

    @Test
    fun `cancelling the pin of a link goes back to the board it came from`() = runTest {
        requiredPin = "4821"
        val vm = viewModel()
        val inSession = Route.Board(BoardId("session-board-old"), SessionId("old"))
        navigator.navigate(inSession)
        deepLinks.value = "syncboard://join?h=192.168.1.20&p=8080"
        runCurrent()
        vm.onAction(HomeAction.ConfirmJoinLink)
        runCurrent()
        vm.onAction(HomeAction.CancelPin)
        runCurrent()
        assertNull(vm.state.value.pinPrompt)
        assertNull(vm.state.value.joinLink)
        assertEquals(inSession, navigator.current)
    }
}
