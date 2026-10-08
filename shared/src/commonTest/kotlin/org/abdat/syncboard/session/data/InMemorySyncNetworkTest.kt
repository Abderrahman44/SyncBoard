package org.abdat.syncboard.session.data

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.abdat.syncboard.board.domain.ChangeId
import org.abdat.syncboard.kernel.HostAddress
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.session.application.CloseCode
import org.abdat.syncboard.session.application.SyncLink
import org.abdat.syncboard.session.domain.LiveEvent
import org.abdat.syncboard.session.domain.SessionError
import org.abdat.syncboard.session.domain.SessionLimits
import org.abdat.syncboard.session.domain.Seq
import org.abdat.syncboard.session.domain.SyncMessage
import org.abdat.syncboard.kernel.Point

class InMemorySyncNetworkTest {

    private val address = HostAddress("10.0.0.1", 8765)

    private fun ack(n: Long) = SyncMessage.Ack(ChangeId(PeerId("s"), n), Seq(n))

    private fun TestScope.network(seed: Int = 1, latency: LongRange = 1L..200L) =
        InMemorySyncNetwork(backgroundScope, Random(seed), { testScheduler.currentTime }, latency)

    /** Starts a host and connects one client; returns (host end, client end). */
    private suspend fun TestScope.link(net: InMemorySyncNetwork, client: String = "s"): Pair<SyncLink, SyncLink> {
        val server = net.hostTransport(address).start(SessionLimits())
        var hostEnd: SyncLink? = null
        backgroundScope.launch { hostEnd = server.connections.first() }
        val clientEnd = net.clientTransport(client).connect(address, 5_000).getOrThrow()
        runCurrent()
        return hostEnd!! to clientEnd
    }

    @Test
    fun `order survives jitter`() = runTest {
        val net = network()
        val (hostEnd, clientEnd) = link(net)
        val received = mutableListOf<SyncMessage>()
        backgroundScope.launch { hostEnd.incoming.collect { received += it } }
        (1L..100L).forEach { clientEnd.send(ack(it)) }
        advanceTimeBy(1_000); runCurrent()
        assertEquals<List<SyncMessage>>((1L..100L).map { ack(it) }, received)
        assertTrue(net.isIdle)
    }

    @Test
    fun `a graceful close delivers what was sent first`() = runTest {
        val net = network()
        val (hostEnd, clientEnd) = link(net)
        hostEnd.send(ack(1))
        hostEnd.close(CloseCode.REPLACED)
        assertEquals(listOf<SyncMessage>(ack(1)), clientEnd.incoming.toList())
        assertEquals(listOf("s" to CloseCode.REPLACED), net.closeLog)
    }

    @Test
    fun `a disconnect loses what is in flight and ends both sides`() = runTest {
        val net = network(latency = 100L..100L)
        val (hostEnd, clientEnd) = link(net)
        clientEnd.send(ack(1))
        net.disconnect("s")
        assertEquals(emptyList(), hostEnd.incoming.toList())
        assertEquals(emptyList(), clientEnd.incoming.toList())
        assertEquals(0, net.openLinks)
    }

    @Test
    fun `connecting fails during a partition and works after heal`() = runTest {
        val net = network()
        net.hostTransport(address).start(SessionLimits())
        net.partition("s")
        assertTrue(net.clientTransport("s").connect(address, 5_000).exceptionOrNull() is SessionError.HostUnreachable)
        net.heal()
        assertTrue(net.clientTransport("s").connect(address, 5_000).isSuccess)
    }

    @Test
    fun `live messages may drop but reliable ones never do`() = runTest {
        val net = network().apply { liveDropRate = 0.5 }
        val (hostEnd, clientEnd) = link(net)
        val received = mutableListOf<SyncMessage>()
        backgroundScope.launch { hostEnd.incoming.collect { received += it } }
        repeat(200) {
            clientEnd.send(SyncMessage.Live(LiveEvent.Cursor(Point(0f, 0f))))
            clientEnd.send(ack(it.toLong() + 1))
        }
        advanceTimeBy(1_000); runCurrent()
        assertEquals<List<SyncMessage.Ack>>((1L..200L).map { ack(it) }, received.filterIsInstance<SyncMessage.Ack>())
        val live = received.count { it is SyncMessage.Live }
        assertTrue(live in 50..150, "live delivered: $live")
    }

    @Test
    fun `the same seed gives the same trace`() {
        fun trace(): List<Long> {
            val times = mutableListOf<Long>()
            runTest {
                val net = network(seed = 7)
                val (hostEnd, clientEnd) = link(net)
                backgroundScope.launch { hostEnd.incoming.collect { times += testScheduler.currentTime } }
                repeat(20) { clientEnd.send(ack(it.toLong() + 1)) }
                advanceTimeBy(1_000); runCurrent()
            }
            return times
        }
        assertEquals(trace(), trace())
    }
}
