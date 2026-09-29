package org.abdat.syncboard.board.presentation

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Decides when the Compact chrome (tool pill, top clusters, options) is shown (adaptive-layout spec):
 * hidden as soon as a drawing gesture starts, shown again [idleMillis] after the last gesture ends.
 * The fade itself (120 ms out, 200 ms in) is a UI concern and animates on this flag.
 */
class ChromeVisibilityController(
    private val scope: CoroutineScope,
    private val idleMillis: Long = 400,
) {
    private val visibleState = MutableStateFlow(true)
    val visible: StateFlow<Boolean> = visibleState.asStateFlow()

    private var pendingShow: Job? = null

    fun onGestureStart() {
        pendingShow?.cancel()
        visibleState.value = false
    }

    fun onGestureEnd() {
        pendingShow?.cancel()
        pendingShow = scope.launch {
            delay(idleMillis)
            visibleState.value = true
        }
    }
}
