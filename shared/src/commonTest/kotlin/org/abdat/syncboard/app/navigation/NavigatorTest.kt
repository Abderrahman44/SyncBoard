package org.abdat.syncboard.app.navigation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.SessionId

class NavigatorTest {

    private val board = Route.Board(BoardId("b1"), SessionId("s1"))

    @Test
    fun replaceTopSwapsJoinForTheBoard() {
        val navigator = Navigator()
        navigator.navigate(Route.Join)
        navigator.replaceTop(board)
        assertEquals(listOf(Route.Home, board), navigator.backStack.value)
    }

    @Test
    fun replaceTopNeverReplacesTheRoot() {
        val navigator = Navigator()
        navigator.replaceTop(board)
        assertEquals(listOf(Route.Home, board), navigator.backStack.value)
    }

    @Test
    fun everyRouteAboveHomeGoesBack() {
        val routes = listOf(Route.Boards, Route.Join, Route.ConnectAi, board, Route.Game(SessionId("g"), BoardId("g")), Route.QuizSetup, Route.Quiz(SessionId("q"), BoardId("q")))
        for (route in routes) {
            val navigator = Navigator()
            navigator.navigate(route)
            assertTrue(navigator.back(), "back from $route")
            assertEquals(Route.Home, navigator.current)
        }
    }

    @Test
    fun backOnHomeIsLeftToThePlatform() {
        assertFalse(Navigator().back())
    }

    @Test
    fun connectAiAndJoinAreOverlays() {
        assertTrue(Route.ConnectAi.isOverlay)
        assertTrue(Route.Join.isOverlay)
        assertFalse(Route.Boards.isOverlay)
        assertFalse(Route.Home.isOverlay)
    }

    @Test
    fun backFromTheJoinOverlayReturnsToHome() {
        val navigator = Navigator()
        navigator.navigate(Route.Join)
        assertTrue(navigator.back())
        assertEquals(listOf<Route>(Route.Home), navigator.backStack.value)
    }
}
