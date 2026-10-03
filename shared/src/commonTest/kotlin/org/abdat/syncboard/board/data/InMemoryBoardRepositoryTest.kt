package org.abdat.syncboard.board.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.test.TestScope

class InMemoryBoardRepositoryTest : BoardRepositoryContract() {

    override fun TestScope.subject(now: () -> Long): Subject =
        InMemoryBoardRepository(now, seed = false).let { Subject(it, it) }

    private val boards = InMemoryBoardRepository(now = { 0L }, seed = false)
    private val canonicalUuid = Regex("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$")

    @Test
    fun `item ids are canonical UUIDs`() {
        val id = boards.newItemId().value
        assertTrue(canonicalUuid.matches(id), "\"$id\" is not a canonical UUID")
    }

    @Test
    fun `100 000 item ids are all distinct`() {
        val ids = List(100_000) { boards.newItemId() }
        assertEquals(ids.size, ids.toSet().size)
    }
}
