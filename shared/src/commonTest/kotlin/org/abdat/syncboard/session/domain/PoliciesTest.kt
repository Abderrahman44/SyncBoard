package org.abdat.syncboard.session.domain

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PoliciesTest {

    private var clock = 0L
    private val now = { clock }

    @Test
    fun `five wrong pins lock the address out for a minute`() {
        val guard = PinGuard(now = now)
        repeat(5) { clock += 1_000; guard.failed("10.0.0.9") }
        // Locked from the fifth failure (t = 5 s) until t = 65 s.
        assertTrue(guard.isLockedOut("10.0.0.9"))
        assertFalse(guard.isLockedOut("10.0.0.8"))
        clock = 64_999
        assertTrue(guard.isLockedOut("10.0.0.9"))
        clock = 65_000
        assertFalse(guard.isLockedOut("10.0.0.9"))
    }

    @Test
    fun `failures age out`() {
        val guard = PinGuard(now = now)
        repeat(4) { guard.failed("a") }
        clock += 61_000
        guard.failed("a")
        assertFalse(guard.isLockedOut("a"))
    }

    @Test
    fun `a correct pin resets the count`() {
        val guard = PinGuard(now = now)
        repeat(4) { guard.failed("a") }
        guard.succeeded("a")
        guard.failed("a")
        assertFalse(guard.isLockedOut("a"))
    }

    @Test
    fun `two hundred messages per second`() {
        val guard = FloodGuard(200, now)
        repeat(200) { assertTrue(guard.tryAcquire()) }
        assertFalse(guard.tryAcquire())
        clock += 999
        assertFalse(guard.tryAcquire())
        clock += 1
        assertTrue(guard.tryAcquire())
    }

    @Test
    fun `lowest free slot, then wrap`() {
        assertEquals(0, PresenceSlots.next(emptySet()))
        assertEquals(2, PresenceSlots.next(setOf(0, 1, 3)))
        assertEquals(1, PresenceSlots.next((0 until 9).toSet()))
    }

    @Test
    fun `backoff grows and caps`() {
        val policy = ReconnectPolicy(Random(1), jitter = 0.0)
        assertEquals(500, policy.delayMillis(0))
        assertEquals(1_000, policy.delayMillis(1))
        assertEquals(10_000, policy.delayMillis(10))
        assertEquals(10_000, policy.delayMillis(1_000))
    }

    @Test
    fun `jitter stays within twenty percent`() {
        val policy = ReconnectPolicy(Random(42))
        repeat(1_000) {
            val d = policy.delayMillis(3)
            assertTrue(d in 3_200..4_800, "delay $d")
        }
    }

    @Test
    fun `ask after two minutes`() {
        val policy = ReconnectPolicy(Random(1))
        assertFalse(policy.shouldAsk(119_999))
        assertTrue(policy.shouldAsk(120_000))
        assertTrue(policy.shouldAsk(121_000))
    }
}
