package org.abdat.syncboard.quiz.application

import kotlin.time.Clock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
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
 * Observes the live [QuizView]: on the host, delegates directly to [QuizHost.view];
 * on students, reduces incoming bank and state messages into [QuizView].
 */
class ObserveQuizUseCase(
    private val sessions: SessionRepository,
    private val activeQuiz: ActiveQuiz,
) {
    @OptIn(ExperimentalCoroutinesApi::class)
    operator fun invoke(sessionId: SessionId): Flow<QuizView> {
        return sessions.observeBoardSession(sessionId)
            .map { it.role to it.localPeerId }
            .distinctUntilChanged()
            .flatMapLatest { (role, _) ->
                when (role) {
                    SessionRole.Host -> {
                        activeQuiz.host.flatMapLatest { host ->
                            host?.view ?: flowOf(QuizView())
                        }
                    }
                    SessionRole.Student -> {
                        val reducer = QuizViewReducer()
                        sessions.observeQuiz(sessionId)
                            .scan(QuizView()) { view, msg ->
                                when (msg) {
                                    is QuizMessage.Bank -> reducer.reduceBank(view, msg.bank)
                                    is QuizMessage.State -> reducer.reduceState(view, msg.state)
                                    is QuizMessage.Key -> reducer.reduceKey(view, msg.key)
                                    is QuizMessage.Answer -> view
                                }
                            }
                    }
                }
            }
    }
}

/**
 * Submits an answer from a student or locally on the host.
 */
class SubmitAnswerUseCase(
    private val sessions: SessionRepository,
    private val activeQuiz: ActiveQuiz,
) {
    suspend operator fun invoke(session: BoardSession, questionIndex: Int, optionIndex: Int): Result<Unit> =
        invoke(session.session.id, session.role, questionIndex, optionIndex)

    suspend operator fun invoke(sessionId: SessionId, role: SessionRole, questionIndex: Int, optionIndex: Int): Result<Unit> {
        when (role) {
            SessionRole.Host -> activeQuiz.host.value?.submitAnswer(questionIndex, optionIndex)
            SessionRole.Student -> sessions.sendQuiz(sessionId, QuizMessage.Answer(questionIndex, optionIndex))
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
