package org.abdat.syncboard.home.presentation

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
import org.abdat.syncboard.board.application.BoardFileSource
import org.abdat.syncboard.board.application.CreateBoardUseCase
import org.abdat.syncboard.board.application.DeleteBoardUseCase
import org.abdat.syncboard.board.application.DuplicateBoardUseCase
import org.abdat.syncboard.board.application.ExportBoardUseCase
import org.abdat.syncboard.board.application.ImportBoardUseCase
import org.abdat.syncboard.board.application.RenameBoardUseCase
import org.abdat.syncboard.board.application.ObserveBoardsUseCase
import org.abdat.syncboard.board.data.InMemoryBoardRepository
import org.abdat.syncboard.board.data.JsonBoardFileCodec
import org.abdat.syncboard.board.domain.BoardFile
import org.abdat.syncboard.board.domain.BoardTitle
import org.abdat.syncboard.discovery.application.ObserveNearbySessionsUseCase
import org.abdat.syncboard.session.data.InMemorySettingsStore
import org.abdat.syncboard.discovery.application.NearbyPreferenceUseCases
import org.abdat.syncboard.discovery.data.FakeDiscoveryRepository
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.InvalidText
import org.abdat.syncboard.kernel.SessionId
import org.abdat.syncboard.session.application.GetLocalDeviceUseCase
import org.abdat.syncboard.session.application.HostSessionUseCase
import org.abdat.syncboard.session.application.JoinByAddressUseCase
import org.abdat.syncboard.session.application.JoinSessionUseCase
import org.abdat.syncboard.session.application.PreviewHostUseCase
import org.abdat.syncboard.session.data.FakeDeviceRepository
import org.abdat.syncboard.session.data.FakeSessionRepository
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import org.abdat.syncboard.game.application.ActiveGame
import org.abdat.syncboard.game.application.GameDecks
import org.abdat.syncboard.game.application.GameSettingsStore
import org.abdat.syncboard.game.application.HostGameUseCase
import org.abdat.syncboard.game.data.BuiltInDecks
import org.abdat.syncboard.game.domain.Deck
import org.abdat.syncboard.game.domain.DeckSummary
import org.abdat.syncboard.game.domain.GameObject
import org.abdat.syncboard.game.domain.GameSettings
import org.abdat.syncboard.session.domain.DisplayName
import org.abdat.syncboard.session.domain.InvalidPin
import org.abdat.syncboard.session.domain.SessionError
import org.abdat.syncboard.session.domain.Session
import org.abdat.syncboard.session.domain.SessionKind
import org.abdat.syncboard.session.domain.SessionName
import org.abdat.syncboard.session.domain.SessionPin
import org.abdat.syncboard.session.domain.RejectReason
import org.abdat.syncboard.session.application.SessionRepository
import org.abdat.syncboard.kernel.HostAddress

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {

    private class FakeGameSettingsStore(initial: GameSettings = GameSettings()) : GameSettingsStore {
        private val _settings = MutableStateFlow(initial)
        override val settings: StateFlow<GameSettings> = _settings.asStateFlow()
        override suspend fun update(settings: GameSettings) { _settings.value = settings }
        override suspend fun setRounds(rounds: Int) { _settings.value = _settings.value.copy(rounds = rounds) }
        override suspend fun setSeconds(seconds: Int) { _settings.value = _settings.value.copy(seconds = seconds) }
        override suspend fun setDeck(deckId: String) { _settings.value = _settings.value.copy(deck = deckId) }
        override suspend fun setHostPlays(hostPlays: Boolean) { _settings.value = _settings.value.copy(hostPlays = hostPlays) }
    }

    private class FakeGameDecks : GameDecks {
        override fun observeDecks(): Flow<List<DeckSummary>> = flowOf(BuiltInDecks.all.map {
            DeckSummary(it.id, it.name, it.objects.size, it.isBuiltIn)
        })
        override suspend fun objects(id: String): List<GameObject>? =
            BuiltInDecks.get(id)?.objects
        override suspend fun getDeck(id: String): Deck? =
            BuiltInDecks.get(id)
        override suspend fun create(name: String, objects: List<GameObject>): Result<Deck> =
            Result.failure(UnsupportedOperationException())
        override suspend fun addObjects(deckId: String, newObjects: List<GameObject>): Result<Deck> =
            Result.failure(UnsupportedOperationException())
        override suspend fun removeObjects(deckId: String, keys: Set<String>): Result<Deck> =
            Result.failure(UnsupportedOperationException())
        override suspend fun delete(deckId: String): Result<Unit> =
            Result.failure(UnsupportedOperationException())
        override suspend fun importImage(bytes: ByteArray): Result<String> =
            Result.failure(UnsupportedOperationException())
    }

    private val navigator = Navigator()
    private val boards = InMemoryBoardRepository(now = { 0L })
    private val files = JsonBoardFileCodec()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    /** [joinFailure], when set, is what every join by address fails with (the fake only knows "unreachable"). */
    private fun TestScope.viewModel(
        joinFailure: Throwable? = null,
        sessionOverride: SessionRepository? = null,
        sampleBoard: (suspend () -> ByteArray)? = null,
        pinRandom: () -> Int = { 4821 },
        nearby: NearbyPreferenceUseCases = NearbyPreferenceUseCases.AlwaysOn,
    ): HomeViewModel {
        val devices = FakeDeviceRepository("Test device")
        val fake = FakeSessionRepository(devices, now = { 0L }, FakeSessionRepository.Timing(dropAfterMillis = 1_000_000_000))
        val sessions: SessionRepository = sessionOverride ?: if (joinFailure == null) fake else object : SessionRepository by fake {
            override suspend fun joinByAddress(address: HostAddress, pin: SessionPin?): Result<Session> = Result.failure(joinFailure)
        }
        val activeGame = ActiveGame()
        val decks = FakeGameDecks()
        val settingsStore = FakeGameSettingsStore()
        val hostGame = HostGameUseCase(
            sessions = sessions,
            decks = decks,
            settingsStore = settingsStore,
            activeGame = activeGame,
            now = { 0L },
        )
        val viewModel = HomeViewModel(
            observeNearbySessions = ObserveNearbySessionsUseCase(FakeDiscoveryRepository(stepMillis = 10)),
            observeBoards = ObserveBoardsUseCase(boards),
            getLocalDevice = GetLocalDeviceUseCase(devices),
            hostSession = HostSessionUseCase(sessions, boards),
            joinSession = JoinSessionUseCase(sessions),
            joinByAddress = JoinByAddressUseCase(sessions),
            previewHost = PreviewHostUseCase(sessions),
            createBoard = CreateBoardUseCase(boards),
            library = LibraryUseCases(
                rename = RenameBoardUseCase(boards),
                duplicate = DuplicateBoardUseCase(boards),
                delete = DeleteBoardUseCase(boards),
                export = ExportBoardUseCase(files, boards, cpu = Dispatchers.Main),
                import = ImportBoardUseCase(files, boards, cpu = Dispatchers.Main),
            ),
            navigator = navigator,
            hostGame = hostGame,
            sampleBoard = sampleBoard,
            pinRandom = pinRandom,
            nearby = nearby,
        )
        backgroundScope.launch { viewModel.state.collect {} }
        runCurrent()
        return viewModel
    }

    private fun HomeViewModel.board(id: String) = state.value.boards.firstOrNull { it.id == BoardId(id) }

    private class Source(private val bytes: ByteArray) : BoardFileSource {
        override val sizeBytes: Long get() = bytes.size.toLong()
        override suspend fun readBytes() = bytes
    }

    @Test
    fun `rename opens prefilled and saves a valid title`() = runTest {
        val viewModel = viewModel()
        viewModel.onAction(HomeAction.RenameBoard(BoardId("kinematics")))
        runCurrent()
        assertEquals("Kinematics lab", viewModel.state.value.rename?.title)
        viewModel.onAction(HomeAction.RenameTitleChanged("Kinematics — week 3"))
        viewModel.onAction(HomeAction.ConfirmRename)
        runCurrent()
        assertNull(viewModel.state.value.rename)
        assertEquals("Kinematics — week 3", viewModel.board("kinematics")?.title?.value)
    }

    @Test
    fun `rename with a line break keeps the dialog open with the reason`() = runTest {
        val viewModel = viewModel()
        viewModel.onAction(HomeAction.RenameBoard(BoardId("kinematics")))
        viewModel.onAction(HomeAction.RenameTitleChanged("two\nlines"))
        viewModel.onAction(HomeAction.ConfirmRename)
        runCurrent()
        assertEquals(InvalidText.Reason.BadCharacter, viewModel.state.value.rename?.error)
        assertEquals("Kinematics lab", viewModel.board("kinematics")?.title?.value)
    }

    @Test
    fun `duplicate adds a copy titled with the suffix`() = runTest {
        val viewModel = viewModel()
        val before = viewModel.state.value.boards.size
        viewModel.onAction(HomeAction.DuplicateBoard(BoardId("vectors")))
        runCurrent()
        assertEquals(before + 1, viewModel.state.value.boards.size)
        assertNotNull(viewModel.state.value.boards.firstOrNull { it.title.value == "Vectors revision (copy)" })
    }

    @Test
    fun `delete needs confirmation and cancel keeps the board`() = runTest {
        val viewModel = viewModel()
        viewModel.onAction(HomeAction.RequestDeleteBoard(BoardId("trig")))
        runCurrent()
        assertEquals(DeleteBoardUi(BoardId("trig"), "Trigonometry"), viewModel.state.value.deleteConfirmation)
        viewModel.onAction(HomeAction.DismissDeleteBoard)
        runCurrent()
        assertNotNull(viewModel.board("trig"))

        viewModel.onAction(HomeAction.RequestDeleteBoard(BoardId("trig")))
        viewModel.onAction(HomeAction.ConfirmDeleteBoard)
        runCurrent()
        assertNull(viewModel.state.value.deleteConfirmation)
        assertNull(viewModel.board("trig"))
    }

    @Test
    fun `hosting from a board uses that board`() = runTest {
        val viewModel = viewModel()
        viewModel.onAction(HomeAction.HostFromBoard(BoardId("calculus")))
        runCurrent()
        assertEquals("Calculus — Limits", viewModel.state.value.hostForm?.name)
        viewModel.onAction(HomeAction.StartHosting)
        advanceTimeBy(5_000)
        runCurrent()
        assertEquals(BoardId("calculus"), assertIs<Route.Board>(navigator.current).boardId)
    }

    @Test
    fun `export produces a file for the platform to save`() = runTest {
        val viewModel = viewModel()
        viewModel.onAction(HomeAction.ExportBoard(BoardId("solids")))
        runCurrent()
        assertEquals("Solids _ volumes.syncboard", viewModel.state.value.pendingExport?.fileName)
        viewModel.onAction(HomeAction.ExportHandled)
        runCurrent()
        assertNull(viewModel.state.value.pendingExport)
    }

    @Test
    fun `a successful import adds the board to My boards`() = runTest {
        val viewModel = viewModel()
        val bytes = files.export(BoardFile(BoardTitle.parse("From a friend").getOrThrow(), emptyList()))
        viewModel.onAction(HomeAction.ImportBoard(Source(bytes)))
        runCurrent()
        assertNotNull(viewModel.state.value.boards.firstOrNull { it.title.value == "From a friend" })
        assertEquals(false, viewModel.state.value.isImporting)
    }

    @Test
    fun `each import failure has its own reason`() = runTest {
        val viewModel = viewModel()
        val cases = mapOf(
            byteArrayOf(0xFF.toByte()) to ImportError.Unreadable,
            """{"format":"syncboard","schemaVersion":99,"title":"T","items":[]}""".encodeToByteArray() to ImportError.NewerVersion,
            """{"format":"syncboard","schemaVersion":1,"title":"T","items":[{"type":"stroke","id":"a","points":[],"ink":"Black","width":"Thin","kind":"Pen"}]}""".encodeToByteArray() to ImportError.InvalidContent,
        )
        val before = viewModel.state.value.boards.size
        cases.forEach { (bytes, reason) ->
            viewModel.onAction(HomeAction.ImportBoard(Source(bytes)))
            runCurrent()
            assertEquals(reason, viewModel.state.value.importError)
            viewModel.onAction(HomeAction.DismissImportError)
            runCurrent()
        }
        assertEquals(before, viewModel.state.value.boards.size)
    }

    @Test
    fun `nearby sessions appear as discovery finds them`() = runTest {
        val viewModel = viewModel()
        advanceTimeBy(100)
        runCurrent()
        assertEquals(5, viewModel.state.value.sessions.size)
        assertEquals(false, viewModel.state.value.scanFoundNothing)
    }

    @Test
    fun `turning nearby off stops the list and shows the opt in`() = runTest {
        val settings = InMemorySettingsStore(nearbyEnabled = true)
        val nearby = NearbyPreferenceUseCases(settings)
        val viewModel = viewModel(nearby = nearby)
        advanceTimeBy(100)
        runCurrent()
        assertEquals(5, viewModel.state.value.sessions.size)
        nearby.disable()
        runCurrent()
        val state = viewModel.state.value
        assertEquals(false, state.nearbyEnabled)
        assertEquals(0, state.sessions.size)
        assertEquals(false, state.isScanning)
    }

    @Test
    fun `joining an unreachable host fails inline and stays on Home`() = runTest {
        val viewModel = viewModel()
        advanceTimeBy(100)
        viewModel.onAction(HomeAction.Join(SessionId("chemistry-lab")))
        runCurrent()
        assertEquals(JoinStatus.Connecting, status(viewModel, "chemistry-lab"))
        advanceTimeBy(1_500)
        runCurrent()
        assertEquals(JoinStatus.Failed, status(viewModel, "chemistry-lab"))
        assertEquals(Route.Home, navigator.current)
    }

    @Test
    fun `manual join rejects a malformed address`() = runTest {
        val viewModel = viewModel()
        viewModel.onAction(HomeAction.OpenManualJoin)
        viewModel.onAction(HomeAction.ManualAddressChanged("192.168.1."))
        viewModel.onAction(HomeAction.SubmitManualAddress)
        runCurrent()
        assertEquals(ManualJoinError.InvalidFormat, viewModel.state.value.manualJoin.error)
        assertEquals(Route.Home, navigator.current)
    }

    @Test
    fun `hosting with a blank name shows an inline error`() = runTest {
        val viewModel = viewModel()
        viewModel.onAction(HomeAction.OpenHostForm)
        viewModel.onAction(HomeAction.HostNameChanged(" "))
        viewModel.onAction(HomeAction.StartHosting)
        runCurrent()
        assertEquals(InvalidText.Reason.Blank, viewModel.state.value.hostForm?.nameError)
    }

    @Test
    fun `hosting with a line break in the name shows the bad character error`() = runTest {
        val viewModel = viewModel()
        viewModel.onAction(HomeAction.OpenHostForm)
        viewModel.onAction(HomeAction.HostNameChanged("Physics\n2B"))
        viewModel.onAction(HomeAction.StartHosting)
        runCurrent()
        assertEquals(InvalidText.Reason.BadCharacter, viewModel.state.value.hostForm?.nameError)
        assertEquals(Route.Home, navigator.current)
    }

    @Test
    fun `hosting opens the board of the new session`() = runTest {
        val viewModel = viewModel()
        viewModel.onAction(HomeAction.OpenHostForm)
        viewModel.onAction(HomeAction.HostNameChanged("Physics 2B"))
        viewModel.onAction(HomeAction.StartHosting)
        advanceTimeBy(1_000)
        runCurrent()
        assertNotNull(assertIs<Route.Board>(navigator.current).sessionId)
        assertNull(viewModel.state.value.hostForm)
    }

    @Test
    fun `opening a saved board is local only`() = runTest {
        val viewModel = viewModel()
        viewModel.onAction(HomeAction.OpenBoard(BoardId("kinematics")))
        assertEquals(Route.Board(BoardId("kinematics"), sessionId = null), navigator.current)
    }

    @Test
    fun `the hub tiles open My boards and Join`() = runTest {
        val viewModel = viewModel()
        viewModel.onAction(HomeAction.OpenBoards)
        assertEquals(listOf(Route.Home, Route.Boards), navigator.backStack.value)
        navigator.back()
        viewModel.onAction(HomeAction.OpenJoin)
        assertEquals(listOf(Route.Home, Route.Join), navigator.backStack.value)
    }

    @Test
    fun `a board opened from My boards goes back to My boards`() = runTest {
        val viewModel = viewModel()
        viewModel.onAction(HomeAction.OpenBoards)
        viewModel.onAction(HomeAction.OpenBoard(BoardId("kinematics")))
        assertEquals(listOf(Route.Home, Route.Boards, Route.Board(BoardId("kinematics"), sessionId = null)), navigator.backStack.value)
    }

    @Test
    fun `a session started from Join replaces Join`() = runTest {
        val viewModel = viewModel()
        viewModel.onAction(HomeAction.OpenJoin)
        viewModel.onAction(HomeAction.OpenHostForm)
        viewModel.onAction(HomeAction.StartHosting)
        advanceTimeBy(1_000)
        runCurrent()
        val stack = navigator.backStack.value
        assertEquals(2, stack.size)
        assertEquals(Route.Home, stack.first())
        assertNotNull(assertIs<Route.Board>(stack.last()).sessionId)
    }

    private fun status(viewModel: HomeViewModel, id: String) =
        viewModel.state.value.sessions.first { it.session.id == SessionId(id) }.status

    @Test
    fun `each manual join failure has its own reason`() = runTest {
        val address = HostAddress("192.168.1.20", 8080)
        val cases = listOf(
            SessionError.HostUnreachable(address) to ManualJoinError.Unreachable,
            SessionError.NotSyncBoard(address) to ManualJoinError.NotSyncBoard,
            SessionError.Rejected(RejectReason.VERSION_MISMATCH) to ManualJoinError.VersionMismatch,
            SessionError.Rejected(RejectReason.SESSION_FULL) to ManualJoinError.Full,
            SessionError.Rejected(RejectReason.REMOVED) to ManualJoinError.Removed,
        )
        cases.forEach { (failure, reason) ->
            val viewModel = viewModel(joinFailure = failure)
            viewModel.onAction(HomeAction.OpenManualJoin)
            viewModel.onAction(HomeAction.ManualAddressChanged("192.168.1.20:8080"))
            viewModel.onAction(HomeAction.SubmitManualAddress)
            runCurrent()
            assertEquals(reason, viewModel.state.value.manualJoin.error, "$failure")
            assertTrue(viewModel.state.value.isManualJoinOpen)
            assertEquals(listOf<Route>(Route.Home), navigator.backStack.value)
        }
    }

    // ---- PIN (session-pin spec) ----

    private fun HomeViewModel.typeAndSubmit(pin: String) {
        onAction(HomeAction.PromptPinChanged(pin))
        onAction(HomeAction.SubmitPin)
    }

    @Test
    fun `a nearby session with a pin asks first then joins with the right pin`() = runTest {
        val viewModel = viewModel()
        advanceTimeBy(100)
        runCurrent()
        assertTrue(viewModel.state.value.sessions.first { it.session.id == SessionId("robotics-club") }.requiresPin)

        viewModel.onAction(HomeAction.Join(SessionId("robotics-club")))
        runCurrent()
        val prompt = assertNotNull(viewModel.state.value.pinPrompt)
        assertEquals(JoinTarget.Nearby(SessionId("robotics-club")), prompt.target)
        assertEquals("Robotics club", prompt.sessionName)
        assertFalse(prompt.wrongPin)
        assertEquals(JoinStatus.Idle, status(viewModel, "robotics-club"))

        viewModel.typeAndSubmit("0000")
        advanceTimeBy(2_000)
        runCurrent()
        assertTrue(viewModel.state.value.pinPrompt!!.wrongPin)
        assertEquals("", viewModel.state.value.pinPrompt!!.pin)
        assertEquals(Route.Home, navigator.current)

        viewModel.typeAndSubmit("2468")
        advanceTimeBy(2_000)
        runCurrent()
        assertNull(viewModel.state.value.pinPrompt)
        assertIs<Route.Board>(navigator.current)
    }

    @Test
    fun `the pin field keeps six digits at most`() = runTest {
        val viewModel = viewModel()
        advanceTimeBy(100)
        viewModel.onAction(HomeAction.Join(SessionId("robotics-club")))
        runCurrent()
        viewModel.onAction(HomeAction.PromptPinChanged("12a 3456789"))
        runCurrent()
        assertEquals("123456", viewModel.state.value.pinPrompt!!.pin)
        viewModel.onAction(HomeAction.PromptPinChanged("123"))
        runCurrent()
        assertFalse(viewModel.state.value.pinPrompt!!.canSubmit)
    }

    @Test
    fun `a manual join to a pin session opens the prompt and cancel leaves no session`() = runTest {
        val viewModel = viewModel()
        viewModel.onAction(HomeAction.OpenManualJoin)
        viewModel.onAction(HomeAction.ManualAddressChanged("192.168.1.73:8080"))
        viewModel.onAction(HomeAction.SubmitManualAddress)
        runCurrent()
        assertEquals(JoinTarget.Address("192.168.1.73:8080"), viewModel.state.value.pinPrompt?.target)
        viewModel.onAction(HomeAction.CancelPin)
        runCurrent()
        assertNull(viewModel.state.value.pinPrompt)
        assertEquals(listOf<Route>(Route.Home), navigator.backStack.value)
    }

    @Test
    fun `an older host refusing a missing pin opens the prompt without an error`() = runTest {
        val viewModel = viewModel(joinFailure = SessionError.Rejected(RejectReason.BAD_PIN))
        viewModel.onAction(HomeAction.OpenManualJoin)
        viewModel.onAction(HomeAction.ManualAddressChanged("192.168.1.20:8080"))
        viewModel.onAction(HomeAction.SubmitManualAddress)
        runCurrent()
        val prompt = assertNotNull(viewModel.state.value.pinPrompt)
        assertFalse(prompt.wrongPin)
        assertNull(viewModel.state.value.manualJoin.error)
    }

    @Test
    fun `hosting with a short pin shows the error and starts nothing`() = runTest {
        val viewModel = viewModel()
        viewModel.onAction(HomeAction.OpenHostForm)
        viewModel.onAction(HomeAction.HostPinEnabledChanged(true))
        viewModel.onAction(HomeAction.HostPinChanged("4x8"))
        runCurrent()
        assertEquals("48", viewModel.state.value.hostForm?.pin)
        viewModel.onAction(HomeAction.StartHosting)
        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(InvalidPin.Reason.TooShort, viewModel.state.value.hostForm?.pinError)
        assertEquals(Route.Home, navigator.current)
    }

    @Test
    fun `turning the pin off clears it`() = runTest {
        val viewModel = viewModel()
        viewModel.onAction(HomeAction.OpenHostForm)
        viewModel.onAction(HomeAction.HostPinEnabledChanged(true))
        viewModel.onAction(HomeAction.HostPinChanged("4821"))
        viewModel.onAction(HomeAction.HostPinEnabledChanged(false))
        runCurrent()
        assertEquals("", viewModel.state.value.hostForm?.pin)
        assertFalse(viewModel.state.value.hostForm!!.pinEnabled)
    }

    @Test
    fun `hosting with a pin opens the board`() = runTest {
        val viewModel = viewModel()
        viewModel.onAction(HomeAction.OpenHostForm)
        viewModel.onAction(HomeAction.HostPinEnabledChanged(true))
        viewModel.onAction(HomeAction.HostPinChanged("4821"))
        viewModel.onAction(HomeAction.StartHosting)
        advanceTimeBy(1_000)
        runCurrent()
        assertNotNull(assertIs<Route.Board>(navigator.current).sessionId)
        assertNull(viewModel.state.value.hostForm)
    }

    @Test
    fun `the host form never prints the pin`() {
        assertFalse("4821" in HostFormUi(name = "x", pinEnabled = true, pin = "4821").toString())
        assertFalse("4821" in PinPromptUi(JoinTarget.Address("a"), null, pin = "4821").toString())
    }

    @Test
    fun `open a lobby on a phone navigates to Game route`() = runTest {
        val viewModel = viewModel()
        viewModel.onAction(HomeAction.OpenHostGameForm)
        runCurrent()
        assertNotNull(viewModel.state.value.hostGameForm)
        assertEquals("Draw & Guess", viewModel.state.value.hostGameForm?.name)
        viewModel.onAction(HomeAction.SubmitHostGame)
        advanceTimeBy(1_000)
        runCurrent()
        val route = assertIs<Route.Game>(navigator.current)
        assertNotNull(route.sessionId)
        assertNotNull(route.boardId)
        assertNull(viewModel.state.value.hostGameForm)
    }

    @Test
    fun `student joins a game from Nearby navigates to Game route`() = runTest {
        val devices = FakeDeviceRepository("Test device")
        val fake = FakeSessionRepository(devices, now = { 0L }, FakeSessionRepository.Timing(dropAfterMillis = 1_000_000_000))
        val gameSession = Session(
            id = SessionId("game-1"),
            name = SessionName.parse("Draw & Guess Party").getOrThrow(),
            hostName = DisplayName.parse("Host").getOrThrow(),
            participantCount = 2,
            address = HostAddress("192.168.1.100", 8080),
            boardId = BoardId("board-game-1"),
            kind = SessionKind.Game,
        )
        val customSessions = object : SessionRepository by fake {
            override suspend fun join(sessionId: SessionId, pin: SessionPin?): Result<Session> {
                return if (sessionId == gameSession.id) Result.success(gameSession) else fake.join(sessionId, pin)
            }
        }
        val viewModel = viewModel(sessionOverride = customSessions)
        viewModel.onAction(HomeAction.Join(gameSession.id))
        runCurrent()
        val route = assertIs<Route.Game>(navigator.current)
        assertEquals(gameSession.id, route.sessionId)
        assertEquals(gameSession.boardId, route.boardId)
    }

    @Test
    fun `older host with Board kind navigates to Board route`() = runTest {
        val viewModel = viewModel()
        advanceTimeBy(100)
        viewModel.onAction(HomeAction.Join(SessionId("physics-2b")))
        advanceTimeBy(1_500)
        runCurrent()
        val route = assertIs<Route.Board>(navigator.current)
        assertEquals(SessionId("physics-2b"), route.sessionId)
    }

    // ---- The single Host sheet (redesign-home-blocks D5, D6) ----

    @Test
    fun `the host tile opens the sheet on the new kind`() = runTest {
        val viewModel = viewModel()
        viewModel.onAction(HomeAction.OpenHostForm)
        runCurrent()
        assertEquals(HostKind.New, viewModel.state.value.hostKind)
        assertNull(viewModel.state.value.hostForm?.boardId)
    }

    @Test
    fun `the draw and guess tile opens the sheet on the draw kind`() = runTest {
        val viewModel = viewModel()
        viewModel.onAction(HomeAction.OpenHostGameForm)
        runCurrent()
        assertEquals(HostKind.Draw, viewModel.state.value.hostKind)
    }

    @Test
    fun `the saved kind picks the newest board and hosts it`() = runTest {
        val viewModel = viewModel()
        val newest = viewModel.state.value.boards.maxBy { it.editedAtEpochMillis }
        viewModel.onAction(HomeAction.OpenHostForm)
        viewModel.onAction(HomeAction.SelectHostKind(HostKind.Saved))
        runCurrent()
        assertEquals(newest.id, viewModel.state.value.hostForm?.boardId)
        assertEquals(newest.title.value, viewModel.state.value.hostForm?.name)

        viewModel.onAction(HomeAction.PickHostBoard(BoardId("calculus")))
        viewModel.onAction(HomeAction.StartHosting)
        advanceTimeBy(5_000)
        runCurrent()
        assertEquals(BoardId("calculus"), assertIs<Route.Board>(navigator.current).boardId)
        assertNull(viewModel.state.value.hostKind)
    }

    @Test
    fun `host from this board opens the saved kind with that board`() = runTest {
        val viewModel = viewModel()
        viewModel.onAction(HomeAction.HostFromBoard(BoardId("trig")))
        runCurrent()
        assertEquals(HostKind.Saved, viewModel.state.value.hostKind)
        assertEquals(BoardId("trig"), viewModel.state.value.hostForm?.boardId)
        assertEquals("Trigonometry", viewModel.state.value.hostForm?.name)
    }

    @Test
    fun `going back from saved to new drops the board and its title`() = runTest {
        val viewModel = viewModel()
        viewModel.onAction(HomeAction.HostFromBoard(BoardId("trig")))
        viewModel.onAction(HomeAction.SelectHostKind(HostKind.New))
        runCurrent()
        assertNull(viewModel.state.value.hostForm?.boardId)
        assertEquals("My class", viewModel.state.value.hostForm?.name)
    }

    @Test
    fun `switching kind keeps what was typed`() = runTest {
        val viewModel = viewModel()
        viewModel.onAction(HomeAction.OpenHostForm)
        viewModel.onAction(HomeAction.HostNameChanged("Physics 2B"))
        viewModel.onAction(HomeAction.SelectHostKind(HostKind.Draw))
        viewModel.onAction(HomeAction.HostGameNameChanged("Friday game"))
        viewModel.onAction(HomeAction.SelectHostKind(HostKind.New))
        runCurrent()
        assertEquals("Physics 2B", viewModel.state.value.hostForm?.name)
        viewModel.onAction(HomeAction.SelectHostKind(HostKind.Draw))
        runCurrent()
        assertEquals("Friday game", viewModel.state.value.hostGameForm?.name)
    }

    @Test
    fun `the quiz kind hands off to quiz setup and closes the sheet`() = runTest {
        val viewModel = viewModel()
        viewModel.onAction(HomeAction.OpenHostForm)
        viewModel.onAction(HomeAction.SelectHostKind(HostKind.Quiz))
        viewModel.onAction(HomeAction.OpenQuizSetup)
        runCurrent()
        assertEquals(Route.QuizSetup, navigator.current)
        assertNull(viewModel.state.value.hostKind)
    }

    @Test
    fun `the draw kind opens a lobby and closes the sheet`() = runTest {
        val viewModel = viewModel()
        viewModel.onAction(HomeAction.OpenHostForm)
        viewModel.onAction(HomeAction.SelectHostKind(HostKind.Draw))
        viewModel.onAction(HomeAction.SubmitHostGame)
        advanceTimeBy(1_000)
        runCurrent()
        assertIs<Route.Game>(navigator.current)
        assertNull(viewModel.state.value.hostKind)
    }

    @Test
    fun `turning the pin on fills a generated pin`() = runTest {
        val viewModel = viewModel(pinRandom = { 4821 })
        viewModel.onAction(HomeAction.OpenHostForm)
        viewModel.onAction(HomeAction.HostPinEnabledChanged(true))
        runCurrent()
        assertEquals("4821", viewModel.state.value.hostForm?.pin)
    }

    @Test
    fun `the dice rolls a new four digit pin with leading zeros`() = runTest {
        var next = 4821
        val viewModel = viewModel(pinRandom = { next })
        viewModel.onAction(HomeAction.OpenHostForm)
        viewModel.onAction(HomeAction.HostPinEnabledChanged(true))
        next = 37
        viewModel.onAction(HomeAction.RollHostPin)
        runCurrent()
        assertEquals("0037", viewModel.state.value.hostForm?.pin)
        next = -123_456
        viewModel.onAction(HomeAction.RollHostPin)
        runCurrent()
        assertEquals(4, viewModel.state.value.hostForm?.pin?.length)
        assertTrue(viewModel.state.value.hostForm!!.pin.all { it in '0'..'9' })
    }

    @Test
    fun `the dice on the draw kind rolls the game pin`() = runTest {
        val viewModel = viewModel(pinRandom = { 1234 })
        viewModel.onAction(HomeAction.OpenHostGameForm)
        viewModel.onAction(HomeAction.RollHostPin)
        runCurrent()
        assertEquals("1234", viewModel.state.value.hostGameForm?.pin)
        assertTrue(viewModel.state.value.hostGameForm!!.pinEnabled)
        assertEquals(false, viewModel.state.value.hostForm?.pinEnabled)
    }

    // ---- First launch and the sample board (D8, D9) ----

    @Test
    fun `the sample board is imported and opened`() = runTest {
        val bytes = files.export(BoardFile(BoardTitle.parse("Kinematics sample").getOrThrow(), emptyList()))
        val viewModel = viewModel(sampleBoard = { bytes })
        viewModel.onAction(HomeAction.OpenSample)
        runCurrent()
        val route = assertIs<Route.Board>(navigator.current)
        assertNull(route.sessionId)
        assertEquals("Kinematics sample", viewModel.board(route.boardId.value)?.title?.value)
        assertFalse(viewModel.state.value.isOpeningSample)
    }

    @Test
    fun `a missing sample shows an import error and stays on Home`() = runTest {
        val viewModel = viewModel(sampleBoard = { error("not bundled") })
        viewModel.onAction(HomeAction.OpenSample)
        runCurrent()
        assertEquals(Route.Home, navigator.current)
        assertEquals(ImportError.Unreadable, viewModel.state.value.importError)
    }
}
