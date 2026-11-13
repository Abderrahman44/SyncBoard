package org.abdat.syncboard.game.presentation

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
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
import org.abdat.syncboard.board.application.AddItemUseCase
import org.abdat.syncboard.board.application.ApplyEditUseCase
import org.abdat.syncboard.board.application.EraseItemsUseCase
import org.abdat.syncboard.board.application.ObserveBoardUseCase
import org.abdat.syncboard.board.data.InMemoryAssetStore
import org.abdat.syncboard.board.data.InMemoryBoardRepository
import org.abdat.syncboard.board.domain.FreehandStroke
import org.abdat.syncboard.game.application.ActiveGame
import org.abdat.syncboard.game.application.GameDecks
import org.abdat.syncboard.game.application.GameHost
import org.abdat.syncboard.game.application.GameHostUseCases
import org.abdat.syncboard.game.application.GameSettingsStore
import org.abdat.syncboard.game.application.ObserveGameUseCase
import org.abdat.syncboard.game.application.RequestClearUseCase
import org.abdat.syncboard.game.application.SendGuessUseCase
import org.abdat.syncboard.game.application.ChooseWordUseCase
import org.abdat.syncboard.game.domain.Deck
import org.abdat.syncboard.game.domain.DeckSummary
import org.abdat.syncboard.game.domain.GameObject
import org.abdat.syncboard.game.domain.GameSettings
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.kernel.Point
import org.abdat.syncboard.kernel.SessionId
import org.abdat.syncboard.session.application.HostGameHooks
import org.abdat.syncboard.session.application.LeaveSessionUseCase
import org.abdat.syncboard.session.application.ObserveBoardSessionUseCase
import org.abdat.syncboard.session.application.ObserveLiveStrokesUseCase
import org.abdat.syncboard.session.application.ObserveSessionNoticesUseCase
import org.abdat.syncboard.session.application.RemovePeerUseCase
import org.abdat.syncboard.session.application.SendLiveEventUseCase
import org.abdat.syncboard.session.application.SessionRepository
import org.abdat.syncboard.session.data.FakeDeviceRepository
import org.abdat.syncboard.session.data.FakeSessionRepository
import org.abdat.syncboard.session.domain.DisplayName
import org.abdat.syncboard.session.domain.GameMessage
import org.abdat.syncboard.session.domain.GamePhase
import org.abdat.syncboard.session.domain.GameSettingsWire
import org.abdat.syncboard.session.domain.Peer
import org.abdat.syncboard.session.domain.PublicGameState
import org.abdat.syncboard.session.domain.ScoreLine
import org.abdat.syncboard.session.domain.SessionName
import org.abdat.syncboard.session.domain.SessionRole

@OptIn(ExperimentalCoroutinesApi::class)
class GameViewModelTest {

    private val boards = InMemoryBoardRepository(now = { 0L }, seed = false)
    private val sessions = FakeSessionRepository(
        FakeDeviceRepository("Test device"),
        now = { 0L },
        timing = FakeSessionRepository.Timing(dropAfterMillis = 1_000_000_000),
        boards = boards,
    )
    private val navigator = Navigator()
    private val assets = InMemoryAssetStore()
    private val store = ViewModelStore()
    private val activeGame = ActiveGame()

    private val noopHooks = object : HostGameHooks {
        override fun admitted(peer: Peer) {}
        override fun left(peerId: PeerId) {}
        override fun removed(peerId: PeerId) {}
        override fun received(from: Peer, message: GameMessage) {}
    }

    private val fakeDecks = object : GameDecks {
        override fun observeDecks() = flowOf(
            listOf(DeckSummary("builtin-en", "English", 40, isBuiltIn = true, language = "English"))
        )
        override suspend fun objects(id: String) = emptyList<GameObject>()
        override suspend fun getDeck(id: String): Deck? = null
        override suspend fun create(name: String, objects: List<GameObject>): Result<Deck> =
            Result.success(Deck("custom", name, objects))
        override suspend fun addObjects(deckId: String, newObjects: List<GameObject>): Result<Deck> =
            Result.success(Deck(deckId, "custom", newObjects))
        override suspend fun removeObjects(deckId: String, keys: Set<String>): Result<Deck> =
            Result.success(Deck(deckId, "custom", emptyList()))
        override suspend fun delete(deckId: String) = Result.success(Unit)
        override suspend fun importImage(bytes: ByteArray): Result<String> = Result.success("asset-1")
    }

    private val fakeSettingsStore = object : GameSettingsStore {
        override val settings = kotlinx.coroutines.flow.MutableStateFlow(GameSettings())
        override suspend fun get() = settings.value
        override suspend fun update(settings: GameSettings) { this.settings.value = settings }
        override suspend fun setRounds(rounds: Int) { settings.value = settings.value.copy(rounds = rounds) }
        override suspend fun setSeconds(seconds: Int) { settings.value = settings.value.copy(seconds = seconds) }
        override suspend fun setDeck(deckId: String) { settings.value = settings.value.copy(deck = deckId) }
        override suspend fun setHostPlays(hostPlays: Boolean) { settings.value = settings.value.copy(hostPlays = hostPlays) }
    }

    @BeforeTest
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @AfterTest
    fun tearDown() {
        store.clear()
        Dispatchers.resetMain()
    }

    private fun liveTest(block: suspend TestScope.() -> Unit) = runTest {
        try {
            block()
        } finally {
            store.clear()
        }
    }

    private fun TestScope.createViewModel(
        route: Route.Game,
        sessionsRepo: SessionRepository = sessions,
    ): GameViewModel {
        val useCases = GameScreenUseCases(
            observeGame = ObserveGameUseCase(sessionsRepo, activeGame, now = { 0L }),
            sendGuess = SendGuessUseCase(sessionsRepo, activeGame),
            chooseWord = ChooseWordUseCase(sessionsRepo, activeGame),
            requestClear = RequestClearUseCase(sessionsRepo, activeGame),
            gameHost = GameHostUseCases(activeGame, fakeSettingsStore, RemovePeerUseCase(sessionsRepo)),
            observeBoard = ObserveBoardUseCase(boards),
            observeBoardSession = ObserveBoardSessionUseCase(sessionsRepo),
            observeLiveStrokes = ObserveLiveStrokesUseCase(sessionsRepo),
            sendLiveEvent = SendLiveEventUseCase(sessionsRepo),
            observeNotices = ObserveSessionNoticesUseCase(sessionsRepo),
            addItem = AddItemUseCase(boards),
            eraseItems = EraseItemsUseCase(boards),
            applyEdit = ApplyEditUseCase(boards),
            leaveSession = LeaveSessionUseCase(sessionsRepo),
            decks = fakeDecks,
            assets = assets,
        )
        val vm = ViewModelProvider.create(
            store,
            viewModelFactory { initializer { GameViewModel(route, useCases, navigator, now = { 0L }) } },
        )[GameViewModel::class]
        backgroundScope.launch { vm.state.collect {} }
        runCurrent()
        return vm
    }

    @Test
    fun `the drawer can draw and a guesser cannot`() = liveTest {
        val session = sessions.join(SessionId("physics-2b")).getOrThrow()
        val myPeerId = sessions.observeBoardSession(session.id).first().localPeerId

        val route = Route.Game(session.id, session.boardId)
        val vm = createViewModel(route)
        runCurrent()

        val otherPeerId = PeerId("other-peer")

        // 1. Script public game state with me as the drawer
        val wireSettings = GameSettingsWire(rounds = 8, seconds = 60, deck = "builtin-en", hostPlays = true)
        val drawerState = PublicGameState(
            phase = GamePhase.Round,
            settings = wireSettings,
            round = 1,
            remaining = 60_000L,
            drawer = myPeerId,
            hint = "___",
            scores = listOf(
                ScoreLine(myPeerId, DisplayName.parse("Me").getOrThrow(), 0, true),
                ScoreLine(otherPeerId, DisplayName.parse("Other").getOrThrow(), 0, true),
            ),
            feed = emptyList(),
        )
        sessions.scriptedGame.emit(GameMessage.State(drawerState))
        sessions.scriptedGame.emit(GameMessage.Secret(1, "cat", null))
        runCurrent()

        assertTrue(vm.state.value.isDrawer)

        // Drawer draws a stroke
        vm.onAction(GameAction.StrokeDrawn(listOf(Point(50f, 50f), Point(100f, 100f))))
        runCurrent()

        val itemsAfterDrawer = boards.observeBoard(session.boardId).first().items
        assertEquals(1, itemsAfterDrawer.size)
        assertTrue(itemsAfterDrawer.first() is FreehandStroke)

        // 2. Script public game state with other peer as drawer (so I am a guesser)
        val guesserState = drawerState.copy(drawer = otherPeerId)
        sessions.scriptedGame.emit(GameMessage.State(guesserState))
        runCurrent()

        assertFalse(vm.state.value.isDrawer)

        // Guesser attempts to draw a stroke
        vm.onAction(GameAction.StrokeDrawn(listOf(Point(200f, 200f), Point(300f, 300f))))
        runCurrent()

        val itemsAfterGuesser = boards.observeBoard(session.boardId).first().items
        assertEquals(1, itemsAfterGuesser.size) // Unchanged!
    }

    @Test
    fun `the guess field is disabled for 1 s after a send`() = liveTest {
        val session = sessions.join(SessionId("physics-2b")).getOrThrow()
        val myPeerId = sessions.observeBoardSession(session.id).first().localPeerId

        val route = Route.Game(session.id, session.boardId)
        val vm = createViewModel(route)
        runCurrent()

        val otherPeerId = PeerId("other-drawer")

        // Set up round with other peer as drawer -> local peer is guesser
        val wireSettings = GameSettingsWire(rounds = 8, seconds = 60, deck = "builtin-en", hostPlays = true)
        val roundState = PublicGameState(
            phase = GamePhase.Round,
            settings = wireSettings,
            round = 1,
            remaining = 60_000L,
            drawer = otherPeerId,
            hint = "___",
            scores = listOf(
                ScoreLine(myPeerId, DisplayName.parse("Me").getOrThrow(), 0, true),
                ScoreLine(otherPeerId, DisplayName.parse("Drawer").getOrThrow(), 0, true),
            ),
            feed = emptyList(),
        )
        sessions.scriptedGame.emit(GameMessage.State(roundState))
        runCurrent()

        assertTrue(vm.state.value.isGuessFieldEnabled)

        // Type and send guess
        vm.onAction(GameAction.GuessTextChanged("elephant"))
        runCurrent()
        assertEquals("elephant", vm.state.value.guessText)

        vm.onAction(GameAction.SendGuess)
        runCurrent()

        // Guess text cleared and field disabled
        assertEquals("", vm.state.value.guessText)
        assertFalse(vm.state.value.isGuessFieldEnabled)

        // Still disabled after 500 ms
        advanceTimeBy(500)
        runCurrent()
        assertFalse(vm.state.value.isGuessFieldEnabled)

        // Enabled again after 1000 ms total
        advanceTimeBy(600)
        runCurrent()
        assertTrue(vm.state.value.isGuessFieldEnabled)
    }

    @Test
    fun `a hosts Start is disabled below 2 players`() = liveTest {
        val hostSessions = FakeSessionRepository(
            FakeDeviceRepository("Test device"),
            now = { 0L },
            timing = FakeSessionRepository.Timing(hostStartMillis = 0, dropAfterMillis = 1_000_000_000),
            boards = boards,
            hostScope = backgroundScope,
        )
        var attachedHost: GameHost? = null
        val session = hostSessions.hostGame(SessionName.parse("Game").getOrThrow(), null) { hostedGame ->
            GameHost(
                hostedGame = hostedGame,
                decks = fakeDecks,
                activeGame = activeGame,
                initialSettings = GameSettings(hostPlays = true),
                now = { 0L },
            ).also { attachedHost = it }
        }.getOrThrow()
        val gameHost = requireNotNull(attachedHost)

        val route = Route.Game(session.id, session.boardId)
        val vm = createViewModel(route, sessionsRepo = hostSessions)
        runCurrent()

        assertEquals(GamePhase.Lobby, vm.state.value.phase)
        assertFalse(vm.state.value.canStart)
        assertEquals("Waiting for at least 2 players", vm.state.value.startDisabledReason)

        // 2. Second player joins (host + 1 student = 2 players)
        val studentPeer = Peer(PeerId("student-1"), DisplayName.parse("Student").getOrThrow(), SessionRole.Student, canDraw = false, presenceSlot = 1)
        gameHost.admitted(studentPeer)
        runCurrent()

        assertTrue(vm.state.value.canStart)
        assertNull(vm.state.value.startDisabledReason)
    }

    @Test
    fun `stroke points outside frame are clamped to 1000x1000`() = liveTest {
        val session = sessions.join(SessionId("physics-2b")).getOrThrow()
        val myPeerId = sessions.observeBoardSession(session.id).first().localPeerId

        val route = Route.Game(session.id, session.boardId)
        val vm = createViewModel(route)
        runCurrent()

        val state = PublicGameState(
            phase = GamePhase.Round,
            settings = GameSettingsWire(8, 60, "builtin-en", true),
            round = 1,
            remaining = 60_000L,
            drawer = myPeerId,
            hint = "___",
            scores = listOf(ScoreLine(myPeerId, DisplayName.parse("Me").getOrThrow(), 0, true)),
            feed = emptyList(),
        )
        sessions.scriptedGame.emit(GameMessage.State(state))
        runCurrent()

        // Draw stroke with out-of-bounds coordinates
        vm.onAction(GameAction.StrokeDrawn(listOf(Point(-50f, 1200f), Point(500f, 500f))))
        runCurrent()

        val stroke = boards.observeBoard(session.boardId).first().items.firstOrNull() as? FreehandStroke
        assertNotNull(stroke)
        assertEquals(Point(0f, 1000f), stroke.points[0])
        assertEquals(Point(500f, 500f), stroke.points[1])
    }

    @Test
    fun `vm reflects choosing phase and allows drawer to type and submit custom word`() = liveTest {
        val session = sessions.join(SessionId("physics-2b")).getOrThrow()
        val myPeerId = sessions.observeBoardSession(session.id).first().localPeerId

        val route = Route.Game(session.id, session.boardId)
        val vm = createViewModel(route)
        runCurrent()

        val state = PublicGameState(
            phase = GamePhase.Choosing,
            settings = GameSettingsWire(rounds = 5, seconds = 60, deck = "builtin-en", hostPlays = true, customWords = true),
            round = 1,
            remaining = 15_000L,
            drawer = myPeerId,
            hint = null,
            scores = listOf(ScoreLine(myPeerId, DisplayName.parse("Me").getOrThrow(), 0, true)),
            feed = emptyList(),
        )
        sessions.scriptedGame.emit(GameMessage.State(state))
        runCurrent()

        assertTrue(vm.state.value.isChoosing)
        assertTrue(vm.state.value.canChooseWord)
        assertTrue(vm.state.value.isDrawer)
        assertFalse(vm.state.value.isGuessFieldEnabled)

        vm.onAction(GameAction.CustomWordInputChanged("Dolphin"))
        runCurrent()
        assertEquals("Dolphin", vm.state.value.customWordInput)

        vm.onAction(GameAction.SubmitCustomWord)
        runCurrent()
        assertEquals("", vm.state.value.customWordInput)
    }

    @Test
    fun `vm reflects choosing phase for guesser with canChooseWord false`() = liveTest {
        val session = sessions.join(SessionId("physics-2b")).getOrThrow()
        val myPeerId = sessions.observeBoardSession(session.id).first().localPeerId
        val otherPeerId = PeerId("drawer-peer")

        val route = Route.Game(session.id, session.boardId)
        val vm = createViewModel(route)
        runCurrent()

        val state = PublicGameState(
            phase = GamePhase.Choosing,
            settings = GameSettingsWire(rounds = 5, seconds = 60, deck = "builtin-en", hostPlays = true, customWords = true),
            round = 1,
            remaining = 15_000L,
            drawer = otherPeerId,
            hint = null,
            scores = listOf(
                ScoreLine(myPeerId, DisplayName.parse("Me").getOrThrow(), 0, true),
                ScoreLine(otherPeerId, DisplayName.parse("Artist").getOrThrow(), 0, true),
            ),
            feed = emptyList(),
        )
        sessions.scriptedGame.emit(GameMessage.State(state))
        runCurrent()

        assertTrue(vm.state.value.isChoosing)
        assertFalse(vm.state.value.canChooseWord)
        assertFalse(vm.state.value.isDrawer)
        assertFalse(vm.state.value.isGuessFieldEnabled)
        assertEquals("Artist", vm.state.value.drawerName)
    }

    @Test
    fun `vm handles SetCustomWords action in lobby`() = liveTest {
        val hostSessions = FakeSessionRepository(
            FakeDeviceRepository("Test device"),
            now = { 0L },
            timing = FakeSessionRepository.Timing(hostStartMillis = 0, dropAfterMillis = 1_000_000_000),
            boards = boards,
            hostScope = backgroundScope,
        )
        var attachedHost: GameHost? = null
        val session = hostSessions.hostGame(SessionName.parse("Game").getOrThrow(), null) { hostedGame ->
            GameHost(
                hostedGame = hostedGame,
                decks = fakeDecks,
                activeGame = activeGame,
                initialSettings = GameSettings(hostPlays = true),
                now = { 0L },
            ).also { attachedHost = it }
        }.getOrThrow()
        activeGame.registerHost(requireNotNull(attachedHost))

        val route = Route.Game(session.id, session.boardId)
        val vm = createViewModel(route, sessionsRepo = hostSessions)
        runCurrent()

        vm.onAction(GameAction.SetCustomWords(true))
        runCurrent()

        assertEquals(true, fakeSettingsStore.settings.value.customWords)
    }

    @Test
    fun `available decks expose language metadata`() = runTest {
        val route = Route.Game(SessionId("s1"), BoardId("b1"))
        val vm = createViewModel(route)
        runCurrent()

        val deck = vm.state.value.availableDecks.firstOrNull { it.id == "builtin-en" }
        assertNotNull(deck)
        assertEquals("English", deck.language)
    }
}
