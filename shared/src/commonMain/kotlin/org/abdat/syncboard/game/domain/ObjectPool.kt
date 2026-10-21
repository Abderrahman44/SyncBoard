package org.abdat.syncboard.game.domain

import kotlin.random.Random

/**
 * Fair object selector that draws without replacement until exhausted, then refills (design D8, SRS §3.11).
 */
class ObjectPool(private val random: Random) {
    private val pool = mutableListOf<String>()
    private val usedInCycle = mutableSetOf<String>()
    private var previousKey: String? = null

    /**
     * Picks the next object from [deckObjects]. Returns null if [deckObjects] is empty.
     */
    fun next(deckObjects: List<GameObject>): GameObject? {
        if (deckObjects.isEmpty()) return null

        val currentDeckKeys = deckObjects.map { it.key }.toSet()

        // 1. Reconcile with the deck snapshot:
        // Drop any keys that were removed from the deck
        pool.retainAll(currentDeckKeys)
        usedInCycle.retainAll(currentDeckKeys)
        if (previousKey !in currentDeckKeys) previousKey = null

        // Add any newly added keys from the deck that haven't been in pool or usedInCycle
        for (key in currentDeckKeys) {
            if (key !in pool && key !in usedInCycle) {
                pool.add(key)
            }
        }

        // 2. Refill if pool is empty
        if (pool.isEmpty()) {
            pool.addAll(currentDeckKeys)
            usedInCycle.clear()
        }

        // 3. Avoid previous key if another candidate is available
        val eligible = if (previousKey != null && pool.size > 1) {
            pool.filter { it != previousKey }
        } else {
            pool
        }

        val chosenKey = eligible[random.nextInt(eligible.size)]
        pool.remove(chosenKey)
        usedInCycle.add(chosenKey)
        previousKey = chosenKey

        return deckObjects.first { it.key == chosenKey }
    }
}
