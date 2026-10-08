package org.abdat.syncboard.session.domain

import kotlin.math.min
import kotlin.random.Random

/**
 * Locks an address out after too many wrong PINs (domain_design §7.4). The PIN itself never
 * reaches this class. Confined to the session writer.
 */
class PinGuard(private val limits: SessionLimits = SessionLimits(), private val now: () -> Long) {

    private val failures = HashMap<String, ArrayDeque<Long>>()
    private val lockedUntil = HashMap<String, Long>()

    fun isLockedOut(address: String): Boolean {
        val until = lockedUntil[address] ?: return false
        if (now() < until) return true
        lockedUntil.remove(address)
        return false
    }

    fun failed(address: String) {
        val t = now()
        val recent = failures.getOrPut(address) { ArrayDeque() }
        while (recent.isNotEmpty() && t - recent.first() >= limits.pinWindowMillis) recent.removeFirst()
        recent.addLast(t)
        if (recent.size >= limits.pinMaxFailures) {
            lockedUntil[address] = t + limits.pinLockoutMillis
            failures.remove(address)
        }
    }

    fun succeeded(address: String) {
        failures.remove(address)
    }
}

/** At most [perWindow] events in any [windowMillis] window, for one peer: messages per second (SRS §6.3), uploads per minute. */
class FloodGuard(private val perWindow: Int, private val now: () -> Long, private val windowMillis: Long = 1_000) {

    private val recent = ArrayDeque<Long>()

    fun tryAcquire(): Boolean {
        val t = now()
        while (recent.isNotEmpty() && t - recent.first() >= windowMillis) recent.removeFirst()
        if (recent.size >= perWindow) return false
        recent.addLast(t)
        return true
    }
}

/** Presence colors: the lowest free slot of the palette, wrapping when every slot is taken. */
object PresenceSlots {
    const val PALETTE_SIZE = 8

    fun next(inUse: Set<Int>, paletteSize: Int = PALETTE_SIZE): Int =
        (0 until paletteSize).firstOrNull { it !in inUse } ?: (inUse.size % paletteSize)
}

/** Exponential backoff with jitter for a student that lost its host (domain_design §7.4). */
class ReconnectPolicy(
    private val random: Random,
    private val limits: SessionLimits = SessionLimits(),
    /** ±20 % by default; 0 makes delays exact (tests). */
    private val jitter: Double = 0.2,
) {
    fun delayMillis(attempt: Int): Long {
        val base = limits.reconnectBaseMillis.toDouble() * (1L shl min(attempt, 20)).toDouble()
        val capped = min(base, limits.reconnectMaxMillis.toDouble())
        val factor = 1.0 + jitter * (2 * random.nextDouble() - 1)
        return (capped * factor).toLong()
    }

    fun shouldAsk(offlineForMillis: Long): Boolean = offlineForMillis >= limits.reconnectAskAfterMillis
}
