package org.abdat.syncboard.session.application

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.abdat.syncboard.board.application.AssetFetchState
import org.abdat.syncboard.board.domain.BoardEdit
import org.abdat.syncboard.kernel.AssetId
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.HostAddress
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.kernel.SessionId
import org.abdat.syncboard.session.domain.BoardSession
import org.abdat.syncboard.session.domain.GameMessage
import org.abdat.syncboard.session.domain.HostPreview
import org.abdat.syncboard.session.domain.LiveEvent
import org.abdat.syncboard.session.domain.LiveStroke
import org.abdat.syncboard.session.domain.LocalDevice
import org.abdat.syncboard.session.domain.Peer
import org.abdat.syncboard.session.domain.PeerLaser
import org.abdat.syncboard.session.domain.SpotlightState
import org.abdat.syncboard.session.domain.QuizMessage
import org.abdat.syncboard.session.domain.Session
import org.abdat.syncboard.session.domain.SessionName
import org.abdat.syncboard.session.domain.SessionPin
import org.abdat.syncboard.session.domain.SessionNotice

interface DeviceRepository {
    fun localDevice(): LocalDevice
}

/** Hooks a hosted game registers with [HostSession] to learn about peer and game events (design D3). */
interface HostGameHooks {
    /** Called after the peer's welcome is queued on its link. */
    fun admitted(peer: Peer)
    /** Called when the peer's link closes (it may reconnect). */
    fun left(peerId: PeerId)
    /** Called when the host bans the peer. */
    fun removed(peerId: PeerId)
    /** Called when an admitted peer sends a [GameMessage]. */
    fun received(from: Peer, message: GameMessage)
}

/** Hooks a hosted quiz registers with [HostSession] to learn about peer and quiz events. */
interface HostQuizHooks {
    /** Called after the peer's welcome is queued on its link. */
    fun admitted(peer: Peer)
    /** Called when the peer's link closes (it may reconnect). */
    fun left(peerId: PeerId)
    /** Called when the host bans the peer. */
    fun removed(peerId: PeerId)
    /** Called when an admitted peer sends a [QuizMessage]. */
    fun received(from: Peer, message: QuizMessage)
}

/** What a hosted game may do; each call is one writer turn (design D3). */
interface HostedGame {
    val hostPeer: Peer
    val scope: CoroutineScope
    suspend fun send(to: PeerId, message: GameMessage)
    suspend fun broadcast(message: GameMessage)
    suspend fun setOnlyDrawer(drawer: PeerId?)
    suspend fun clearDrawing()
}

/** What a hosted quiz may do. */
interface HostedQuiz {
    val hostPeer: Peer
    val scope: CoroutineScope
    suspend fun send(to: PeerId, message: QuizMessage)
    suspend fun broadcast(message: QuizMessage)
}

/** Hosting, joining and observing a LAN session (SRS §3.1, §3.4). */
interface SessionRepository {
    /** With a [pin], students must give it to join; the PIN lives only as long as the session. */
    suspend fun host(name: SessionName, studentsCanDraw: Boolean, boardId: BoardId, pin: SessionPin? = null): Result<Session>

    /** Hosts a Draw & Guess game session on an in-memory board (design D3). */
    suspend fun hostGame(name: SessionName, pin: SessionPin? = null, attach: (HostedGame) -> HostGameHooks): Result<Session>

    /** Hosts a Quiz game session on an in-memory board (add-quiz-game spec). */
    suspend fun hostQuiz(name: SessionName, pin: SessionPin? = null, attach: (HostedQuiz) -> HostQuizHooks): Result<Session>

    /** Both joins fail with `SessionError.PinRequired`, sending nothing, when the host needs a PIN and [pin] is null. */
    suspend fun join(sessionId: SessionId, pin: SessionPin? = null): Result<Session>
    suspend fun joinByAddress(address: HostAddress, pin: SessionPin? = null): Result<Session>

    /** Asks the host at [address] who it is, without joining (join-link confirmation). Fails like a join by address. */
    suspend fun previewHost(address: HostAddress): Result<HostPreview>
    fun observeBoardSession(sessionId: SessionId): Flow<BoardSession>
    suspend fun setPeerCanDraw(sessionId: SessionId, peerId: PeerId, canDraw: Boolean)

    /** Host only: every student's permission, and the default for later joiners (session-moderation spec). */
    suspend fun setEveryoneCanDraw(sessionId: SessionId, canDraw: Boolean)

    /** Host only: disconnects [peerId] and bans it for the rest of the session. */
    suspend fun removePeer(sessionId: SessionId, peerId: PeerId)

    /** Host only: clears the board for everyone. Returns the edit that undoes it, or null when nothing was cleared. */
    suspend fun clearBoard(sessionId: SessionId): BoardEdit.Batch?
    suspend fun leave(sessionId: SessionId)

    /** Other peers' strokes in progress. Changes at the live tick, so it is kept apart from [observeBoardSession]. */
    fun observeLiveStrokes(sessionId: SessionId): Flow<List<LiveStroke>>

    /** Sends one of our live events (a stroke in progress or the cursor); merged and sent on the next live tick. */
    suspend fun sendLive(sessionId: SessionId, event: LiveEvent)

    /** Follow me as this device sees it. Changes at the live tick, so it is kept apart from [observeBoardSession]. */
    fun observeSpotlight(sessionId: SessionId): Flow<SpotlightState> = flowOf(SpotlightState())

    /** Other peers' laser pointers, with their trails. */
    fun observeLasers(sessionId: SessionId): Flow<List<PeerLaser>> = flowOf(emptyList())

    /** Host only: turns Follow me on or off for every student. */
    suspend fun setSpotlight(sessionId: SessionId, on: Boolean) {}

    /** Host only: allows or blocks one student's laser pointer. */
    suspend fun setCanPoint(sessionId: SessionId, peerId: PeerId, canPoint: Boolean) {}

    /** One-shot events the board shows once: a refused edit, the session ending, being removed. */
    fun observeNotices(sessionId: SessionId): Flow<SessionNotice>

    /** A student's media downloads (asset-transfer spec); always empty for a host or a fake. */
    fun observeAssetFetches(sessionId: SessionId): Flow<Map<AssetId, AssetFetchState>> = flowOf(emptyMap())

    /** The session this device hosts or has joined, or null; board tools act on its board (board-tools spec). */
    fun observeActiveSession(): Flow<Session?> = flowOf(null)

    /** Student only: sends a game message (guess or clear) to the host; no-op if not a student. */
    suspend fun sendGame(sessionId: SessionId, message: GameMessage)

    /** Student only: observes game messages from the host (state, feed, secret, close). */
    fun observeGame(sessionId: SessionId): Flow<GameMessage> = flowOf()

    /** Student only: sends a quiz message (answer) to the host; no-op if not a student. */
    suspend fun sendQuiz(sessionId: SessionId, message: QuizMessage)

    /** Student only: observes quiz messages from the host (bank, state). */
    fun observeQuiz(sessionId: SessionId): Flow<QuizMessage> = flowOf()
}
