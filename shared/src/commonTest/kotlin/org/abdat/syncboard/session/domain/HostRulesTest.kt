package org.abdat.syncboard.session.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import org.abdat.syncboard.board.domain.BoardChange
import org.abdat.syncboard.board.domain.BoardContent
import org.abdat.syncboard.board.domain.BoardLimits
import org.abdat.syncboard.board.domain.BoardTitle
import org.abdat.syncboard.board.domain.CanvasItem
import org.abdat.syncboard.board.domain.ChangeId
import org.abdat.syncboard.board.domain.TestItems.stroke
import org.abdat.syncboard.board.domain.TestItems.text
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.ItemId
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.session.domain.ChangeVerdict.Accept
import org.abdat.syncboard.session.domain.ChangeVerdict.Duplicate
import org.abdat.syncboard.session.domain.ChangeVerdict.Refuse
import org.abdat.syncboard.session.domain.SyncTestPeers.host
import org.abdat.syncboard.session.domain.SyncTestPeers.student

class HostRulesTest {

    private val rules = HostRules()
    private val alice = student("alice")
    private val existing = text("x")
    private val board = BoardContent(BoardId("b"), BoardTitle.UNTITLED, listOf(existing))

    private fun id(peer: Peer = alice, n: Long = 1) = ChangeId(peer.id, n)

    private fun check(
        sender: Peer,
        change: BoardChange,
        on: BoardContent = board,
        applied: Map<ChangeId, Seq> = emptyMap(),
        highest: Long = 0,
        rules: HostRules = this.rules,
    ) = rules.check(sender, change, on, { applied[it] }, { highest })

    @Test
    fun `accepts a valid add`() = assertEquals(Accept, check(alice, BoardChange.Add(id(), text("new"), null)))

    @Test
    fun `forged sender is invalid`() =
        assertEquals(Refuse(ErrorCode.INVALID), check(alice, BoardChange.Add(ChangeId(PeerId("bob"), 1), text("n"), null)))

    @Test
    fun `identity comes before permission`() {
        val viewOnly = student("alice", canDraw = false)
        assertEquals(Refuse(ErrorCode.INVALID), check(viewOnly, BoardChange.Add(ChangeId(PeerId("bob"), 1), text("n"), null)))
    }

    @Test
    fun `student without permission is locked`() {
        val viewOnly = student("alice", canDraw = false)
        assertEquals(Refuse(ErrorCode.LOCKED), check(viewOnly, BoardChange.Add(id(viewOnly), text("n"), null)))
    }

    @Test
    fun `only the host may clear`() {
        assertEquals(Refuse(ErrorCode.LOCKED), check(alice, BoardChange.Clear(id())))
        val h = host()
        assertEquals(Accept, check(h, BoardChange.Clear(id(h))))
    }

    @Test
    fun `a change in the log is re-acknowledged with its seq`() {
        val change = BoardChange.Add(id(), existing, null)
        assertEquals(Duplicate(Seq(7)), check(alice, change, applied = mapOf(change.id to Seq(7))))
    }

    @Test
    fun `an applied change that left the log is re-acknowledged without a seq`() {
        assertEquals(Duplicate(null), check(alice, BoardChange.Add(id(n = 3), text("n"), null), highest = 5))
    }

    @Test
    fun `permission comes before the duplicate check`() {
        val viewOnly = student("alice", canDraw = false)
        val change = BoardChange.Add(id(viewOnly), existing, null)
        assertEquals(Refuse(ErrorCode.LOCKED), check(viewOnly, change, applied = mapOf(change.id to Seq(2))))
    }

    @Test
    fun `duplicate comes before applicability`() {
        // The duplicate Add's item now exists, so it would not be applicable, but it must be re-acked.
        val change = BoardChange.Add(id(), existing, null)
        assertEquals(Duplicate(Seq(1)), check(alice, change, applied = mapOf(change.id to Seq(1))))
    }

    @Test
    fun `a ten million point stroke is too large`() {
        val huge = stroke("big", points = 10_000_000)
        assertEquals(Refuse(ErrorCode.TOO_LARGE), check(alice, BoardChange.Add(id(), huge, null)))
    }

    @Test
    fun `adding to a full board is too large`() {
        val small = HostRules(boardLimits = BoardLimits(maxItems = 1))
        assertEquals(Refuse(ErrorCode.TOO_LARGE), check(alice, BoardChange.Add(id(), text("n"), null), rules = small))
    }

    @Test
    fun `an over-long item id is invalid`() {
        val longId: CanvasItem = text("x".repeat(65))
        assertEquals(Refuse(ErrorCode.INVALID), check(alice, BoardChange.Add(id(), longId, null)))
    }

    @Test
    fun `validity comes before applicability`() {
        val huge = stroke("x", points = 30_000) // also an Update that changes the item's type
        assertEquals(Refuse(ErrorCode.TOO_LARGE), check(alice, BoardChange.Update(id(), huge)))
    }

    @Test
    fun `update of an unknown item or with another type is not applicable`() {
        assertEquals(Refuse(ErrorCode.NOT_APPLICABLE), check(alice, BoardChange.Update(id(), text("unknown"))))
        assertEquals(Refuse(ErrorCode.NOT_APPLICABLE), check(alice, BoardChange.Update(id(), stroke("x"))))
        assertEquals(Refuse(ErrorCode.NOT_APPLICABLE), check(alice, BoardChange.Remove(id(), ItemId("gone"))))
    }

    @Test
    fun `text from a modified client is locked in game session`() {
        val gameRules = HostRules(kind = SessionKind.Game)
        val drawer = student("alice", canDraw = true)
        val textChange = BoardChange.Add(id(drawer), text("hack"), null)
        assertEquals(Refuse(ErrorCode.LOCKED), check(drawer, textChange, rules = gameRules))
    }

    @Test
    fun `strokes and removals from drawer are accepted in game session`() {
        val gameRules = HostRules(kind = SessionKind.Game)
        val drawer = student("alice", canDraw = true)
        val strokeChange = BoardChange.Add(id(drawer), stroke("s"), null)
        assertEquals(Accept, check(drawer, strokeChange, rules = gameRules))

        val removeChange = BoardChange.Remove(id(drawer, n = 2), existing.id)
        assertEquals(Accept, check(drawer, removeChange, rules = gameRules))
    }

    @Test
    fun `board sessions accept text from students`() {
        val boardRules = HostRules(kind = SessionKind.Board)
        val student = student("alice", canDraw = true)
        val textChange = BoardChange.Add(id(student), text("hello"), null)
        assertEquals(Accept, check(student, textChange, rules = boardRules))
    }
}
