package org.abdat.syncboard.session.data.ktor

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.abdat.syncboard.board.application.ApplyEditUseCase
import org.abdat.syncboard.board.application.EditContext
import org.abdat.syncboard.board.domain.CanvasItem
import org.abdat.syncboard.board.domain.TestItems
import org.abdat.syncboard.game.application.ActiveGame
import org.abdat.syncboard.game.application.GameDecks
import org.abdat.syncboard.game.application.GameHost
import org.abdat.syncboard.game.application.GameViewReducer
import org.abdat.syncboard.game.data.BuiltInDecks
import org.abdat.syncboard.game.domain.Deck
import org.abdat.syncboard.game.domain.DeckSummary
import org.abdat.syncboard.game.domain.GameObject
import org.abdat.syncboard.game.domain.GameSettings
import org.abdat.syncboard.game.domain.GameView
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.session.application.HostGameHooks
import org.abdat.syncboard.session.domain.ConnectionStatus
import org.abdat.syncboard.session.domain.GameMessage
import org.abdat.syncboard.session.domain.GamePhase
import org.abdat.syncboard.session.domain.Peer
import org.abdat.syncboard.session.domain.ReadOnlyReason
import org.abdat.syncboard.session.domain.RejectReason
import org.abdat.syncboard.session.domain.SessionKind

/**
 * The loopback classroom (task 6.2, SRS §8.1 item 4 over the real transport): a host and three
 * students on 127.0.0.1 edit at once, one student's socket drops mid-session and reconnects, and
 * everyone ends with the host's board and an empty outbox.
 */
class LoopbackClassroomTest {

    @Test
    fun `a host and three students converge over real sockets after a dropped socket`() = runBlocking {
        val h = LoopbackHarness()
        try {
            withTimeout(90_000) {
                h.startHost()
                repeat(3) { h.addStudent() }
                h.awaitUntil("everyone joins") { h.students.all { it.session!!.status.value is ConnectionStatus.Live } }

                var aborted: KtorConnection? = null
                coroutineScope {
                    (h.students + h.hostDevice).mapIndexed { i, device ->
                        async {
                            val random = Random(i)
                            val mine = mutableListOf<CanvasItem>()
                            repeat(40) { step ->
                                when {
                                    mine.isEmpty() || random.nextInt(3) == 0 -> device.add { TestItems.random(random, it) }?.let { mine += it }
                                    random.nextInt(4) == 0 -> device.remove(mine.removeAt(random.nextInt(mine.size)))
                                    else -> {
                                        val at = random.nextInt(mine.size)
                                        val moved = TestItems.mutate(random, mine[at])
                                        if (device.update(moved).isSuccess) mine[at] = moved
                                    }
                                }
                                // Halfway through, the second student's socket dies without a close handshake.
                                if (device.label == "s2" && step == 20) aborted = h.lastConnection.getValue("s2").also { it.abort() }
                                delay(random.nextLong(0, 15))
                            }
                        }
                    }.awaitAll()
                }

                h.awaitUntil("the classroom converges") { h.converged() }
                val hostBoard = h.hostDevice.board()
                h.students.forEach { s ->
                    assertEquals(hostBoard, s.board(), "${s.label} differs from the host")
                    assertEquals(0, s.pending(), "${s.label} still has pending changes")
                }
                assertTrue(hostBoard.items.isNotEmpty())
                assertTrue(aborted != null && h.lastConnection.getValue("s2") !== aborted, "s2 never reconnected")
                assertTrue(h.hostBoards.log.last.value >= 100, "too few accepted changes: ${h.hostBoards.log.last}")
            }
        } finally {
            h.close()
        }
    }

    @Test
    fun `a moderated classroom with a pin stays in step over real sockets`() = runBlocking {
        val h = LoopbackHarness(pin = "4821")
        try {
            withTimeout(90_000) {
                h.startHost()
                repeat(3) { h.addStudent() }
                h.awaitUntil("everyone joins with the pin") { h.students.all { it.session!!.status.value is ConnectionStatus.Live } }
                repeat(5) { n -> h.hostDevice.add { TestItems.text(it.value, x = n * 10f) } }
                h.awaitUntil("the board reaches everyone") { h.converged() }

                // Drawing off for everyone.
                h.host.setEveryoneCanDraw(false)
                h.awaitUntil("nobody can draw") {
                    h.students.all { s -> s.session!!.peers.value.first { it.id == PeerId(s.label) }.canDraw.not() }
                }

                // Remove s3; its rejoin is refused.
                val removed = h.students.first { it.label == "s3" }
                h.host.remove(PeerId("s3"))
                h.awaitUntil("s3 is gone") { removed.session!!.readOnlyReason.value == ReadOnlyReason.HostGone }
                h.students.remove(removed)
                val rejoin = h.addStudent("s3")
                h.awaitUntil("the rejoin is refused") { rejoin.session!!.rejectReason.value == RejectReason.REMOVED }
                h.students.remove(rejoin)
                assertEquals(3, h.host.peers.value.size)

                // Clear, then undo as one step.
                val before = h.hostDevice.board().items
                val undo = h.hostBoards.clear()!!
                h.awaitUntil("the clear reaches everyone") { h.converged() && h.hostDevice.board().items.isEmpty() }
                ApplyEditUseCase(h.hostBoards).undo(EditContext(h.boardId, canEdit = true), undo).getOrThrow()
                h.awaitUntil("the undo reaches everyone") { h.converged() && h.hostDevice.board().items == before }

                // End: the students keep the board, view only.
                h.host.end()
                h.awaitUntil("everyone sees the end") { h.students.all { it.session!!.readOnlyReason.value == ReadOnlyReason.HostGone } }
                h.students.forEach { assertEquals(before, it.board().items, "${it.label} lost its board") }
            }
        } finally {
            h.close()
        }
    }

    @Test
    fun `a game session with three students converges to podium over real sockets`() = runBlocking {
        var hostHooks: HostGameHooks? = null
        val proxyHooks = object : HostGameHooks {
            override fun admitted(peer: Peer) { hostHooks?.admitted(peer) }
            override fun left(peerId: PeerId) { hostHooks?.left(peerId) }
            override fun removed(peerId: PeerId) {}
            override fun received(from: Peer, message: GameMessage) { hostHooks?.received(from, message) }
        }

        val h = LoopbackHarness(studentsCanDraw = false, kind = SessionKind.Game, hooks = proxyHooks)
        try {
            withTimeout(90_000) {
                h.startHost()

                val testDecks = object : GameDecks {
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

                val gameHost = GameHost(
                    hostedGame = h.host.asHostedGame(),
                    decks = testDecks,
                    activeGame = ActiveGame(),
                    initialSettings = GameSettings(rounds = 2, seconds = 60, deck = BuiltInDecks.ID_EN, hostPlays = false),
                    now = h.now,
                )
                hostHooks = gameHost

                repeat(3) { h.addStudent() }
                h.awaitUntil("all 3 students join") { h.students.all { it.session!!.status.value is ConnectionStatus.Live } }

                val sViews = mutableMapOf<String, MutableStateFlow<GameView>>()
                val sSecrets = mutableMapOf<String, MutableList<GameMessage.Secret>>()
                for (s in h.students) {
                    val viewFlow = MutableStateFlow(GameView())
                    sViews[s.label] = viewFlow
                    val secrets = mutableListOf<GameMessage.Secret>()
                    sSecrets[s.label] = secrets
                    val reducer = GameViewReducer(PeerId(s.label))
                    h.scope.launch {
                        s.session!!.gameMessages.collect { msg ->
                            viewFlow.update { reducer.reduceMessage(it, msg, h.now()) }
                            if (msg is GameMessage.Secret) secrets += msg
                        }
                    }
                }

                // Start game
                gameHost.start()
                h.awaitUntil("round 1 starts") { gameHost.view.value.phase == GamePhase.Round && gameHost.view.value.round == 1 }

                // Round 1: drawer gets secret, socket drops mid-round, drawer reconnects and gets secret again
                val drawer1Id = gameHost.view.value.drawer!!
                val drawer1Device = h.students.first { it.peerId == drawer1Id }
                h.awaitUntil("drawer receives round 1 secret") { sViews[drawer1Device.label]!!.value.secret != null }
                val secret1 = sViews[drawer1Device.label]!!.value.secret!!

                val secretsCountBefore = sSecrets[drawer1Device.label]!!.size
                val aborted = h.lastConnection.getValue(drawer1Device.label).also { it.abort() }
                h.awaitUntil("drawer reconnects over socket") {
                    h.lastConnection.getValue(drawer1Device.label) !== aborted && drawer1Device.session!!.status.value is ConnectionStatus.Live
                }
                h.awaitUntil("drawer re-receives secret after reconnect") {
                    sSecrets[drawer1Device.label]!!.size > secretsCountBefore
                }
                assertEquals(secret1.name, sViews[drawer1Device.label]!!.value.secret?.name)

                // Guesser guesses correctly
                val guesser1 = h.students.first { it.peerId != drawer1Id }
                guesser1.session!!.sendGame(GameMessage.Guess(secret1.name))
                h.awaitUntil("round 1 reveal starts") { gameHost.view.value.phase == GamePhase.Reveal }

                // Round 2
                h.awaitUntil("round 2 starts", timeoutMillis = 15_000) {
                    gameHost.view.value.phase == GamePhase.Round && gameHost.view.value.round == 2
                }
                val drawer2Id = gameHost.view.value.drawer!!
                val drawer2Device = h.students.first { it.peerId == drawer2Id }
                h.awaitUntil("round 2 drawer receives secret") { sViews[drawer2Device.label]!!.value.secret != null }
                val secret2 = sViews[drawer2Device.label]!!.value.secret!!

                val guesser2 = h.students.first { it.peerId != drawer2Id }
                guesser2.session!!.sendGame(GameMessage.Guess(secret2.name))
                h.awaitUntil("round 2 reveal starts") { gameHost.view.value.phase == GamePhase.Reveal }

                // Podium
                h.awaitUntil("game moves to podium", timeoutMillis = 15_000) {
                    gameHost.view.value.phase == GamePhase.Podium
                }
                h.awaitUntil("all students see podium") {
                    h.students.all { sViews[it.label]!!.value.phase == GamePhase.Podium }
                }

                // Final ranking / scores are identical on all devices
                val hostScores = gameHost.view.value.scores
                assertTrue(hostScores.isNotEmpty(), "Scores must not be empty on podium")
                h.students.forEach { s ->
                    assertEquals(hostScores, sViews[s.label]!!.value.scores, "Podium on ${s.label} differs from host")
                }
            }
        } finally {
            h.close()
        }
    }
}
