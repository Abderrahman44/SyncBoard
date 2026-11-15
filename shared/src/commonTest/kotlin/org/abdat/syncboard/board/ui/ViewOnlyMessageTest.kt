package org.abdat.syncboard.board.ui

import org.abdat.syncboard.board.presentation.ViewOnlyReason
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The view-only dock's sentence (board-chrome spec "View-only dock"). */
class ViewOnlyMessageTest {
    @Test
    fun `each reason has its sentence`() {
        assertNull(viewOnlyMessageOf(null, "Ms. Haddad"))
        assertEquals("Ms. Haddad turned drawing off", viewOnlyMessageOf(ViewOnlyReason.DrawingOff, "Ms. Haddad"))
        assertEquals("The host turned drawing off", viewOnlyMessageOf(ViewOnlyReason.DrawingOff, null))
        assertEquals("Session ended", viewOnlyMessageOf(ViewOnlyReason.SessionEnded, "Ms. Haddad"))
        assertEquals("Waiting to sync your edits", viewOnlyMessageOf(ViewOnlyReason.OutboxFull, null))
    }
}
