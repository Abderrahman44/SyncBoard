package org.abdat.syncboard.designsystem.adaptive

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

class LayoutModeTest {

    @Test
    fun `600dp is the Expanded breakpoint`() {
        assertEquals(LayoutMode.Compact, LayoutMode.forWidth(599.dp))
        assertEquals(LayoutMode.Expanded, LayoutMode.forWidth(600.dp))
        assertEquals(LayoutMode.Compact, LayoutMode.forWidth(0.dp))
    }

    @Test
    fun `opposite handle is an involution`() {
        GizmoHandle.entries.forEach { handle ->
            assertEquals(handle, handle.opposite.opposite)
            assertEquals(1f - handle.fx, handle.opposite.fx)
            assertEquals(1f - handle.fy, handle.opposite.fy)
        }
    }
}
