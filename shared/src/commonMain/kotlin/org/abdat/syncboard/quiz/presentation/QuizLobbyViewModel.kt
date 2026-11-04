package org.abdat.syncboard.quiz.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.abdat.syncboard.quiz.application.HostQuizUseCase
import org.abdat.syncboard.quiz.application.QuizBanks
import org.abdat.syncboard.quiz.data.CsvQuizParser
import org.abdat.syncboard.quiz.domain.CategorySummary
import org.abdat.syncboard.quiz.domain.QuizLimits
import org.abdat.syncboard.quiz.domain.QuizSettings
import org.abdat.syncboard.session.domain.Session

class QuizLobbyViewModel(
    private val quizBanks: QuizBanks,
    private val hostQuizUseCase: HostQuizUseCase,
) : ViewModel() {

    private val _state = MutableStateFlow(QuizLobbyState())
    val state: StateFlow<QuizLobbyState> = _state.asStateFlow()

    init {
        quizBanks.observeBanks().onEach { bankSummaries ->
            _state.update { current ->
                val selectedId = current.selectedBank?.id ?: bankSummaries.firstOrNull()?.id
                current.copy(banks = bankSummaries)
            }
            if (_state.value.selectedBank == null && bankSummaries.isNotEmpty()) {
                selectBank(bankSummaries.first().id)
            }
        }.launchIn(viewModelScope)
    }

    fun selectBank(bankId: String) {
        viewModelScope.launch {
            val bank = quizBanks.getBank(bankId) ?: return@launch
            val categories = quizBanks.getCategories(bankId)
            val totalQuestions = bank.questionCount
            _state.update {
                it.copy(
                    selectedBank = bank,
                    categories = categories,
                    selectedCategories = emptySet(), // empty = all categories
                    maxQuestionCount = totalQuestions,
                    questionCount = minOf(it.questionCount, totalQuestions).coerceAtLeast(1),
                )
            }
        }
    }

    fun toggleCategory(category: String) {
        val currentSelected = _state.value.selectedCategories.toMutableSet()
        if (category in currentSelected) {
            currentSelected.remove(category)
        } else {
            currentSelected.add(category)
        }

        val allCategories = _state.value.categories
        val matchingCount = if (currentSelected.isEmpty()) {
            _state.value.selectedBank?.questionCount ?: 0
        } else {
            allCategories.filter { it.category in currentSelected }.sumOf { it.questionCount }
        }

        _state.update {
            it.copy(
                selectedCategories = currentSelected,
                maxQuestionCount = matchingCount,
                questionCount = it.questionCount.coerceIn(1, maxOf(1, matchingCount)),
            )
        }
    }

    fun setQuestionCount(count: Int) {
        _state.update {
            it.copy(questionCount = count.coerceIn(1, maxOf(1, it.maxQuestionCount)))
        }
    }

    fun setSeconds(seconds: Int) {
        if (seconds in QuizLimits.MIN_SECONDS..QuizLimits.MAX_SECONDS) {
            _state.update { it.copy(seconds = seconds) }
        }
    }

    fun setHostPlays(hostPlays: Boolean) {
        _state.update { it.copy(hostPlays = hostPlays) }
    }

    fun setSessionName(name: String) {
        _state.update { it.copy(sessionName = name) }
    }

    fun setSessionPin(pin: String) {
        _state.update { it.copy(sessionPin = pin) }
    }

    fun openImportDialog() {
        _state.update { it.copy(isImportDialogOpen = true, importPreview = null, errorMessage = null) }
    }

    fun closeImportDialog() {
        _state.update { it.copy(isImportDialogOpen = false, importPreview = null, errorMessage = null) }
    }

    fun previewCsv(fileName: String, csvContent: String) {
        val result = CsvQuizParser.parse(csvContent)
        val defaultTitle = fileName.substringBeforeLast(".").replace("-", " ").replace("_", " ").trim()
            .split(" ").joinToString(" ") { it.replaceFirstChar { c -> c.uppercase() } }
        val categorySummaries = result.questions.groupBy { it.category }
            .map { (cat, list) -> CategorySummary(cat, list.size) }
            .sortedBy { it.category }

        val defaultSubject = if (categorySummaries.size == 1) {
            categorySummaries.first().category
        } else {
            "General"
        }

        _state.update {
            it.copy(
                importPreview = ImportPreviewState(
                    fileName = fileName,
                    title = defaultTitle,
                    subject = defaultSubject,
                    questions = result.questions,
                    categories = categorySummaries,
                    errors = result.errors,
                ),
            )
        }
    }

    fun updateImportTitle(title: String) {
        _state.update { current ->
            current.copy(importPreview = current.importPreview?.copy(title = title))
        }
    }

    fun updateImportSubject(subject: String) {
        _state.update { current ->
            current.copy(importPreview = current.importPreview?.copy(subject = subject))
        }
    }

    fun saveImportedBank() {
        val preview = _state.value.importPreview ?: return
        if (!preview.isValid) return

        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, errorMessage = null) }
            val res = quizBanks.create(
                name = preview.title,
                subject = preview.subject,
                questions = preview.questions,
                filePath = preview.fileName,
            )
            res.fold(
                onSuccess = { created ->
                    _state.update { it.copy(isLoading = false, isImportDialogOpen = false, importPreview = null) }
                    selectBank(created.id)
                },
                onFailure = { error ->
                    _state.update { it.copy(isLoading = false, errorMessage = error.message ?: "Failed to save bank") }
                },
            )
        }
    }

    fun deleteBank(bankId: String) {
        viewModelScope.launch {
            quizBanks.delete(bankId)
        }
    }

    fun startMatch(onSessionStarted: (Session) -> Unit) {
        val current = _state.value
        val bank = current.selectedBank ?: return
        val pin = current.sessionPin.takeIf { it.isNotBlank() }

        val settingsResult = QuizSettings.validate(
            rounds = current.questionCount,
            seconds = current.seconds,
            bankId = bank.id,
            hostPlays = current.hostPlays,
            selectedCategories = current.selectedCategories,
        )

        val settings = settingsResult.getOrElse {
            _state.update { s -> s.copy(errorMessage = it.message) }
            return
        }

        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, errorMessage = null) }
            val result = hostQuizUseCase(
                name = current.sessionName,
                pin = pin,
                initialSettings = settings,
            )
            result.fold(
                onSuccess = { session ->
                    _state.update { it.copy(isLoading = false) }
                    onSessionStarted(session)
                },
                onFailure = { error ->
                    _state.update { it.copy(isLoading = false, errorMessage = error.message) }
                },
            )
        }
    }
}
