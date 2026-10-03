package org.abdat.syncboard.board.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import org.abdat.syncboard.board.application.AutosaveCoordinator
import org.abdat.syncboard.kernel.BoardId

/**
 * Saves [idleMillis] after the last change, and never later than [maxDelayMillis] after the first
 * unsaved one (design D5). A plain debounce would never fire while someone keeps drawing, and
 * REQ-3.9.1 asks for a save within 5 s of every change.
 */
class TimedAutosaveCoordinator(
    scope: CoroutineScope,
    private val idleMillis: Long = 1_000,
    private val maxDelayMillis: Long = 5_000,
    private val flush: suspend () -> Unit,
) : AutosaveCoordinator {

    private val changes = Channel<Unit>(Channel.CONFLATED)
    private val lock = Mutex()

    init {
        scope.launch {
            while (true) {
                changes.receive()
                withTimeoutOrNull(maxDelayMillis) {
                    // Each change restarts the idle wait; the outer timeout caps the total.
                    while (withTimeoutOrNull(idleMillis) { changes.receive() } != null) Unit
                }
                flushNow()
            }
        }
    }

    override fun onChanged(boardId: BoardId) {
        changes.trySend(Unit)
    }

    /** Never runs two flushes at once; a flush requested during another waits for it. */
    override suspend fun flushNow() = lock.withLock { flush() }
}
