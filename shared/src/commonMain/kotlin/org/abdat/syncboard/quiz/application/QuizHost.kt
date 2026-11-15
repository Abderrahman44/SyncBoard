package org.abdat.syncboard.quiz.application

import kotlin.time.Clock
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.quiz.domain.Question
import org.abdat.syncboard.quiz.domain.QuizEffect
import org.abdat.syncboard.quiz.domain.QuizReferee
import org.abdat.syncboard.quiz.domain.QuizSettings
import org.abdat.syncboard.quiz.domain.QuizView
import org.abdat.syncboard.session.application.HostQuizHooks
import org.abdat.syncboard.session.application.HostedQuiz
import org.abdat.syncboard.session.domain.Peer
import org.abdat.syncboard.session.domain.QuizMessage

/**
 * Single-writer actor coroutine managing a hosted quiz session (design.md, specs/quiz-game-session/spec.md).
 */
class QuizHost(
    private val hostedQuiz: HostedQuiz,
    private val quizBanks: QuizBanks,
    initialSettings: QuizSettings = QuizSettings(),
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) : HostQuizHooks {

    private sealed interface QuizInput {
        data class PeerAdmitted(val peer: Peer) : QuizInput
        data class PeerLeft(val peerId: PeerId) : QuizInput
        data class PeerRemoved(val peerId: PeerId) : QuizInput
        data class MessageReceived(val from: Peer, val message: QuizMessage) : QuizInput

        data class Configure(val settings: QuizSettings) : QuizInput
        data object Start : QuizInput
        data class SubmitAnswer(val peerId: PeerId, val questionIndex: Int, val optionIndex: Int) : QuizInput
        data class Finish(val peerId: PeerId) : QuizInput
        data object Tick : QuizInput
    }

    private val referee = QuizReferee(hostedQuiz.hostPeer)
    private val reducer = QuizViewReducer()
    private val _view = MutableStateFlow(QuizView(settings = initialSettings.toWire()))
    val view: StateFlow<QuizView> = _view.asStateFlow()

    private val channel = Channel<QuizInput>(Channel.UNLIMITED)
    private var tickerJob: Job? = null

    init {
        val initialTime = now()
        if (initialSettings != referee.settings) {
            referee.configure(initialSettings, initialTime)
            _view.value = _view.value.copy(settings = initialSettings.toWire())
        }

        hostedQuiz.scope.launch {
            try {
                for (input in channel) {
                    processInput(input)
                }
            } finally {
                tickerJob?.cancel()
            }
        }

        tickerJob = hostedQuiz.scope.launch {
            while (true) {
                delay(200)
                channel.trySend(QuizInput.Tick)
            }
        }
    }

    override fun admitted(peer: Peer) {
        channel.trySend(QuizInput.PeerAdmitted(peer))
    }

    override fun left(peerId: PeerId) {
        channel.trySend(QuizInput.PeerLeft(peerId))
    }

    override fun removed(peerId: PeerId) {
        channel.trySend(QuizInput.PeerRemoved(peerId))
    }

    override fun received(from: Peer, message: QuizMessage) {
        channel.trySend(QuizInput.MessageReceived(from, message))
    }

    // Host commands
    fun configure(settings: QuizSettings) {
        channel.trySend(QuizInput.Configure(settings))
    }

    fun start() {
        channel.trySend(QuizInput.Start)
    }

    fun submitAnswer(questionIndex: Int, optionIndex: Int) {
        channel.trySend(QuizInput.SubmitAnswer(hostedQuiz.hostPeer.id, questionIndex, optionIndex))
    }

    /** The host player finishes their own quiz. */
    fun finish() {
        channel.trySend(QuizInput.Finish(hostedQuiz.hostPeer.id))
    }

    private suspend fun processInput(input: QuizInput) {
        val currentTime = now()
        val effects = when (input) {
            is QuizInput.PeerAdmitted -> referee.join(input.peer, currentTime)
            is QuizInput.PeerLeft -> referee.leave(input.peerId, currentTime)
            is QuizInput.PeerRemoved -> referee.leave(input.peerId, currentTime)
            is QuizInput.MessageReceived -> {
                when (val msg = input.message) {
                    is QuizMessage.Answer -> referee.submitAnswer(input.from.id, msg.questionIndex, msg.optionIndex, currentTime)
                    QuizMessage.Finish -> referee.finish(input.from.id, currentTime)
                    else -> emptyList()
                }
            }
            is QuizInput.Configure -> referee.configure(input.settings, currentTime)
            is QuizInput.Start -> {
                val questions = loadQuestions(referee.settings)
                referee.start(questions, currentTime)
            }
            // The host player's position and answers live in QuizAnswerSheet, like a student's.
            is QuizInput.SubmitAnswer -> referee.submitAnswer(input.peerId, input.questionIndex, input.optionIndex, currentTime)
            is QuizInput.Finish -> referee.finish(input.peerId, currentTime)
            is QuizInput.Tick -> referee.tick(currentTime)
        }

        executeEffects(effects, currentTime)
    }

    private suspend fun loadQuestions(settings: QuizSettings): List<Question> {
        val allQuestions = quizBanks.getQuestions(settings.bankId, settings.selectedCategories)
        return allQuestions.take(settings.rounds)
    }

    private suspend fun executeEffects(effects: List<QuizEffect>, now: Long) {
        for (effect in effects) {
            when (effect) {
                is QuizEffect.SendTo -> {
                    if (effect.peer == hostedQuiz.hostPeer.id) {
                        applyToHostView(effect.message)
                    } else {
                        hostedQuiz.send(effect.peer, effect.message)
                    }
                }
                is QuizEffect.Broadcast -> {
                    applyToHostView(effect.message)
                    hostedQuiz.broadcast(effect.message)
                }
                is QuizEffect.HostView -> applyToHostView(effect.message)
            }
        }
    }

    private fun applyToHostView(message: QuizMessage) {
        when (message) {
            is QuizMessage.Bank -> _view.update { reducer.reduceBank(it, message.bank) }
            is QuizMessage.State -> _view.update { reducer.reduceState(it, message.state) }
            is QuizMessage.Key -> _view.update { reducer.reduceKey(it, message.key) }
            is QuizMessage.Answer, QuizMessage.Finish -> Unit
        }
    }
}
