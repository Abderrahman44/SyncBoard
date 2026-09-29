package org.abdat.syncboard.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import org.abdat.syncboard.di.AppContainer
import org.abdat.syncboard.presentation.navigation.Route
import org.abdat.syncboard.ui.screens.board.BoardScreen
import org.abdat.syncboard.ui.screens.home.HomeScreen

/**
 * Holds the composition root and one ViewModelStore per route. Being a ViewModel itself, it
 * survives Android configuration changes; each route's store is cleared when the route leaves
 * the back stack, which also stops that board's session simulation.
 */
class AppShellViewModel(val container: AppContainer) : ViewModel() {

    private val stores = mutableMapOf<Route, ViewModelStoreOwner>()

    fun ownerFor(route: Route): ViewModelStoreOwner = stores.getOrPut(route) {
        object : ViewModelStoreOwner {
            override val viewModelStore = ViewModelStore()
        }
    }

    fun retainOnly(backStack: List<Route>) {
        (stores.keys - backStack.toSet()).forEach { stores.remove(it)?.viewModelStore?.clear() }
    }

    override fun onCleared() {
        stores.values.forEach { it.viewModelStore.clear() }
        stores.clear()
    }
}

/** Renders the top of the back stack with its own ViewModel scope. */
@Composable
fun AppRoot(shell: AppShellViewModel) {
    val container = shell.container
    val backStack by container.navigator.backStack.collectAsStateWithLifecycle()
    LaunchedEffect(backStack) { shell.retainOnly(backStack) }

    val route = backStack.last()
    key(route) {
        CompositionLocalProvider(LocalViewModelStoreOwner provides shell.ownerFor(route)) {
            when (route) {
                Route.Home -> HomeScreen(viewModel { container.homeViewModel() })
                is Route.Board -> BoardScreen(
                    viewModel = viewModel { container.boardViewModel(route) },
                    latexViewModel = { viewModel { container.latexEditorViewModel() } },
                    grapherViewModel = { viewModel { container.grapherViewModel() } },
                )
            }
        }
    }
}
