package org.abdat.syncboard.session.application

import kotlinx.coroutines.flow.Flow
import org.abdat.syncboard.board.domain.BoardChange
import org.abdat.syncboard.board.domain.ChangeId
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.HostAddress
import org.abdat.syncboard.session.domain.SessionLimits
import org.abdat.syncboard.session.domain.SyncMessage

/** WebSocket close codes (system_design §6.7); 4xxx are SyncBoard's own. */
enum class CloseCode(val code: Short) {
    NORMAL(1000),
    GOING_AWAY(1001),
    TOO_BIG(1009),
    INTERNAL(1011),
    /** The host is at its socket cap (`SessionLimits.maxSockets`). */
    TRY_AGAIN_LATER(1013),
    LAGGING(4001),
    REMOVED(4002),
    REPLACED(4003),
    HANDSHAKE_TIMEOUT(4004),
}

/**
 * One connection between a host and a student, carrying protocol messages as domain values
 * (design D1). Messages arrive in the order they were sent; [SyncMessage.LiveBatch] and
 * [SyncMessage.Live] may be dropped, nothing else is. The Ktor adapter implements this over
 * JSON frames (`FramedSyncLink` over a [Connection]), with the size, syntax and mapping checks of
 * domain_design §9.3 in its reader.
 */
interface SyncLink {
    /** The remote address, for the PIN lockout only; never shown or logged. */
    val peerAddress: String

    /** Received messages; completes when the link closes, from either side. Collect it once. */
    val incoming: Flow<SyncMessage>

    /** Sends [message]; does nothing once the link is closed. */
    suspend fun send(message: SyncMessage)

    suspend fun close(code: CloseCode)
}

/** A running host endpoint. */
interface SyncServer {
    val port: Int
    val connections: Flow<SyncLink>
    suspend fun stop()
}

interface SyncHostTransport {
    suspend fun start(limits: SessionLimits): SyncServer
}

interface SyncClientTransport {
    /** Fails with `SessionError.HostUnreachable` when no host answers in time. */
    suspend fun connect(address: HostAddress, timeoutMillis: Long): Result<SyncLink>
}

/**
 * One received WebSocket frame (design D1). [byteSize] is the payload size as received, measured
 * before any decoding, so the size check never touches an oversized text.
 */
sealed interface RawFrame {
    val byteSize: Int

    class Text(val text: String, override val byteSize: Int) : RawFrame

    /** Always refused: the protocol is text only. */
    class Binary(override val byteSize: Int) : RawFrame
}

/**
 * One socket below [SyncLink]: frames, not messages. `FramedSyncLink` adapts it to the typed seam,
 * with the inbound checks in its reader. Ktor implements it on real sockets, tests in memory.
 */
interface Connection {
    /** The peer's IP address only, for the PIN lockout; never shown or logged. */
    val remoteAddress: String

    /** Received frames; completes when the socket closes, from either side. Collect it once. */
    val incoming: Flow<RawFrame>

    /** Sends one text frame; does nothing once the socket is closed. */
    suspend fun send(text: String)

    suspend fun close(code: CloseCode)
}

/** A listening host socket. [port] is the port actually bound. */
interface BoundServer {
    val port: Int
    val connections: Flow<Connection>
    suspend fun stop()
}

interface HostTransport {
    /** Binds [preferredPort], or a port the OS chooses when it is taken. */
    suspend fun start(preferredPort: Int, limits: SessionLimits): BoundServer
}

interface ClientTransport {
    /** Fails with `SessionError.HostUnreachable` when no host answers within [timeoutMillis]. */
    suspend fun connect(address: HostAddress, timeoutMillis: Long): Result<Connection>
}

/** A student's unacknowledged changes, persisted so they survive process death (design D9). */
interface OutboxStore {
    suspend fun append(boardId: BoardId, change: BoardChange)
    suspend fun remove(boardId: BoardId, id: ChangeId)

    /** Stored changes in change-number order. */
    suspend fun load(boardId: BoardId): List<BoardChange>

    /** The highest change number ever appended for [boardId]; never decreases, even after [remove]. 0 if none. */
    suspend fun highestNumber(boardId: BoardId): Long
}
