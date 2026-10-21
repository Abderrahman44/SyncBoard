package org.abdat.syncboard.session.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.abdat.syncboard.kernel.PeerId

class PresenceTrackerTest {

    private val me = PeerId("me")
    private fun peer(id: String, name: String = id) =
        Peer(PeerId(id), DisplayName.parse(name).getOrThrow(), SessionRole.Student, canDraw = true, presenceSlot = 0)
    private val self = peer("me", "Me")
    private val host = peer("host", "Host")
    private fun names(change: PresenceChange?) = when (change) {
        is PresenceChange.Joined -> change.names.map { it.value }
        is PresenceChange.Left -> change.names.map { it.value }
        else -> null
    }

    @Test
    fun `the first list is a baseline`() {
        val tracker = PresenceTracker(me)
        assertFalse(tracker.observe(listOf(host, self, peer("a"), peer("b")), connected = true))
        assertNull(tracker.flush())
    }

    @Test
    fun `one join names the peer`() {
        val tracker = PresenceTracker(me)
        tracker.observe(listOf(host, self), connected = true)
        assertTrue(tracker.observe(listOf(host, self, peer("ada", "Ada")), connected = true))
        val change = tracker.flush()
        assertTrue(change is PresenceChange.Joined)
        assertEquals(listOf("Ada"), names(change))
    }

    @Test
    fun `one leave names the peer that left`() {
        val tracker = PresenceTracker(me)
        tracker.observe(listOf(host, self, peer("ada", "Ada")), connected = true)
        tracker.observe(listOf(host, self), connected = true)
        val change = tracker.flush()
        assertTrue(change is PresenceChange.Left)
        assertEquals(listOf("Ada"), names(change))
    }

    @Test
    fun `a class arriving in a burst is one change`() {
        val tracker = PresenceTracker(me)
        tracker.observe(listOf(host, self), connected = true)
        val class12 = (1..12).map { peer("s$it") }
        val started = class12.indices.map { n -> tracker.observe(listOf(host, self) + class12.take(n + 1), connected = true) }
        assertEquals(listOf(true) + List(11) { false }, started)
        assertEquals(12, names(tracker.flush())?.size)
    }

    @Test
    fun `joins and leaves together are counted`() {
        val tracker = PresenceTracker(me)
        tracker.observe(listOf(host, self, peer("a"), peer("b")), connected = true)
        tracker.observe(listOf(host, self, peer("c"), peer("d"), peer("e")), connected = true)
        assertEquals(PresenceChange.Mixed(joined = 3, left = 2), tracker.flush())
    }

    @Test
    fun `a quick reconnect cancels out`() {
        val tracker = PresenceTracker(me)
        tracker.observe(listOf(host, self, peer("a")), connected = true)
        tracker.observe(listOf(host, self), connected = true)
        tracker.observe(listOf(host, self, peer("a")), connected = true)
        assertFalse(tracker.hasPending)
        assertNull(tracker.flush())
    }

    @Test
    fun `our own peer never counts`() {
        val tracker = PresenceTracker(me)
        tracker.observe(listOf(host), connected = true)
        assertFalse(tracker.observe(listOf(host, self), connected = true))
        assertNull(tracker.flush())
    }

    @Test
    fun `nothing is reported across our own reconnect`() {
        val tracker = PresenceTracker(me)
        tracker.observe(listOf(host, self, peer("a")), connected = true)
        tracker.observe(listOf(host, self, peer("a"), peer("b")), connected = true)
        tracker.observe(emptyList(), connected = false)
        assertFalse(tracker.hasPending)
        // Back online with two newcomers: they become the baseline.
        assertFalse(tracker.observe(listOf(host, self, peer("a"), peer("b"), peer("c"), peer("d")), connected = true))
        assertNull(tracker.flush())
        tracker.observe(listOf(host, self, peer("a"), peer("b"), peer("c")), connected = true)
        assertEquals(listOf("d"), names(tracker.flush()))
    }
}
