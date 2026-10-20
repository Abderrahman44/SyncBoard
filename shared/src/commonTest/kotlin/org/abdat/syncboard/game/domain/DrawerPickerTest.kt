package org.abdat.syncboard.game.domain

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import org.abdat.syncboard.kernel.PeerId

class DrawerPickerTest {

    @Test
    fun `everyone draws equally`() {
        val picker = DrawerPicker(Random(42))
        val players = setOf(PeerId("p1"), PeerId("p2"), PeerId("p3"))
        val counts = mutableMapOf<PeerId, Int>()

        var previous: PeerId? = null
        repeat(6) {
            val drawer = picker.next(players, previous)!!
            counts[drawer] = (counts[drawer] ?: 0) + 1
            previous = drawer
        }

        assertEquals(3, counts.size)
        players.forEach { p ->
            assertEquals(2, counts[p], "$p did not draw exactly 2 times")
        }
    }

    @Test
    fun `no drawer twice in a row`() {
        // Run multiple refill cycles to test the constraint
        val picker = DrawerPicker(Random(123))
        val players = setOf(PeerId("alice"), PeerId("bob"))

        var previous: PeerId? = null
        repeat(20) {
            val drawer = picker.next(players, previous)!!
            assertNotEquals(previous, drawer, "Drawer was chosen twice in a row")
            previous = drawer
        }
    }

    @Test
    fun `late joiner draws too`() {
        val picker = DrawerPicker(Random(99))
        val originalPlayers = setOf(PeerId("p1"), PeerId("p2"), PeerId("p3"))
        var previous: PeerId? = null

        // Round 1
        previous = picker.next(originalPlayers, previous)

        // Late joiner joins during round 2
        val late = PeerId("late")
        picker.join(late)
        val allPlayers = originalPlayers + late

        // Play remaining 9 rounds (10 rounds total)
        val counts = mutableMapOf<PeerId, Int>()
        counts[previous!!] = 1

        repeat(9) {
            previous = picker.next(allPlayers, previous)!!
            counts[previous!!] = (counts[previous!!] ?: 0) + 1
        }

        // The late joiner must have drawn at least once
        assertTrue((counts[late] ?: 0) >= 1, "Late joiner did not draw")
        // And before anyone draws a 3rd time (max rounds for any player in 10-round game with 4 players is 3)
        assertTrue(counts.values.all { it <= 3 })
    }
}
