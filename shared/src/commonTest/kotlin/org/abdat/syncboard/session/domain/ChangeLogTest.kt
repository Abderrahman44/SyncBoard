package org.abdat.syncboard.session.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.abdat.syncboard.board.domain.ChangeId
import org.abdat.syncboard.kernel.PeerId

class ChangeLogTest {

    private fun id(n: Long) = ChangeId(PeerId("p"), n)

    private fun log(count: Int, limits: SessionLimits = SessionLimits(), bytes: Int = 10) =
        ChangeLog<String>(limits).apply { (1..count).forEach { append(id(it.toLong()), "c$it", bytes) } }

    @Test
    fun `numbers from one`() {
        val log = ChangeLog<String>()
        assertEquals(Seq.ZERO, log.last)
        assertEquals(Seq(1), log.append(id(1), "a", 1))
        assertEquals(Seq(2), log.append(id(2), "b", 1))
        assertEquals(Seq(2), log.seqOf(id(2)))
    }

    @Test
    fun `after inside the log and at its edges`() {
        val log = log(5)
        assertEquals(listOf("c4", "c5"), log.after(Seq(3)))
        assertEquals(listOf("c1", "c2", "c3", "c4", "c5"), log.after(Seq.ZERO))
        assertEquals(emptyList(), log.after(Seq(5)))
    }

    @Test
    fun `after beyond last is null`() = assertNull(log(5).after(Seq(6)))

    @Test
    fun `an empty log is up to date at zero`() {
        assertEquals(emptyList(), ChangeLog<String>().after(Seq.ZERO))
        assertNull(ChangeLog<String>().after(Seq(3)))
    }

    @Test
    fun `eviction by count`() {
        val log = log(10, SessionLimits(logMaxChanges = 4))
        assertEquals(4, log.size)
        assertEquals(listOf("c7", "c8", "c9", "c10"), log.after(Seq(6)))
        assertNull(log.after(Seq(5)))
        assertNull(log.seqOf(id(6)))
        assertEquals(Seq(10), log.seqOf(id(10)))
    }

    @Test
    fun `eviction by bytes keeps the newest entry`() {
        val log = log(10, SessionLimits(logMaxBytes = 25), bytes = 10)
        assertEquals(2, log.size)
        assertEquals(listOf("c9", "c10"), log.after(Seq(8)))
        val tight = log(3, SessionLimits(logMaxBytes = 5), bytes = 10)
        assertEquals(1, tight.size)
        assertEquals(listOf("c3"), tight.after(Seq(2)))
    }
}
