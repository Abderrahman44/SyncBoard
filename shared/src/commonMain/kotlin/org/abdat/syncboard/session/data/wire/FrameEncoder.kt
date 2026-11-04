package org.abdat.syncboard.session.data.wire

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.abdat.syncboard.session.domain.SyncMessage

/**
 * Encodes messages to text, once per instance for the messages the host fans out (design D7).
 * One encoder serves every link of a host: a relayed `Op` sent to 29 students is encoded once.
 * The last [capacity] (message, text) pairs sit in a ring matched by identity (`===`); common
 * Kotlin has no `IdentityHashMap`, and a scan of 64 costs less than one encode. Messages are
 * immutable, so a hit is always correct.
 */
class FrameEncoder(
    private val codec: ProtocolCodec,
    private val mapper: WireMapper,
    private val capacity: Int = 64,
) {
    private val keys = arrayOfNulls<SyncMessage>(capacity)
    private val texts = arrayOfNulls<String>(capacity)
    private var next = 0
    private val lock = Mutex()

    /** [message] as text. A [SyncMessage.Welcome] is never one frame and must not come here. */
    suspend fun encode(message: SyncMessage): String {
        if (!isShared(message)) return codec.encode(mapper.toWire(message))
        lock.withLock {
            for (i in 0 until capacity) if (keys[i] === message) return texts[i]!!
        }
        // Encoded outside the lock; two links racing on one message both encode, which is only wasted work.
        val text = codec.encode(mapper.toWire(message))
        lock.withLock {
            keys[next] = message
            texts[next] = text
            next = (next + 1) % capacity
        }
        return text
    }

    /** Messages one instance of which goes to many links. Acks, errors and welcomes are per peer. */
    private fun isShared(message: SyncMessage): Boolean =
        message is SyncMessage.Op || message is SyncMessage.Presence || message is SyncMessage.LiveBatch || message is SyncMessage.Game || message is SyncMessage.Quiz
}
