package org.abdat.syncboard.assistant.application

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.abdat.syncboard.assistant.domain.AiPolicy
import org.abdat.syncboard.board.domain.BoardEdit
import org.abdat.syncboard.board.domain.TestItems
import org.abdat.syncboard.kernel.BoardId

class AiEditJournalTest {

    private var clock = 0L
    private val journal = AiEditJournal(AiPolicy()) { clock }
    private val a = BoardId("a")
    private val b = BoardId("b")
    private fun added(id: String) = BoardEdit.Added(TestItems.text(id))

    @Test
    fun `edits within 3 seconds share a group and a pause or another board starts one`() = runTest {
        val edits = mutableListOf<AiEdit>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { journal.edits.toList(edits) }

        journal.record(a, added("1"))
        clock = 1_000; journal.record(a, added("2"))
        clock = 3_900; journal.record(a, added("3"))
        clock = 13_900; journal.record(a, added("4"))
        clock = 14_000; journal.record(b, added("5"))

        val groups = edits.map { it.group }
        assertEquals(groups[0], groups[1])
        assertEquals(groups[1], groups[2])
        assertEquals(3, groups.distinct().size)
    }
}
