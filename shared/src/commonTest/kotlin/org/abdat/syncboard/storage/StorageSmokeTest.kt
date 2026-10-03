package org.abdat.syncboard.storage

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Spike S4: the generated schema builds and runs on every target that runs commonTest. */
class StorageSmokeTest {

    private val db = createDatabase(inMemoryDriver())

    @Test
    fun `a board row is written and read back`() {
        db.boardQueries.insertIfAbsent("b1", "Algebra", 1, 10, 20)
        val row = db.boardQueries.byId("b1").executeAsOne()
        assertEquals("Algebra", row.title)
        assertEquals(20, row.editedAt)
    }

    @Test
    fun `deleting a board deletes its items`() {
        db.boardQueries.insertIfAbsent("b1", "Algebra", 1, 0, 0)
        db.itemQueries.upsert("b1", "i1", 0, "stroke", "{}")
        db.boardQueries.delete("b1")
        assertEquals(0, db.itemQueries.forBoard("b1").executeAsList().size)
    }

    @Test
    fun `insertIfAbsent never overwrites`() {
        db.settingQueries.insertIfAbsent("k", "first")
        db.settingQueries.insertIfAbsent("k", "second")
        assertEquals("first", db.settingQueries.get("k").executeAsOne())
        assertNull(db.settingQueries.get("missing").executeAsOneOrNull())
    }
}
