package org.abdat.syncboard.assistant.application

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.abdat.syncboard.assistant.domain.AiPolicy
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.ItemId

class AiGuardTest {

    private var clock = 0L
    private val guard = AiGuard(AiPolicy(maxEditsPerMinute = 2)) { clock }

    @Test
    fun `the window slides and reports the wait`() {
        assertNull(guard.tryEdit())
        clock = 10_000; assertNull(guard.tryEdit())
        clock = 20_000; assertEquals(40, guard.tryEdit())
        clock = 60_000; assertNull(guard.tryEdit())
    }

    @Test
    fun `ownership is per board`() {
        guard.own(BoardId("a"), ItemId("i"))
        assertTrue(guard.owns(BoardId("a"), ItemId("i")))
        assertFalse(guard.owns(BoardId("b"), ItemId("i")))
        guard.forget(BoardId("a"), ItemId("i"))
        assertFalse(guard.owns(BoardId("a"), ItemId("i")))
    }
}
