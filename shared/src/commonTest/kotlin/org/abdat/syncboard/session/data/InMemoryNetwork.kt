package org.abdat.syncboard.session.data

import kotlin.math.max
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import org.abdat.syncboard.board.data.utf8Size
import org.abdat.syncboard.kernel.HostAddress
import org.abdat.syncboard.session.application.BoundServer
import org.abdat.syncboard.session.application.ClientTransport
import org.abdat.syncboard.session.application.CloseCode
import org.abdat.syncboard.session.application.Connection
import org.abdat.syncboard.session.application.HostTransport
import org.abdat.syncboard.session.application.RawFrame
import org.abdat.syncboard.session.application.SyncClientTransport
import org.abdat.syncboard.session.application.SyncHostTransport
import org.abdat.syncboard.session.application.SyncLink
import org.abdat.syncboard.session.application.SyncServer
import org.abdat.syncboard.session.domain.SessionError
import org.abdat.syncboard.session.domain.SessionLimits
import org.abdat.syncboard.session.domain.SyncMessage

/**
 * A simulated LAN for sync tests (design D12), generic over what a link carries: typed messages
 * ([InMemorySyncNetwork]) or text frames ([InMemoryFrameNetwork]). It models TCP, not UDP: while
 * a link is up, its reliable payloads arrive in order and none is lost. Latency and jitter delay
 * payloads but never reorder them. Faults are what a WebSocket really suffers: lost connections
 * ([disconnect]), unreachable hosts ([partition]) and, for [isLossy] payloads only, drops
 * ([liveDropRate]). Everything runs on [scope]'s virtual time and draws randomness from [random] only.
 */
open class InMemoryNetwork<M : Any>(
    private val scope: CoroutineScope,
    private val random: Random,
    private val now: () -> Long,
    private val isLossy: (M) -> Boolean,
    var latencyMillis: LongRange = 1L..20L,
    var liveDropRate: Double = 0.0,
    /** Payloads a reader may leave unread before senders to it wait, like a full TCP window. */
    var readerWindow: Int = Int.MAX_VALUE,
) {
    private val servers = HashMap<HostAddress, MemoryServer>()
    private val partitioned = HashSet<String>()
    private val connections = mutableListOf<Link>()

    /** Every close, in order: the client's address and the code. */
    val closeLog = mutableListOf<Pair<String, CloseCode>>()

    /** Links currently open. */
    val openLinks: Int get() = connections.count { !it.closed }

    /** No reliable payload is in flight or waiting to be read. */
    val isIdle: Boolean get() = connections.filterNot { it.closed }.all { it.toHost.isIdle && it.toClient.isIdle }

    /** Starts listening on [address]. */
    protected fun listen(address: HostAddress): MemoryServer = MemoryServer(address).also { servers[address] = it }

    /** Connects [clientAddress] to [address]; the host end is handed to the server. */
    protected suspend fun dial(clientAddress: String, address: HostAddress): Result<Link.End> {
        delay(latency())
        val server = servers[address]
        if (server == null || clientAddress in partitioned) return Result.failure(SessionError.HostUnreachable(address))
        val link = Link(clientAddress, address.toString())
        connections += link
        server.incoming.send(link.hostEnd)
        return Result.success(link.clientEnd)
    }

    /** Drops every open link of [clientAddress] at once; whatever was in flight is lost. */
    fun disconnect(clientAddress: String) {
        connections.filter { it.clientAddress == clientAddress && !it.closed }.forEach { it.fail() }
    }

    /** Cuts [clientAddresses] off: their links drop and connecting fails until [heal]. */
    fun partition(vararg clientAddresses: String) {
        partitioned += clientAddresses
        clientAddresses.forEach(::disconnect)
    }

    fun heal() = partitioned.clear()

    /**
     * The host's address changes from [from] to [to], as after a new DHCP lease: its server now
     * answers at [to] only, and every link to [from] drops.
     */
    fun moveServer(from: HostAddress, to: HostAddress) {
        val server = servers.remove(from) ?: return
        servers[to] = server
        connections.filter { it.hostAddress == from.toString() && !it.closed }.forEach { it.fail() }
    }

    private fun latency(): Long = random.nextLong(latencyMillis.first, latencyMillis.last + 1)

    protected inner class MemoryServer(address: HostAddress) {
        val incoming = Channel<Link.End>(Channel.UNLIMITED)
        val port: Int = address.port

        fun stop() {
            servers.entries.removeAll { it.value === this }
            incoming.close()
        }
    }

    /** One direction of a link. A null payload is the close marker of a graceful close. */
    protected inner class Pipe {
        val out = Channel<M>(Channel.UNLIMITED)
        private val queue = Channel<Pair<Long, M?>>(Channel.UNLIMITED)
        private var lastAt = 0L
        private var inFlight = 0
        var unread = 0
        val backlog: Int get() = inFlight + unread

        private val job: Job = scope.launch {
            for ((at, payload) in queue) {
                delay(max(0L, at - now()))
                inFlight--
                if (payload == null) {
                    out.close()
                    return@launch
                }
                unread++
                out.trySend(payload)
            }
        }

        @OptIn(ExperimentalCoroutinesApi::class)
        val isIdle: Boolean get() = inFlight == 0 && out.isEmpty

        fun offer(payload: M?) {
            if (payload != null && isLossy(payload) && random.nextDouble() < liveDropRate) return
            val at = max(lastAt, now() + latency())
            lastAt = at
            inFlight++
            queue.trySend(at to payload)
        }

        /** Ends this direction now: undelivered payloads are lost and the reader's flow completes. */
        fun cancel() {
            job.cancel()
            queue.cancel()
            while (out.tryReceive().isSuccess) Unit
            out.close()
            inFlight = 0
            unread = 0
        }
    }

    protected inner class Link(val clientAddress: String, val hostAddress: String) {
        val toHost = Pipe()
        val toClient = Pipe()
        val hostEnd = End(clientAddress, toHost, toClient)
        val clientEnd = End(hostAddress, toClient, toHost)
        var closed = false

        /** Graceful close from [from]: what it already sent still arrives, then the other side sees the end. */
        fun close(from: End, code: CloseCode) {
            if (closed) return
            closed = true
            closeLog += clientAddress to code
            from.inbox.cancel()
            from.outgoing.offer(null)
        }

        /** A lost connection: nothing in flight arrives, both sides see the end now. */
        fun fail() {
            if (closed) return
            closed = true
            toHost.cancel()
            toClient.cancel()
        }

        inner class End(val peerAddress: String, val inbox: Pipe, val outgoing: Pipe) {
            val incoming: Flow<M> = inbox.out.receiveAsFlow().onEach { inbox.unread-- }

            suspend fun send(payload: M) {
                while (!closed && outgoing.backlog >= readerWindow) delay(1)
                if (!closed) outgoing.offer(payload)
            }

            fun close(code: CloseCode) = close(this, code)
        }
    }
}

/** The network of typed links: what the sessions see without a codec. Live messages are lossy. */
class InMemorySyncNetwork(
    scope: CoroutineScope,
    random: Random,
    now: () -> Long,
    latencyMillis: LongRange = 1L..20L,
    liveDropRate: Double = 0.0,
    readerWindow: Int = Int.MAX_VALUE,
) : InMemoryNetwork<SyncMessage>(
    scope, random, now, { it is SyncMessage.LiveBatch || it is SyncMessage.Live }, latencyMillis, liveDropRate, readerWindow,
) {
    fun hostTransport(address: HostAddress): SyncHostTransport = object : SyncHostTransport {
        override suspend fun start(limits: SessionLimits): SyncServer {
            val server = listen(address)
            return object : SyncServer {
                override val port: Int = server.port
                override val connections: Flow<SyncLink> = server.incoming.receiveAsFlow().map { it.asLink() }

                override suspend fun stop() = server.stop()
            }
        }
    }

    fun clientTransport(clientAddress: String): SyncClientTransport = object : SyncClientTransport {
        override suspend fun connect(address: HostAddress, timeoutMillis: Long): Result<SyncLink> =
            dial(clientAddress, address).map { it.asLink() }
    }

    private fun Link.End.asLink(): SyncLink = object : SyncLink {
        override val peerAddress: String = this@asLink.peerAddress
        override val incoming: Flow<SyncMessage> = this@asLink.incoming
        override suspend fun send(message: SyncMessage) = this@asLink.send(message)
        override suspend fun close(code: CloseCode) = this@asLink.close(code)
    }
}

/**
 * The network of text frames, below `FramedSyncLink`: what the Ktor transports carry. A `live`
 * frame is lossy, like a `LiveBatch` on the typed network.
 */
class InMemoryFrameNetwork(
    scope: CoroutineScope,
    random: Random,
    now: () -> Long,
    latencyMillis: LongRange = 1L..20L,
    liveDropRate: Double = 0.0,
    readerWindow: Int = Int.MAX_VALUE,
) : InMemoryNetwork<RawFrame>(
    scope, random, now, { it is RawFrame.Text && it.text.startsWith(LIVE_PREFIX) }, latencyMillis, liveDropRate, readerWindow,
) {
    fun hostTransport(address: HostAddress): HostTransport = object : HostTransport {
        override suspend fun start(preferredPort: Int, limits: SessionLimits): BoundServer {
            val server = listen(address)
            return object : BoundServer {
                override val port: Int = server.port
                override val connections: Flow<Connection> = server.incoming.receiveAsFlow().map { it.asConnection() }

                override suspend fun stop() = server.stop()
            }
        }
    }

    fun clientTransport(clientAddress: String): ClientTransport = object : ClientTransport {
        override suspend fun connect(address: HostAddress, timeoutMillis: Long): Result<Connection> =
            dial(clientAddress, address).map { it.asConnection() }
    }

    private fun Link.End.asConnection(): Connection = object : Connection {
        override val remoteAddress: String = this@asConnection.peerAddress
        override val incoming: Flow<RawFrame> = this@asConnection.incoming
        override suspend fun send(text: String) = this@asConnection.send(RawFrame.Text(text, utf8Size(text)))
        override suspend fun close(code: CloseCode) = this@asConnection.close(code)
    }

    private companion object {
        const val LIVE_PREFIX = "{\"type\":\"live\""
    }
}
