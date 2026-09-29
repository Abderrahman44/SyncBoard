package org.abdat.syncboard.designsystem.adaptive

import androidx.compose.ui.input.pointer.PointerIcon

/** The eight handles of the selection gizmo, as fractions of the selection box. */
enum class GizmoHandle(val fx: Float, val fy: Float) {
    TopLeft(0f, 0f), Top(0.5f, 0f), TopRight(1f, 0f),
    Left(0f, 0.5f), Right(1f, 0.5f),
    BottomLeft(0f, 1f), Bottom(0.5f, 1f), BottomRight(1f, 1f);

    /** Scaling keeps the opposite handle fixed. */
    val opposite: GizmoHandle
        get() = when (this) {
            TopLeft -> BottomRight
            Top -> Bottom
            TopRight -> BottomLeft
            Left -> Right
            Right -> Left
            BottomLeft -> TopRight
            Bottom -> Top
            BottomRight -> TopLeft
        }
}

/** Resize cursor for a handle (REQ-4.4.2). Desktop maps to AWT cursors; touch platforms use the default. */
expect fun resizePointerIcon(handle: GizmoHandle): PointerIcon

expect val movePointerIcon: PointerIcon

expect val grabPointerIcon: PointerIcon
