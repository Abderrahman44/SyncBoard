package org.abdat.syncboard.session.data

import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.abdat.syncboard.board.domain.ChangeId

/**
 * The single writer of one session (system_design §4.2). Every change to the session board, the
 * change log, the outbox and the peer table runs inside [run], one block at a time, so a local edit
 * and a received change never interleave, even across suspension points. Reentrant: a block that
 * calls a use case, which calls back into a sync repository, does not deadlock.
 */
class SessionWriter(private val dispatcher: CoroutineDispatcher) {

    private val mutex = Mutex()
    private val token = Token(this)

    suspend fun <T> run(block: suspend () -> T): T =
        if (currentCoroutineContext()[Token]?.owner === this) {
            block()
        } else {
            mutex.withLock { withContext(dispatcher + token) { block() } }
        }

    private class Token(val owner: SessionWriter) : AbstractCoroutineContextElement(Token) {
        companion object Key : CoroutineContext.Key<Token>
    }
}

/** Marks the repository writes made while the host replays a student's change (design D4). */
class ChangeOrigin(val id: ChangeId) : AbstractCoroutineContextElement(ChangeOrigin) {
    companion object Key : CoroutineContext.Key<ChangeOrigin>
}
