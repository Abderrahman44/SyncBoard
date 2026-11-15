package org.abdat.syncboard.designsystem.preview

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import org.abdat.syncboard.designsystem.adaptive.LayoutMode
import org.abdat.syncboard.designsystem.adaptive.LocalLayoutMode
import org.abdat.syncboard.designsystem.adaptive.LocalPointerKind
import org.abdat.syncboard.designsystem.adaptive.PointerKind
import org.abdat.syncboard.designsystem.adaptive.PointerKindState
import org.abdat.syncboard.designsystem.theme.MidnightColors
import org.abdat.syncboard.designsystem.theme.PaperColors
import org.abdat.syncboard.designsystem.theme.SyncBoardColors
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme

/**
 * Standard viewport dimension constants for Compose Multiplatform previews.
 */
object PreviewDims {
    const val MOBILE_WIDTH = 400
    const val MOBILE_HEIGHT = 800

    const val DESKTOP_WIDTH = 1024
    const val DESKTOP_HEIGHT = 768

    const val DESKTOP_DIALOG_WIDTH = 720
    const val DESKTOP_DIALOG_HEIGHT = 600

    const val GALLERY_HEIGHT = 1800
}

/**
 * Standard preview wrapper for SyncBoard composables.
 *
 * Configures [LocalLayoutMode], [LocalPointerKind], and wraps content in [SyncBoardTheme]
 * with appropriate dark theme and density settings. [colors] overrides the palette (Paper or Midnight by default).
 */
@Composable
fun SyncBoardPreview(
    dark: Boolean = false,
    layoutMode: LayoutMode = LayoutMode.Compact,
    colors: SyncBoardColors? = null,
    content: @Composable () -> Unit,
) {
    val pointer = remember(layoutMode) {
        PointerKindState(if (layoutMode == LayoutMode.Expanded) PointerKind.Mouse else PointerKind.Touch)
    }
    CompositionLocalProvider(
        LocalLayoutMode provides layoutMode,
        LocalPointerKind provides pointer,
    ) {
        SyncBoardTheme(
            colors = colors ?: if (dark) MidnightColors else PaperColors,
            dense = layoutMode == LayoutMode.Expanded,
            content = content,
        )
    }
}
