package org.abdat.syncboard

import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.compose.viewModel
import org.abdat.syncboard.di.AppContainer
import org.abdat.syncboard.ui.adaptive.LayoutMode
import org.abdat.syncboard.ui.adaptive.ProvideAdaptive
import org.abdat.syncboard.ui.navigation.AppRoot
import org.abdat.syncboard.ui.navigation.AppShellViewModel
import org.abdat.syncboard.ui.theme.SyncBoardTheme

/**
 * App entry shared by Android, iOS and Desktop. The layout mode is resolved first so the theme
 * can switch to the denser desktop body style.
 */
@Composable
fun App() {
    val shell = viewModel { AppShellViewModel(AppContainer(deviceName = getPlatform().deviceName)) }
    ProvideAdaptive { layoutMode ->
        SyncBoardTheme(dense = layoutMode == LayoutMode.Expanded) {
            AppRoot(shell)
        }
    }
}
