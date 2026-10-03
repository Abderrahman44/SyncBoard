package org.abdat.syncboard.board.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.abdat.syncboard.kernel.BoardId

class TimedAutosaveCoordinatorTest {

    private val board = BoardId("b")
    private val flushes = mutableListOf<Long>()

    private fun TestScope.coordinator(flushTakes: Long = 0) = TimedAutosaveCoordinator(backgroundScope) {
        flushes += currentTime
        delay(flushTakes)
    }

    @Test
    fun `saves one second after the last change`() = runTest {
        val autosave = coordinator()
        runCurrent()
        autosave.onChanged(board)
        advanceTimeBy(999)
        assertEquals(emptyList(), flushes)
        advanceTimeBy(2)
        assertEquals(listOf(1_000L), flushes)
    }

    @Test
    fun `each change restarts the idle wait`() = runTest {
        val autosave = coordinator()
        runCurrent()
        autosave.onChanged(board)
        advanceTimeBy(800)
        autosave.onChanged(board)
        advanceTimeBy(900)
        assertEquals(emptyList(), flushes)
        advanceTimeBy(200)
        assertEquals(listOf(1_800L), flushes)
    }

    @Test
    fun `continuous changes are each saved within five seconds`() = runTest {
        val autosave = coordinator()
        runCurrent()
        val changes = mutableListOf<Long>()
        repeat(24) {
            changes += currentTime
            autosave.onChanged(board)
            advanceTimeBy(500)
        }
        advanceTimeBy(6_000)
        changes.forEach { at ->
            assertTrue(flushes.any { it in at..at + 5_000 }, "change at $at not saved within 5 s; saves at $flushes")
        }
    }

    @Test
    fun `no change means no save`() = runTest {
        coordinator()
        advanceTimeBy(60_000)
        assertEquals(emptyList(), flushes)
    }

    @Test
    fun `flushNow saves immediately`() = runTest {
        val autosave = coordinator()
        autosave.onChanged(board)
        autosave.flushNow()
        assertEquals(listOf(0L), flushes)
    }

    @Test
    fun `flushes never overlap`() = runTest {
        var running = 0
        var maxRunning = 0
        val autosave = TimedAutosaveCoordinator(backgroundScope) {
            running++
            maxRunning = maxOf(maxRunning, running)
            delay(300)
            running--
        }
        autosave.onChanged(board)
        advanceTimeBy(900)
        launch { autosave.flushNow() }
        launch { autosave.flushNow() }
        advanceTimeBy(2_000)
        assertEquals(1, maxRunning)
    }
}
