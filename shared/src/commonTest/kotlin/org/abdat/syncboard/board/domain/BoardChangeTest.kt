package org.abdat.syncboard.board.domain

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.abdat.syncboard.board.application.AddItemUseCase
import org.abdat.syncboard.board.application.ApplyEditUseCase
import org.abdat.syncboard.board.application.DeleteItemUseCase
import org.abdat.syncboard.board.application.EditContext
import org.abdat.syncboard.board.application.ReorderItemUseCase
import org.abdat.syncboard.board.application.UpdateItemUseCase
import org.abdat.syncboard.board.data.InMemoryBoardRepository
import org.abdat.syncboard.board.domain.TestItems.stroke
import org.abdat.syncboard.board.domain.TestItems.text
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.ItemId
import org.abdat.syncboard.kernel.PeerId

class BoardChangeTest {

    private val peer = PeerId("p")
    private var n = 0L
    private fun id() = ChangeId(peer, ++n)

    private fun board(vararg items: CanvasItem) = BoardContent(BoardId("b"), BoardTitle.UNTITLED, items.toList())

    @Test
    fun `add needs an absent id`() {
        val a = text("a")
        assertTrue(ChangeRules.isApplicable(BoardChange.Add(id(), a, null), board()))
        assertFalse(ChangeRules.isApplicable(BoardChange.Add(id(), a.translate(5f, 0f), null), board(a)))
    }

    @Test
    fun `update needs an existing item of the same type`() {
        val a = text("a")
        assertTrue(ChangeRules.isApplicable(BoardChange.Update(id(), a.translate(1f, 0f)), board(a)))
        assertFalse(ChangeRules.isApplicable(BoardChange.Update(id(), a), board()))
        assertFalse(ChangeRules.isApplicable(BoardChange.Update(id(), stroke("a")), board(a)))
    }

    @Test
    fun `remove and reorder need an existing item`() {
        val a = text("a")
        assertTrue(ChangeRules.isApplicable(BoardChange.Remove(id(), a.id), board(a)))
        assertFalse(ChangeRules.isApplicable(BoardChange.Remove(id(), a.id), board()))
        assertTrue(ChangeRules.isApplicable(BoardChange.Reorder(id(), a.id, true), board(a)))
        assertFalse(ChangeRules.isApplicable(BoardChange.Reorder(id(), a.id, true), board()))
    }

    @Test
    fun `clear is always applicable`() {
        assertTrue(ChangeRules.isApplicable(BoardChange.Clear(id()), board()))
    }

    @Test
    fun `apply every kind`() {
        val a = text("a"); val b = text("b"); val c = text("c")
        val start = board(a, b)
        assertEquals(listOf(a, b, c), ChangeRules.apply(BoardChange.Add(id(), c, null), start).items)
        assertEquals(listOf(c, a, b), ChangeRules.apply(BoardChange.Add(id(), c, 0), start).items)
        val moved = a.translate(9f, 0f)
        assertEquals(listOf(moved, b), ChangeRules.apply(BoardChange.Update(id(), moved), start).items)
        assertEquals(listOf(b), ChangeRules.apply(BoardChange.Remove(id(), a.id), start).items)
        assertEquals(listOf(b, a), ChangeRules.apply(BoardChange.Reorder(id(), a.id, toFront = true), start).items)
        assertEquals(listOf(b, a), ChangeRules.apply(BoardChange.Reorder(id(), b.id, toFront = false), start).items)
        assertEquals(emptyList(), ChangeRules.apply(BoardChange.Clear(id()), start).items)
    }

    @Test
    fun `add index is clamped`() {
        val a = text("a"); val c = text("c")
        assertEquals(listOf(a, c), ChangeRules.apply(BoardChange.Add(id(), c, 99), board(a)).items)
        assertEquals(listOf(c, a), ChangeRules.apply(BoardChange.Add(id(), c, -3), board(a)).items)
    }

    @Test
    fun `a change that does not apply leaves the board unchanged`() {
        val a = text("a")
        val start = board(a)
        assertEquals(start, ChangeRules.apply(BoardChange.Remove(id(), ItemId("zz")), start))
        assertEquals(start, ChangeRules.apply(BoardChange.Reorder(id(), ItemId("zz"), true), start))
        assertEquals(start, ChangeRules.apply(BoardChange.Update(id(), stroke("a")), start))
    }

    /** Design D3: the student's pure replay and the host's use-case path must never drift apart. */
    @Test
    fun `apply matches the board use cases over the in-memory repository`() = runTest {
        repeat(200) { seed ->
            val random = Random(seed)
            val repo = InMemoryBoardRepository(now = { 0L }, seed = false)
            val boardId = BoardId("b$seed")
            val context = EditContext(boardId, canEdit = true)
            val add = AddItemUseCase(repo)
            val update = UpdateItemUseCase(repo)
            val delete = DeleteItemUseCase(repo)
            val reorder = ReorderItemUseCase(repo)
            val applyEdit = ApplyEditUseCase(repo)
            var expected = BoardContent(boardId, BoardTitle.UNTITLED, repo.observeBoard(boardId).first().items)
            var counter = 0
            repeat(40) {
                val items = expected.items
                val existing = items.randomOrNull(random)
                val change: BoardChange = when (random.nextInt(5)) {
                    0 -> BoardChange.Add(id(), TestItems.random(random, ItemId("i${counter++}")), null)
                    1 -> BoardChange.Add(id(), TestItems.random(random, ItemId("i${counter++}")), random.nextInt(-1, items.size + 2))
                    2 -> existing?.let { BoardChange.Update(id(), TestItems.mutate(random, it)) } ?: BoardChange.Clear(id())
                    3 -> existing?.let { BoardChange.Remove(id(), it.id) } ?: BoardChange.Clear(id())
                    else -> existing?.let { BoardChange.Reorder(id(), it.id, random.nextBoolean()) } ?: BoardChange.Clear(id())
                }
                when (change) {
                    is BoardChange.Add -> if (change.index == null) {
                        add(context) { change.item }.getOrThrow()
                    } else {
                        applyEdit.undo(context, BoardEdit.Removed(change.item, change.index)).getOrThrow()
                    }
                    is BoardChange.Update -> update(context, change.item).getOrThrow()
                    is BoardChange.Remove -> delete(context, change.itemId).getOrThrow()
                    is BoardChange.Reorder -> reorder(context, change.itemId, change.toFront).getOrThrow()
                    is BoardChange.Clear -> repo.observeBoard(boardId).first().items.forEach { repo.remove(boardId, it.id) }
                }
                expected = ChangeRules.apply(change, expected)
                assertEquals(expected.items, repo.observeBoard(boardId).first().items, "seed $seed after $change")
            }
        }
    }
}
