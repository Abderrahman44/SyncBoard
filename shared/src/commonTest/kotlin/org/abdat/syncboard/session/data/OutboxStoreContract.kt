package org.abdat.syncboard.session.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.test.runTest
import org.abdat.syncboard.board.domain.BoardChange
import org.abdat.syncboard.board.domain.ChangeId
import org.abdat.syncboard.board.domain.TestItems.stroke
import org.abdat.syncboard.board.domain.TestItems.text
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.ItemId
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.session.application.OutboxStore
import org.abdat.syncboard.storage.createDatabase
import org.abdat.syncboard.storage.inMemoryDriver

/** The [OutboxStore] contract; every adapter runs it. */
abstract class OutboxStoreContract {

    abstract fun store(): OutboxStore

    private val board = BoardId("session-board-1")
    private fun id(n: Long) = ChangeId(PeerId("me"), n)

    private val every = listOf(
        BoardChange.Add(id(1), stroke("a"), null),
        BoardChange.Add(id(2), text("b"), 3),
        BoardChange.Update(id(3), text("b", x = 40f)),
        BoardChange.Remove(id(4), ItemId("a")),
        BoardChange.Reorder(id(5), ItemId("b"), toFront = true),
        BoardChange.Reorder(id(6), ItemId("b"), toFront = false),
        BoardChange.Clear(id(7)),
    )

    @Test
    fun `round trips every kind in order`() = runTest {
        val store = store()
        every.asReversed().forEach { store.append(board, it) }
        assertEquals(every, store.load(board))
    }

    @Test
    fun `remove drops one change`() = runTest {
        val store = store()
        every.forEach { store.append(board, it) }
        store.remove(board, id(3))
        assertEquals(every.filterNot { it.id == id(3) }, store.load(board))
    }

    @Test
    fun `boards are separate`() = runTest {
        val store = store()
        store.append(board, every[0])
        assertEquals(emptyList(), store.load(BoardId("other")))
        assertEquals(0, store.highestNumber(BoardId("other")))
    }

    @Test
    fun `the high-water mark never decreases`() = runTest {
        val store = store()
        assertEquals(0, store.highestNumber(board))
        every.forEach { store.append(board, it) }
        every.forEach { store.remove(board, it.id) }
        assertEquals(emptyList(), store.load(board))
        assertEquals(7, store.highestNumber(board))
        store.append(board, BoardChange.Clear(id(2)))
        assertEquals(7, store.highestNumber(board))
    }
}

class InMemoryOutboxStoreTest : OutboxStoreContract() {
    override fun store(): OutboxStore = InMemoryOutboxStore()
}

class SqlDelightOutboxStoreTest : OutboxStoreContract() {
    private val db = createDatabase(inMemoryDriver())

    override fun store(): OutboxStore = SqlDelightOutboxStore(db, io = kotlinx.coroutines.Dispatchers.Unconfined)

    @Test
    fun `a corrupt row is skipped`() = runTest {
        val store = store()
        store.append(BoardId("b"), BoardChange.Add(ChangeId(PeerId("me"), 1), text("ok"), null))
        db.outboxQueries.insert("b", "me", 2, "add", "x", null, null, "text", "{not json")
        db.outboxQueries.insert("b", "me", 3, "teleport", "x", null, null, null, null)
        assertEquals(1, store.load(BoardId("b")).size)
    }
}
