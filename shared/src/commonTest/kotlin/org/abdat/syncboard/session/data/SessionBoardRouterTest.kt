package org.abdat.syncboard.session.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.abdat.syncboard.board.data.InMemoryBoardRepository
import org.abdat.syncboard.board.domain.BoardContent
import org.abdat.syncboard.board.domain.BoardTitle
import org.abdat.syncboard.board.domain.TestItems.text
import org.abdat.syncboard.kernel.BoardId

class SessionBoardRouterTest {

    private val local = InMemoryBoardRepository({ 0L }, seed = false)
    private val session = InMemoryBoardRepository({ 0L }, seed = false)
    private val router = SessionBoardRouter(local)
    private val live = BoardId("session-board-1")

    private suspend fun ids(repo: InMemoryBoardRepository, board: BoardId) = repo.observeBoard(board).first().items.map { it.id.value }

    @Test
    fun `the live board goes to the session and other boards stay local`() = runTest {
        val other = router.createBoard(BoardTitle.UNTITLED)
        router.activate(live, session)
        router.upsert(live, text("a"))
        router.upsert(other, text("b"))
        assertEquals(listOf("a"), ids(session, live))
        assertEquals(emptyList(), ids(local, live))
        assertEquals(listOf("b"), ids(local, other))
        router.remove(live, text("a").id)
        assertEquals(emptyList(), ids(session, live))
    }

    @Test
    fun `without a session everything is local`() = runTest {
        router.upsert(live, text("a"))
        assertEquals(listOf("a"), ids(local, live))
        router.activate(live, session)
        router.deactivate()
        router.upsert(live, text("b"))
        assertEquals(listOf("a", "b"), ids(local, live))
        assertEquals(emptyList(), ids(session, live))
    }

    @Test
    fun `an open observer follows activation and deactivation`() = runTest {
        local.upsert(live, text("local"))
        session.upsert(live, text("remote"))
        val seen = mutableListOf<BoardContent>()
        backgroundScope.launch { router.observeBoard(live).collect { seen += it } }
        runCurrent()
        router.activate(live, session)
        runCurrent()
        router.deactivate()
        runCurrent()
        assertEquals(listOf(listOf("local"), listOf("remote"), listOf("local")), seen.map { b -> b.items.map { it.id.value } })
    }

    @Test
    fun `the library never lists the session board`() = runTest {
        router.activate(live, session)
        session.upsert(live, text("a"))
        assertEquals(local.observeBoards().first(), router.observeBoards().first())
    }
}
