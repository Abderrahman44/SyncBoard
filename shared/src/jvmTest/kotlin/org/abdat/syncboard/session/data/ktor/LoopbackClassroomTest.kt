package org.abdat.syncboard.session.data.ktor

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.abdat.syncboard.board.application.ApplyEditUseCase
import org.abdat.syncboard.board.application.EditContext
import org.abdat.syncboard.board.domain.CanvasItem
import org.abdat.syncboard.board.domain.TestItems
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.session.domain.ConnectionStatus
import org.abdat.syncboard.session.domain.ReadOnlyReason
import org.abdat.syncboard.session.domain.RejectReason

/**
 * The loopback classroom (task 6.2, SRS §8.1 item 4 over the real transport): a host and three
 * students on 127.0.0.1 edit at once, one student's socket drops mid-session and reconnects, and
 * everyone ends with the host's board and an empty outbox.
 */
class LoopbackClassroomTest {

    @Test
    fun `a host and three students converge over real sockets after a dropped socket`() = runBlocking {
        val h = LoopbackHarness()
        try {
            withTimeout(90_000) {
                h.startHost()
                repeat(3) { h.addStudent() }
                h.awaitUntil("everyone joins") { h.students.all { it.session!!.status.value is ConnectionStatus.Live } }

                var aborted: KtorConnection? = null
                coroutineScope {
                    (h.students + h.hostDevice).mapIndexed { i, device ->
                        async {
                            val random = Random(i)
                            val mine = mutableListOf<CanvasItem>()
                            repeat(40) { step ->
                                when {
                                    mine.isEmpty() || random.nextInt(3) == 0 -> device.add { TestItems.random(random, it) }?.let { mine += it }
                                    random.nextInt(4) == 0 -> device.remove(mine.removeAt(random.nextInt(mine.size)))
                                    else -> {
                                        val at = random.nextInt(mine.size)
                                        val moved = TestItems.mutate(random, mine[at])
                                        if (device.update(moved).isSuccess) mine[at] = moved
                                    }
                                }
                                // Halfway through, the second student's socket dies without a close handshake.
                                if (device.label == "s2" && step == 20) aborted = h.lastConnection.getValue("s2").also { it.abort() }
                                delay(random.nextLong(0, 15))
                            }
                        }
                    }.awaitAll()
                }

                h.awaitUntil("the classroom converges") { h.converged() }
                val hostBoard = h.hostDevice.board()
                h.students.forEach { s ->
                    assertEquals(hostBoard, s.board(), "${s.label} differs from the host")
                    assertEquals(0, s.pending(), "${s.label} still has pending changes")
                }
                assertTrue(hostBoard.items.isNotEmpty())
                assertTrue(aborted != null && h.lastConnection.getValue("s2") !== aborted, "s2 never reconnected")
                assertTrue(h.hostBoards.log.last.value >= 100, "too few accepted changes: ${h.hostBoards.log.last}")
            }
        } finally {
            h.close()
        }
    }

    @Test
    fun `a moderated classroom with a pin stays in step over real sockets`() = runBlocking {
        val h = LoopbackHarness(pin = "4821")
        try {
            withTimeout(90_000) {
                h.startHost()
                repeat(3) { h.addStudent() }
                h.awaitUntil("everyone joins with the pin") { h.students.all { it.session!!.status.value is ConnectionStatus.Live } }
                repeat(5) { n -> h.hostDevice.add { TestItems.text(it.value, x = n * 10f) } }
                h.awaitUntil("the board reaches everyone") { h.converged() }

                // Drawing off for everyone.
                h.host.setEveryoneCanDraw(false)
                h.awaitUntil("nobody can draw") {
                    h.students.all { s -> s.session!!.peers.value.first { it.id == PeerId(s.label) }.canDraw.not() }
                }

                // Remove s3; its rejoin is refused.
                val removed = h.students.first { it.label == "s3" }
                h.host.remove(PeerId("s3"))
                h.awaitUntil("s3 is gone") { removed.session!!.readOnlyReason.value == ReadOnlyReason.HostGone }
                h.students.remove(removed)
                val rejoin = h.addStudent("s3")
                h.awaitUntil("the rejoin is refused") { rejoin.session!!.rejectReason.value == RejectReason.REMOVED }
                h.students.remove(rejoin)
                assertEquals(3, h.host.peers.value.size)

                // Clear, then undo as one step.
                val before = h.hostDevice.board().items
                val undo = h.hostBoards.clear()!!
                h.awaitUntil("the clear reaches everyone") { h.converged() && h.hostDevice.board().items.isEmpty() }
                ApplyEditUseCase(h.hostBoards).undo(EditContext(h.boardId, canEdit = true), undo).getOrThrow()
                h.awaitUntil("the undo reaches everyone") { h.converged() && h.hostDevice.board().items == before }

                // End: the students keep the board, view only.
                h.host.end()
                h.awaitUntil("everyone sees the end") { h.students.all { it.session!!.readOnlyReason.value == ReadOnlyReason.HostGone } }
                h.students.forEach { assertEquals(before, it.board().items, "${it.label} lost its board") }
            }
        } finally {
            h.close()
        }
    }
}
