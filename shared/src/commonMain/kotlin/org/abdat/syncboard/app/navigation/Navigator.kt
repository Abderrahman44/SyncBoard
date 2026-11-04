package org.abdat.syncboard.app.navigation

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.SessionId

/**
 * The app has two destinations only. Host, Join, Participants and the STEM tools are
 * state-driven overlays, so the canvas stays mounted while they are open (design D8).
 */
sealed interface Route {
    data object Home : Route

    /** [sessionId] is `null` for a board opened only on this device. */
    data class Board(val boardId: BoardId, val sessionId: SessionId?) : Route

    data class Game(val sessionId: SessionId, val boardId: BoardId) : Route

    data object QuizSetup : Route

    data class Quiz(val sessionId: SessionId, val boardId: BoardId) : Route
}

/** A type-safe back stack held as state; it maps one-to-one onto Navigation 3 if adopted later. */
class Navigator(start: Route = Route.Home) {

    private val stack = MutableStateFlow<ImmutableList<Route>>(persistentListOf(start))
    val backStack: StateFlow<ImmutableList<Route>> = stack.asStateFlow()

    val current: Route get() = stack.value.last()

    fun navigate(route: Route) = stack.update { (it + route).toImmutableList() }

    /** Returns `false` when already at the root, so the platform can handle back itself. */
    fun back(): Boolean {
        if (stack.value.size <= 1) return false
        stack.update { it.dropLast(1).toImmutableList() }
        return true
    }
}
