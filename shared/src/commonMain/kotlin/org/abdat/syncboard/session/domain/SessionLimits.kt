package org.abdat.syncboard.session.domain

/** All session limits in one place (domain_design §9.5). */
data class SessionLimits(
    /** Hard cap 50 (REQ-3.2.4). */
    val capacity: Int = 30,
    val maxMessageBytes: Int = 1 shl 20,
    val messagesPerSecond: Int = 200,
    /** A student sends at most this many changes per second, well under [messagesPerSecond] (live events need room too). */
    val studentChangesPerSecond: Int = 100,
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
    /** Reliable messages queued for one peer; a full queue means the peer is lagging and is closed. */
    val peerQueueFrames: Int = 4_096,
    /** Live batches queued for one peer; the oldest is dropped first. */
    val lossyQueueFrames: Int = 4,
    /** A pending drag update leaves at most this often. */
    val coalesceMillis: Long = 33,
    /** Live events are relayed in one batch per tick. */
    val liveTickMillis: Long = 33,
    /** A remote in-progress stroke disappears after this long without news. */
    val livePreviewStaleMillis: Long = 3_000,
    /** A laser trail fades out this long after the pen lifts. */
    val laserFadeMillis: Long = 1_000,
    /** A student's view animates to the host's viewport over this long. */
    val spotlightTweenMillis: Long = 120,
    /** Points kept in a laser trail. */
    val laserTrailPoints: Int = 12,
    /** After this long offline, the student is asked whether to keep retrying. */
    val reconnectAskAfterMillis: Long = 120_000,
    val reconnectBaseMillis: Long = 500,
    val reconnectMaxMillis: Long = 10_000,
)
