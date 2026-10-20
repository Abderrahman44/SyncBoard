package org.abdat.syncboard.game.application

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.abdat.syncboard.board.data.InMemoryBoardRepository
import org.abdat.syncboard.game.data.BuiltInDecks
import org.abdat.syncboard.game.domain.Deck
import org.abdat.syncboard.game.domain.DeckSummary
import org.abdat.syncboard.game.domain.GameObject
import org.abdat.syncboard.game.domain.GameSettings
import org.abdat.syncboard.game.domain.GameView
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.InvalidText
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.kernel.SessionId
import org.abdat.syncboard.session.application.DeviceRepository
import org.abdat.syncboard.session.application.RemovePeerUseCase
import org.abdat.syncboard.session.data.FakeDeviceRepository
import org.abdat.syncboard.session.data.FakeSessionRepository
import org.abdat.syncboard.session.domain.BoardSession
import org.abdat.syncboard.session.domain.ConnectionStatus
import org.abdat.syncboard.session.domain.DisplayName
import org.abdat.syncboard.session.domain.GameMessage
import org.abdat.syncboard.session.domain.GamePhase
import org.abdat.syncboard.session.domain.GameSettingsWire
import org.abdat.syncboard.session.domain.InvalidPin
import org.abdat.syncboard.session.domain.Peer
import org.abdat.syncboard.session.domain.PublicGameState
import org.abdat.syncboard.session.domain.Session
import org.abdat.syncboard.session.domain.SessionError
import org.abdat.syncboard.session.domain.SessionKind
import org.abdat.syncboard.session.domain.SessionName
import org.abdat.syncboard.session.domain.SessionPin
import org.abdat.syncboard.session.domain.SessionRole

class GameUseCasesTest {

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

    private val devices = FakeDeviceRepository("Host Device")
    private val sessions = FakeSessionRepository(
        devices,
        now = { 0L },
        FakeSessionRepository.Timing(hostStartMillis = 10, studentJoinEveryMillis = 100, dropAfterMillis = 1_000_000_000),
    )
    private val decks = FakeGameDecks()
    private val settingsStore = FakeGameSettingsStore(GameSettings(rounds = 5, seconds = 60, deck = "builtin-fr", hostPlays = false))
    private val activeGame = ActiveGame()
    private val removePeerUseCase = RemovePeerUseCase(sessions)

    private val hostGameUseCase = HostGameUseCase(
        sessions = sessions,
        decks = decks,
        settingsStore = settingsStore,
        activeGame = activeGame,
    )
    private val observeGameUseCase = ObserveGameUseCase(
        sessions = sessions,
        activeGame = activeGame,
    )
    private val sendGuessUseCase = SendGuessUseCase(
        sessions = sessions,
        activeGame = activeGame,
    )
    private val requestClearUseCase = RequestClearUseCase(
        sessions = sessions,
        activeGame = activeGame,
    )
    private val gameHostUseCases = GameHostUseCases(
        activeGame = activeGame,
        settingsStore = settingsStore,
        removePeerUseCase = removePeerUseCase,
    )

    @Test
    fun `host game with blank name fails`() = runTest {
        val result = hostGameUseCase("   ", "1234")
        assertTrue(result.isFailure)
        val error = assertIs<InvalidText>(result.exceptionOrNull())
        assertEquals(InvalidText.Reason.Blank, error.reason)
    }

    @Test
    fun `host game with invalid PIN fails`() = runTest {
        val result = hostGameUseCase("Game Room", "12")
        assertTrue(result.isFailure)
        val error = assertIs<InvalidPin>(result.exceptionOrNull())
        assertEquals(InvalidPin.Reason.TooShort, error.reason)
    }

    @Test
    fun `host game starts session and registers host with active game`() = runTest {
        val result = hostGameUseCase("Draw and Guess", "1234")
        assertTrue(result.isSuccess)
        val session = result.getOrThrow()
        assertEquals(SessionKind.Game, session.kind)
        assertEquals("Draw and Guess", session.name.value)
        assertNotNull(activeGame.host.value)
    }

    @Test
    fun `observe game as host emits host view`() = runTest {
        val session = hostGameUseCase("Draw and Guess").getOrThrow()
        val hostView = observeGameUseCase(session.id).first()
        assertEquals(GamePhase.Lobby, hostView.phase)
        assertEquals("builtin-fr", hostView.settings.deck)
        assertEquals(5, hostView.settings.rounds)
    }

    @Test
    fun `observe game as student reduces incoming state and feed`() = runTest {
        val joined = sessions.join(SessionId("physics-2b")).getOrThrow()
        val latestView = MutableStateFlow(GameView())
        val job = launch {
            observeGameUseCase(joined.id).collect { latestView.value = it }
        }
        runCurrent()
        assertEquals(GamePhase.Lobby, latestView.value.phase)

        // Scripted state arrives
        val state = PublicGameState(
            phase = GamePhase.Round,
            settings = GameSettingsWire(8, 60, "builtin-en", false),
            round = 1,
            remaining = 30_000L,
            drawer = PeerId("other"),
            hint = "___",
            scores = emptyList(),
            feed = emptyList(),
        )
        sessions.scriptedGame.emit(GameMessage.State(state))
        runCurrent()

        assertEquals(GamePhase.Round, latestView.value.phase)
        assertEquals(1, latestView.value.round)
        assertEquals("___", latestView.value.hint)
        assertFalse(latestView.value.isDrawer)

        job.cancel()
    }

    @Test
    fun `student calling game host use cases fails with NotHost`() = runTest {
        val studentSession = BoardSession(
            session = Session(
                id = SessionId("game-1"),
                name = SessionName.parse("Game 1").getOrThrow(),
                hostName = DisplayName.parse("Teacher").getOrThrow(),
                participantCount = 2,
                address = devices.localDevice().address,
                boardId = BoardId("board-1"),
                studentsCanDraw = false,
                kind = SessionKind.Game,
            ),
            role = SessionRole.Student,
            localPeerId = PeerId("student-1"),
            connection = ConnectionStatus.Live(2),
            peers = listOf(
                Peer(PeerId("host"), DisplayName.parse("Teacher").getOrThrow(), SessionRole.Host, canDraw = true, presenceSlot = 0),
                Peer(PeerId("student-1"), DisplayName.parse("Alice").getOrThrow(), SessionRole.Student, canDraw = false, presenceSlot = 1, isLocal = true),
            ),
        )

        val configResult = gameHostUseCases.configure(studentSession, GameSettings())
        assertIs<SessionError.NotHost>(configResult.exceptionOrNull())

        val startResult = gameHostUseCases.start(studentSession)
        assertIs<SessionError.NotHost>(startResult.exceptionOrNull())

        val skipResult = gameHostUseCases.skip(studentSession)
        assertIs<SessionError.NotHost>(skipResult.exceptionOrNull())

        val endResult = gameHostUseCases.end(studentSession)
        assertIs<SessionError.NotHost>(endResult.exceptionOrNull())

        val playAgainResult = gameHostUseCases.playAgain(studentSession)
        assertIs<SessionError.NotHost>(playAgainResult.exceptionOrNull())

        val removeResult = gameHostUseCases.removePeer(studentSession, PeerId("other"))
        assertIs<SessionError.NotHost>(removeResult.exceptionOrNull())
    }

    @Test
    fun `host calling game host use cases updates settings and controls game host`() = runTest {
        val session = hostGameUseCase("Draw and Guess").getOrThrow()
        val hostSession = sessions.observeBoardSession(session.id).first()

        val newSettings = GameSettings(rounds = 10, seconds = 90, deck = "builtin-ar", hostPlays = true)
        val configResult = gameHostUseCases.configure(hostSession, newSettings)
        assertTrue(configResult.isSuccess)
        assertEquals(10, settingsStore.get().rounds)
        assertEquals("builtin-ar", settingsStore.get().deck)

        assertTrue(gameHostUseCases.start(hostSession).isSuccess)
        assertTrue(gameHostUseCases.skip(hostSession).isSuccess)
        assertTrue(gameHostUseCases.end(hostSession).isSuccess)
        assertTrue(gameHostUseCases.playAgain(hostSession).isSuccess)
    }

    @Test
    fun `send guess as student sends to session`() = runTest {
        val joined = sessions.join(SessionId("physics-2b")).getOrThrow()
        val studentSession = sessions.observeBoardSession(joined.id).first()

        // Blank guess is ignored
        sendGuessUseCase(studentSession, "   ")
        assertTrue(sessions.sentGame.value.isEmpty())

        // Non-blank guess is sent
        sendGuessUseCase(studentSession, " elephant ")
        assertEquals(1, sessions.sentGame.value.size)
        assertEquals(GameMessage.Guess("elephant"), sessions.sentGame.value.first().second)
    }

    @Test
    fun `request clear as student sends clear message`() = runTest {
        val joined = sessions.join(SessionId("physics-2b")).getOrThrow()
        val studentSession = sessions.observeBoardSession(joined.id).first()

        requestClearUseCase(studentSession)
        assertEquals(1, sessions.sentGame.value.size)
        assertEquals(GameMessage.ClearRequest, sessions.sentGame.value.first().second)
    }
}
