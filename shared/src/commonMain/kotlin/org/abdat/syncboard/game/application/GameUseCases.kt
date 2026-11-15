package org.abdat.syncboard.game.application

import kotlin.random.Random
import kotlin.time.Clock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.scan
import org.abdat.syncboard.game.domain.GameLimits
import org.abdat.syncboard.game.domain.GameSettings
import org.abdat.syncboard.game.domain.GameView
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.kernel.SessionId
import org.abdat.syncboard.session.application.RemovePeerUseCase
import org.abdat.syncboard.session.application.SessionRepository
import org.abdat.syncboard.session.domain.BoardSession
import org.abdat.syncboard.session.domain.ConnectionStatus
import org.abdat.syncboard.session.domain.GameMessage
import org.abdat.syncboard.session.domain.Session
import org.abdat.syncboard.session.domain.SessionError
import org.abdat.syncboard.session.domain.SessionName
import org.abdat.syncboard.session.domain.SessionPin
import org.abdat.syncboard.session.domain.SessionRole

/**
 * Validates the session name and optional PIN, reads remembered settings, and starts a game session.
 */
class HostGameUseCase(
    private val sessions: SessionRepository,
    private val decks: GameDecks,
    private val settingsStore: GameSettingsStore,
    private val activeGame: ActiveGame,
    private val limits: GameLimits = GameLimits(),
    private val random: Random = Random.Default,
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    suspend operator fun invoke(name: String, pin: String? = null): Result<Session> {
        val sessionName = SessionName.parse(name).getOrElse { return Result.failure(it) }
        val sessionPin = pin?.let { SessionPin.parse(it).getOrElse { error -> return Result.failure(error) } }
        val initialSettings = settingsStore.get()
        return sessions.hostGame(sessionName, sessionPin) { hostedGame ->
            GameHost(
                hostedGame = hostedGame,
                decks = decks,
                activeGame = activeGame,
                initialSettings = initialSettings,
                limits = limits,
                random = random,
                now = now,
            )
        }
    }
}

/**
 * Observes the live [GameView]: on the host, delegates directly to [GameHost.view];
 * on students, reduces incoming messages and connection state into [GameView] (design D6).
 */
class ObserveGameUseCase(
    private val sessions: SessionRepository,
    private val activeGame: ActiveGame,
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    @OptIn(ExperimentalCoroutinesApi::class)
    operator fun invoke(sessionId: SessionId): Flow<GameView> {
        return sessions.observeBoardSession(sessionId)
            .map { it.role to it.localPeerId }
            .distinctUntilChanged()
            .flatMapLatest { (role, localPeerId) ->
                when (role) {
                    SessionRole.Host -> {
                        activeGame.host.flatMapLatest { host ->
                            host?.view ?: flowOf(GameView())
                        }
                    }
                    SessionRole.Student -> {
                        val reducer = GameViewReducer(localPeerId)
                        val messageEvents = sessions.observeGame(sessionId).map { StudentEvent.Message(it) }
                        val connectionEvents = sessions.observeBoardSession(sessionId)
                            .map { it.connection is ConnectionStatus.Reconnecting }
                            .distinctUntilChanged()
                            .map { StudentEvent.Reconnecting(it) }

                        merge(messageEvents, connectionEvents)
                            .scan(GameView()) { view, event ->
                                when (event) {
                                    is StudentEvent.Message -> reducer.reduceMessage(view, event.message, now())
                                    is StudentEvent.Reconnecting -> reducer.reduceConnection(view, event.isReconnecting)
                                }
                            }
                    }
                }
            }
    }

    private sealed interface StudentEvent {
        data class Message(val message: GameMessage) : StudentEvent
        data class Reconnecting(val isReconnecting: Boolean) : StudentEvent
    }
}

/**
 * Sends a guess from a student or processes it locally if the host is guessing.
 */
class SendGuessUseCase(
    private val sessions: SessionRepository,
    private val activeGame: ActiveGame,
) {
    suspend operator fun invoke(session: BoardSession, text: String): Result<Unit> =
        invoke(session.session.id, session.role, text)

    suspend operator fun invoke(sessionId: SessionId, role: SessionRole, text: String): Result<Unit> {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return Result.success(Unit)
        when (role) {
            SessionRole.Host -> activeGame.host.value?.guess(trimmed)
            SessionRole.Student -> sessions.sendGame(sessionId, GameMessage.Guess(trimmed))
        }
        return Result.success(Unit)
    }
}

/**
 * Submits the drawer's custom secret word during the Choosing phase.
 */
class ChooseWordUseCase(
    private val sessions: SessionRepository,
    private val activeGame: ActiveGame,
) {
    suspend operator fun invoke(session: BoardSession, word: String): Result<Unit> =
        invoke(session.session.id, session.role, word)

    suspend operator fun invoke(sessionId: SessionId, role: SessionRole, word: String): Result<Unit> {
        val trimmed = word.trim()
        if (trimmed.length < GameLimits.MIN_CUSTOM_WORD_LENGTH) return Result.success(Unit)
        when (role) {
            SessionRole.Host -> activeGame.host.value?.chooseWord(trimmed)
            SessionRole.Student -> sessions.sendGame(sessionId, GameMessage.ChooseWord(trimmed))
        }
        return Result.success(Unit)
    }
}

/**
 * Requests the canvas drawing be cleared (only effective when the requester is drawer).
 */
class RequestClearUseCase(
    private val sessions: SessionRepository,
    private val activeGame: ActiveGame,
) {
    suspend operator fun invoke(session: BoardSession): Result<Unit> =
        invoke(session.session.id, session.role)

    suspend operator fun invoke(sessionId: SessionId, role: SessionRole): Result<Unit> {
        when (role) {
            SessionRole.Host -> activeGame.host.value?.requestClear()
            SessionRole.Student -> sessions.sendGame(sessionId, GameMessage.ClearRequest)
        }
        return Result.success(Unit)
    }
}

/**
 * Host-only commands for game lifecycle and configuration.
 * All operations fail with [SessionError.NotHost] if invoked by a student.
 */
class GameHostUseCases(
    private val activeGame: ActiveGame,
    private val settingsStore: GameSettingsStore,
    private val removePeerUseCase: RemovePeerUseCase,
) {
    suspend fun configure(session: BoardSession, settings: GameSettings): Result<Unit> {
        if (session.role != SessionRole.Host) return Result.failure(SessionError.NotHost())
        val host = activeGame.host.value ?: return Result.failure(SessionError.NotHost())
        settingsStore.update(settings)
        host.configure(settings)
        return Result.success(Unit)
    }

    fun start(session: BoardSession): Result<Unit> {
        if (session.role != SessionRole.Host) return Result.failure(SessionError.NotHost())
        val host = activeGame.host.value ?: return Result.failure(SessionError.NotHost())
        host.start()
        return Result.success(Unit)
    }

    fun skip(session: BoardSession): Result<Unit> {
        if (session.role != SessionRole.Host) return Result.failure(SessionError.NotHost())
        val host = activeGame.host.value ?: return Result.failure(SessionError.NotHost())
        host.skip()
        return Result.success(Unit)
    }

    fun end(session: BoardSession): Result<Unit> {
        if (session.role != SessionRole.Host) return Result.failure(SessionError.NotHost())
        val host = activeGame.host.value ?: return Result.failure(SessionError.NotHost())
        host.end()
        return Result.success(Unit)
    }

    fun playAgain(session: BoardSession): Result<Unit> {
        if (session.role != SessionRole.Host) return Result.failure(SessionError.NotHost())
        val host = activeGame.host.value ?: return Result.failure(SessionError.NotHost())
        host.playAgain()
        return Result.success(Unit)
    }

    suspend fun removePeer(session: BoardSession, peerId: PeerId): Result<Unit> {
        if (session.role != SessionRole.Host) return Result.failure(SessionError.NotHost())
        return removePeerUseCase(session, peerId)
    }
}
