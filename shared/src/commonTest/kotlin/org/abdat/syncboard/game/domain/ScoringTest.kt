package org.abdat.syncboard.game.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.session.domain.DisplayName
import org.abdat.syncboard.session.domain.ScoreLine

class ScoringTest {

    @Test
    fun `fast guess awards 88 points`() {
        // 60-second round, 45 seconds remaining -> 88 points
        val points = Scoring.guesserPoints(remainingMillis = 45_000L, durationSeconds = 60)
        assertEquals(88, points)
        assertEquals(50, Scoring.DRAWER_POINTS)
    }

    @Test
    fun `the last second awards 51 points`() {
        val points = Scoring.guesserPoints(remainingMillis = 1_000L, durationSeconds = 60)
        assertEquals(51, points)

        val zero = Scoring.guesserPoints(remainingMillis = 0L, durationSeconds = 60)
        assertEquals(50, zero)

        val full = Scoring.guesserPoints(remainingMillis = 60_000L, durationSeconds = 60)
        assertEquals(100, full)
    }

    @Test
    fun `shared rank produces 1 2 2 4 ranking`() {
        val scores = listOf(
            ScoreLine(PeerId("p1"), DisplayName.parse("P1").getOrThrow(), points = 300, online = true),
            ScoreLine(PeerId("p2"), DisplayName.parse("P2").getOrThrow(), points = 250, online = true),
            ScoreLine(PeerId("p3"), DisplayName.parse("P3").getOrThrow(), points = 250, online = true),
            ScoreLine(PeerId("p4"), DisplayName.parse("P4").getOrThrow(), points = 100, online = true),
        )

        val ranked = Scoring.rank(scores)
        assertEquals(listOf(1, 2, 2, 4), ranked.map { it.rank })
        assertEquals(listOf(PeerId("p1"), PeerId("p2"), PeerId("p3"), PeerId("p4")), ranked.map { it.peer })
    }
}
