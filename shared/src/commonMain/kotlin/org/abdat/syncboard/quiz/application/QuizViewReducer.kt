package org.abdat.syncboard.quiz.application

import org.abdat.syncboard.quiz.domain.QuizScoring
import org.abdat.syncboard.quiz.domain.QuizView
import org.abdat.syncboard.session.domain.PublicQuizState
import org.abdat.syncboard.session.domain.QuizAnswerKeyWire
import org.abdat.syncboard.session.domain.QuizBankWire
import org.abdat.syncboard.session.domain.QuizPhase

class QuizViewReducer {

    fun reduceBank(current: QuizView, bank: QuizBankWire): QuizView {
        val qIdx = current.questionIndex ?: if (current.phase == QuizPhase.Question) 0 else null
        val currentQ = if (qIdx != null) {
            bank.questions.getOrNull(qIdx)
        } else {
            current.currentQuestion
        }
        return current.copy(
            bank = bank,
            questionIndex = qIdx,
            currentQuestion = currentQ,
        )
    }

    fun reduceState(current: QuizView, state: PublicQuizState): QuizView {
        val qIdx = current.questionIndex ?: if (state.phase == QuizPhase.Question) 0 else null
        val currentQ = if (state.phase == QuizPhase.Question && qIdx != null && !current.isCompleted) {
            current.bank?.questions?.getOrNull(qIdx)
        } else {
            null
        }

        return current.copy(
            phase = state.phase,
            settings = state.settings,
            questionIndex = qIdx,
            currentQuestion = currentQ,
            remainingMillis = state.remaining,
            deadlineEpochMillis = state.deadlineEpochMillis,
            scores = state.scores,
            rankedScores = QuizScoring.rank(state.scores),
            progress = state.progress,
            reveal = state.reveal,
        )
    }

    fun reduceLocalAnswer(current: QuizView, questionIndex: Int, optionIndex: Int): QuizView {
        val updatedAnswers = current.localAnswers + (questionIndex to optionIndex)
        val totalQuestions = current.bank?.questions?.size ?: current.settings.rounds
        val nextIdx = questionIndex + 1
        val completed = nextIdx >= totalQuestions

        val nextQ = if (!completed) {
            current.bank?.questions?.getOrNull(nextIdx)
        } else {
            null
        }

        return current.copy(
            localAnswers = updatedAnswers,
            questionIndex = nextIdx,
            currentQuestion = nextQ,
            selectedOption = if (completed) optionIndex else null,
            isCompleted = completed,
        )
    }

    fun reduceKey(current: QuizView, key: QuizAnswerKeyWire): QuizView {
        val correctCount = key.items.count { item ->
            current.localAnswers[item.questionIndex] == item.correctIndex
        }
        val computedScore = correctCount * 100

        return current.copy(
            answerKey = key,
            isCompleted = true,
            myScore = maxOf(current.myScore, computedScore),
        )
    }
}
