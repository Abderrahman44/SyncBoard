package org.abdat.syncboard.game.application

import kotlin.random.Random
import kotlin.time.Clock
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.abdat.syncboard.game.data.BuiltInDecks
import org.abdat.syncboard.game.domain.GameEffect
import org.abdat.syncboard.game.domain.GameLimits
import org.abdat.syncboard.game.domain.GameObject
import org.abdat.syncboard.game.domain.GameSettings
import org.abdat.syncboard.game.domain.GameView
import org.abdat.syncboard.game.domain.Referee
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.session.application.HostGameHooks
import org.abdat.syncboard.session.application.HostedGame
import org.abdat.syncboard.session.domain.GameMessage
import org.abdat.syncboard.session.domain.GamePhase
import org.abdat.syncboard.session.domain.Peer

/**
 * Actor managing a hosted Draw & Guess game session (design D4).
 * Single writer coroutine in [hostedGame].scope processes inputs from peers, host UI and timers.
 */
class GameHost(
    private val hostedGame: HostedGame,
    private val decks: GameDecks,
    private val activeGame: ActiveGame,
    initialSettings: GameSettings = GameSettings(),
    private val limits: GameLimits = GameLimits(),
    random: Random = Random.Default,
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) : HostGameHooks {

    private sealed interface GameInput {
        data class PeerAdmitted(val peer: Peer) : GameInput
        data class PeerLeft(val peerId: PeerId) : GameInput
        data class PeerRemoved(val peerId: PeerId) : GameInput
        data class MessageReceived(val from: Peer, val message: GameMessage) : GameInput

        data class Configure(val settings: GameSettings) : GameInput
        data object Start : GameInput
        data object Skip : GameInput
        data object End : GameInput
        data object PlayAgain : GameInput
        data class Guess(val text: String) : GameInput
        data class ChooseWord(val word: String) : GameInput
        data object ClearRequest : GameInput

        data class Timeout(val token: Long) : GameInput
    }

    private val referee = Referee(hostedGame.hostPeer, random, limits)
    private val reducer = GameViewReducer(hostedGame.hostPeer.id)
    private val _view = MutableStateFlow(GameView(settings = initialSettings.toWire()))
    val view: StateFlow<GameView> = _view.asStateFlow()

    private val channel = Channel<GameInput>(Channel.UNLIMITED)
    private var timerJob: Job? = null
    private var timerToken: Long = 0L

    init {
        val initialTime = now()
        if (initialSettings != referee.settings) {
            referee.configure(initialSettings, initialTime)
            _view.value = _view.value.copy(settings = initialSettings.toWire())
        }
        activeGame.registerHost(this)
        updateActiveGame(initialTime)

        hostedGame.scope.launch {
            try {
                for (input in channel) {
                    processInput(input)
                }
            } finally {
                timerJob?.cancel()
                activeGame.clearGame()
            }
        }
    }

    // region HostGameHooks

    override fun admitted(peer: Peer) {
        channel.trySend(GameInput.PeerAdmitted(peer))
    }

    override fun left(peerId: PeerId) {
        channel.trySend(GameInput.PeerLeft(peerId))
    }

    override fun removed(peerId: PeerId) {
        channel.trySend(GameInput.PeerRemoved(peerId))
    }

    override fun received(from: Peer, message: GameMessage) {
        channel.trySend(GameInput.MessageReceived(from, message))
    }

    // endregion

    // region Host Commands

    fun configure(settings: GameSettings) {
        channel.trySend(GameInput.Configure(settings))
    }

    fun start() {
        channel.trySend(GameInput.Start)
    }

    fun skip() {
        channel.trySend(GameInput.Skip)
    }

    fun end() {
        channel.trySend(GameInput.End)
    }

    fun playAgain() {
        channel.trySend(GameInput.PlayAgain)
    }

    fun guess(text: String) {
        channel.trySend(GameInput.Guess(text))
    }

    fun chooseWord(word: String) {
        channel.trySend(GameInput.ChooseWord(word))
    }

    fun requestClear() {
        channel.trySend(GameInput.ClearRequest)
    }

    // endregion

    private suspend fun processInput(input: GameInput) {
        val currentTime = now()
        val effects = when (input) {
            is GameInput.PeerAdmitted -> {
                referee.join(input.peer, currentTime)
            }
            is GameInput.PeerLeft -> {
                referee.leave(input.peerId, currentTime)
            }
            is GameInput.PeerRemoved -> {
                referee.remove(input.peerId, currentTime)
            }
            is GameInput.MessageReceived -> {
                when (val msg = input.message) {
                    is GameMessage.Guess -> referee.guess(input.from.id, msg.text, currentTime)
                    is GameMessage.ChooseWord -> referee.chooseWord(input.from.id, msg.word, currentTime)
                    is GameMessage.ClearRequest -> referee.clearRequest(input.from.id)
                    else -> emptyList()
                }
            }
            is GameInput.Configure -> {
                referee.configure(input.settings, currentTime)
            }
            is GameInput.Start -> {
                val deckObjects = loadDeckObjects(referee.settings.deck)
                referee.start(deckObjects, currentTime)
            }
            is GameInput.Skip -> {
                referee.skip(currentTime)
            }
            is GameInput.End -> {
                referee.end(currentTime)
            }
            is GameInput.PlayAgain -> {
                referee.playAgain(currentTime)
            }
            is GameInput.Guess -> {
                referee.guess(hostedGame.hostPeer.id, input.text, currentTime)
            }
            is GameInput.ChooseWord -> {
                referee.chooseWord(hostedGame.hostPeer.id, input.word, currentTime)
            }
            is GameInput.ClearRequest -> {
                referee.clearRequest(hostedGame.hostPeer.id)
            }
            is GameInput.Timeout -> {
                if (input.token != timerToken) {
                    emptyList()
                } else {
                    val deckObjects = loadDeckObjects(referee.settings.deck)
                    referee.timeout(currentTime, deckObjects)
                }
            }
        }

        executeEffects(effects, currentTime)
        rescheduleTimer(currentTime)
    }

    private suspend fun loadDeckObjects(deckId: String): List<GameObject> {
        return decks.objects(deckId) ?: BuiltInDecks.englishDeck.objects
    }

    private suspend fun executeEffects(effects: List<GameEffect>, now: Long) {
        for (effect in effects) {
            when (effect) {
                is GameEffect.ClearDrawing -> {
                    hostedGame.clearDrawing()
                }
                is GameEffect.SetDrawer -> {
                    hostedGame.setOnlyDrawer(effect.peer)
                }
                is GameEffect.SendTo -> {
                    if (effect.peer == hostedGame.hostPeer.id) {
                        _view.update { reducer.reduceMessage(it, effect.message, now) }
                    } else {
                        hostedGame.send(effect.peer, effect.message)
                    }
                }
                is GameEffect.Broadcast -> {
                    _view.update { reducer.reduceMessage(it, effect.message, now) }
                    hostedGame.broadcast(effect.message)
                }
            }
        }
        updateActiveGame(now)
    }

    private fun rescheduleTimer(now: Long) {
        val deadline = referee.nextDeadline()
        timerJob?.cancel()
        if (deadline == null) {
            timerJob = null
            return
        }
        val delayMillis = (deadline - now).coerceAtLeast(0L)
        val token = ++timerToken
        timerJob = hostedGame.scope.launch {
            delay(delayMillis)
            channel.send(GameInput.Timeout(token))
        }
    }

    private fun updateActiveGame(now: Long) {
        val pub = referee.publicState(now)
        val phaseStr = when (pub.phase) {
            GamePhase.Lobby -> "lobby"
            GamePhase.Choosing -> "choosing"
            GamePhase.Round -> "round"
            GamePhase.Reveal -> "reveal"
            GamePhase.Podium -> "podium"
        }
        val drawerPlayer = pub.drawer?.let { id -> pub.scores.firstOrNull { it.peer == id } }
        activeGame.setGame(
            ActiveGame.Status(
                deckId = referee.settings.deck,
                phase = phaseStr,
                round = pub.round ?: 0,
                totalRounds = referee.settings.rounds,
                seconds = referee.settings.seconds,
                drawer = pub.drawer?.value,
                drawerName = drawerPlayer?.name?.value,
                hint = pub.hint,
                scores = pub.scores.map { ActiveGame.PlayerScore(it.peer.value, it.name.value, it.points) },
            ),
        )
    }
}
