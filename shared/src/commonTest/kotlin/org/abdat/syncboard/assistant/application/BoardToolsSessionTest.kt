package org.abdat.syncboard.assistant.application

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.abdat.syncboard.assistant.domain.AiPolicy
import org.abdat.syncboard.assistant.domain.ItemSpec
import org.abdat.syncboard.board.application.AddItemUseCase
import org.abdat.syncboard.board.application.DeleteItemUseCase
import org.abdat.syncboard.board.application.ObserveBoardUseCase
import org.abdat.syncboard.board.application.UpdateItemUseCase
import org.abdat.syncboard.board.domain.TextItem
import org.abdat.syncboard.grapher.application.ParseExpressionUseCase
import org.abdat.syncboard.latex.application.ValidateLatexUseCase
import org.abdat.syncboard.session.data.LanTestbed

/** Board tools on a real hosted session over the in-memory LAN (task 3.10, design D8). */
class BoardToolsSessionTest {

    private suspend fun TestScope.awaitUntil(bed: LanTestbed, what: String, condition: suspend () -> Boolean) {
        repeat(600) {
            if (condition()) return
            bed.advance(100)
        }
        fail("Timed out: $what")
    }

    private fun tools(device: LanTestbed.Device, active: ActiveBoard, now: () -> Long): BoardTools {
        val policy = AiPolicy()
        return BoardTools(
            targets = active::target,
            observeBoard = ObserveBoardUseCase(device.router),
            addItem = AddItemUseCase(device.router, assets = device.assets),
            updateItem = UpdateItemUseCase(device.router),
            deleteItem = DeleteItemUseCase(device.router),
            validateLatex = ValidateLatexUseCase(),
            parseExpression = ParseExpressionUseCase(),
            measurer = ItemMeasurer.Estimating,
            guard = AiGuard(policy, now),
            journal = AiEditJournal(policy, now),
            policy = policy,
        )
    }

    @Test
    fun `a student sees the host agent's text as an ordinary op`() = runTest {
        val bed = LanTestbed(this)
        val host = bed.device("laptop", "10.0.0.1")
        val student = bed.device("phone", "10.0.0.2")
        val active = ActiveBoard(host.sessions, backgroundScope)

        // Solo: the board on screen is the target.
        val solo = host.newBoard()
        active.show(solo, sessionId = null)
        assertEquals(solo, active.target()?.boardId)
        assertFalse(active.target()!!.live)

        // Hosting: the session board, even after the screen closes.
        val board = host.newBoard()
        val hosted = host.host(board).getOrThrow()
        val joined = student.sessions.joinByAddress(hosted.address).getOrThrow()
        active.hide(solo)
        awaitUntil(bed, "the host's session is the target") { active.target()?.participants == 2 }
        assertEquals(board, active.target()?.boardId)
        assertTrue(active.target()!!.live)

        val result = tools(host, active, bed.now).add(ItemSpec.Text("Hello class", 40.0, 40.0))
        assertFalse(result.isError, result.text)
        awaitUntil(bed, "the student has the text") {
            student.board(joined.boardId).items.any { it is TextItem && it.text == "Hello class" }
        }
        assertEquals(host.board(board).items, student.board(joined.boardId).items)
    }

    @Test
    fun `a joined student's agent writes through the outbox with the student's permission`() = runTest {
        val bed = LanTestbed(this)
        val host = bed.device("laptop", "10.0.0.1")
        val student = bed.device("phone", "10.0.0.2")
        val board = host.newBoard()
        val hosted = host.host(board).getOrThrow()
        val joined = student.sessions.joinByAddress(hosted.address).getOrThrow()
        val active = ActiveBoard(student.sessions, backgroundScope)

        // Joined but on Home: not hosting, nothing on screen, so no target.
        bed.advance(100)
        assertNull(active.target())

        active.show(joined.boardId, joined.id)
        awaitUntil(bed, "the student may draw") { active.target()?.context?.canEdit == true }
        val result = tools(student, active, bed.now).add(ItemSpec.Latex("x^2", 0.0, 0.0))
        assertFalse(result.isError, result.text)
        awaitUntil(bed, "the host has the formula") { host.board(board).items.size == 1 }
    }
}
