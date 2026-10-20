package org.abdat.syncboard.game.domain

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ObjectPoolTest {

    @Test
    fun `no repeats in a small game`() {
        val pool = ObjectPool(Random(42))
        val deck = List(40) { GameObject(name = "Object $it") }

        val chosen = mutableSetOf<String>()
        repeat(8) {
            val obj = pool.next(deck)!!
            assertTrue(chosen.add(obj.key), "Duplicate object chosen in 8-round game: ${obj.name}")
        }
        assertEquals(8, chosen.size)
    }

    @Test
    fun `deck smaller than the game`() {
        val pool = ObjectPool(Random(77))
        val deck = listOf(GameObject(name = "Apple"), GameObject(name = "Banana"), GameObject(name = "Carrot"))

        val firstThree = mutableSetOf<String>()
        repeat(3) {
            firstThree.add(pool.next(deck)!!.key)
        }
        assertEquals(3, firstThree.size)

        // Rounds 4 and 5 reuse objects
        val nextTwo = mutableListOf<String>()
        repeat(2) {
            nextTwo.add(pool.next(deck)!!.key)
        }
        assertEquals(2, nextTwo.size)
    }

    @Test
    fun `object added during a game`() {
        val pool = ObjectPool(Random(88))
        var deck = listOf(
            GameObject(name = "Apple"),
            GameObject(name = "Banana"),
            GameObject(name = "Carrot"),
            GameObject(name = "Date"),
        )

        // Rounds 1-3
        repeat(3) {
            pool.next(deck)
        }

        // Add "telescope" to deck before round 4
        deck = deck + GameObject(name = "telescope")

        // Draw next
        val chosenInRound4 = pool.next(deck)!!
        // The remaining candidates were 1 original object + telescope. One of them is chosen.
        assertTrue(chosenInRound4.key in setOf("apple", "banana", "carrot", "date", "telescope"))

        // Over enough rounds, telescope is chosen
        val allDrawn = mutableSetOf(chosenInRound4.key)
        repeat(10) {
            allDrawn.add(pool.next(deck)!!.key)
        }
        assertTrue("telescope" in allDrawn, "telescope was never drawn")
    }

    @Test
    fun `a removed object is never drawn`() {
        val pool = ObjectPool(Random(99))
        var deck = listOf(
            GameObject(name = "Apple"),
            GameObject(name = "Banana"),
            GameObject(name = "Carrot"),
        )

        // Round 1
        pool.next(deck)

        // Remove Carrot
        deck = listOf(GameObject(name = "Apple"), GameObject(name = "Banana"))

        // Draw 10 more times
        repeat(10) {
            val obj = pool.next(deck)!!
            assertFalse(obj.key == "carrot", "Removed object Carrot was drawn")
        }
    }
}
