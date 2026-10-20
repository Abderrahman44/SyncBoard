package org.abdat.syncboard.storage

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DatabaseMigrationTest {

    @Test
    fun `schema version is 4`() {
        assertEquals(4L, SyncBoardDatabase.Schema.version)
    }

    @Test
    fun `migration from version 3 to version 4 creates game tables`() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        // Set version to 3 and run migration 3 -> 4
        SyncBoardDatabase.Schema.migrate(driver, 3, 4)

        val db = SyncBoardDatabase(driver)
        db.gameDeckQueries.insertDeck("test-deck", "Test Deck", 123456L)
        val deck = db.gameDeckQueries.selectDeckById("test-deck").executeAsOneOrNull()
        assertTrue(deck != null)
        assertEquals("test-deck", deck.id)
        assertEquals("Test Deck", deck.name)
        assertEquals(123456L, deck.createdAt)
    }
}
