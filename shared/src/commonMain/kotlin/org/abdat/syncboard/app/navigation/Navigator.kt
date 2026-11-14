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
 * Every destination of the app. Home is the only hub: there is no navigation bar, and every
 * other route leaves with Back, the iOS edge swipe or Esc (app-screens spec). Host, the PIN
 * prompt, Participants and the STEM tools stay state-driven overlays inside their screen, so the
 * canvas stays mounted while they are open.
 */
sealed interface Route {
    /**
     * An overlay route is drawn over the route below it on the Expanded layout (a side panel or
     * dialog), and full screen on Compact (redesign roadmap D8).
     */
    val isOverlay: Boolean get() = false

    data object Home : Route

    /** My boards: the boards saved on this device. */
    data object Boards : Route

    /** Display name, appearance, Nearby, the AI row and About (settings-screen spec). */
    data object Settings : Route

    /** Nearby sessions and manual join: a dialog over Home on Expanded (redesign-home-blocks D11). */
    data object Join : Route {
        override val isOverlay: Boolean get() = true
    }

    /** The Connect AI panel; it exists only where the assistant does (desktop). */
    data object ConnectAi : Route {
        override val isOverlay: Boolean get() = true
    }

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

    /** Replaces the top route, or pushes when only the root is left, so Back skips the replaced screen. */
    fun replaceTop(route: Route) = stack.update { routes ->
        (if (routes.size > 1) routes.dropLast(1) + route else routes + route).toImmutableList()
    }

    /** Returns `false` when already at the root, so the platform can handle back itself. */
    fun back(): Boolean {
        if (stack.value.size <= 1) return false
        stack.update { it.dropLast(1).toImmutableList() }
        return true
    }
}
