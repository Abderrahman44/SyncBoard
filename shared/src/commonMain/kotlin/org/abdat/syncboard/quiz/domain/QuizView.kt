package org.abdat.syncboard.quiz.domain

import org.abdat.syncboard.game.domain.RankedScore
import org.abdat.syncboard.session.domain.PeerProgressWire
import org.abdat.syncboard.session.domain.QuizAnswerKeyWire
import org.abdat.syncboard.session.domain.QuizBankWire
import org.abdat.syncboard.session.domain.QuizPhase
import org.abdat.syncboard.session.domain.QuizQuestionWire
import org.abdat.syncboard.session.domain.QuizRevealInfo
import org.abdat.syncboard.session.domain.QuizSettingsWire
import org.abdat.syncboard.session.domain.ScoreLine

data class QuizView(
    val phase: QuizPhase = QuizPhase.Lobby,
    val settings: QuizSettingsWire = QuizSettingsWire(rounds = 10, seconds = 300, bankId = "", hostPlays = true),
    val questionIndex: Int? = null,
    val currentQuestion: QuizQuestionWire? = null,
    val remainingMillis: Long? = null,
    val deadlineEpochMillis: Long? = null,
    val selectedOption: Int? = null,
    val localAnswers: Map<Int, Int> = emptyMap(),
    val isCompleted: Boolean = false,
    val answerKey: QuizAnswerKeyWire? = null,
    val myScore: Int = 0,
    val scores: List<ScoreLine> = emptyList(),
    val rankedScores: List<RankedScore> = emptyList(),
    val progress: List<PeerProgressWire> = emptyList(),
    val reveal: QuizRevealInfo? = null,
    val bank: QuizBankWire? = null,
    /** Questions this player has answered (local answers, or the host's count after a reconnect). */
    val answeredIndices: Set<Int> = emptySet(),
    /** The player is on the review step after the last question, before finishing. */
    val isReviewing: Boolean = false,
) {
    val totalQuestions: Int get() = bank?.questions?.size ?: settings.rounds
}
