package org.abdat.syncboard.session.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.abdat.syncboard.board.domain.TestItems.text
import org.abdat.syncboard.session.domain.ErrorCode
import org.abdat.syncboard.session.domain.SessionNotice

/** The notices a student's board shows once (live-canvas spec, design D7). */
class SessionNoticesTest {

    @Test
    fun `an edit refused as locked is explained but a lost race is not`() = runTest {
        val h = SyncHarness(this, seed = 3).apply { startHost() }
        val a = h.addStudent()
        val b = h.addStudent()
        h.awaitQuiescence()
        val notices = mutableListOf<SessionNotice>()
        backgroundScope.launch { a.session!!.notices.collect { notices += it } }
        backgroundScope.launch { b.session!!.notices.collect { notices += it } }

        // a: drawing is turned off while its edit is on the way.
        h.net.latencyMillis = 100L..100L
        a.add { text(it.value) }
        h.host.setCanDraw(a.peerId, false)
        // b: moves an item the host deletes first; the refusal is NOT_APPLICABLE and stays silent.
        val x = h.hostDevice.add { text(it.value, x = 50f) }!!
        h.advance(500)
        h.hostDevice.remove(x)
        b.update(x, x.translate(5f, 0f))
        h.awaitQuiescence()
        h.assertConverged()
        assertEquals(listOf<SessionNotice>(SessionNotice.EditRefused(ErrorCode.LOCKED)), notices)
        assertTrue(h.events.any { "ChangeRefused(code=NOT_APPLICABLE" in it }, "the silent refusal never happened")
    }

    @Test
    fun `ending the session tells every student`() = runTest {
        val h = SyncHarness(this, seed = 4).apply { startHost() }
        val students = List(2) { h.addStudent() }
        h.awaitQuiescence()
        val notices = mutableListOf<SessionNotice>()
        students.forEach { s -> backgroundScope.launch { s.session!!.notices.collect { notices += it } } }
        h.host.end()
        h.advance(1_000)
        assertEquals(listOf<SessionNotice>(SessionNotice.Ended, SessionNotice.Ended), notices)
    }
}
