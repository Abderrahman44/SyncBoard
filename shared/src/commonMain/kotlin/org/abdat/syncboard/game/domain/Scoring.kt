package org.abdat.syncboard.game.domain

import kotlin.math.ceil
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.session.domain.DisplayName
import org.abdat.syncboard.session.domain.ScoreLine

data class RankedScore(
    val rank: Int,
    val peer: PeerId,
    val name: DisplayName,
    val points: Int,
    val online: Boolean,
)

/**
 * Calculates game points and standard competition rankings (design D9, draw-guess-game spec).
 */
object Scoring {

    const val DRAWER_POINTS: Int = 50

    /**
     * Guesser earns `50 + ceil(50 * remaining / duration)` points (50 to 100).
     */
    fun guesserPoints(remainingMillis: Long, durationSeconds: Int): Int {
        val durationMillis = durationSeconds * 1000.0
        val remaining = remainingMillis.coerceIn(0L, durationSeconds * 1000L).toDouble()
        val bonus = ceil(50.0 * (remaining / durationMillis)).toInt()
        return (50 + bonus).coerceIn(50, 100)
    }

    /**
     * Standard competition ranking (1, 2, 2, 4):
     * Players with equal points share a rank.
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
