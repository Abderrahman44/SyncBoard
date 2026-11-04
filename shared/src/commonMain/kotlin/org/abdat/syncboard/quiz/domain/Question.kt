package org.abdat.syncboard.quiz.domain

/**
 * A multiple choice question in a quiz bank.
 *
 * @param position 0-based index within the bank
 * @param category question category (e.g. "Types of Machine Learning")
 * @param prompt question prompt text
 * @param options exactly 4 choices (A, B, C, D)
 * @param correctIndex 0..3 indicating which option is correct
 * @param explanation optional explanation shown during the reveal phase
 */
data class Question(
    val position: Int,
    val category: String,
    val prompt: String,
    val options: List<String>,
    val correctIndex: Int,
    val explanation: String? = null,
) {
    val id: Int get() = position

    init {
        require(options.size == 4) { "A question must have exactly 4 options, had ${options.size}" }
        require(correctIndex in 0..3) { "Correct option index must be in 0..3, had $correctIndex" }
    }
}
