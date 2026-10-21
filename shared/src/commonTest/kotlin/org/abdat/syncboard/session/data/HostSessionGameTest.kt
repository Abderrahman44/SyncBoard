package org.abdat.syncboard.session.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.abdat.syncboard.board.domain.BoardChange
import org.abdat.syncboard.board.domain.ChangeId
import org.abdat.syncboard.board.domain.TestItems.stroke
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.session.application.CloseCode
import org.abdat.syncboard.session.application.HostGameHooks
import org.abdat.syncboard.session.application.HostedGame
import org.abdat.syncboard.session.domain.ErrorCode
import org.abdat.syncboard.session.domain.GameMessage
import org.abdat.syncboard.session.domain.GamePhase
import org.abdat.syncboard.session.domain.GameSettingsWire
import org.abdat.syncboard.session.domain.Peer
import org.abdat.syncboard.session.domain.PublicGameState
import org.abdat.syncboard.session.domain.SessionKind
import org.abdat.syncboard.session.domain.SyncMessage

class HostSessionGameTest {

    @Test
    fun `joiner gets state after its welcome`() = runTest {
        val publicState = PublicGameState(
            phase = GamePhase.Lobby,
            settings = GameSettingsWire(rounds = 5, seconds = 60, deck = "default", hostPlays = false),
            round = null,
            remaining = null,
            drawer = null,
            hint = null,
            scores = emptyList(),
            feed = emptyList(),
        )
        lateinit var gameRef: HostedGame
        val hooks = object : HostGameHooks {
            override fun admitted(peer: Peer) {
                gameRef.scope.launch {
                    gameRef.send(peer.id, GameMessage.State(publicState))
                }
            }
            override fun left(peerId: PeerId) {}
            override fun removed(peerId: PeerId) {}
            override fun received(from: Peer, message: GameMessage) {}
        }
        val h = SyncHarness(this, seed = 1, kind = SessionKind.Game, hooks = hooks).apply {
            startHost()
            gameRef = host.asHostedGame()
        }
        val raw = h.RawPeer("student1").connect().hello()
        h.advance(200)

        val welcome = assertIs<SyncMessage.Welcome>(raw.received.first())
        assertEquals(SessionKind.Game, welcome.kind)
        val gameMsg = assertIs<SyncMessage.Game>(raw.received.filterIsInstance<SyncMessage.Game>().first())
        assertEquals(publicState, (gameMsg.message as GameMessage.State).state)
    }

    @Test
    fun `fast reconnect calls admitted again`() = runTest {
        val admittedPeers = mutableListOf<PeerId>()
        val leftPeers = mutableListOf<PeerId>()
        val hooks = object : HostGameHooks {
            override fun admitted(peer: Peer) { admittedPeers += peer.id }
            override fun left(peerId: PeerId) { leftPeers += peerId }
            override fun removed(peerId: PeerId) {}
            override fun received(from: Peer, message: GameMessage) {}
        }
        val h = SyncHarness(this, seed = 2, kind = SessionKind.Game, hooks = hooks).apply { startHost() }
        val raw1 = h.RawPeer("student1").connect().hello()
        h.advance(200)
        assertEquals(listOf(PeerId("student1")), admittedPeers)

        raw1.link.close(CloseCode.NORMAL)
        h.advance(200)
        assertEquals(listOf(PeerId("student1")), leftPeers)

        h.RawPeer("student1").connect().hello()
        h.advance(200)
        assertEquals(listOf(PeerId("student1"), PeerId("student1")), admittedPeers)
    }

    @Test
    fun `only drawer can draw`() = runTest {
        val h = SyncHarness(this, seed = 3, kind = SessionKind.Game, studentsCanDraw = false).apply { startHost() }
        val raw1 = h.RawPeer("alice").connect().hello()
        val raw2 = h.RawPeer("bob").connect().hello()
        h.advance(200)

        val game = h.host.asHostedGame()
        game.setOnlyDrawer(PeerId("alice"))
        h.advance(200)

        val alicePerm = raw1.received.filterIsInstance<SyncMessage.Control>()
            .map { it.action }
            .filterIsInstance<SyncMessage.ControlAction.Permission>()
            .lastOrNull()
        assertNotNull(alicePerm)
        assertTrue(alicePerm.canDraw)

        val bobPerm = raw2.received.filterIsInstance<SyncMessage.Control>()
            .map { it.action }
            .filterIsInstance<SyncMessage.ControlAction.Permission>()
            .lastOrNull()
        assertNull(bobPerm)

        raw2.send(SyncMessage.Op(BoardChange.Add(ChangeId(PeerId("bob"), 1), stroke("s1"), null), null))
        h.advance(200)
        val bobErr = raw2.received.filterIsInstance<SyncMessage.Error>().lastOrNull()
        assertNotNull(bobErr)
        assertEquals(ErrorCode.LOCKED, bobErr.code)

        raw1.send(SyncMessage.Op(BoardChange.Add(ChangeId(PeerId("alice"), 1), stroke("s2"), null), null))
        h.advance(200)
        val aliceAck = raw1.received.filterIsInstance<SyncMessage.Ack>().lastOrNull()
        assertNotNull(aliceAck)
        assertEquals(ChangeId(PeerId("alice"), 1), aliceAck.id)

        game.setOnlyDrawer(PeerId("bob"))
        h.advance(200)

        val alicePerm2 = raw1.received.filterIsInstance<SyncMessage.Control>()
            .map { it.action }
            .filterIsInstance<SyncMessage.ControlAction.Permission>()
            .last()
        assertFalse(alicePerm2.canDraw)

        val bobPerm2 = raw2.received.filterIsInstance<SyncMessage.Control>()
            .map { it.action }
            .filterIsInstance<SyncMessage.ControlAction.Permission>()
            .last()
        assertTrue(bobPerm2.canDraw)
    }

    @Test
    fun `removal calls removed and not only left`() = runTest {
        val removedPeers = mutableListOf<PeerId>()
        val leftPeers = mutableListOf<PeerId>()
        val hooks = object : HostGameHooks {
            override fun admitted(peer: Peer) {}
            override fun left(peerId: PeerId) { leftPeers += peerId }
            override fun removed(peerId: PeerId) { removedPeers += peerId }
            override fun received(from: Peer, message: GameMessage) {}
        }
        val h = SyncHarness(this, seed = 4, kind = SessionKind.Game, hooks = hooks).apply { startHost() }
        h.RawPeer("troublemaker").connect().hello()
        h.advance(200)

        h.host.remove(PeerId("troublemaker"))
        h.advance(200)

        assertEquals(listOf(PeerId("troublemaker")), removedPeers)
    }
}
