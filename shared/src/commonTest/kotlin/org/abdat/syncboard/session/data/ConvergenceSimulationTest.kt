package org.abdat.syncboard.session.data

import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.test.runTest

/**
 * The convergence simulation suite (SRS §8.1 item 4, amended; task 6.7). For each seed: one host,
 * 2–10 students, random edits, undos, permission changes, disconnects, partitions and jitter, then
 * quiescence. Every student must end with the host's board and an empty outbox.
 */
open class ConvergenceSimulationTest {

    /** True in [FramedConvergenceSimulationTest]: the same scenarios through the real codec (task 4.3). */
    protected open val framed: Boolean = false

    private fun simulate(seed: Int, actions: Int = 500) = runTest(timeout = 5.minutes) {
        val harness = SyncHarness(this, seed, framed = framed)
        harness.startHost()
        val count = harness.random.nextInt(2, 11)
        repeat(count) { harness.addStudent() }
        harness.advance(2_000)
        repeat(actions) { harness.randomAction() }
        // Everyone may draw again, so nothing is left refused, then let the network settle.
        harness.students.forEach { harness.host.setCanDraw(it.peerId, true) }
        harness.awaitQuiescence()
        harness.assertConverged()
        // The run must have done real work, or convergence proves nothing.
        assertTrue(harness.hostBoards.log.last.value > 100, "too few accepted changes")
    }

    @Test fun seed1() = simulate(1)
    @Test fun seed2() = simulate(2)
    @Test fun seed3() = simulate(3)
    @Test fun seed4() = simulate(4)
    @Test fun seed5() = simulate(5)
    @Test fun seed6() = simulate(6)
    @Test fun seed7() = simulate(7)
    @Test fun seed8() = simulate(8)
    @Test fun seed9() = simulate(9)
    @Test fun seed10() = simulate(10)
}
