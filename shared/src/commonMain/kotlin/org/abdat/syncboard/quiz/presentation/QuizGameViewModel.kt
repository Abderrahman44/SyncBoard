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
import org.abdat.syncboard.quiz.application.FinishQuizUseCase
import org.abdat.syncboard.quiz.application.NavigateQuizUseCase
import org.abdat.syncboard.quiz.application.ObserveQuizUseCase
import org.abdat.syncboard.quiz.application.QuizHostUseCases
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
    private val navigateQuiz: NavigateQuizUseCase,
    private val finishQuizUseCase: FinishQuizUseCase,
    private val quizHostUseCases: QuizHostUseCases,
    private val leaveSessionUseCase: LeaveSessionUseCase,
    private val navigator: Navigator,
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) : ViewModel() {

    private val _state = MutableStateFlow(QuizGameState())
    val state: StateFlow<QuizGameState> = _state.asStateFlow()

    private var timerJob: Job? = null

    init {
        combine(
            observeBoardSession(sessionId),
            observeQuiz(sessionId),
        ) { boardSession, quizView ->
            val isHost = boardSession.role == SessionRole.Host
            val isPlaying = quizView.phase == QuizPhase.Question &&
                !quizView.isCompleted &&
                (!isHost || quizView.settings.hostPlays)
            val canSubmit = isPlaying && quizView.currentQuestion != null
            val canFinish = isPlaying && quizView.answeredIndices.size >= quizView.totalQuestions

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
                canNavigate = isPlaying,
                canFinish = canFinish,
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

    /** Saves [optionIndex] for the shown question (replacing an earlier answer) and moves forward. */
    fun selectOption(optionIndex: Int) {
        val current = _state.value
        if (!current.canSubmitAnswer) return
        val session = current.session ?: return
        val qIdx = current.view.questionIndex ?: return
        viewModelScope.launch {
            submitAnswerUseCase(session, current.view, qIdx, optionIndex)
        }
    }

    fun previous() {
        val idx = _state.value.view.questionIndex ?: return
        if (idx > 0) goTo(idx - 1)
    }

    /** Next question; on the last question this opens the review step. */
    fun next() {
        val idx = _state.value.view.questionIndex ?: return
        goTo(idx + 1)
    }

    fun openReview() = goTo(_state.value.view.totalQuestions)

    fun goTo(index: Int) {
        if (!_state.value.canNavigate) return
        navigateQuiz(_state.value.view, index)
    }

    /** Freezes the answers and asks the host for results; enabled only once all are answered. */
    fun finish() {
        val current = _state.value
        if (!current.canFinish) return
        val session = current.session ?: return
        viewModelScope.launch {
            finishQuizUseCase(session, current.view)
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
