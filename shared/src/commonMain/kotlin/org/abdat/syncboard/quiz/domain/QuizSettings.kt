package org.abdat.syncboard.quiz.domain

sealed class QuizSettingsError(message: String) : Exception(message) {
    class InvalidRounds(val rounds: Int) : QuizSettingsError("Questions count must be 1-100, had $rounds")
    class InvalidSeconds(val seconds: Int) : QuizSettingsError("Total quiz duration must be 60-3600 seconds (1-60 minutes), had $seconds")
    class InvalidBank(val bankId: String) : QuizSettingsError("Bank ID cannot be blank: $bankId")
}

/**
 * Validated settings for a Quiz game match.
 *
 * @param rounds number of questions to play in the match
 * @param seconds total match countdown timer in seconds (e.g. 300 = 5 min)
 * @param bankId the selected QuizBank id
 * @param hostPlays whether the host competes as a player
 * @param selectedCategories set of categories filtered for the match (empty = all)
 */
data class QuizSettings(
    val rounds: Int = QuizLimits.DEFAULT_ROUNDS,
    val seconds: Int = QuizLimits.DEFAULT_SECONDS,
    val bankId: String = "",
    val hostPlays: Boolean = true,
    val selectedCategories: Set<String> = emptySet(),
) {
    val totalMinutes: Int get() = (seconds / 60).coerceAtLeast(1)

    fun toWire(): org.abdat.syncboard.session.domain.QuizSettingsWire =
        org.abdat.syncboard.session.domain.QuizSettingsWire(
            rounds = rounds,
            seconds = seconds,
            bankId = bankId,
            hostPlays = hostPlays,
        )

    companion object {
        fun validate(
            rounds: Int,
            seconds: Int,
            bankId: String,
            hostPlays: Boolean,
            selectedCategories: Set<String> = emptySet(),
        ): Result<QuizSettings> {
            if (rounds !in QuizLimits.MIN_ROUNDS..QuizLimits.MAX_ROUNDS) {
                return Result.failure(QuizSettingsError.InvalidRounds(rounds))
            }
            if (seconds !in QuizLimits.MIN_SECONDS..QuizLimits.MAX_SECONDS) {
                return Result.failure(QuizSettingsError.InvalidSeconds(seconds))
            }
            if (bankId.isBlank()) {
                return Result.failure(QuizSettingsError.InvalidBank(bankId))
            }
            return Result.success(
                QuizSettings(
                    rounds = rounds,
                    seconds = seconds,
                    bankId = bankId.trim(),
                    hostPlays = hostPlays,
                    selectedCategories = selectedCategories,
                )
            )
        }
    }
}
