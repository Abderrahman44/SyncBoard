package org.abdat.syncboard.quiz.application

import kotlin.time.Clock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.scan
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.kernel.SessionId
import org.abdat.syncboard.quiz.domain.QuizSettings
import org.abdat.syncboard.quiz.domain.QuizView
import org.abdat.syncboard.session.application.RemovePeerUseCase
import org.abdat.syncboard.session.application.SessionRepository
import org.abdat.syncboard.session.domain.BoardSession
import org.abdat.syncboard.session.domain.QuizMessage
import org.abdat.syncboard.session.domain.Session
import org.abdat.syncboard.session.domain.SessionError
import org.abdat.syncboard.session.domain.SessionName
import org.abdat.syncboard.session.domain.SessionPin
import org.abdat.syncboard.session.domain.SessionRole

/**
 * Validates session parameters, spins up [QuizHost], and starts a quiz session.
 */
class HostQuizUseCase(
    private val sessions: SessionRepository,
    private val quizBanks: QuizBanks,
    private val activeQuiz: ActiveQuiz,
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    suspend operator fun invoke(name: String, pin: String? = null, initialSettings: QuizSettings = QuizSettings()): Result<Session> {
        val sessionName = SessionName.parse(name).getOrElse { return Result.failure(it) }
        val sessionPin = pin?.let { SessionPin.parse(it).getOrElse { error -> return Result.failure(error) } }
        return sessions.hostQuiz(sessionName, sessionPin) { hostedQuiz ->
            val host = QuizHost(
                hostedQuiz = hostedQuiz,
                quizBanks = quizBanks,
                initialSettings = initialSettings,
                now = now,
            )
            activeQuiz.registerHost(host)
            host
        }
    }
}

/**
 * Observes the live [QuizView]: the host-fed part (on the host [QuizHost.view], on students the
 * reduced bank/state/key messages) combined with this device's [QuizAnswerSheet] (design D3).
 */
class ObserveQuizUseCase(
    private val sessions: SessionRepository,
    private val activeQuiz: ActiveQuiz,
    private val answerSheet: QuizAnswerSheet,
) {
    @OptIn(ExperimentalCoroutinesApi::class)
    operator fun invoke(sessionId: SessionId): Flow<QuizView> {
        val reducer = QuizViewReducer()
        return sessions.observeBoardSession(sessionId)
            .map { it.role to it.localPeerId }
            .distinctUntilChanged()
            .flatMapLatest { (role, localPeerId) ->
                val remote: Flow<QuizView> = when (role) {
                    SessionRole.Host -> activeQuiz.host.flatMapLatest { host -> host?.view ?: flowOf(QuizView()) }
                    SessionRole.Student -> sessions.observeQuiz(sessionId)
                        .scan(QuizView()) { view, msg ->
                            when (msg) {
                                is QuizMessage.Bank -> reducer.reduceBank(view, msg.bank)
                                is QuizMessage.State -> reducer.reduceState(view, msg.state)
                                is QuizMessage.Key -> reducer.reduceKey(view, msg.key)
                                is QuizMessage.Answer, QuizMessage.Finish -> view
                            }
                        }
                }
                combine(remote, answerSheet.sheet) { view, sheet -> reducer.applyLocal(view, sheet, localPeerId) }
            }
    }
}

/**
 * Records an answer on this device's sheet first (instant feedback), then sends it to the host.
 * Re-answering a question before finishing replaces the previous answer.
 */
class SubmitAnswerUseCase(
    private val sessions: SessionRepository,
    private val activeQuiz: ActiveQuiz,
    private val answerSheet: QuizAnswerSheet,
) {
    suspend operator fun invoke(session: BoardSession, view: QuizView, questionIndex: Int, optionIndex: Int): Result<Unit> {
        val matchKey = view.deadlineEpochMillis ?: return Result.success(Unit)
        if (!answerSheet.answer(matchKey, questionIndex, optionIndex, view.totalQuestions)) return Result.success(Unit)
        when (session.role) {
            SessionRole.Host -> activeQuiz.host.value?.submitAnswer(questionIndex, optionIndex)
            SessionRole.Student -> sessions.sendQuiz(session.session.id, QuizMessage.Answer(questionIndex, optionIndex))
        }
        return Result.success(Unit)
    }
}

/** Moves the shown question; purely local (dots, Previous/Next, review step). */
class NavigateQuizUseCase(
    private val answerSheet: QuizAnswerSheet,
) {
    operator fun invoke(view: QuizView, index: Int) {
        val matchKey = view.deadlineEpochMillis ?: return
        answerSheet.goTo(matchKey, index, view.totalQuestions)
    }
}

/** Freezes this device's answers and asks the host to finish the quiz for this player. */
class FinishQuizUseCase(
    private val sessions: SessionRepository,
    private val activeQuiz: ActiveQuiz,
    private val answerSheet: QuizAnswerSheet,
) {
    suspend operator fun invoke(session: BoardSession, view: QuizView): Result<Unit> {
        val matchKey = view.deadlineEpochMillis ?: return Result.success(Unit)
        if (!answerSheet.finish(matchKey)) return Result.success(Unit)
        when (session.role) {
            SessionRole.Host -> activeQuiz.host.value?.finish()
            SessionRole.Student -> sessions.sendQuiz(session.session.id, QuizMessage.Finish)
        }
        return Result.success(Unit)
    }
}

/**
 * Host-only commands for quiz configuration and lifecycle.
 */
class QuizHostUseCases(
    private val activeQuiz: ActiveQuiz,
    private val removePeerUseCase: RemovePeerUseCase,
) {
    fun configure(session: BoardSession, settings: QuizSettings): Result<Unit> {
        if (session.role != SessionRole.Host) return Result.failure(SessionError.NotHost())
        val host = activeQuiz.host.value ?: return Result.failure(SessionError.NotHost())
        host.configure(settings)
        return Result.success(Unit)
    }

    fun start(session: BoardSession): Result<Unit> {
        if (session.role != SessionRole.Host) return Result.failure(SessionError.NotHost())
        val host = activeQuiz.host.value ?: return Result.failure(SessionError.NotHost())
        host.start()
        return Result.success(Unit)
    }

    suspend fun removePeer(session: BoardSession, peerId: PeerId): Result<Unit> {
        if (session.role != SessionRole.Host) return Result.failure(SessionError.NotHost())
        return removePeerUseCase(session, peerId)
    }
}
