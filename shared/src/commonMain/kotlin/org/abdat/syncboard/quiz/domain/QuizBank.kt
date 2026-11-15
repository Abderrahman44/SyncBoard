package org.abdat.syncboard.quiz.domain

/**
 * A collection of multiple choice questions grouped under a title and subject (e.g. "Math", "ML").
 */
data class QuizBank(
    val id: String,
    val name: String,
    val subject: String,
    val createdAt: Long,
    val filePath: String? = null,
    val questions: List<Question> = emptyList(),
) {
    val questionCount: Int get() = questions.size

    val categories: List<String>
        get() = questions.map { it.category }.distinct().sorted()

    fun summary(): QuizBankSummary = QuizBankSummary(
        id = id,
        name = name,
        subject = subject,
        createdAt = createdAt,
        filePath = filePath,
        questionCount = questions.size,
    )
}

/**
 * Lightweight header summary of a quiz bank.
 */
data class QuizBankSummary(
    val id: String,
    val name: String,
    val subject: String,
    val createdAt: Long,
    val filePath: String? = null,
    val questionCount: Int,
)

/**
 * Category summary showing category name and question count.
 */
data class CategorySummary(
    val category: String,
    val questionCount: Int,
)
