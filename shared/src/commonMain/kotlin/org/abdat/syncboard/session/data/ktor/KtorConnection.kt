package org.abdat.syncboard.session.data.ktor

import io.ktor.websocket.CloseReason
import io.ktor.websocket.DefaultWebSocketSession
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.consumeAsFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onCompletion
import org.abdat.syncboard.session.application.CloseCode
import org.abdat.syncboard.session.application.Connection
import org.abdat.syncboard.session.application.RawFrame

/** The largest frame Ktor accepts (design D9): frames of 1–2 MiB still reach the gate and get `TOO_LARGE`. */
internal const val MAX_FRAME_BYTES: Long = 2L shl 20

internal const val WS_PATH = "/ws"
internal const val HEALTH_PATH = "/health"

/** `/asset/{hash}`: an image or sound by its `AssetId` (asset-transfer spec). */
internal const val ASSET_PATH = "/asset"
internal const val HASH = "hash"
internal const val ASSET_ROUTE = "$ASSET_PATH/{$HASH}"

/**
 * A Ktor WebSocket as a [Connection], on the host and on a student alike (design D9). A text
 * frame's size is taken from its bytes before UTF-8 decoding, and a frame over [maxTextBytes]
 * is never decoded: the gate refuses it on size alone. Anything but text becomes
 * [RawFrame.Binary]; control frames are handled by Ktor.
 */
class KtorConnection(
    private val session: DefaultWebSocketSession,
    override val remoteAddress: String,
    private val maxTextBytes: Int,
) : Connection {

    private val done = CompletableDeferred<Unit>()

    override val incoming: Flow<RawFrame> = session.incoming.consumeAsFlow()
        .map { frame ->
            val size = frame.data.size
            when {
                frame !is Frame.Text -> RawFrame.Binary(size)
                size > maxTextBytes -> RawFrame.Text("", size)
                else -> RawFrame.Text(frame.readText(), size)
            }
        }
        .catch {
            // A socket that was aborted, reset or cancelled under us has simply ended. Its
            // cancellation is not the reader's: rethrowing it would silently end the session's loop.
            // (catch never sees the reader's own cancellation.)
        }
        .onCompletion { done.complete(Unit) }

    override suspend fun send(text: String) {
        try {
            session.outgoing.send(Frame.Text(text))
        } catch (_: Exception) {
            // The socket is closed (possibly with a cancellation as its cause); sending does nothing then.
            currentCoroutineContext().ensureActive()
        }
    }

    override suspend fun close(code: CloseCode) {
        try {
            session.close(CloseReason(code.code, ""))
        } catch (_: Exception) {
            currentCoroutineContext().ensureActive()
        }
        done.complete(Unit)
    }

    /** Suspends until this side closed the socket or its frames ended (the peer closed, or it failed). */
    suspend fun awaitClosed() = done.await()

    /** Drops the socket without a close handshake, like a lost network (loopback tests). */
    internal fun abort() = session.cancel()
}
