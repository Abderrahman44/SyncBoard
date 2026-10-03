package org.abdat.syncboard.session.data.wire

import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.abdat.syncboard.board.domain.BoardLimits
import org.abdat.syncboard.kernel.HostAddress
import org.abdat.syncboard.session.application.ClientTransport
import org.abdat.syncboard.session.application.HostTransport
import org.abdat.syncboard.session.application.SyncClientTransport
import org.abdat.syncboard.session.application.SyncHostTransport
import org.abdat.syncboard.session.application.SyncLink
import org.abdat.syncboard.session.application.SyncServer
import org.abdat.syncboard.session.domain.SessionLimits

/**
 * Gives `HostSession` its typed transport over a frame-level [HostTransport]: every accepted
 * connection becomes a [FramedSyncLink]. All links of one server share one [FrameEncoder].
 */
class FramedSyncHostTransport(
    private val transport: HostTransport,
    private val preferredPort: Int = HostAddress.DEFAULT_PORT,
    private val boardLimits: BoardLimits = BoardLimits(),
    private val decodeContext: CoroutineContext = EmptyCoroutineContext,
    private val codec: ((SessionLimits) -> ProtocolCodec) = { ProtocolCodec(it.maxJsonDepth) },
) : SyncHostTransport {

    override suspend fun start(limits: SessionLimits): SyncServer {
        val server = transport.start(preferredPort, limits)
        val codec = codec(limits)
        val mapper = WireMapper(boardLimits, limits)
        val gate = InboundGate(limits, codec, mapper)
        val encoder = FrameEncoder(codec, mapper)
        return object : SyncServer {
            override val port: Int get() = server.port
            override val connections: Flow<SyncLink> = server.connections.map { connection ->
                FramedSyncLink(connection, LinkSide.Host, codec, gate, mapper, encoder, decodeContext, limits, boardLimits)
            }

            override suspend fun stop() = server.stop()
        }
    }
}

/** Gives `StudentSession` its typed transport over a frame-level [ClientTransport]. */
class FramedSyncClientTransport(
    private val transport: ClientTransport,
    private val limits: SessionLimits = SessionLimits(),
    private val boardLimits: BoardLimits = BoardLimits(),
    private val decodeContext: CoroutineContext = EmptyCoroutineContext,
) : SyncClientTransport {
    private val codec = ProtocolCodec(limits.maxJsonDepth)
    private val mapper = WireMapper(boardLimits, limits)
    private val gate = InboundGate(limits, codec, mapper)
    private val encoder = FrameEncoder(codec, mapper)

    override suspend fun connect(address: HostAddress, timeoutMillis: Long): Result<SyncLink> =
        transport.connect(address, timeoutMillis).map { connection ->
            FramedSyncLink(connection, LinkSide.Student, codec, gate, mapper, encoder, decodeContext, limits, boardLimits)
        }
}
