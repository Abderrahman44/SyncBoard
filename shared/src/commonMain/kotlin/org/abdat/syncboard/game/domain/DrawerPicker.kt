package org.abdat.syncboard.game.domain

import kotlin.random.Random
import org.abdat.syncboard.kernel.PeerId

/**
 * Fair drawer selector based on a shuffle bag (design D8, draw-guess-game spec).
 */
class DrawerPicker(private val random: Random) {
    private val bag = mutableListOf<PeerId>()

    fun join(peer: PeerId) {
        if (peer !in bag) {
            bag.add(peer)
        }
    }

    fun remove(peer: PeerId) {
        bag.remove(peer)
    }

    /**
     * Picks the next drawer among [connected] players.
     * [previous] is the drawer of the preceding round (if any).
     */
    fun next(connected: Set<PeerId>, previous: PeerId? = null): PeerId? {
        if (connected.isEmpty()) return null

        val hasConnectedInBag = bag.any { it in connected }
        if (!hasConnectedInBag) {
            val remainingDisconnected = bag.filter { it !in connected }
            bag.clear()
            bag.addAll(connected)
            bag.addAll(remainingDisconnected)
        }

        val candidates = bag.filter { it in connected }
        if (candidates.isEmpty()) return null

        val eligible = if (previous != null && candidates.size > 1) {
            candidates.filter { it != previous }
        } else {
            candidates
        }

        val chosen = eligible[random.nextInt(eligible.size)]
        bag.remove(chosen)
        return chosen
    }
}
