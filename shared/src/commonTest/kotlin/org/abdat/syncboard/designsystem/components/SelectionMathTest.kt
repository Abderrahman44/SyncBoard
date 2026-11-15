package org.abdat.syncboard.designsystem.components

import androidx.compose.ui.geometry.Offset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.abdat.syncboard.designsystem.adaptive.GizmoHandle

class SelectionMathTest {

    @Test
    fun `context bar sits under the selection until it would reach the dock`() {
        fun place(top: Float, bottom: Float) = contextBarPlacement(top, bottom, barHeight = 40f, gap = 12f, safeTop = 48f, safeBottom = 700f)
        assertEquals(BarPlacement.Below, place(top = 100f, bottom = 648f))
        assertEquals(BarPlacement.Above, place(top = 100f, bottom = 649f))
        // No room on either side: it stays under the selection.
        assertEquals(BarPlacement.Below, place(top = 99f, bottom = 690f))
    }

    @Test
    fun `corner handle scales by distance from the anchor`() {
        assertEquals(2f, scaleFactor(GizmoHandle.BottomRight, Offset.Zero, Offset(10f, 0f), Offset(20f, 0f)))
        assertEquals(0.5f, scaleFactor(GizmoHandle.BottomRight, Offset.Zero, Offset(10f, 0f), Offset(5f, 0f)))
    }

    @Test
    fun `factor is clamped per step`() {
        assertEquals(2f, scaleFactor(GizmoHandle.TopLeft, Offset.Zero, Offset(10f, 0f), Offset(40f, 0f)))
        assertEquals(0.5f, scaleFactor(GizmoHandle.TopLeft, Offset.Zero, Offset(10f, 0f), Offset(1f, 0f)))
    }

    @Test
    fun `side handles use only their own axis`() {
        assertEquals(2f, scaleFactor(GizmoHandle.Right, Offset.Zero, Offset(10f, 5f), Offset(20f, 100f)))
        assertEquals(2f, scaleFactor(GizmoHandle.Bottom, Offset.Zero, Offset(50f, 10f), Offset(-40f, 20f)))
    }

    @Test
    fun `no factor when the pointer starts on the anchor`() {
        assertNull(scaleFactor(GizmoHandle.BottomRight, Offset.Zero, Offset(0.5f, 0f), Offset(10f, 0f)))
    }
}
