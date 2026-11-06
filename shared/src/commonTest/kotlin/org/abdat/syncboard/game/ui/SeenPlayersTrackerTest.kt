package org.abdat.syncboard.game.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.abdat.syncboard.kernel.PeerId

class SeenPlayersTrackerTest {

    @Test
    fun initialPlayersAreNotNew() {
        val p1 = PeerId("peer-1")
        val p2 = PeerId("peer-2")
        val tracker = SeenPlayersTracker(setOf(p1, p2))

        assertFalse(tracker.isNew(p1))
        assertFalse(tracker.isNew(p2))
        assertTrue(tracker.newPlayerIds(listOf(p1, p2)).isEmpty())
    }

    @Test
    fun newlyJoinedPlayerIsMarkedNewUntilHostAction() {
        val p1 = PeerId("peer-1")
        val tracker = SeenPlayersTracker(setOf(p1))

        val p2 = PeerId("peer-2")
        val currentPlayers = listOf(p1, p2)

        assertTrue(tracker.isNew(p2))
        assertEquals(setOf(p2), tracker.newPlayerIds(currentPlayers))

        // Host performs an action: mark all seen
        tracker.markAllSeen(currentPlayers)

        assertFalse(tracker.isNew(p2))
        assertTrue(tracker.newPlayerIds(currentPlayers).isEmpty())
    }

    @Test
    fun subsequentJoinsAreTrackedCorrectly() {
        val p1 = PeerId("peer-1")
        val tracker = SeenPlayersTracker(setOf(p1))

        val p2 = PeerId("peer-2")
        tracker.markAllSeen(listOf(p1, p2))

        val p3 = PeerId("peer-3")
        assertTrue(tracker.isNew(p3))
        assertFalse(tracker.isNew(p2))
        assertEquals(setOf(p3), tracker.newPlayerIds(listOf(p1, p2, p3)))
    }
}
