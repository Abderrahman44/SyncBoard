package org.abdat.syncboard.app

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
import org.abdat.syncboard.app.di.AppGraph
import org.abdat.syncboard.app.navigation.Route
import org.abdat.syncboard.assistant.ui.ConnectAiScreen
import org.abdat.syncboard.board.ui.BoardScreen
import org.abdat.syncboard.designsystem.adaptive.LayoutMode
import org.abdat.syncboard.designsystem.adaptive.LocalLayoutMode
import org.abdat.syncboard.home.ui.BoardsScreen
import org.abdat.syncboard.home.ui.HomeScreen
import org.abdat.syncboard.home.ui.JoinScreen
import org.abdat.syncboard.kernel.ThemeChoice

/**
 * Holds the composition root and one ViewModelStore per route. Being a ViewModel itself, it
 * survives Android configuration changes; each route's store is cleared when the route leaves
 * the back stack, which also stops that board's session simulation.
 */
class AppShellViewModel(val graph: AppGraph) : ViewModel() {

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
        graph.close()
    }
}

/**
 * Renders the top of the back stack with its own ViewModel scope. On Expanded, an overlay route
 * (Connect AI) is drawn over the route below it, which stays composed and running.
 */
@Composable
fun AppRoot(shell: AppShellViewModel) {
    val backStack by shell.graph.navigator.backStack.collectAsStateWithLifecycle()
    LaunchedEffect(backStack) { shell.retainOnly(backStack) }

    val route = backStack.last()
    val below = backStack.getOrNull(backStack.lastIndex - 1)
    if (route.isOverlay && below != null && LocalLayoutMode.current == LayoutMode.Expanded) {
        RouteContent(shell, below)
    }
    RouteContent(shell, route)
}

/**
 * My boards and Join share Home's ViewModelStore, so all three use one HomeViewModel: one
 * discovery collection, one scan timer and one deep-link consumer (design D1). Home is always the
 * root of the stack, so that store outlives them.
 */
private fun storeRouteFor(route: Route): Route = when (route) {
    Route.Boards, Route.Join -> Route.Home
    else -> route
}

@Composable
private fun RouteContent(shell: AppShellViewModel, route: Route) {
    val graph = shell.graph
    val navigator = graph.navigator
    key(route) {
        CompositionLocalProvider(LocalViewModelStoreOwner provides shell.ownerFor(storeRouteFor(route))) {
            when (route) {
                Route.Home -> {
                    val themeMode by graph.themeMode.collectAsStateWithLifecycle()
                    val lightPalette by graph.lightPalette.collectAsStateWithLifecycle()
                    val darkPalette by graph.darkPalette.collectAsStateWithLifecycle()
                    HomeScreen(
                        viewModel { graph.homeViewModel() },
                        onConnectAi = if (graph.hasAssistant) { { navigator.navigate(Route.ConnectAi) } } else null,
                        themeChoice = ThemeChoice(themeMode, lightPalette, darkPalette),
                        onThemeChange = graph::setThemeChoice,
                    )
                }
                Route.Boards -> BoardsScreen(viewModel { graph.homeViewModel() }, onBack = { navigator.back() })
                Route.Join -> JoinScreen(viewModel { graph.homeViewModel() }, onBack = { navigator.back() })
                Route.ConnectAi -> ConnectAiScreen(viewModel { graph.assistantSettingsViewModel() }, onClose = { navigator.back() })
                is Route.Board -> BoardScreen(
                    viewModel = viewModel { graph.boardViewModel(route) },
                    latexViewModel = { viewModel { graph.latexEditorViewModel() } },
                    grapherViewModel = { viewModel { graph.grapherViewModel() } },
                )
                is Route.Game -> org.abdat.syncboard.game.ui.GameScreen(
                    viewModel = viewModel { graph.gameViewModel(route) },
                )
                Route.QuizSetup -> org.abdat.syncboard.quiz.ui.QuizLobbyScreen(
                    viewModel = viewModel { graph.quizLobbyViewModel() },
                    onBack = { navigator.back() },
                    onSessionStarted = { session ->
                        navigator.navigate(Route.Quiz(session.id, session.boardId))
                    },
                )
                is Route.Quiz -> org.abdat.syncboard.quiz.ui.QuizGameScreen(
                    viewModel = viewModel { graph.quizGameViewModel(route) },
                )
            }
        }
    }
}
