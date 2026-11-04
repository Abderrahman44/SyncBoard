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
import org.abdat.syncboard.assistant.ui.ConnectAiPanel
import org.abdat.syncboard.board.ui.BoardScreen
import org.abdat.syncboard.home.ui.HomeScreen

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

/** Renders the top of the back stack with its own ViewModel scope. */
@Composable
fun AppRoot(shell: AppShellViewModel) {
    val graph = shell.graph
    val backStack by graph.navigator.backStack.collectAsStateWithLifecycle()
    LaunchedEffect(backStack) { shell.retainOnly(backStack) }

    val route = backStack.last()
    key(route) {
        CompositionLocalProvider(LocalViewModelStoreOwner provides shell.ownerFor(route)) {
            when (route) {
                Route.Home -> HomeScreen(
                    viewModel { graph.homeViewModel() },
                    connectAi = if (graph.hasAssistant) { onClose -> ConnectAiPanel(viewModel { graph.assistantSettingsViewModel() }, onClose) } else null,
                )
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
                    onBack = { graph.navigator.back() },
                    onSessionStarted = { session ->
                        graph.navigator.navigate(Route.Quiz(session.id, session.boardId))
                    },
                )
                is Route.Quiz -> org.abdat.syncboard.quiz.ui.QuizGameScreen(
                    viewModel = viewModel { graph.quizGameViewModel(route) },
                )
            }
        }
    }
}
