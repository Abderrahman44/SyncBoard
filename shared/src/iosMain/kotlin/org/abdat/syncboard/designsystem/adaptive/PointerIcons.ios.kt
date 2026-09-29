package org.abdat.syncboard.designsystem.adaptive

import androidx.compose.ui.input.pointer.PointerIcon

actual val platformDefaultPointerKind: PointerKind = PointerKind.Touch

actual fun resizePointerIcon(handle: GizmoHandle): PointerIcon = PointerIcon.Crosshair

actual val movePointerIcon: PointerIcon = PointerIcon.Hand

actual val grabPointerIcon: PointerIcon = PointerIcon.Hand
