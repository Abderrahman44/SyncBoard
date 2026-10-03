package org.abdat.syncboard.session.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.abdat.syncboard.board.application.AddItemUseCase
import org.abdat.syncboard.board.application.ApplyEditUseCase
import org.abdat.syncboard.board.application.DeleteItemUseCase
import org.abdat.syncboard.board.application.EditContext
import org.abdat.syncboard.board.application.ReorderItemUseCase
import org.abdat.syncboard.board.application.UpdateItemUseCase
import org.abdat.syncboard.board.data.InMemoryBoardRepository
import org.abdat.syncboard.board.domain.BoardChange
import org.abdat.syncboard.board.domain.BoardEdit
import org.abdat.syncboard.board.domain.ChangeId
import org.abdat.syncboard.board.domain.TestItems.text
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.ItemId
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.session.domain.ChangeLog
import org.abdat.syncboard.session.domain.Seq
import org.abdat.syncboard.session.domain.SyncMessage

class HostBoardRepositoryTest {

    private val hostId = PeerId("host")
    private val boardId = BoardId("live")
    private val local = InMemoryBoardRepository(now = { 0L }, seed = false)
    private val logged = mutableListOf<Pair<SyncMessage.Op, ChangeId?>>()
    private val context = EditContext(boardId, canEdit = true)

    private fun TestScope.repo(): HostBoardRepository =
        HostBoardRepository(local, boardId, hostId, ChangeLog(), SessionWriter(StandardTestDispatcher(testScheduler)), backgroundScope)
            .also { it.onLogged = { op, origin -> logged += op to origin } }

    private val changes get() = logged.map { it.first.change }

    @Test
    fun `each write maps to its change`() = runTest {
        val repo = repo()
        val a = text("a"); val b = text("b")
        repo.upsert(boardId, a)
        repo.insert(boardId, b, 0)
        repo.moveToEdge(boardId, a.id, toFront = false)
        repo.remove(boardId, b.id)
        assertEquals(
            listOf(BoardChange.Add(ChangeId(hostId, 1), a, null), BoardChange.Add(ChangeId(hostId, 2), b, 0),
                BoardChange.Reorder(ChangeId(hostId, 3), a.id, false), BoardChange.Remove(ChangeId(hostId, 4), b.id)),
            changes,
        )
        assertEquals((1L..4L).map(::Seq), logged.map { it.first.seq })
        assertTrue(logged.all { it.second == null })
    }

    @Test
    fun `writes to an absent item produce nothing`() = runTest {
        val repo = repo()
        assertNull(repo.remove(boardId, ItemId("nope")))
        repo.moveToEdge(boardId, ItemId("nope"), toFront = true)
        assertEquals(emptyList(), logged)
    }

    @Test
    fun `other boards pass straight through`() = runTest {
        val repo = repo()
        repo.upsert(BoardId("other"), text("a"))
        assertEquals(emptyList(), logged)
        assertEquals(1, local.observeBoard(BoardId("other")).first().items.size)
    }

    @Test
    fun `a write under a change origin carries the student's id`() = runTest {
        val repo = repo()
        val origin = ChangeId(PeerId("alice"), 7)
        withContext(ChangeOrigin(origin)) { AddItemUseCase(repo)(context) { text("a") }.getOrThrow() }
        assertEquals(listOf(BoardChange.Add(origin, text("a"), null)), changes)
        assertEquals(origin, logged.single().second)
        assertEquals(Seq(1), repo.log.seqOf(origin))
    }

    @Test
    fun `each replay use case writes exactly once under its origin`() = runTest {
        val repo = repo()
        val a = text("a")
        repo.upsert(boardId, a)
        logged.clear()
        val o = { n: Long -> ChangeId(PeerId("alice"), n) }
        withContext(ChangeOrigin(o(1))) { UpdateItemUseCase(repo)(context, a.translate(5f, 0f)).getOrThrow() }
        withContext(ChangeOrigin(o(2))) { ReorderItemUseCase(repo)(context, a.id, false).getOrThrow() }
        withContext(ChangeOrigin(o(3))) { DeleteItemUseCase(repo)(context, a.id).getOrThrow() }
        withContext(ChangeOrigin(o(4))) { ApplyEditUseCase(repo).undo(context, BoardEdit.Removed(a, 0)).getOrThrow() }
        assertEquals((1L..4L).map(o), logged.map { it.second })
        assertIs<BoardChange.Add>(changes.last())
    }

    @Test
    fun `a host drag is coalesced and logs the final state`() = runTest {
        val repo = repo()
        val a = text("a")
        repo.upsert(boardId, a)
        logged.clear()
        var last = a
        repeat(120) { frame ->
            last = a.translate(frame.toFloat(), 0f)
            repo.upsert(boardId, last)
            advanceTimeBy(8) // 120 Hz
        }
        advanceTimeBy(100); runCurrent()
        assertTrue(logged.size in 1..31, "updates logged: ${logged.size}")
        assertEquals(BoardChange.Update(logged.last().first.change.id, last), changes.last())
        assertEquals(last, local.observeBoard(boardId).first().items.single())
    }

    @Test
    fun `pending host updates are logged before a student's change`() = runTest {
        val repo = repo()
        val a = text("a")
        repo.upsert(boardId, a)
        val hostMove = a.translate(10f, 0f)
        repo.upsert(boardId, hostMove) // pending, not logged yet
        val studentMove = a.translate(0f, 99f)
        val origin = ChangeId(PeerId("alice"), 1)
        withContext(ChangeOrigin(origin)) { UpdateItemUseCase(repo)(context, studentMove).getOrThrow() }
        assertEquals(listOf(a, hostMove, studentMove), changes.map { (it as? BoardChange.Update)?.item ?: (it as BoardChange.Add).item })
        assertEquals(studentMove, local.observeBoard(boardId).first().items.single())
    }

    @Test
    fun `clear logs one change and its batch undoes it in place`() = runTest {
        val repo = repo()
        val items = listOf(text("a"), text("b"), text("c"))
        items.forEach { repo.upsert(boardId, it) }
        logged.clear()
        val batch = repo.clear()!!
        assertIs<BoardChange.Clear>(changes.single())
        assertEquals(emptyList(), local.observeBoard(boardId).first().items)
        ApplyEditUseCase(repo).undo(context, batch).getOrThrow()
        assertEquals(items, local.observeBoard(boardId).first().items)
    }
}
