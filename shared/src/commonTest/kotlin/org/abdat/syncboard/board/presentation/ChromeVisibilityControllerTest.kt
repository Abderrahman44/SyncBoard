package org.abdat.syncboard.board.presentation

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

class ChromeVisibilityControllerTest {

    @Test
    fun `chrome hides as soon as a gesture starts`() = runTest {
        val chrome = ChromeVisibilityController(backgroundScope)
        assertTrue(chrome.visible.value)
        chrome.onGestureStart()
        assertFalse(chrome.visible.value)
    }

    @Test
    fun `chrome returns 400 ms after the gesture ends`() = runTest {
        val chrome = ChromeVisibilityController(backgroundScope)
        chrome.onGestureStart()
        chrome.onGestureEnd()
        advanceTimeBy(399)
        runCurrent()
        assertFalse(chrome.visible.value)
        advanceTimeBy(1)
        runCurrent()
        assertTrue(chrome.visible.value)
    }

    @Test
    fun `a new gesture cancels the pending show`() = runTest {
        val chrome = ChromeVisibilityController(backgroundScope)
        chrome.onGestureStart()
        chrome.onGestureEnd()
        advanceTimeBy(300)
        chrome.onGestureStart()
        advanceTimeBy(200)
        runCurrent()
        assertFalse(chrome.visible.value)
        chrome.onGestureEnd()
        advanceTimeBy(400)
        runCurrent()
        assertTrue(chrome.visible.value)
    }
}
