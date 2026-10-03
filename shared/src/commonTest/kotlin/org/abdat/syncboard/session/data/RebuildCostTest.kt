package org.abdat.syncboard.session.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeSource
import kotlinx.coroutines.test.runTest
import org.abdat.syncboard.board.domain.TestItems.text

/**
 * A long offline stint (task 6.8, design risk "rebuild cost"): 2,000 offline edits reconnecting to
 * a 2,000-item board must converge, and in reasonable time.
 */
class RebuildCostTest {

    @Test
    fun `a large outbox reconnecting to a large board converges quickly`() = runTest(timeout = 5.minutes) {
        val h = SyncHarness(this, seed = 9).apply { startHost() }
        val s = h.addStudent()
        h.awaitQuiescence()
        h.net.partition(s.label)
        repeat(2_000) { h.hostDevice.add { text(it.value) } }
        repeat(2_000) { s.add { text(it.value) } }
        val started = TimeSource.Monotonic.markNow()
        h.awaitQuiescence(maxMillis = 600_000)
        val elapsed = started.elapsedNow()
        h.assertConverged()
        assertEquals(4_000, h.hostDevice.items().size)
        // A smoke bound, far above what a laptop needs; it only catches a quadratic blow-up.
        assertTrue(elapsed < 1.minutes, "reconnect took $elapsed")
        println("RebuildCostTest: reconnect with 2,000 pending onto 2,000 items took $elapsed")
    }
}
