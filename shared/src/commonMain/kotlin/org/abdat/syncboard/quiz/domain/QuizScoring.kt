package org.abdat.syncboard.quiz.domain

import kotlin.math.roundToInt
import org.abdat.syncboard.game.domain.RankedScore
import org.abdat.syncboard.session.domain.ScoreLine

object QuizScoring {
    const val MAX_POINTS: Int = 1000
    const val MIN_POINTS: Int = 500

    /**
     * Calculates points for a correct answer based on remaining time.
     * At 100% time remaining: 1000 points.
     * At 0% time remaining: 500 points.
     * Linearly interpolated: MIN_POINTS + (MAX_POINTS - MIN_POINTS) * (remaining / duration)
     * Incorrect answers receive 0 points.
     */
    fun calculatePoints(remainingMillis: Long, totalDurationMillis: Long, isCorrect: Boolean): Int {
        if (!isCorrect) return 0
        if (totalDurationMillis <= 0L) return MIN_POINTS
        val ratio = (remainingMillis.coerceIn(0L, totalDurationMillis).toDouble() / totalDurationMillis).coerceIn(0.0, 1.0)
        return (MIN_POINTS + (MAX_POINTS - MIN_POINTS) * ratio).roundToInt().coerceIn(MIN_POINTS, MAX_POINTS)
    }

    /**
     * Calculates total match points for self-paced quiz:
     * - 100 points per correct answer.
     * - Up to 50 bonus points per correct answer scaled by remaining match time ratio.
     */
    fun calculateTotalQuizPoints(
        correctCount: Int,
        totalQuestions: Int,
        remainingMillis: Long,
        totalDurationMillis: Long,
    ): Int {
        if (correctCount <= 0) return 0
        val basePoints = correctCount * 100
        val bonus = if (totalDurationMillis > 0L) {
            val ratio = (remainingMillis.coerceIn(0L, totalDurationMillis).toDouble() / totalDurationMillis).coerceIn(0.0, 1.0)
            (correctCount * 50 * ratio).roundToInt()
        } else 0
        return basePoints + bonus
    }

    /**
     * Standard competition ranking (1, 2, 2, 4)
     */
    fun rank(scores: List<ScoreLine>): List<RankedScore> {
        val sorted = scores.sortedByDescending { it.points }
        if (sorted.isEmpty()) return emptyList()

        val result = mutableListOf<RankedScore>()
        var currentRank = 1

        for (i in sorted.indices) {
            val score = sorted[i]
            if (i > 0 && score.points < sorted[i - 1].points) {
                currentRank = i + 1
            }
            result.add(
                RankedScore(
                    rank = currentRank,
                    peer = score.peer,
                    name = score.name,
                    points = score.points,
                    online = score.online,
                )
            )
        }
        return result
    }
}
