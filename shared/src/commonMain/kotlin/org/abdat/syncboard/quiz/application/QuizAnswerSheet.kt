package org.abdat.syncboard.quiz.application

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * This device's answers and shown question for the running match.
 *
 * [matchKey] is the match's `deadlineEpochMillis`, unique per start; an operation carrying a
 * different key starts a fresh sheet, so a new match never inherits old answers.
 * [cursor] is the shown question: `null` means "first unanswered", and a value equal to the
 * question count means the review step. Only the player's own actions move it.
 */
data class AnswerSheet(
    val matchKey: Long? = null,
    val answers: Map<Int, Int> = emptyMap(),
    val cursor: Int? = null,
    val finished: Boolean = false,
)

/** Holds the [AnswerSheet] outside any screen so it survives re-subscription (design D2). */
class QuizAnswerSheet {
    private val _sheet = MutableStateFlow(AnswerSheet())
    val sheet: StateFlow<AnswerSheet> = _sheet.asStateFlow()

    /** Records [option] for [index] and moves forward to the next unanswered question, never back. */
    fun answer(matchKey: Long, index: Int, option: Int, total: Int): Boolean {
        var accepted = false
        _sheet.update { current ->
            accepted = false
            val sheet = current.forMatch(matchKey)
            if (sheet.finished || index !in 0 until total) return@update sheet
            accepted = true
            val answers = sheet.answers + (index to option)
            val next = ((index + 1) until total).firstOrNull { it !in answers } ?: total
            sheet.copy(answers = answers, cursor = next)
        }
        return accepted
    }

    /** Shows question [index]; [total] opens the review step. */
    fun goTo(matchKey: Long, index: Int, total: Int) {
        _sheet.update { current ->
            val sheet = current.forMatch(matchKey)
            if (sheet.finished) sheet else sheet.copy(cursor = index.coerceIn(0, total))
        }
    }

    /** Freezes the answers; returns false if this match was already finished. */
    fun finish(matchKey: Long): Boolean {
        var changed = false
        _sheet.update { current ->
            val sheet = current.forMatch(matchKey)
            changed = !sheet.finished
            sheet.copy(finished = true)
        }
        return changed
    }

    private fun AnswerSheet.forMatch(key: Long): AnswerSheet = if (matchKey == key) this else AnswerSheet(matchKey = key)
}
