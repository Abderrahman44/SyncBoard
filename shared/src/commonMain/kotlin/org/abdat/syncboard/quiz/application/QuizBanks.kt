package org.abdat.syncboard.quiz.application

import kotlinx.coroutines.flow.Flow
import org.abdat.syncboard.quiz.domain.CategorySummary
import org.abdat.syncboard.quiz.domain.Question
import org.abdat.syncboard.quiz.domain.QuizBank
import org.abdat.syncboard.quiz.domain.QuizBankSummary

/**
 * Port for accessing, observing and managing quiz banks.
 */
interface QuizBanks {

    /**
     * Observes all quiz banks alphabetically by name, each with question count.
     */
    fun observeBanks(): Flow<List<QuizBankSummary>>

    /**
     * Returns the full quiz bank with [id], or null if not found.
     */
    suspend fun getBank(id: String): QuizBank?

    /**
     * Returns the categories and their question counts for the given [bankId].
     */
    suspend fun getCategories(bankId: String): List<CategorySummary>

    /**
     * Returns questions for the given [bankId], optionally filtered by [categories].
     * If [categories] is empty, returns all questions for the bank.
     */
    suspend fun getQuestions(bankId: String, categories: Set<String> = emptySet()): List<Question>

    /**
     * Creates a new quiz bank with the given name, subject, and questions.
     * All or nothing transaction.
     */
    suspend fun create(
        name: String,
        subject: String,
        questions: List<Question>,
        filePath: String? = null,
    ): Result<QuizBank>

    /**
     * Deletes the quiz bank with [id] and all its questions.
     */
    suspend fun delete(id: String): Result<Unit>
}
