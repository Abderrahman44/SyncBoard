package org.abdat.syncboard.quiz.application

import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.quiz.domain.QuizScoring
import org.abdat.syncboard.quiz.domain.QuizView
import org.abdat.syncboard.session.domain.PublicQuizState
import org.abdat.syncboard.session.domain.QuizAnswerKeyWire
import org.abdat.syncboard.session.domain.QuizBankWire
import org.abdat.syncboard.session.domain.QuizPhase

/**
 * Pure reducers for [QuizView]. Host messages fill the shared part of the view; the player's own
 * position and answers come only from [applyLocal], so no host message can move the player.
 */
class QuizViewReducer {

    fun reduceBank(current: QuizView, bank: QuizBankWire): QuizView = current.copy(bank = bank)

    fun reduceState(current: QuizView, state: PublicQuizState): QuizView = current.copy(
        phase = state.phase,
        settings = state.settings,
        remainingMillis = state.remaining,
        deadlineEpochMillis = state.deadlineEpochMillis,
        scores = state.scores,
        rankedScores = QuizScoring.rank(state.scores),
        progress = state.progress,
        reveal = state.reveal,
    )

    fun reduceKey(current: QuizView, key: QuizAnswerKeyWire): QuizView = current.copy(answerKey = key)

    /** Combines the host-fed [view] with this device's [sheet] (design D3). */
    fun applyLocal(view: QuizView, sheet: AnswerSheet, localPeerId: PeerId?): QuizView {
        val local = if (sheet.matchKey != null && sheet.matchKey == view.deadlineEpochMillis) sheet else AnswerSheet()
        val total = view.totalQuestions
        val hostCount = view.progress.firstOrNull { it.peerId == localPeerId }?.questionsAnswered ?: 0

        // After a reconnect that lost local answers, trust the host's count (answered in order).
        val answered = if (local.answers.size >= hostCount) {
            local.answers.keys
        } else {
            local.answers.keys + (0 until hostCount.coerceAtMost(total))
        }
        val cursor = (local.cursor ?: (0 until total).firstOrNull { it !in answered } ?: total).coerceIn(0, total)

        val isCompleted = local.finished || view.answerKey != null || view.phase == QuizPhase.Podium
        val inQuestion = view.phase == QuizPhase.Question && !isCompleted
        val myScore = view.scores.firstOrNull { it.peer == localPeerId }?.points ?: 0

        return view.copy(
            questionIndex = if (inQuestion) cursor else null,
            currentQuestion = if (inQuestion) view.bank?.questions?.getOrNull(cursor) else null,
            selectedOption = local.answers[cursor],
            localAnswers = local.answers,
            answeredIndices = answered,
            isReviewing = inQuestion && cursor >= total,
            isCompleted = isCompleted,
            myScore = myScore,
        )
    }
}
