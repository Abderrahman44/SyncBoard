package org.abdat.syncboard.session.domain

import org.abdat.syncboard.kernel.PeerId

enum class QuizPhase { Lobby, Question, Reveal, Podium }

data class QuizQuestionWire(
    val id: Int,
    val category: String,
    val prompt: String,
    val options: List<String>,
)

data class QuizBankWire(
    val questions: List<QuizQuestionWire>,
)

data class QuizSettingsWire(
    val rounds: Int,
    val seconds: Int,
    val bankId: String,
    val hostPlays: Boolean,
)

data class QuizRevealInfo(
    val correctIndex: Int,
    val explanation: String?,
    val roundPoints: Map<PeerId, Int>,
)

data class QuizAnswerKeyItem(
    val questionIndex: Int,
    val correctIndex: Int,
    val explanation: String?,
)

data class QuizAnswerKeyWire(
    val items: List<QuizAnswerKeyItem>,
)

data class PeerProgressWire(
    val peerId: PeerId,
    val name: DisplayName,
    val questionsAnswered: Int,
    val totalQuestions: Int,
    val completed: Boolean,
    val score: Int = 0,
)

data class PublicQuizState(
    val phase: QuizPhase,
    val settings: QuizSettingsWire,
    val questionIndex: Int? = null,
    val remaining: Long? = null,
    val deadlineEpochMillis: Long? = null,
    val scores: List<ScoreLine>,
    val progress: List<PeerProgressWire> = emptyList(),
    val reveal: QuizRevealInfo? = null,
)

/**
 * The quiz protocol as domain values (specs/wire-protocol/spec.md).
 * `QuizMessage` travels over the wire as a `quiz` frame.
 */
sealed interface QuizMessage {

    // ── Host → student ──────────────────────────────────────────────────

    /** Upfront bank containing all questions for the match, with answer keys omitted. */
    data class Bank(val bank: QuizBankWire) : QuizMessage

    /** Snapshot of the quiz game state sent on phase transitions and timer updates. */
    data class State(val state: PublicQuizState) : QuizMessage

    /** Answer key and explanations delivered once a player completes all questions or match ends. */
    data class Key(val key: QuizAnswerKeyWire) : QuizMessage

    // ── Student → host ──────────────────────────────────────────────────

    /** A player's multiple-choice answer; re-sending the same index before finishing replaces it. */
    data class Answer(val questionIndex: Int, val optionIndex: Int) : QuizMessage

    /** A player's request to finish the quiz; answers can no longer change afterwards. */
    data object Finish : QuizMessage
}
