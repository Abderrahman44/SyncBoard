package org.abdat.syncboard.board.presentation

import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.InkColor
import org.abdat.syncboard.kernel.Point
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Board shortcuts yield to text input (adaptive-layout spec "Keyboard shortcuts yield to text input"). */
class IsTypingTest {
    private val board = BoardUiState(boardId = BoardId("b"))

    @Test
    fun `not typing with nothing open`() {
        assertFalse(board.isTyping)
    }

    @Test
    fun `typing while the text editor is open`() {
        val edit = TextEditState(itemId = null, anchor = Point(0f, 0f), text = "", fontSize = 16f, ink = InkColor.Black)
        assertTrue(board.copy(textEdit = edit).isTyping)
    }

    @Test
    fun `typing while a STEM tool is open`() {
        assertTrue(board.copy(stemTool = StemTool.Formula).isTyping)
        assertTrue(board.copy(stemTool = StemTool.Graph).isTyping)
    }
}
