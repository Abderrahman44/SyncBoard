package org.abdat.syncboard.game.application

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.abdat.syncboard.game.domain.GameView
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.session.domain.DisplayName
import org.abdat.syncboard.session.domain.FeedEntry
import org.abdat.syncboard.session.domain.FeedEntryKind
import org.abdat.syncboard.session.domain.GameMessage
import org.abdat.syncboard.session.domain.GamePhase
import org.abdat.syncboard.session.domain.GameSettingsWire
import org.abdat.syncboard.session.domain.ObjectPicture
import org.abdat.syncboard.session.domain.PublicGameState
import org.abdat.syncboard.session.domain.ScoreLine

class GameViewReducerTest {

    private val localPeer = PeerId("student-1")
    private val otherPeer = PeerId("student-2")
    private val reducer = GameViewReducer(localPeer)
    private val defaultSettings = GameSettingsWire(8, 60, "builtin-en", true)

    @Test
    fun `a state then a feed`() {
        val initial = GameView()
        val state = PublicGameState(
            phase = GamePhase.Round,
            settings = defaultSettings,
            round = 1,
            remaining = 45_000L,
            drawer = otherPeer,
            hint = "___",
            scores = listOf(
                ScoreLine(localPeer, DisplayName.parse("Alice").getOrThrow(), 0, true),
                ScoreLine(otherPeer, DisplayName.parse("Bob").getOrThrow(), 0, true),
            ),
            feed = listOf(FeedEntry(kind = FeedEntryKind.Drawing, peer = otherPeer)),
        )

        val afterState = reducer.reduceMessage(initial, GameMessage.State(state), now = 10_000L)
        assertEquals(GamePhase.Round, afterState.phase)
        assertEquals(1, afterState.round)
        assertEquals(55_000L, afterState.deadlineEpochMillis)
        assertEquals(otherPeer, afterState.drawer)
        assertFalse(afterState.isDrawer)
        assertEquals(1, afterState.feed.size)
        assertEquals(FeedEntryKind.Drawing, afterState.feed[0].kind)

        val feedMsg = GameMessage.Feed(FeedEntry(kind = FeedEntryKind.Wrong, peer = localPeer, text = "house"))
        val afterFeed = reducer.reduceMessage(afterState, feedMsg, now = 12_000L)
        assertEquals(2, afterFeed.feed.size)
        assertEquals(FeedEntryKind.Wrong, afterFeed.feed[1].kind)
        assertEquals("house", afterFeed.feed[1].text)
        assertFalse(afterFeed.feed[1].isClose)
    }

    @Test
    fun `a stale secret dropped`() {
        val initial = GameView(
            phase = GamePhase.Round,
            round = 1,
            drawer = localPeer,
            isDrawer = true,
        )

        // Valid secret for round 1 when drawer
        val secret1 = GameMessage.Secret(round = 1, name = "apple", picture = ObjectPicture.Emoji("🍎"))
        val withSecret = reducer.reduceMessage(initial, secret1, now = 1_000L)
        assertNotNull(withSecret.secret)
        assertEquals("apple", withSecret.secret?.name)

        // Stale secret for round 0 is dropped / ignored
        val staleSecret = GameMessage.Secret(round = 0, name = "pear", picture = ObjectPicture.Emoji("🍐"))
        val afterStale = reducer.reduceMessage(initial, staleSecret, now = 2_000L)
        assertNull(afterStale.secret)

        // State moves to round 2: previous round secret is dropped
        val stateRound2 = PublicGameState(
            phase = GamePhase.Round,
            settings = defaultSettings,
            round = 2,
            drawer = otherPeer,
            scores = emptyList(),
            feed = emptyList(),
        )
        val afterRound2 = reducer.reduceMessage(withSecret, GameMessage.State(stateRound2), now = 3_000L)
        assertEquals(2, afterRound2.round)
        assertFalse(afterRound2.isDrawer)
        assertNull(afterRound2.secret)
    }

    @Test
    fun `deadline from remaining`() {
        val initial = GameView()
        val now = 1_500_000L
        val remaining = 30_000L
        val state = PublicGameState(
            phase = GamePhase.Round,
            settings = defaultSettings,
            round = 3,
            remaining = remaining,
            drawer = otherPeer,
            scores = emptyList(),
            feed = emptyList(),
        )

        val view = reducer.reduceState(initial, state, now)
        assertEquals(now + remaining, view.deadlineEpochMillis)
    }

    @Test
    fun `drawer reconnects`() {
        var view = GameView()

        // 1. Drawer receives round 1 state
        val round1State = PublicGameState(
            phase = GamePhase.Round,
            settings = defaultSettings,
            round = 1,
            remaining = 55_000L,
            drawer = localPeer,
            hint = "_____",
            scores = emptyList(),
            feed = emptyList(),
        )
        view = reducer.reduceState(view, round1State, now = 10_000L)
        assertTrue(view.isDrawer)
        assertEquals(65_000L, view.deadlineEpochMillis)

        // 2. Secret arrives
        val secret = GameMessage.Secret(round = 1, name = "apple", picture = ObjectPicture.Emoji("🍎"))
        view = reducer.reduceSecret(view, secret)
        assertNotNull(view.secret)
        assertEquals("apple", view.secret?.name)

        // 3. Disconnect happens
        view = reducer.reduceConnection(view, isReconnecting = true)
        assertTrue(view.isStale)

        // 4. Reconnect happens
        view = reducer.reduceConnection(view, isReconnecting = false)
        assertFalse(view.isStale)

        // 5. Rejoin state and re-sent secret arrive
        val rejoinState = PublicGameState(
            phase = GamePhase.Round,
            settings = defaultSettings,
            round = 1,
            remaining = 45_000L,
            drawer = localPeer,
            hint = "_____",
            scores = emptyList(),
            feed = emptyList(),
        )
        view = reducer.reduceState(view, rejoinState, now = 20_000L)
        view = reducer.reduceSecret(view, secret)

        assertTrue(view.isDrawer)
        assertFalse(view.isStale)
        assertEquals(65_000L, view.deadlineEpochMillis)
        assertNotNull(view.secret)
        assertEquals("apple", view.secret?.name)
    }
}
