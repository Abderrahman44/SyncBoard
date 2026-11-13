package org.abdat.syncboard.game.data

import org.abdat.syncboard.game.domain.DeckRules
import org.abdat.syncboard.session.domain.ObjectPicture
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class BuiltInDecksTest {

    @Test
    fun `every built in deck passes deck rules`() {
        assertEquals(3, BuiltInDecks.all.size)
        for (deck in BuiltInDecks.all) {
            assertTrue(deck.isBuiltIn)
            DeckRules.validate(deck).getOrThrow()
        }
    }

    @Test
    fun `three decks have the same count and emoji`() {
        val rows = BuiltInDecks.rows
        assertEquals(50, rows.size)

        val keys = rows.map { it.key }.toSet()
        assertEquals(50, keys.size)

        val en = BuiltInDecks.englishDeck
        val fr = BuiltInDecks.frenchDeck
        val ar = BuiltInDecks.arabicDeck

        assertEquals(50, en.objects.size)
        assertEquals(50, fr.objects.size)
        assertEquals(50, ar.objects.size)

        for (i in 0 until 50) {
            val enPic = en.objects[i].picture as ObjectPicture.Emoji
            val frPic = fr.objects[i].picture as ObjectPicture.Emoji
            val arPic = ar.objects[i].picture as ObjectPicture.Emoji

            assertEquals(rows[i].emoji, enPic.text)
            assertEquals(rows[i].emoji, frPic.text)
            assertEquals(rows[i].emoji, arPic.text)
        }
    }

    @Test
    fun `same object three languages`() {
        val appleRow = BuiltInDecks.rows.first { it.key == "apple" }
        assertEquals("🍎", appleRow.emoji)
        assertEquals("apple", appleRow.enName)
        assertEquals("pomme", appleRow.frName)
        assertEquals("تفاحة", appleRow.arName)

        val enApple = BuiltInDecks.englishDeck.objects.first { it.name == "apple" }
        val frApple = BuiltInDecks.frenchDeck.objects.first { it.name == "pomme" }
        val arApple = BuiltInDecks.arabicDeck.objects.first { it.name == "تفاحة" }

        assertEquals(ObjectPicture.Emoji("🍎"), enApple.picture)
        assertEquals(ObjectPicture.Emoji("🍎"), frApple.picture)
        assertEquals(ObjectPicture.Emoji("🍎"), arApple.picture)
    }

    @Test
    fun `english deck is default`() {
        assertEquals("builtin-en", BuiltInDecks.DEFAULT_ID)
        assertEquals("builtin-en", BuiltInDecks.ID_EN)
        assertEquals("builtin-fr", BuiltInDecks.ID_FR)
        assertEquals("builtin-ar", BuiltInDecks.ID_AR)

        val defaultDeck = BuiltInDecks.get(BuiltInDecks.DEFAULT_ID)
        assertNotNull(defaultDeck)
        assertEquals(BuiltInDecks.englishDeck, defaultDeck)
        assertTrue(BuiltInDecks.has("builtin-fr"))
        assertTrue(BuiltInDecks.has("builtin-ar"))
    }

    @Test
    fun `three decks declare their languages`() {
        assertEquals("English", BuiltInDecks.LANG_EN)
        assertEquals("Français", BuiltInDecks.LANG_FR)
        assertEquals("العربية", BuiltInDecks.LANG_AR)

        assertEquals(BuiltInDecks.LANG_EN, BuiltInDecks.englishDeck.language)
        assertEquals(BuiltInDecks.LANG_FR, BuiltInDecks.frenchDeck.language)
        assertEquals(BuiltInDecks.LANG_AR, BuiltInDecks.arabicDeck.language)

        assertEquals(BuiltInDecks.LANG_EN, BuiltInDecks.englishDeck.summary().language)
        assertEquals(BuiltInDecks.LANG_FR, BuiltInDecks.frenchDeck.summary().language)
        assertEquals(BuiltInDecks.LANG_AR, BuiltInDecks.arabicDeck.summary().language)
    }
}
