package org.abdat.syncboard.quiz.presentation

import org.abdat.syncboard.quiz.data.CsvParseError
import org.abdat.syncboard.quiz.domain.CategorySummary
import org.abdat.syncboard.quiz.domain.Question
import org.abdat.syncboard.quiz.domain.QuizBank
import org.abdat.syncboard.quiz.domain.QuizBankSummary
import org.abdat.syncboard.quiz.domain.QuizLimits
import org.abdat.syncboard.quiz.domain.QuizView
import org.abdat.syncboard.session.domain.BoardSession
import org.abdat.syncboard.session.domain.ConnectionStatus

data class ImportPreviewState(
    val fileName: String,
    val title: String,
    val subject: String,
    val questions: List<Question> = emptyList(),
    val categories: List<CategorySummary> = emptyList(),
    val errors: List<CsvParseError> = emptyList(),
) {
    val isValid: Boolean get() = errors.isEmpty() && questions.isNotEmpty() && title.isNotBlank() && subject.isNotBlank()
}

data class QuizLobbyState(
    val banks: List<QuizBankSummary> = emptyList(),
    val selectedBank: QuizBank? = null,
    val categories: List<CategorySummary> = emptyList(),
    val selectedCategories: Set<String> = emptySet(),
    val questionCount: Int = QuizLimits.DEFAULT_ROUNDS,
    val maxQuestionCount: Int = QuizLimits.DEFAULT_ROUNDS,
    val seconds: Int = QuizLimits.DEFAULT_SECONDS,
    val hostPlays: Boolean = true,
    val sessionName: String = "Quiz Match",
    val sessionPin: String = "",
    val isImportDialogOpen: Boolean = false,
    val importPreview: ImportPreviewState? = null,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
)

data class QuizGameState(
    val view: QuizView = QuizView(),
    val session: BoardSession? = null,
    val isHost: Boolean = false,
    val canSubmitAnswer: Boolean = false,
    /** The player may move between questions and the review step. */
    val canNavigate: Boolean = false,
    /** Every question is answered and the player has not finished yet. */
    val canFinish: Boolean = false,
    val selectedOption: Int? = null,
    val remainingSeconds: Long = 0L,
    val joinLink: String? = null,
    val connectionStatus: ConnectionStatus = ConnectionStatus.Hosting(0),
    val errorMessage: String? = null,
)
