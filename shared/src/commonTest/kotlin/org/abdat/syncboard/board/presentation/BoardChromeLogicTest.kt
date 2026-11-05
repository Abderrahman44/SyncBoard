package org.abdat.syncboard.board.presentation

import org.abdat.syncboard.kernel.Bounds
import org.abdat.syncboard.kernel.InkColor
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The pure parts of the board chrome (board-chrome spec): dock slots, floating swatches and Frame. */
class BoardChromeLogicTest {

    private fun tools(vararg tools: Tool) = tools.map { DockSlot.ToolSlot(it) }

    @Test
    fun `the phone dock has seven buttons in order`() {
        val slots = dockSlotsOf(expanded = false, ToolbarState(canPoint = true))
        assertEquals(tools(Tool.Select, Tool.Pen, Tool.Shapes, Tool.Text, Tool.Insert, Tool.Eraser) + DockSlot.Undo, slots)
    }

    @Test
    fun `the desktop dock shows every tool and laser only when allowed`() {
        val withoutLaser = tools(Tool.Select, Tool.Pan, Tool.Pen, Tool.Shapes, Tool.Text, Tool.Formula, Tool.Graph, Tool.Insert, Tool.Eraser)
        assertEquals(withoutLaser, dockSlotsOf(expanded = true, ToolbarState(canPoint = false)))
        assertEquals(withoutLaser + tools(Tool.Laser), dockSlotsOf(expanded = true, ToolbarState(canPoint = true)))
    }

    @Test
    fun `insert is disabled on a read-only board`() {
        val toolbar = ToolbarState(canEdit = false)
        assertTrue(!toolbar.isEnabled(Tool.Insert))
        assertTrue(toolbar.isEnabled(Tool.Select))
    }

    @Test
    fun `swatches are the first five inks`() {
        assertEquals(InkColor.entries.take(5), dockSwatchesOf(InkColor.Red))
    }

    @Test
    fun `the current ink replaces the fifth swatch`() {
        assertEquals(InkColor.entries.take(4) + InkColor.Amber, dockSwatchesOf(InkColor.Amber))
    }

    private fun assertClose(expected: Float, actual: Float) = assertTrue(abs(expected - actual) < 0.01f, "expected $expected, got $actual")

    @Test
    fun `frame on a wide view is limited by its height`() {
        val frame = frameBoundsOf(Bounds(0f, 0f, 2000f, 900f))
        assertClose(720f, frame.height)
        assertClose(1280f, frame.width)
        assertClose(1000f, frame.center.x)
        assertClose(450f, frame.center.y)
    }

    @Test
    fun `frame on a tall view is limited by its width`() {
        val frame = frameBoundsOf(Bounds(100f, 100f, 460f, 900f))
        assertClose(288f, frame.width)
        assertClose(162f, frame.height)
        assertClose(280f, frame.center.x)
        assertClose(500f, frame.center.y)
    }
}
