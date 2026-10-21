package org.abdat.syncboard.game.application

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.abdat.syncboard.game.data.BuiltInDecks
import org.abdat.syncboard.game.domain.Deck
import org.abdat.syncboard.game.domain.DeckSummary
import org.abdat.syncboard.game.domain.GameObject
import org.abdat.syncboard.game.domain.GameSettings
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.session.application.HostedGame
import org.abdat.syncboard.session.domain.DisplayName
import org.abdat.syncboard.session.domain.GameMessage
import org.abdat.syncboard.session.domain.GamePhase
import org.abdat.syncboard.session.domain.GameSettingsWire
import org.abdat.syncboard.session.domain.Peer
import org.abdat.syncboard.session.domain.SessionRole

class GameHostTest {

    private class FakeHostedGame(
        override val hostPeer: Peer,
        override val scope: CoroutineScope,
    ) : HostedGame {
        val sent = mutableListOf<Pair<PeerId, GameMessage>>()
        val broadcasts = mutableListOf<GameMessage>()
        var drawer: PeerId? = null
        var clearCount = 0

        override suspend fun send(to: PeerId, message: GameMessage) {
            sent += to to message
        }

        override suspend fun broadcast(message: GameMessage) {
            broadcasts += message
        }

        override suspend fun setOnlyDrawer(drawer: PeerId?) {
            this.drawer = drawer
        }

        override suspend fun clearDrawing() {
            clearCount++
        }
    }

    private class FakeGameDecks(
        private val customDecks: Map<String, List<GameObject>> = emptyMap(),
    ) : GameDecks {
        override fun observeDecks(): Flow<List<DeckSummary>> = flowOf(emptyList())
        override suspend fun objects(id: String): List<GameObject>? =
            BuiltInDecks.get(id)?.objects ?: customDecks[id]
        override suspend fun getDeck(id: String): Deck? = null
        override suspend fun create(name: String, objects: List<GameObject>): Result<Deck> =
            Result.failure(UnsupportedOperationException())
        override suspend fun addObjects(deckId: String, newObjects: List<GameObject>): Result<Deck> =
            Result.failure(UnsupportedOperationException())
        override suspend fun removeObjects(deckId: String, keys: Set<String>): Result<Deck> =
            Result.failure(UnsupportedOperationException())
        override suspend fun delete(deckId: String): Result<Unit> = Result.success(Unit)
        override suspend fun importImage(bytes: ByteArray): Result<String> = Result.success("hash")
    }

    private val hostPeer = Peer(PeerId("host-1"), DisplayName.parse("Teacher").getOrThrow(), SessionRole.Host, canDraw = true, presenceSlot = 0, isLocal = true)
    private val student1 = Peer(PeerId("student-1"), DisplayName.parse("Alice").getOrThrow(), SessionRole.Student, canDraw = false, presenceSlot = 1)
    private val student2 = Peer(PeerId("student-2"), DisplayName.parse("Bob").getOrThrow(), SessionRole.Student, canDraw = false, presenceSlot = 2)

    @Test
    fun `game host starts round runs effects in order and registers in active game`() = runTest {
        val testScope = TestScope()
        val hostedGame = FakeHostedGame(hostPeer, testScope)
        val decks = FakeGameDecks()
        val activeGame = ActiveGame()
        var clock = 1_000L

        val host = GameHost(
            hostedGame = hostedGame,
            decks = decks,
            activeGame = activeGame,
            initialSettings = GameSettings(rounds = 3, seconds = 60, hostPlays = false),
            random = Random(123),
            now = { clock },
        )

        testScope.runCurrent()
        assertNotNull(activeGame.status.value)
        assertEquals("lobby", activeGame.status.value?.phase)

        // Admit two students
        host.admitted(student1)
        host.admitted(student2)
        testScope.runCurrent()

        // Start game
        host.start()
        testScope.runCurrent()

        // Verify effects executed in order:
        // 1. Clear drawing
        assertEquals(1, hostedGame.clearCount)
        // 2. Set drawer
        assertNotNull(hostedGame.drawer)
        // 3. Secret sent to drawer (student, not broadcast)
        val secretMessage = hostedGame.sent.firstOrNull { it.second is GameMessage.Secret }
        assertNotNull(secretMessage)
        assertEquals(hostedGame.drawer, secretMessage.first)

        // 4. State broadcasted
        val stateBroadcast = hostedGame.broadcasts.lastOrNull { it is GameMessage.State }
        assertNotNull(stateBroadcast)

        // Active game updated
        assertEquals("round", activeGame.status.value?.phase)
        assertEquals(1, activeGame.status.value?.round)

        // Scope ends: activeGame is cleared
        testScope.cancel()
        testScope.runCurrent()
        assertNull(activeGame.status.value)
    }

    @Test
    fun `host can guess when host plays is true`() = runTest {
        val testScope = TestScope()
        val hostedGame = FakeHostedGame(hostPeer, testScope)
        val testObjects = listOf(GameObject("apple"))
        val decks = FakeGameDecks(mapOf("test-deck" to testObjects))
        val activeGame = ActiveGame()
        var clock = 10_000L

        val pickStudentRandom = object : Random() {
            override fun nextBits(bitCount: Int): Int = 0
            override fun nextInt(until: Int): Int = until - 1
        }

        val host = GameHost(
            hostedGame = hostedGame,
            decks = decks,
            activeGame = activeGame,
            initialSettings = GameSettings(rounds = 1, seconds = 60, deck = "test-deck", hostPlays = true),
            random = pickStudentRandom,
            now = { clock },
        )

        host.admitted(student1)
        testScope.runCurrent()
        host.start()
        testScope.runCurrent()

        assertEquals(student1.id, hostedGame.drawer)

        // Host submits correct guess
        clock += 5_000L
        host.guess("apple")
        testScope.runCurrent()

        // Phase moves to Reveal
        val view = host.view.value
        assertEquals(GamePhase.Reveal, view.phase)
        assertNotNull(view.reveal)
        assertEquals("apple", view.reveal?.name)
        assertEquals(hostPeer.id, view.reveal?.guesser)
    }
}
