package org.abdat.syncboard.assistant.application

import org.abdat.syncboard.assistant.domain.AiPolicy
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.ItemId

/**
 * The AI's rate limit and the items it may move or delete (design D13, D14). Not thread-safe:
 * [BoardTools] calls it under its own lock.
 */
class AiGuard(private val policy: AiPolicy, private val now: () -> Long) {

    private val calls = ArrayDeque<Long>()
    private val owned = mutableMapOf<BoardId, MutableSet<ItemId>>()

    /** Counts one edit call. Null when accepted; otherwise the whole seconds until one is accepted again. */
    fun tryEdit(): Long? {
        val t = now()
        while (calls.isNotEmpty() && t - calls.first() >= policy.rateWindowMillis) calls.removeFirst()
        if (calls.size >= policy.maxEditsPerMinute) {
            val waitMillis = calls.first() + policy.rateWindowMillis - t
            return (waitMillis + 999) / 1000
        }
        calls.addLast(t)
        return null
    }

    fun own(boardId: BoardId, itemId: ItemId) {
        owned.getOrPut(boardId) { mutableSetOf() } += itemId
    }

    fun owns(boardId: BoardId, itemId: ItemId): Boolean = owned[boardId]?.contains(itemId) == true

    fun forget(boardId: BoardId, itemId: ItemId) {
        owned[boardId]?.remove(itemId)
    }
}
