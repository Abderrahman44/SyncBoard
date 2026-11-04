package org.abdat.syncboard.quiz.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlin.time.Clock
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.abdat.syncboard.app.navigation.Navigator
import org.abdat.syncboard.discovery.domain.JoinLink
import org.abdat.syncboard.kernel.SessionId
import org.abdat.syncboard.quiz.application.ObserveQuizUseCase
import org.abdat.syncboard.quiz.application.QuizHostUseCases
import org.abdat.syncboard.quiz.application.QuizViewReducer
import org.abdat.syncboard.quiz.application.SubmitAnswerUseCase
import org.abdat.syncboard.quiz.domain.QuizView
import org.abdat.syncboard.session.application.LeaveSessionUseCase
import org.abdat.syncboard.session.application.ObserveBoardSessionUseCase
import org.abdat.syncboard.session.domain.ConnectionStatus
import org.abdat.syncboard.session.domain.QuizPhase
import org.abdat.syncboard.session.domain.SessionRole

class QuizGameViewModel(
    private val sessionId: SessionId,
    private val observeBoardSession: ObserveBoardSessionUseCase,
    private val observeQuiz: ObserveQuizUseCase,
    private val submitAnswerUseCase: SubmitAnswerUseCase,
    private val quizHostUseCases: QuizHostUseCases,
    private val leaveSessionUseCase: LeaveSessionUseCase,
    private val navigator: Navigator,
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) : ViewModel() {

    private val reducer = QuizViewReducer()
    private val _state = MutableStateFlow(QuizGameState())
    val state: StateFlow<QuizGameState> = _state.asStateFlow()

    private var timerJob: Job? = null

    init {
        combine(
            observeBoardSession(sessionId),
            observeQuiz(sessionId),
        ) { boardSession, quizView ->
            val isHost = boardSession.role == SessionRole.Host
            val canSubmit = quizView.phase == QuizPhase.Question &&
                !quizView.isCompleted &&
                quizView.currentQuestion != null &&
                (!isHost || quizView.settings.hostPlays)

            val link = boardSession.session.address.let { addr ->
                JoinLink(addr, boardSession.session.name).toUri()
            }

            val remainingSec = quizView.deadlineEpochMillis?.let { deadline ->
                ((deadline - now()) / 1000L).coerceAtLeast(0L)
            } ?: (quizView.settings.seconds.toLong())

            QuizGameState(
                view = quizView,
                session = boardSession,
                isHost = isHost,
                canSubmitAnswer = canSubmit,
                selectedOption = quizView.selectedOption,
                remainingSeconds = remainingSec,
                joinLink = link,
                connectionStatus = boardSession.connection,
            )
        }.onEach { newState ->
            _state.value = newState
            startOrUpdateTimer(newState.view.deadlineEpochMillis)
        }.launchIn(viewModelScope)
    }

    private fun startOrUpdateTimer(deadlineEpoch: Long?) {
        if (deadlineEpoch == null) {
            timerJob?.cancel()
            timerJob = null
            return
        }
        if (timerJob?.isActive == true) return

        timerJob = viewModelScope.launch {
            while (true) {
                delay(1000)
                val currentDeadline = _state.value.view.deadlineEpochMillis ?: break
                val remainingSec = ((currentDeadline - now()) / 1000L).coerceAtLeast(0L)
                _state.update { it.copy(remainingSeconds = remainingSec) }
                if (remainingSec <= 0L) {
                    break
                }
            }
        }
    }

    fun submitAnswer(optionIndex: Int) {
        val current = _state.value
        val qIdx = current.view.questionIndex ?: 0
        if (!current.canSubmitAnswer) return

        // 1. Immediately advance local student UI for instant feedback
        if (!current.isHost) {
            _state.update { s ->
                val updatedView = reducer.reduceLocalAnswer(s.view, qIdx, optionIndex)
                val canNext = updatedView.phase == QuizPhase.Question &&
                    !updatedView.isCompleted &&
                    updatedView.currentQuestion != null
                s.copy(
                    view = updatedView,
                    canSubmitAnswer = canNext,
                    selectedOption = updatedView.selectedOption,
                )
            }
        }

        // 2. Submit over wire / host actor
        viewModelScope.launch {
            val session = current.session ?: return@launch
            submitAnswerUseCase(session, qIdx, optionIndex)
        }
    }

    fun startMatch() {
        val session = _state.value.session ?: return
        quizHostUseCases.start(session)
    }

    fun leave() {
        viewModelScope.launch {
            val session = _state.value.session
            if (session != null) {
                leaveSessionUseCase(session.session.id)
            }
            navigator.back()
        }
    }
}
