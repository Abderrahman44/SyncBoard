package org.abdat.syncboard.designsystem.adaptive

import androidx.compose.ui.input.pointer.PointerIcon
import java.awt.Cursor

actual val platformDefaultPointerKind: PointerKind = PointerKind.Mouse

actual fun resizePointerIcon(handle: GizmoHandle): PointerIcon = PointerIcon(
    Cursor(
        when (handle) {
            GizmoHandle.TopLeft -> Cursor.NW_RESIZE_CURSOR
            GizmoHandle.Top -> Cursor.N_RESIZE_CURSOR
            GizmoHandle.TopRight -> Cursor.NE_RESIZE_CURSOR
            GizmoHandle.Left -> Cursor.W_RESIZE_CURSOR
            GizmoHandle.Right -> Cursor.E_RESIZE_CURSOR
            GizmoHandle.BottomLeft -> Cursor.SW_RESIZE_CURSOR
            GizmoHandle.Bottom -> Cursor.S_RESIZE_CURSOR
            GizmoHandle.BottomRight -> Cursor.SE_RESIZE_CURSOR
        },
    ),
)

actual val movePointerIcon: PointerIcon = PointerIcon(Cursor(Cursor.MOVE_CURSOR))

actual val grabPointerIcon: PointerIcon = PointerIcon(Cursor(Cursor.HAND_CURSOR))
