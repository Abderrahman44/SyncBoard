package org.abdat.syncboard.session.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.abdat.syncboard.board.domain.TestItems.stroke
import org.abdat.syncboard.discovery.domain.ServiceRecord
import org.abdat.syncboard.kernel.HostAddress
import org.abdat.syncboard.session.domain.ConnectionStatus
import org.abdat.syncboard.session.domain.ReadOnlyReason
import org.abdat.syncboard.session.domain.SessionError

/** Joining by session id, following a moved host, advertising and the keep-alive (task 4.4). */
class DiscoveryJoinTest {

    private suspend fun TestScope.awaitUntil(bed: LanTestbed, what: String, condition: suspend () -> Boolean) {
        repeat(600) {
            if (condition()) return
            bed.advance(100)
        }
        fail("Timed out: $what")
    }

    @Test
    fun `a discovered session is joined by its id`() = runTest {
        val bed = LanTestbed(this)
        val host = bed.device("laptop", "10.0.0.1")
        val hosted = host.host().getOrThrow()
        bed.directory[hosted.id] = listOf(hosted.address)

        val joined = bed.device("phone", "10.0.0.2").sessions.join(hosted.id).getOrThrow()
        assertEquals(hosted.id, joined.id)
        assertEquals(hosted.address, joined.address)
        assertEquals(ConnectionStatus.Hosting(1), host.sessions.observeBoardSession(hosted.id).first().connection)
    }

    @Test
    fun `a dead first address is skipped`() = runTest {
        val bed = LanTestbed(this)
        val host = bed.device("laptop", "10.0.0.1")
        val hosted = host.host().getOrThrow()
        bed.directory[hosted.id] = listOf(HostAddress("172.17.0.1", 8080), hosted.address)

        val joined = bed.device("phone", "10.0.0.2").sessions.join(hosted.id).getOrThrow()
        assertEquals(hosted.address, joined.address)
    }

    @Test
    fun `an address that now serves another session is not joined`() = runTest {
        val bed = LanTestbed(this)
        val first = bed.device("laptop", "10.0.0.1").host().getOrThrow()
        val other = bed.device("desktop", "10.0.0.9").host().getOrThrow()
        // Discovery's stale entry for `first` points at the other host.
        bed.directory[first.id] = listOf(other.address)

        assertIs<SessionError.HostUnreachable>(bed.device("phone", "10.0.0.2").sessions.join(first.id).exceptionOrNull())
    }

    @Test
    fun `a session discovery no longer knows is gone`() = runTest {
        val bed = LanTestbed(this)
        val hosted = bed.device("laptop", "10.0.0.1").host().getOrThrow()
        assertIs<SessionError.SessionGone>(bed.device("phone", "10.0.0.2").sessions.join(hosted.id).exceptionOrNull())
    }

    @Test
    fun `a student follows the host to its new address`() = runTest {
        val bed = LanTestbed(this)
        val host = bed.device("laptop", "10.0.0.1")
        val board = host.newBoard()
        val hosted = host.host(board).getOrThrow()
        val student = bed.device("phone", "10.0.0.2")
        val joined = student.sessions.joinByAddress(hosted.address).getOrThrow()

        val moved = HostAddress("10.0.0.77", 8080)
        bed.moveHost(host, moved)
        bed.directory[hosted.id] = listOf(moved)
        awaitUntil(bed, "the student drops") { student.sessions.observeBoardSession(joined.id).first().connection !is ConnectionStatus.Live }
        awaitUntil(bed, "the student is live again") { student.sessions.observeBoardSession(joined.id).first().connection is ConnectionStatus.Live }

        student.add(joined.boardId) { stroke(it.value) }
        awaitUntil(bed, "the stroke reaches the host") { host.board(board).items.size == 1 }
    }

    @Test
    fun `without discovery a moved host stays lost`() = runTest {
        val bed = LanTestbed(this)
        val host = bed.device("laptop", "10.0.0.1")
        val hosted = host.host().getOrThrow()
        val student = bed.device("phone", "10.0.0.2")
        val joined = student.sessions.joinByAddress(hosted.address).getOrThrow()

        bed.moveHost(host, HostAddress("10.0.0.77", 8080))
        bed.advance(30_000)
        val state = student.sessions.observeBoardSession(joined.id).first()
        assertIs<ConnectionStatus.Reconnecting>(state.connection)
        assertEquals(null, state.readOnlyReason)
    }

    @Test
    fun `hosting advertises the session and leaving withdraws it`() = runTest {
        val bed = LanTestbed(this)
        val host = bed.device("laptop", "10.0.0.1")
        val hosted = host.host().getOrThrow()

        val service = host.mdns.active.single().service
        assertEquals(ServiceRecord.SERVICE_TYPE, service.type)
        assertEquals(8080, service.port)
        assertEquals(hosted.id.value, ServiceRecord.decode(service.txt)?.sessionId)

        host.sessions.leave(hosted.id)
        assertTrue(host.mdns.active.isEmpty())
    }

    @Test
    fun `the keep-alive runs while hosting and follows the student count`() = runTest {
        val bed = LanTestbed(this)
        val host = bed.device("laptop", "10.0.0.1")
        val hosted = host.host().getOrThrow()
        assertTrue(host.keepAlive.running)
        assertEquals("Algebra", host.keepAlive.sessionName?.value)
        assertEquals(0, host.keepAlive.participants?.value)

        bed.device("phone", "10.0.0.2").sessions.joinByAddress(hosted.address).getOrThrow()
        bed.device("tablet", "10.0.0.3").sessions.joinByAddress(hosted.address).getOrThrow()
        awaitUntil(bed, "two students counted") { host.keepAlive.participants?.value == 2 }

        host.sessions.leave(hosted.id)
        assertFalse(host.keepAlive.running)
    }

    @Test
    fun `end session from the notification ends it for everyone`() = runTest {
        val bed = LanTestbed(this)
        val host = bed.device("laptop", "10.0.0.1")
        val hosted = host.host().getOrThrow()
        val student = bed.device("phone", "10.0.0.2")
        val joined = student.sessions.joinByAddress(hosted.address).getOrThrow()

        host.keepAlive.pressEnd()
        awaitUntil(bed, "the student sees the end") {
            student.sessions.observeBoardSession(joined.id).first().readOnlyReason == ReadOnlyReason.HostGone
        }
        assertFalse(host.keepAlive.running)
        assertTrue(host.mdns.active.isEmpty())
    }
}
