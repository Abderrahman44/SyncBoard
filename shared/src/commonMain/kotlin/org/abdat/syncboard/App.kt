package org.abdat.syncboard

import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.compose.viewModel
import org.abdat.syncboard.app.AppRoot
import org.abdat.syncboard.app.AppShellViewModel
import org.abdat.syncboard.app.di.AppGraph
import org.abdat.syncboard.designsystem.adaptive.LayoutMode
import org.abdat.syncboard.designsystem.adaptive.ProvideAdaptive
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme

/**
 * App entry shared by Android, iOS and Desktop. The layout mode is resolved first so the theme
 * can switch to the denser desktop body style.
 */
@Composable
fun App() {
    val shell = viewModel { AppShellViewModel(AppGraph(deviceName = getPlatform().deviceName)) }
    ProvideAdaptive { layoutMode ->
        SyncBoardTheme(dense = layoutMode == LayoutMode.Expanded) {
            AppRoot(shell)
        }
    }
}
