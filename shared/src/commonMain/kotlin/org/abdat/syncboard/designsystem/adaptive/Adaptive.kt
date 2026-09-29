package org.abdat.syncboard.designsystem.adaptive

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Compact = phones and narrow windows; Expanded = desktop and tablets.
 * Chosen from window width, never from the platform (adaptive-layout spec).
 */
enum class LayoutMode {
    Compact,
    Expanded;

    companion object {
        val ExpandedBreakpoint: Dp = 600.dp

        fun forWidth(width: Dp): LayoutMode = if (width >= ExpandedBreakpoint) Expanded else Compact
    }
}

val LocalLayoutMode = staticCompositionLocalOf { LayoutMode.Compact }

/**
 * Reads the window width once at the root. This is the `LocalWindowInfo` approach from design D2:
 * `material3-adaptive` is still a release candidate and pulls in navigation artifacts we do not use.
 */
@Composable
fun rememberLayoutMode(): LayoutMode {
    val containerWidth = LocalWindowInfo.current.containerSize.width
    val density = LocalDensity.current
    return LayoutMode.forWidth(with(density) { containerWidth.toDp() })
}

/** The input device used last. Hit targets and hover follow the device, not the OS. */
enum class PointerKind { Touch, Stylus, Mouse }

@Stable
class PointerKindState(initial: PointerKind) {
    var current: PointerKind by mutableStateOf(initial)
        internal set
}

val LocalPointerKind = staticCompositionLocalOf { PointerKindState(PointerKind.Touch) }

/** Default before any input arrives: mouse on desktop, touch on phones and tablets. */
expect val platformDefaultPointerKind: PointerKind

/** Observes every pointer event without consuming it. */
fun Modifier.trackPointerKind(state: PointerKindState): Modifier = pointerInput(state) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val kind = when (event.changes.firstOrNull()?.type) {
                PointerType.Mouse -> PointerKind.Mouse
                PointerType.Stylus, PointerType.Eraser -> PointerKind.Stylus
                PointerType.Touch -> PointerKind.Touch
                else -> null
            }
            if (kind != null && kind != state.current) state.current = kind
        }
    }
}

/** Provides [LocalLayoutMode] and [LocalPointerKind] to the whole app. */
@Composable
fun ProvideAdaptive(content: @Composable (LayoutMode) -> Unit) {
    val layoutMode = rememberLayoutMode()
    val pointerKind = remember { PointerKindState(platformDefaultPointerKind) }
    CompositionLocalProvider(
        LocalLayoutMode provides layoutMode,
        LocalPointerKind provides pointerKind,
    ) {
        Box(Modifier.fillMaxSize().trackPointerKind(pointerKind)) {
            content(layoutMode)
        }
    }
}
