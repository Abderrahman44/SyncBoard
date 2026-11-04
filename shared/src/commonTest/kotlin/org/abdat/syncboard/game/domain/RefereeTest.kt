package org.abdat.syncboard.game.domain

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.session.domain.DisplayName
import org.abdat.syncboard.session.domain.FeedEntryKind
import org.abdat.syncboard.session.domain.GameMessage
import org.abdat.syncboard.session.domain.GamePhase
import org.abdat.syncboard.session.domain.ObjectPicture
import org.abdat.syncboard.session.domain.Peer
import org.abdat.syncboard.session.domain.RoundOutcome
import org.abdat.syncboard.session.domain.SessionRole

class RefereeTest {

    private fun name(s: String) = DisplayName.parse(s).getOrThrow()
    private val host = Peer(PeerId("host"), name("Teacher"), SessionRole.Host, canDraw = true, presenceSlot = 0)
    private val alice = Peer(PeerId("alice"), name("Alice"), SessionRole.Student, canDraw = false, presenceSlot = 1)
    private val bob = Peer(PeerId("bob"), name("Bob"), SessionRole.Student, canDraw = false, presenceSlot = 2)

    private val sampleDeck = listOf(
        GameObject(name = "Elephant", aliases = listOf("pachyderm"), picture = ObjectPicture.Emoji("🐘")),
        GameObject(name = "Giraffe", picture = ObjectPicture.Emoji("🦒")),
        GameObject(name = "Car", aliases = listOf("automobile"), picture = ObjectPicture.Emoji("🚗")),
    )

    @Test
    fun `one round from start to reveal`() {
        val referee = Referee(host, Random(1), GameLimits())
        var now = 1000L

        referee.configure(GameSettings(rounds = 3, seconds = 60, deck = "animals", hostPlays = false), now)
        referee.join(alice, now)
        referee.join(bob, now)

        val startEffects = referee.start(sampleDeck, now)
        assertEquals(4, startEffects.size)
        assertIs<GameEffect.ClearDrawing>(startEffects[0])
        val setDrawer = assertIs<GameEffect.SetDrawer>(startEffects[1])
        val drawer = assertNotNull(setDrawer.peer)
        val secretEffect = assertIs<GameEffect.SendTo>(startEffects[2])
        assertEquals(drawer, secretEffect.peer)
        val secret = assertIs<GameMessage.Secret>(secretEffect.message)
        val stateEffect = assertIs<GameEffect.Broadcast>(startEffects[3])
        val state = assertIs<GameMessage.State>(stateEffect.message).state

        assertEquals(GamePhase.Round, referee.phase)
        assertEquals(1, state.round)
        assertEquals(drawer, state.drawer)
        assertNotNull(state.hint)
        // Public state never contains secret object name
        assertFalse(secret.name in (state.hint ?: ""))

        // Guess with 45s remaining (now + 15s)
        now += 15_000L
        val guesser = if (drawer == alice.id) bob.id else alice.id
        val guessEffects = referee.guess(guesser, secret.name, now)

        assertEquals(2, guessEffects.size)
        assertIs<GameEffect.SetDrawer>(guessEffects[0])
        assertEquals(null, (guessEffects[0] as GameEffect.SetDrawer).peer)
        val revealState = assertIs<GameMessage.State>((guessEffects[1] as GameEffect.Broadcast).message).state

        assertEquals(GamePhase.Reveal, referee.phase)
        val reveal = assertNotNull(revealState.reveal)
        assertEquals(RoundOutcome.Guessed, reveal.outcome)
        assertEquals(guesser, reveal.guesser)
        assertEquals(88, reveal.points)
        assertEquals(50, reveal.drawerPoints)
    }

    @Test
    fun `two correct guesses at once`() {
        val referee = Referee(host, Random(2), GameLimits())
        var now = 1000L
        referee.configure(GameSettings(rounds = 2, seconds = 60, deck = "animals", hostPlays = false), now)
        referee.join(alice, now)
        referee.join(bob, now)
        referee.start(sampleDeck, now)

        val drawer = referee.currentDrawer!!
        val guesser1 = if (drawer == alice.id) bob.id else alice.id
        val secretName = referee.currentObject!!.name

        val effects1 = referee.guess(guesser1, secretName, now + 5000)
        assertTrue(effects1.isNotEmpty())
        assertEquals(GamePhase.Reveal, referee.phase)

        // Second guess arrives right after round has transitioned to Reveal
        val effects2 = referee.guess(guesser1, secretName, now + 5010)
        assertTrue(effects2.isEmpty())
    }

    @Test
    fun `close guess stays private`() {
        val referee = Referee(host, Random(3), GameLimits())
        val now = 1000L
        referee.configure(GameSettings(rounds = 2, seconds = 60, deck = "animals", hostPlays = false), now)
        referee.join(alice, now)
        referee.join(bob, now)
        referee.start(sampleDeck, now)

        val guesser = if (referee.currentDrawer == alice.id) bob.id else alice.id
        val target = referee.currentObject!!
        val closeGuess = "${target.name}s"
        val effects = referee.guess(guesser, closeGuess, now + 2000)

        assertEquals(1, effects.size)
        val sendTo = assertIs<GameEffect.SendTo>(effects[0])
        assertEquals(guesser, sendTo.peer)
        val close = assertIs<GameMessage.Close>(sendTo.message)
        assertEquals("$closeGuess is close!", close.text)

        // Ensure close guess is not in the public state feed
        val pub = referee.publicState(now + 2000)
        assertTrue(pub.feed.none { it.text == closeGuess })
    }

    @Test
    fun `time runs out`() {
        val referee = Referee(host, Random(4), GameLimits())
        var now = 1000L
        referee.configure(GameSettings(rounds = 1, seconds = 60, deck = "animals", hostPlays = false), now)
        referee.join(alice, now)
        referee.join(bob, now)
        referee.start(sampleDeck, now)

        now += 60_000L
        val effects = referee.timeout(now, sampleDeck)
        assertEquals(GamePhase.Reveal, referee.phase)
        val state = assertIs<GameMessage.State>((effects.last() as GameEffect.Broadcast).message).state
        assertEquals(RoundOutcome.Timeout, state.reveal?.outcome)
        assertEquals(null, state.reveal?.guesser)
    }

    @Test
    fun `guess spam is throttled to 1 per second`() {
        val referee = Referee(host, Random(5), GameLimits())
        val now = 1000L
        referee.configure(GameSettings(rounds = 1, seconds = 60, deck = "animals", hostPlays = false), now)
        referee.join(alice, now)
        referee.join(bob, now)
        referee.start(sampleDeck, now)

        val guesser = if (referee.currentDrawer == alice.id) bob.id else alice.id
        val first = referee.guess(guesser, "dog", now)
        assertTrue(first.isNotEmpty())

        repeat(4) {
            val spam = referee.guess(guesser, "dog", now + 100 * (it + 1))
            assertTrue(spam.isEmpty(), "Spam guess should have been throttled")
        }
    }

    @Test
    fun `skip a hard object`() {
        val referee = Referee(host, Random(6), GameLimits())
        val now = 1000L
        referee.configure(GameSettings(rounds = 1, seconds = 60, deck = "animals", hostPlays = false), now)
        referee.join(alice, now)
        referee.join(bob, now)
        referee.start(sampleDeck, now)

        val effects = referee.skip(now + 5000)
        assertEquals(GamePhase.Reveal, referee.phase)
        val state = assertIs<GameMessage.State>((effects.last() as GameEffect.Broadcast).message).state
        assertEquals(RoundOutcome.Skipped, state.reveal?.outcome)
    }

    @Test
    fun `play again from podium returns to lobby with zeroed scores`() {
        val referee = Referee(host, Random(7), GameLimits())
        var now = 1000L
        referee.configure(GameSettings(rounds = 1, seconds = 60, deck = "animals", hostPlays = false), now)
        referee.join(alice, now)
        referee.join(bob, now)
        referee.start(sampleDeck, now)

        // End round into reveal
        now += 1000L
        referee.skip(now)

        // Reveal timeout -> round 2 > total rounds (1) -> Podium!
        now += 5000L
        referee.timeout(now, sampleDeck)
        assertEquals(GamePhase.Podium, referee.phase)

        // Play again
        now += 1000L
        val effects = referee.playAgain(now)
        assertEquals(GamePhase.Lobby, referee.phase)
        val state = assertIs<GameMessage.State>((effects.last() as GameEffect.Broadcast).message).state
        assertEquals(GamePhase.Lobby, state.phase)
        assertTrue(state.scores.all { it.points == 0 })
    }

    @Test
    fun `drawer leaves and grace expires`() {
        val referee = Referee(host, Random(8), GameLimits())
        var now = 1000L
        referee.configure(GameSettings(rounds = 1, seconds = 60, deck = "animals", hostPlays = false), now)
        referee.join(alice, now)
        referee.join(bob, now)
        referee.start(sampleDeck, now)

        val drawer = referee.currentDrawer!!
        referee.leave(drawer, now + 1000)

        // 5 seconds later: grace not expired yet
        now += 6000L
        assertTrue(referee.timeout(now, sampleDeck).isEmpty())
        assertEquals(GamePhase.Round, referee.phase)

        // 10 seconds after leave (now + 10000): grace expired
        now += 5000L
        val effects = referee.timeout(now, sampleDeck)
        assertEquals(GamePhase.Reveal, referee.phase)
        val state = assertIs<GameMessage.State>((effects.last() as GameEffect.Broadcast).message).state
        assertEquals(RoundOutcome.DrawerLeft, state.reveal?.outcome)
    }

    @Test
    fun `join mid-round gives current public state and allows guessing`() {
        val referee = Referee(host, Random(9), GameLimits())
        var now = 1000L
        referee.configure(GameSettings(rounds = 2, seconds = 60, deck = "animals", hostPlays = false), now)
        referee.join(alice, now)
        referee.join(bob, now)
        referee.start(sampleDeck, now)

        // Charlie joins mid-round with 20s left (at now + 40s)
        now += 40_000L
        val charlie = Peer(PeerId("charlie"), name("Charlie"), SessionRole.Student, canDraw = false, presenceSlot = 3)
        val effects = referee.join(charlie, now)

        val sendToCharlie = effects.filterIsInstance<GameEffect.SendTo>().firstOrNull { it.peer == charlie.id }
        assertNotNull(sendToCharlie)
        val state = assertIs<GameMessage.State>(sendToCharlie.message).state
        assertEquals(GamePhase.Round, state.phase)
        assertEquals(20_000L, state.remaining)
        assertNotNull(state.hint)

        // Charlie can guess
        val guessEffects = referee.guess(charlie.id, referee.currentObject!!.name, now + 1000)
        assertEquals(GamePhase.Reveal, referee.phase)
        val reveal = assertIs<GameMessage.State>((guessEffects.last() as GameEffect.Broadcast).message).state.reveal
        assertEquals(charlie.id, reveal?.guesser)
    }

    @Test
    fun `clear from a guesser is ignored while drawer clear is accepted`() {
        val referee = Referee(host, Random(10), GameLimits())
        val now = 1000L
        referee.configure(GameSettings(rounds = 1, seconds = 60, deck = "animals", hostPlays = false), now)
        referee.join(alice, now)
        referee.join(bob, now)
        referee.start(sampleDeck, now)

        val drawer = referee.currentDrawer!!
        val guesser = if (drawer == alice.id) bob.id else alice.id

        // Guesser clear request -> ignored
        val guesserClear = referee.clearRequest(guesser)
        assertTrue(guesserClear.isEmpty())

        // Drawer clear request -> accepted
        val drawerClear = referee.clearRequest(drawer)
        assertEquals(listOf<GameEffect>(GameEffect.ClearDrawing), drawerClear)
    }

    @Test
    fun `host that does not play gets no secret and host that plays gets its secret`() {
        // 1. Host does not play
        val refereeNoPlay = Referee(host, Random(11), GameLimits())
        val now = 1000L
        refereeNoPlay.configure(GameSettings(rounds = 1, seconds = 60, deck = "animals", hostPlays = false), now)
        refereeNoPlay.join(alice, now)
        refereeNoPlay.join(bob, now)
        val effectsNoPlay = refereeNoPlay.start(sampleDeck, now)
        val secretsNoPlay = effectsNoPlay.filterIsInstance<GameEffect.SendTo>().filter { it.message is GameMessage.Secret }
        assertEquals(1, secretsNoPlay.size)
        assertFalse(secretsNoPlay.first().peer == host.id)

        // 2. Host plays
        val refereePlays = Referee(host, Random(12), GameLimits())
        refereePlays.configure(GameSettings(rounds = 1, seconds = 60, deck = "animals", hostPlays = true), now)
        refereePlays.join(alice, now)
        // With 2 players (host and alice), one round will pick host or alice
        var hostGotSecret = false
        repeat(5) {
            val r = Referee(host, Random(it * 17 + 1), GameLimits())
            r.configure(GameSettings(rounds = 2, seconds = 60, deck = "animals", hostPlays = true), now)
            r.join(alice, now)
            val eff = r.start(sampleDeck, now)
            if (eff.filterIsInstance<GameEffect.SendTo>().any { it.peer == host.id && it.message is GameMessage.Secret }) {
                hostGotSecret = true
            }
        }
        assertTrue(hostGotSecret, "Playing host should be able to draw and receive secret")
    }

    @Test
    fun `drawer custom words mode lifecycle`() {
        val referee = Referee(host, Random(20), GameLimits())
        val now = 1000L
        referee.configure(GameSettings(rounds = 2, seconds = 60, deck = "custom", hostPlays = false, customWords = true), now)
        referee.join(alice, now)
        referee.join(bob, now)

        // 1. Start enters Choosing phase
        val startEffects = referee.start(emptyList(), now)
        assertEquals(GamePhase.Choosing, referee.phase)
        val drawer = referee.currentDrawer!!
        val guesser = if (drawer == alice.id) bob.id else alice.id

        // Guessers receive state with phase=Choosing and no hint
        val stateMsg = assertIs<GameMessage.State>((startEffects.last() as GameEffect.Broadcast).message).state
        assertEquals(GamePhase.Choosing, stateMsg.phase)
        assertNull(stateMsg.hint)
        assertEquals(drawer, stateMsg.drawer)

        // 2. Guesser cannot choose word
        val guesserChoose = referee.chooseWord(guesser, "Rocket", now + 1000)
        assertTrue(guesserChoose.isEmpty())
        assertEquals(GamePhase.Choosing, referee.phase)

        // 3. Drawer submits word with < 2 chars -> rejected
        val shortChoose = referee.chooseWord(drawer, "R", now + 2000)
        assertTrue(shortChoose.isEmpty())
        assertEquals(GamePhase.Choosing, referee.phase)

        // 4. Drawer submits valid word -> transitions to Round
        val validChoose = referee.chooseWord(drawer, "Rocket", now + 3000)
        assertEquals(GamePhase.Round, referee.phase)
        assertEquals("Rocket", referee.currentObject?.name)
        assertNull(referee.currentObject?.picture)

        // Drawer gets secret
        val secretEffect = validChoose.filterIsInstance<GameEffect.SendTo>().first { it.peer == drawer }
        val secret = assertIs<GameMessage.Secret>(secretEffect.message)
        assertEquals("Rocket", secret.name)
        assertNull(secret.picture)

        // Guesser can guess it
        val guessEffects = referee.guess(guesser, "rocket", now + 4000)
        assertEquals(GamePhase.Reveal, referee.phase)
        val reveal = assertIs<GameMessage.State>((guessEffects.last() as GameEffect.Broadcast).message).state.reveal
        assertEquals("Rocket", reveal?.name)
        assertEquals(guesser, reveal?.guesser)
    }

    @Test
    fun `selection timeout reassigns drawer to another player`() {
        val referee = Referee(host, Random(21), GameLimits())
        var now = 1000L
        referee.configure(GameSettings(rounds = 2, seconds = 60, deck = "custom", hostPlays = false, customWords = true), now)
        referee.join(alice, now)
        referee.join(bob, now)

        referee.start(emptyList(), now)
        assertEquals(GamePhase.Choosing, referee.phase)
        val firstDrawer = referee.currentDrawer!!

        // Advance 15 seconds without choosing
        now += 15_000L
        val timeoutEffects = referee.timeout(now, emptyList())

        // Still in Choosing, but drawer changed
        assertEquals(GamePhase.Choosing, referee.phase)
        val secondDrawer = referee.currentDrawer!!
        assertTrue(secondDrawer != firstDrawer)

        // Feed has DrawerSkipped entry for firstDrawer
        val stateEffect = timeoutEffects.filterIsInstance<GameEffect.Broadcast>().first()
        val feed = assertIs<GameMessage.State>(stateEffect.message).state.feed
        assertTrue(feed.any { it.kind == FeedEntryKind.DrawerSkipped && it.peer == firstDrawer })

        // Second drawer can submit a word
        val chooseEffects = referee.chooseWord(secondDrawer, "Spaceship", now + 1000)
        assertEquals(GamePhase.Round, referee.phase)
        assertEquals("Spaceship", referee.currentObject?.name)
    }

    @Test
    fun `host skip in choosing phase reassigns drawer immediately`() {
        val referee = Referee(host, Random(22), GameLimits())
        val now = 1000L
        referee.configure(GameSettings(rounds = 2, seconds = 60, deck = "custom", hostPlays = false, customWords = true), now)
        referee.join(alice, now)
        referee.join(bob, now)

        referee.start(emptyList(), now)
        val firstDrawer = referee.currentDrawer!!

        val skipEffects = referee.skip(now + 2000)
        assertEquals(GamePhase.Choosing, referee.phase)
        val secondDrawer = referee.currentDrawer!!
        assertTrue(secondDrawer != firstDrawer)

        val stateEffect = skipEffects.filterIsInstance<GameEffect.Broadcast>().first()
        val feed = assertIs<GameMessage.State>(stateEffect.message).state.feed
        assertTrue(feed.any { it.kind == FeedEntryKind.DrawerSkipped && it.peer == firstDrawer })
    }
}
