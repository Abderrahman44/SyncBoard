package org.abdat.syncboard.game.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.abdat.syncboard.board.data.SqlDelightAssetStore
import org.abdat.syncboard.game.domain.GameObject
import org.abdat.syncboard.game.domain.GameSettings
import org.abdat.syncboard.storage.SyncBoardDatabase
import org.abdat.syncboard.storage.inMemoryDriver

class SqlDelightGameSettingsTest {

    @Test
    fun `settings remembered across instances`() = runTest {
        val driver = inMemoryDriver()
        val db1 = SyncBoardDatabase(driver)
        val settingsStore1 = SqlDelightGameSettings(db1, scope = backgroundScope)

        settingsStore1.setRounds(12)
        settingsStore1.setSeconds(90)
        settingsStore1.setDeck("builtin-fr")
        settingsStore1.setHostPlays(false)

        val updated = settingsStore1.settings.first { it.rounds == 12 && it.deck == "builtin-fr" && !it.hostPlays }
        assertEquals(12, updated.rounds)
        assertEquals(90, updated.seconds)
        assertEquals("builtin-fr", updated.deck)
        assertFalse(updated.hostPlays)

        // New store over the same database
        val db2 = SyncBoardDatabase(driver)
        val settingsStore2 = SqlDelightGameSettings(db2, scope = backgroundScope)
        val remembered = settingsStore2.settings.first { it.rounds == 12 && it.deck == "builtin-fr" && !it.hostPlays }
        assertEquals(12, remembered.rounds)
        assertEquals(90, remembered.seconds)
        assertEquals("builtin-fr", remembered.deck)
        assertFalse(remembered.hostPlays)
    }

    @Test
    fun `missing deck falls back to builtin en`() = runTest {
        val driver = inMemoryDriver()
        val db = SyncBoardDatabase(driver)
        val assetStore = SqlDelightAssetStore(db, now = { 0L })
        val decks = SqlDelightGameDecks(db, assetStore)
        val settingsStore = SqlDelightGameSettings(db, decks = decks, scope = backgroundScope)

        // Set to a custom deck that doesn't exist
        settingsStore.setDeck("nonexistent-deck")
        val current = settingsStore.settings.first { it.deck == GameSettings.DEFAULT_DECK_ID }
        assertEquals("builtin-en", current.deck)

        // Create a custom deck and select it
        val custom = decks.create(
            name = "Space",
            objects = listOf(GameObject("rocket")),
        ).getOrThrow()
        settingsStore.setDeck(custom.id)
        val customSelected = settingsStore.settings.first { it.deck == custom.id }
        assertEquals(custom.id, customSelected.deck)

        // Delete the custom deck; settings should fall back to builtin-en
        decks.delete(custom.id).getOrThrow()
        val afterDelete = settingsStore.settings.first { it.deck == GameSettings.DEFAULT_DECK_ID }
        assertEquals("builtin-en", afterDelete.deck)
    }

    @Test
    fun `invalid rounds and seconds ignored`() = runTest {
        val driver = inMemoryDriver()
        val db = SyncBoardDatabase(driver)
        val settingsStore = SqlDelightGameSettings(db, scope = backgroundScope)

        val initial = settingsStore.settings.value
        assertEquals(8, initial.rounds)
        assertEquals(60, initial.seconds)
        assertTrue(initial.hostPlays)

        settingsStore.setRounds(0) // invalid
        settingsStore.setRounds(25) // invalid
        settingsStore.setSeconds(45) // invalid

        val stillDefault = settingsStore.settings.value
        assertEquals(8, stillDefault.rounds)
        assertEquals(60, stillDefault.seconds)
    }
}
