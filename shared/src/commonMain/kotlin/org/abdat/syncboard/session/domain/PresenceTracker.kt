package org.abdat.syncboard.session.domain

import org.abdat.syncboard.kernel.PeerId

/** Who came and went since the last notice (presence-notices spec). */
sealed interface PresenceChange {
    data class Joined(val names: List<DisplayName>) : PresenceChange
    data class Left(val names: List<DisplayName>) : PresenceChange
    data class Mixed(val joined: Int, val left: Int) : PresenceChange
}

/**
 * Turns successive peer lists into join and leave notices (design D9). The first list after
 * joining, hosting or reconnecting is only a baseline, a peer that left and came back between
 * two flushes cancels out, and our own peer never counts. Not thread-safe; one per board screen.
 */
class PresenceTracker(private val localPeerId: PeerId) {

    private var baseline: Map<PeerId, DisplayName>? = null
    private val joined = LinkedHashMap<PeerId, DisplayName>()
    private val left = LinkedHashMap<PeerId, DisplayName>()

    val hasPending: Boolean get() = joined.isNotEmpty() || left.isNotEmpty()

    /**
     * Takes the latest peer list; [connected] is false while this device is reconnecting or
     * offline. Returns true when this call made the first pending change, so the caller can start
     * gathering the burst.
     */
    fun observe(peers: List<Peer>, connected: Boolean): Boolean {
        if (!connected) {
            baseline = null
            joined.clear()
            left.clear()
            return false
        }
        val current = peers.filter { it.id != localPeerId }.associate { it.id to it.name }
        val previous = baseline
        baseline = current
        if (previous == null) return false
        val wasPending = hasPending
        (current.keys - previous.keys).forEach { id ->
            if (left.remove(id) == null) joined[id] = current.getValue(id)
        }
        (previous.keys - current.keys).forEach { id ->
            if (joined.remove(id) == null) left[id] = previous.getValue(id)
        }
        return !wasPending && hasPending
    }

    /** The gathered change, or null when everything cancelled out. Clears what was pending. */
    fun flush(): PresenceChange? {
        val change = when {
            joined.isNotEmpty() && left.isNotEmpty() -> PresenceChange.Mixed(joined.size, left.size)
            joined.isNotEmpty() -> PresenceChange.Joined(joined.values.toList())
            left.isNotEmpty() -> PresenceChange.Left(left.values.toList())
            else -> null
        }
        joined.clear()
        left.clear()
        return change
    }
}
