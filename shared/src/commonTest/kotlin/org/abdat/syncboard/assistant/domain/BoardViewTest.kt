package org.abdat.syncboard.assistant.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import org.abdat.syncboard.board.domain.BoardContent
import org.abdat.syncboard.board.domain.BoardTitle
import org.abdat.syncboard.board.domain.LatexFormula
import org.abdat.syncboard.board.domain.TestItems
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.Bounds
import org.abdat.syncboard.kernel.InkColor
import org.abdat.syncboard.kernel.ItemId

class BoardViewTest {

    private fun board(vararg items: org.abdat.syncboard.board.domain.CanvasItem) =
        BoardContent(BoardId("b"), BoardTitle.UNTITLED, items.toList())

    @Test
    fun `ink is summarised as a count and one box with no points`() {
        val strokes = (0 until 37).map { TestItems.stroke("s$it", x = it * 10f) }
        val formula = LatexFormula(ItemId("f"), "\\frac{a}{b}", Bounds(100f, 200f, 180.4f, 240.6f), InkColor.Red)
        val view = BoardView.of(board(*strokes.toTypedArray(), formula), visibleArea = null, live = false, participants = null)

        assertEquals(37, view.ink?.strokes)
        assertEquals(listOf(ViewItem.Latex("f", Box(100, 200, 180, 241), "\\frac{a}{b}", InkColor.Red)), view.items)
        assertEquals(0, view.omitted)
    }

    @Test
    fun `a large board keeps the front-most 300 items and counts the rest`() {
        val texts = (0 until 2_000).map { TestItems.text("t$it", x = it.toFloat()) }
        val view = BoardView.of(board(*texts.toTypedArray()), null, live = false, participants = null)

        assertEquals(300, view.items.size)
        assertEquals(1_700, view.omitted)
        assertEquals("t1999", view.items.last().id)
        assertEquals("t1700", view.items.first().id)
    }

    @Test
    fun `long strings are cut to 500 characters`() {
        val view = BoardView.of(board(TestItems.text("t", text = "a".repeat(2_000))), null, live = false, participants = null)
        assertEquals(500, (view.items.single() as ViewItem.Text).text.length)
    }

    @Test
    fun `an empty board has no items and no ink`() {
        val view = BoardView.of(board(), Bounds(0f, 0f, 1600f, 900f), live = true, participants = 3)
        assertEquals(emptyList(), view.items)
        assertNull(view.ink)
        assertEquals(Box(0, 0, 1600, 900), view.visibleArea)
        assertEquals(3, view.participants)
    }

    @Test
    fun `participants are hidden when the board is not live`() {
        val view = BoardView.of(board(TestItems.text("t")), null, live = false, participants = 5)
        assertNull(view.participants)
        assertIs<ViewItem.Text>(view.items.single())
    }
}
