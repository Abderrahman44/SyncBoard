package org.abdat.syncboard.session.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.abdat.syncboard.board.application.AddItemUseCase
import org.abdat.syncboard.board.application.EditContext
import org.abdat.syncboard.board.application.UpdateItemUseCase
import org.abdat.syncboard.board.data.InMemoryBoardRepository
import org.abdat.syncboard.board.domain.BoardChange
import org.abdat.syncboard.board.domain.BoardTitle
import org.abdat.syncboard.board.domain.CanvasItem
import org.abdat.syncboard.board.domain.ChangeId
import org.abdat.syncboard.board.domain.TestItems.text
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.session.domain.Seq
import org.abdat.syncboard.session.domain.SessionLimits
import org.abdat.syncboard.session.domain.SessionRole
import org.abdat.syncboard.session.domain.SyncMessage
import org.abdat.syncboard.session.domain.SyncMessage.CatchUp

class SessionBoardRepositoryTest {

    private val me = PeerId("me")
    private val other = PeerId("other")
    private val boardId = BoardId("session-board-x")
    private val context = EditContext(boardId, canEdit = true)
    private val store = InMemoryOutboxStore()
    private var otherN = 0L

    private suspend fun TestScope.repo(limits: SessionLimits = SessionLimits()): SessionBoardRepository =
        SessionBoardRepository(InMemoryBoardRepository({ 0L }, seed = false), boardId, me, store, SessionWriter(StandardTestDispatcher(testScheduler)), limits)
            .also { it.open() }

    private fun welcome(items: List<CanvasItem>, seq: Long) =
        SyncMessage.Welcome(SessionRole.Student, true, 1, emptyList(), BoardTitle.UNTITLED, Seq(seq), CatchUp.FullBoard(items), "0123456789abcdef0123456789abcdef")

    private fun remote(change: (ChangeId) -> BoardChange, seq: Long) = SyncMessage.Op(change(ChangeId(other, ++otherN)), Seq(seq))

    private suspend fun SessionBoardRepository.shown() = observeBoard(boardId).first().items

    @Test
    fun `a local edit shows at once and is queued`() = runTest {
        val repo = repo()
        repo.applyWelcome(welcome(emptyList(), 0))
        AddItemUseCase(repo)(context) { text("a") }.getOrThrow()
        assertEquals(listOf(text("a")), repo.shown())
        assertEquals(1, repo.pendingCount())
        assertEquals(1, store.load(boardId).size)
    }

    @Test
    fun `an ack does not change the displayed board`() = runTest {
        val repo = repo()
        repo.applyWelcome(welcome(emptyList(), 0))
        AddItemUseCase(repo)(context) { text("a") }.getOrThrow()
        val sent = repo.takeUnsent().single()
        assertEquals(SessionBoardRepository.Outcome.Ok, repo.applyAck(sent.id, Seq(1)))
        assertEquals(listOf(text("a")), repo.shown())
        assertEquals(0, repo.pendingCount())
        assertEquals(emptyList(), store.load(boardId))
        assertEquals(Seq(1), repo.lastSeq)
    }

    @Test
    fun `a relay during a pending change rebases`() = runTest {
        val repo = repo()
        val x = text("x")
        repo.applyWelcome(welcome(listOf(x), 1))
        val mine = x.translate(50f, 0f)
        UpdateItemUseCase(repo)(context, mine).getOrThrow()
        // Someone else's move reaches the host first; ours is still pending and is replayed on top.
        repo.applyRemote(remote({ BoardChange.Update(it, x.translate(0f, 9f)) }, 2))
        assertEquals(listOf(mine), repo.shown())
    }

    @Test
    fun `concurrent adds end in host order`() = runTest {
        val repo = repo()
        repo.applyWelcome(welcome(emptyList(), 0))
        AddItemUseCase(repo)(context) { text("mine") }.getOrThrow()
        val sent = repo.takeUnsent().single()
        repo.applyRemote(remote({ BoardChange.Add(it, text("theirs"), null) }, 1))
        assertEquals(listOf(text("theirs"), text("mine")), repo.shown())
        repo.applyAck(sent.id, Seq(2))
        assertEquals(listOf(text("theirs"), text("mine")), repo.shown())
    }

    @Test
    fun `a refusal with the host's copy rolls back`() = runTest {
        val repo = repo()
        val f = text("f")
        repo.applyWelcome(welcome(listOf(f), 3))
        UpdateItemUseCase(repo)(context, f.translate(40f, 0f)).getOrThrow()
        val sent = repo.takeUnsent().single()
        repo.applyRefusal(sent.id, f.id, f)
        assertEquals(listOf(f), repo.shown())
        assertEquals(0, repo.pendingCount())
    }

    @Test
    fun `a refusal without a copy removes the item`() = runTest {
        val repo = repo()
        repo.applyWelcome(welcome(emptyList(), 0))
        AddItemUseCase(repo)(context) { text("a") }.getOrThrow()
        val sent = repo.takeUnsent().single()
        repo.applyRefusal(sent.id, text("a").id, null)
        assertEquals(emptyList(), repo.shown())
    }

    @Test
    fun `a full outbox ignores the write`() = runTest {
        val repo = repo(SessionLimits(outboxMaxChanges = 2))
        repo.applyWelcome(welcome(emptyList(), 0))
        AddItemUseCase(repo)(context) { text("a") }.getOrThrow()
        assertFalse(repo.outboxFull.value)
        AddItemUseCase(repo)(context) { text("b") }.getOrThrow()
        assertTrue(repo.outboxFull.value)
        AddItemUseCase(repo)(context) { text("c") }.getOrThrow()
        assertEquals(listOf(text("a"), text("b")), repo.shown())
        assertEquals(2, repo.pendingCount())
        val first = repo.takeUnsent().first()
        repo.applyAck(first.id, Seq(1))
        assertFalse(repo.outboxFull.value)
    }

    @Test
    fun `a recreated repository reloads its outbox and numbers above the mark`() = runTest {
        val first = repo()
        first.applyWelcome(welcome(emptyList(), 0))
        repeat(3) { i -> AddItemUseCase(first)(context) { text("i$i") }.getOrThrow() }
        first.takeUnsent().forEachIndexed { i, c -> first.applyAck(c.id, Seq(i + 1L)) }
        AddItemUseCase(first)(context) { text("offline") }.getOrThrow()

        val second = repo()
        assertEquals(1, second.pendingCount())
        second.applyWelcome(welcome(listOf(text("i0"), text("i1"), text("i2")), 3))
        AddItemUseCase(second)(context) { text("next") }.getOrThrow()
        val numbers = second.takeUnsent().map { it.id.n }
        assertEquals(listOf(4L, 5L), numbers)
    }

    @Test
    fun `a seq gap is reported`() = runTest {
        val repo = repo()
        repo.applyWelcome(welcome(emptyList(), 5))
        assertEquals(SessionBoardRepository.Outcome.SeqGap, repo.applyRemote(remote({ BoardChange.Add(it, text("z"), null) }, 7)))
    }

    @Test
    fun `our own change in a catch-up counts as its ack`() = runTest {
        val repo = repo()
        repo.applyWelcome(welcome(emptyList(), 0))
        AddItemUseCase(repo)(context) { text("a") }.getOrThrow()
        val sent = repo.takeUnsent().single()
        val catchUp = SyncMessage.Welcome(SessionRole.Student, true, 1, emptyList(), BoardTitle.UNTITLED, Seq(1),
            CatchUp.Changes(listOf(SyncMessage.Op(sent, Seq(1)))), "0123456789abcdef0123456789abcdef")
        assertEquals(SessionBoardRepository.Outcome.Ok, repo.applyWelcome(catchUp))
        assertEquals(0, repo.pendingCount())
        assertEquals(listOf(text("a")), repo.shown())
    }
}
