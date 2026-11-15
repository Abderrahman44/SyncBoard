package org.abdat.syncboard

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import org.abdat.syncboard.app.AppRoot
import org.abdat.syncboard.app.AppShellViewModel
import org.abdat.syncboard.app.PlatformServices
import org.abdat.syncboard.app.di.AppGraph
import org.abdat.syncboard.designsystem.adaptive.LayoutMode
import org.abdat.syncboard.designsystem.adaptive.ProvideAdaptive
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme
import org.abdat.syncboard.designsystem.theme.resolveColors
import org.abdat.syncboard.storage.DatabaseDriverFactory

/** App entry for Android and iOS: the graph is built once and survives configuration changes. */
@Composable
fun App(driverFactory: DatabaseDriverFactory, platform: PlatformServices) =
    App { AppGraph(getPlatform().deviceName, driverFactory, platform) }

/**
 * App entry shared by Android, iOS and Desktop. [createGraph] runs once. The layout mode is
 * resolved first so the theme can switch to the denser desktop body style.
 */
@Composable
fun App(createGraph: () -> AppGraph) {
    val shell = viewModel { AppShellViewModel(createGraph()) }
    // Background, or a minimized window: save now (REQ-3.9.1).
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { shell.graph.flushInBackground() }
    val themeMode by shell.graph.themeMode.collectAsStateWithLifecycle()
    val lightPalette by shell.graph.lightPalette.collectAsStateWithLifecycle()
    val darkPalette by shell.graph.darkPalette.collectAsStateWithLifecycle()
    val colors = resolveColors(themeMode, isSystemInDarkTheme(), lightPalette, darkPalette)
    ProvideAdaptive { layoutMode ->
        SyncBoardTheme(colors = colors, dense = layoutMode == LayoutMode.Expanded) {
            AppRoot(shell)
        }
    }
}
