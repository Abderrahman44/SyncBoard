package org.abdat.syncboard.quiz.domain

object QuizLimits {
    const val MIN_ROUNDS: Int = 1
    const val MAX_ROUNDS: Int = 100
    const val DEFAULT_ROUNDS: Int = 10

    const val MIN_TOTAL_MINUTES: Int = 1
    const val MAX_TOTAL_MINUTES: Int = 60
    const val DEFAULT_TOTAL_MINUTES: Int = 5
    val ALLOWED_TOTAL_MINUTES: List<Int> = listOf(1, 2, 3, 5, 10, 15, 20, 30)

    const val MIN_SECONDS: Int = 60
    const val MAX_SECONDS: Int = 3600
    const val DEFAULT_SECONDS: Int = 300
    val ALLOWED_SECONDS: List<Int> = listOf(60, 120, 180, 300, 600, 900, 1200, 1800)

    const val REVEAL_SECONDS: Int = 5
    const val MAX_PROMPT_LENGTH: Int = 500
    const val MAX_OPTION_LENGTH: Int = 500
    const val MAX_CATEGORY_LENGTH: Int = 100
    const val MAX_SUBJECT_LENGTH: Int = 50
    const val MAX_NAME_LENGTH: Int = 100
    const val MAX_QUESTIONS_PER_BANK: Int = 500
}
