package org.abdat.syncboard.game.application

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.abdat.syncboard.board.domain.TestItems.stroke
import org.abdat.syncboard.game.data.BuiltInDecks
import org.abdat.syncboard.game.domain.Deck
import org.abdat.syncboard.game.domain.DeckSummary
import org.abdat.syncboard.game.domain.GameObject
import org.abdat.syncboard.game.domain.GameSettings
import org.abdat.syncboard.game.domain.GameView
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.session.application.HostGameHooks
import org.abdat.syncboard.session.data.SyncHarness
import org.abdat.syncboard.session.domain.FeedEntryKind
import org.abdat.syncboard.session.domain.GameMessage
import org.abdat.syncboard.session.domain.GamePhase
import org.abdat.syncboard.session.domain.Peer
import org.abdat.syncboard.session.domain.PublicGameState
import org.abdat.syncboard.session.domain.SessionKind

class GameSessionTest {

    private class TestDecks : GameDecks {
        override fun observeDecks(): Flow<List<DeckSummary>> = flowOf(BuiltInDecks.all.map {
            DeckSummary(it.id, it.name, it.objects.size, it.isBuiltIn)
        })
        override suspend fun objects(id: String): List<GameObject>? = BuiltInDecks.get(id)?.objects
        override suspend fun getDeck(id: String): Deck? = BuiltInDecks.get(id)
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

    @Test
    fun `three rounds played by non-playing host and three students over in-memory network`() = runTest {
        var hostHooks: HostGameHooks? = null
        val proxyHooks = object : HostGameHooks {
            override fun admitted(peer: Peer) { hostHooks?.admitted(peer) }
            override fun left(peerId: PeerId) { hostHooks?.left(peerId) }
            override fun removed(peerId: PeerId) { hostHooks?.removed(peerId) }
            override fun received(from: Peer, message: GameMessage) { hostHooks?.received(from, message) }
        }

        val h = SyncHarness(this, seed = 42, kind = SessionKind.Game, studentsCanDraw = false, hooks = proxyHooks)
        h.startHost()

        val decks = TestDecks()
        val activeGame = ActiveGame()
        val settings = GameSettings(rounds = 3, seconds = 60, deck = BuiltInDecks.ID_EN, hostPlays = false)

        val gameHost = GameHost(
            hostedGame = h.host.asHostedGame(),
            decks = decks,
            activeGame = activeGame,
            initialSettings = settings,
            random = Random(12345),
            now = h.now,
        )
        hostHooks = gameHost

        // 3 students join
        val s1 = h.addStudent("alice")
        val s2 = h.addStudent("bob")
        val s3 = h.addStudent("charlie")
        val students = listOf(s1, s2, s3)
        h.advance(200)

        // Observe views and collect received messages for each student
        val sViews = mutableMapOf<String, MutableStateFlow<GameView>>()
        val receivedSecrets = mutableMapOf<String, MutableList<GameMessage.Secret>>()
        val receivedStates = mutableMapOf<String, MutableList<PublicGameState>>()

        for (s in students) {
            val viewFlow = MutableStateFlow(GameView())
            sViews[s.label] = viewFlow
            val secretsList = mutableListOf<GameMessage.Secret>()
            receivedSecrets[s.label] = secretsList
            val statesList = mutableListOf<PublicGameState>()
            receivedStates[s.label] = statesList

            val reducer = GameViewReducer(s.peerId)
            backgroundScope.launch {
                s.session!!.gameMessages.collect { msg ->
                    viewFlow.update { reducer.reduceMessage(it, msg, h.now()) }
                    when (msg) {
                        is GameMessage.Secret -> secretsList += msg
                        is GameMessage.State -> statesList += msg.state
                        else -> Unit
                    }
                }
            }
        }
        h.advance(100)

        // Host starts the game
        gameHost.start()
        h.advance(200)

        val hostView = gameHost.view
        val drawersEncountered = mutableSetOf<PeerId>()

        // Play 3 rounds
        for (round in 1..3) {
            assertEquals(GamePhase.Round, hostView.value.phase)
            assertEquals(round, hostView.value.round)

            val currentDrawerId = hostView.value.drawer
            assertNotNull(currentDrawerId)
            drawersEncountered += currentDrawerId

            val drawerDevice = students.first { it.peerId == currentDrawerId }
            val guessers = students.filter { it.peerId != currentDrawerId }

            // 1. Board is empty at round start on every student
            for (s in students) {
                assertTrue(s.items().isEmpty(), "Board must be empty at start of round $round for ${s.label}")
            }

            // 2. Only drawer receives secret for this round
            val drawerSecretsThisRound = receivedSecrets[drawerDevice.label]!!.filter { it.round == round }
            assertEquals(1, drawerSecretsThisRound.size, "Drawer must receive exactly 1 secret for round $round")
            val secretObjName = drawerSecretsThisRound.first().name

            for (guesser in guessers) {
                val guesserSecretsThisRound = receivedSecrets[guesser.label]!!.filter { it.round == round }
                assertTrue(guesserSecretsThisRound.isEmpty(), "Guesser ${guesser.label} must not receive a secret for round $round")
                assertNull(sViews[guesser.label]!!.value.secret, "Guesser view secret must be null for ${guesser.label}")
            }

            // 3. No public state during the round contains the secret object
            for (s in students) {
                val roundStates = receivedStates[s.label]!!.filter { it.phase == GamePhase.Round && it.round == round }
                for (state in roundStates) {
                    assertNull(state.reveal, "State during round must not have reveal for ${s.label}")
                    assertFalse(state.hint.orEmpty().contains(secretObjName, ignoreCase = true), "State hint must not reveal object name")
                }
            }

            // 4. Drawer draws a stroke, which reaches every student
            drawerDevice.add { id -> stroke(id.value) }
            h.advance(200)

            for (s in students) {
                assertEquals(1, s.items().size, "Drawer stroke must reach student ${s.label}")
            }

            // 5. Correct guess scores and moves to Reveal
            val firstGuesser = guessers.first()
            firstGuesser.session!!.sendGame(GameMessage.Guess(secretObjName))
            h.advance(200)

            assertEquals(GamePhase.Reveal, hostView.value.phase)
            for (s in students) {
                assertEquals(GamePhase.Reveal, sViews[s.label]!!.value.phase)
            }

            val reveal = hostView.value.reveal
            assertNotNull(reveal)
            assertEquals(secretObjName, reveal.name)
            assertEquals(org.abdat.syncboard.session.domain.RoundOutcome.Guessed, reveal.outcome)
            assertEquals(firstGuesser.peerId, reveal.guesser)
            assertTrue((reveal.points ?: 0) > 0, "Guesser must earn points")
            assertEquals(50, reveal.drawerPoints)

            // Wait through the Reveal phase (5 seconds) to move to the next round or podium
            h.advance(5_500)
        }

        // All 3 students drew exactly once
        assertEquals(3, drawersEncountered.size)

        // Game finished into Podium
        assertEquals(GamePhase.Podium, hostView.value.phase)
        for (s in students) {
            assertEquals(GamePhase.Podium, sViews[s.label]!!.value.phase)
        }

        // Final ranking and scores are identical on all four devices (host + 3 students)
        val hostScores = hostView.value.scores
        assertTrue(hostScores.isNotEmpty())
        for (s in students) {
            assertEquals(hostScores, sViews[s.label]!!.value.scores, "Scores on student ${s.label} must match host scores")
        }
    }

    @Test
    fun `drawer's choice custom word flow end-to-end over in-memory network`() = runTest {
        var hostHooks: HostGameHooks? = null
        val proxyHooks = object : HostGameHooks {
            override fun admitted(peer: Peer) { hostHooks?.admitted(peer) }
            override fun left(peerId: PeerId) { hostHooks?.left(peerId) }
            override fun removed(peerId: PeerId) { hostHooks?.removed(peerId) }
            override fun received(from: Peer, message: GameMessage) { hostHooks?.received(from, message) }
        }

        val h = SyncHarness(this, seed = 42, kind = SessionKind.Game, studentsCanDraw = false, hooks = proxyHooks)
        h.startHost()

        val decks = TestDecks()
        val activeGame = ActiveGame()
        val settings = GameSettings(rounds = 1, seconds = 60, deck = BuiltInDecks.ID_EN, hostPlays = false, customWords = true)

        val gameHost = GameHost(
            hostedGame = h.host.asHostedGame(),
            decks = decks,
            activeGame = activeGame,
            initialSettings = settings,
            random = Random(12345),
            now = h.now,
        )
        hostHooks = gameHost

        val s1 = h.addStudent("alice")
        val s2 = h.addStudent("bob")
        val students = listOf(s1, s2)
        h.advance(200)

        val sViews = mutableMapOf<String, MutableStateFlow<GameView>>()
        val receivedSecrets = mutableMapOf<String, MutableList<GameMessage.Secret>>()
        val receivedStates = mutableMapOf<String, MutableList<PublicGameState>>()

        for (s in students) {
            val viewFlow = MutableStateFlow(GameView())
            sViews[s.label] = viewFlow
            val secretsList = mutableListOf<GameMessage.Secret>()
            receivedSecrets[s.label] = secretsList
            val statesList = mutableListOf<PublicGameState>()
            receivedStates[s.label] = statesList

            val reducer = GameViewReducer(s.peerId)
            backgroundScope.launch {
                s.session!!.gameMessages.collect { msg ->
                    viewFlow.update { reducer.reduceMessage(it, msg, h.now()) }
                    when (msg) {
                        is GameMessage.Secret -> secretsList += msg
                        is GameMessage.State -> statesList += msg.state
                        else -> Unit
                    }
                }
            }
        }
        h.advance(100)

        // Host starts the game
        gameHost.start()
        h.advance(200)

        val hostView = gameHost.view
        // 1. Starts in Choosing phase
        assertEquals(GamePhase.Choosing, hostView.value.phase)
        assertEquals(1, hostView.value.round)

        val drawerId = hostView.value.drawer
        assertNotNull(drawerId)
        val drawerDevice = students.first { it.peerId == drawerId }
        val guesserDevice = students.first { it.peerId != drawerId }

        // 2. Both students receive state with phase Choosing
        for (s in students) {
            assertEquals(GamePhase.Choosing, sViews[s.label]!!.value.phase)
        }
        assertTrue(receivedSecrets[drawerDevice.label]!!.isEmpty())
        assertTrue(receivedSecrets[guesserDevice.label]!!.isEmpty())

        // 3. Drawer submits custom word "Galapagos"
        drawerDevice.session!!.sendGame(GameMessage.ChooseWord("Galapagos"))
        h.advance(200)

        // 4. Transitions to Round phase
        assertEquals(GamePhase.Round, hostView.value.phase)
        for (s in students) {
            assertEquals(GamePhase.Round, sViews[s.label]!!.value.phase)
        }

        // 5. Drawer receives secret with name and picture == null
        val drawerSecrets = receivedSecrets[drawerDevice.label]!!
        assertEquals(1, drawerSecrets.size)
        assertEquals("Galapagos", drawerSecrets.first().name)
        assertNull(drawerSecrets.first().picture)

        // Guesser must not receive secret
        assertTrue(receivedSecrets[guesserDevice.label]!!.isEmpty())
        assertNull(sViews[guesserDevice.label]!!.value.secret)

        // 6. Guesser sees hint but not the word
        val guesserState = sViews[guesserDevice.label]!!.value
        assertNotNull(guesserState.hint)
        assertFalse(guesserState.hint!!.contains("Galapagos", ignoreCase = true))

        // 7. Drawer draws stroke
        drawerDevice.add { id -> stroke(id.value) }
        h.advance(200)
        for (s in students) {
            assertEquals(1, s.items().size)
        }

        // 8. Guesser submits correct guess
        guesserDevice.session!!.sendGame(GameMessage.Guess("Galapagos"))
        h.advance(200)

        assertEquals(GamePhase.Reveal, hostView.value.phase)
        val reveal = hostView.value.reveal
        assertNotNull(reveal)
        assertEquals("Galapagos", reveal.name)
        assertEquals(org.abdat.syncboard.session.domain.RoundOutcome.Guessed, reveal.outcome)
        assertEquals(guesserDevice.peerId, reveal.guesser)
        assertTrue((reveal.points ?: 0) > 0)
        assertEquals(50, reveal.drawerPoints)

        // Advance through Reveal to Podium
        h.advance(5_500)
        assertEquals(GamePhase.Podium, hostView.value.phase)
    }

    @Test
    fun `drawer's choice selection timeout reassigns drawer to next player and resets timer`() = runTest {
        var hostHooks: HostGameHooks? = null
        val proxyHooks = object : HostGameHooks {
            override fun admitted(peer: Peer) { hostHooks?.admitted(peer) }
            override fun left(peerId: PeerId) { hostHooks?.left(peerId) }
            override fun removed(peerId: PeerId) { hostHooks?.removed(peerId) }
            override fun received(from: Peer, message: GameMessage) { hostHooks?.received(from, message) }
        }

        val h = SyncHarness(this, seed = 42, kind = SessionKind.Game, studentsCanDraw = false, hooks = proxyHooks)
        h.startHost()

        val decks = TestDecks()
        val activeGame = ActiveGame()
        val settings = GameSettings(rounds = 1, seconds = 60, deck = BuiltInDecks.ID_EN, hostPlays = false, customWords = true)

        val gameHost = GameHost(
            hostedGame = h.host.asHostedGame(),
            decks = decks,
            activeGame = activeGame,
            initialSettings = settings,
            random = Random(12345),
            now = h.now,
        )
        hostHooks = gameHost

        val s1 = h.addStudent("alice")
        val s2 = h.addStudent("bob")
        val students = listOf(s1, s2)
        h.advance(200)

        val sViews = mutableMapOf<String, MutableStateFlow<GameView>>()
        for (s in students) {
            val viewFlow = MutableStateFlow(GameView())
            sViews[s.label] = viewFlow
            val reducer = GameViewReducer(s.peerId)
            backgroundScope.launch {
                s.session!!.gameMessages.collect { msg ->
                    viewFlow.update { reducer.reduceMessage(it, msg, h.now()) }
                }
            }
        }
        h.advance(100)

        // Host starts the game
        gameHost.start()
        h.advance(200)

        val hostView = gameHost.view
        assertEquals(GamePhase.Choosing, hostView.value.phase)
        val initialDrawer = hostView.value.drawer
        assertNotNull(initialDrawer)

        // Advance time past the 15-second selection deadline
        h.advance(15_200)

        // Still in Choosing phase, but drawer role reassigned to the other player
        assertEquals(GamePhase.Choosing, hostView.value.phase)
        val newDrawer = hostView.value.drawer
        assertNotNull(newDrawer)
        assertNotEquals(initialDrawer, newDrawer)

        // Feed contains DrawerSkipped entry for the initial drawer
        val feed = hostView.value.feed
        assertTrue(
            feed.any { it.kind == FeedEntryKind.DrawerSkipped && it.peer == initialDrawer },
            "Feed must contain DrawerSkipped entry for initial drawer",
        )

        // Both student views show new drawer and Choosing phase
        for (s in students) {
            assertEquals(GamePhase.Choosing, sViews[s.label]!!.value.phase)
            assertEquals(newDrawer, sViews[s.label]!!.value.drawer)
        }

        // New drawer submits a word
        val newDrawerDevice = students.first { it.peerId == newDrawer }
        newDrawerDevice.session!!.sendGame(GameMessage.ChooseWord("Submarine"))
        h.advance(200)

        // Successfully enters Round phase with new drawer
        assertEquals(GamePhase.Round, hostView.value.phase)
        assertEquals(newDrawer, hostView.value.drawer)
    }
}
