package org.abdat.syncboard.session.domain

/** All session limits in one place (domain_design §9.5). Defined now; used from LAN sync (P5). */
data class SessionLimits(
    /** Hard cap 50 (REQ-3.2.4). */
    val capacity: Int = 30,
    val maxMessageBytes: Int = 1 shl 20,
    val messagesPerSecond: Int = 200,
    val maxJsonDepth: Int = 32,
    val maxIdLength: Int = 64,
    val logMaxChanges: Int = 50_000,
    /** Whole-item strokes are large; caps memory on a phone host. */
    val logMaxBytes: Long = 32L shl 20,
    val outboxMaxChanges: Int = 10_000,
    val outboxMaxBytes: Long = 5L shl 20,
    val pinMaxFailures: Int = 5,
    val pinWindowMillis: Long = 60_000,
    val pinLockoutMillis: Long = 60_000,
    val maxSockets: Int = 64,
    val handshakeTimeoutMillis: Long = 5_000,
    val heartbeatMillis: Long = 5_000,
    val silenceTimeoutMillis: Long = 15_000,
)
