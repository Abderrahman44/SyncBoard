package org.abdat.syncboard.game.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import org.abdat.syncboard.session.domain.ObjectPicture

class DeckRulesTest {

    private val limits = GameLimits()

    @Test
    fun `duplicate by key is refused`() {
        val deck = Deck(
            id = "d1",
            name = "Foods",
            objects = listOf(
                GameObject(name = "Ice cream"),
                GameObject(name = "ice-cream"),
            ),
        )
        val result = DeckRules.validate(deck, limits)
        assertTrue(result.isFailure)
        val error = assertIs<DeckError.DuplicateKey>(result.exceptionOrNull())
        assertEquals("icecream", error.key)
    }

    @Test
    fun `word as a picture is refused`() {
        val deck = Deck(
            id = "d2",
            name = "Animals",
            objects = listOf(
                GameObject(name = "Cat", picture = ObjectPicture.Emoji("cat")),
            ),
        )
        val result = DeckRules.validate(deck, limits)
        assertTrue(result.isFailure)
        assertIs<DeckError.InvalidEmoji>(result.exceptionOrNull())
    }

    @Test
    fun `the limits at their edges`() {
        // GameSettings limits
        assertTrue(GameSettings.validate(rounds = 1, seconds = 30, deck = "default", hostPlays = true).isSuccess)
        assertTrue(GameSettings.validate(rounds = 20, seconds = 120, deck = "default", hostPlays = true).isSuccess)
        assertTrue(GameSettings.validate(rounds = 0, seconds = 60, deck = "default", hostPlays = true).isFailure)
        assertTrue(GameSettings.validate(rounds = 21, seconds = 60, deck = "default", hostPlays = true).isFailure)
        assertTrue(GameSettings.validate(rounds = 5, seconds = 45, deck = "default", hostPlays = true).isFailure)
        assertTrue(GameSettings.validate(rounds = 5, seconds = 60, deck = "", hostPlays = true).isFailure)

        // Deck limits
        val minDeck = Deck(
            id = "min",
            name = "A",
            objects = listOf(GameObject(name = "Item")),
        )
        assertTrue(DeckRules.validate(minDeck, limits).isSuccess)

        val emptyDeck = Deck(
            id = "empty",
            name = "A",
            objects = emptyList(),
        )
        assertTrue(DeckRules.validate(emptyDeck, limits).isFailure)

        val tooManyObjects = Deck(
            id = "large",
            name = "Large",
            objects = List(201) { GameObject(name = "Item $it") },
        )
        assertTrue(DeckRules.validate(tooManyObjects, limits).isFailure)

        val maxDeck = Deck(
            id = "max",
            name = "a".repeat(40),
            objects = List(200) { GameObject(name = "Item $it") },
        )
        assertTrue(DeckRules.validate(maxDeck, limits).isSuccess)

        val overlongDeckName = Deck(
            id = "long-name",
            name = "a".repeat(41),
            objects = listOf(GameObject(name = "Item")),
        )
        assertTrue(DeckRules.validate(overlongDeckName, limits).isFailure)

        // Aliases limit
        val maxAliases = Deck(
            id = "aliases",
            name = "Aliases",
            objects = listOf(GameObject(name = "Car", aliases = listOf("auto", "motor", "ride", "wheels", "wagon"))),
        )
        assertTrue(DeckRules.validate(maxAliases, limits).isSuccess)

        val tooManyAliases = Deck(
            id = "too-many-aliases",
            name = "Too Many",
            objects = listOf(GameObject(name = "Car", aliases = listOf("auto", "motor", "ride", "wheels", "wagon", "vehicle"))),
        )
        assertTrue(DeckRules.validate(tooManyAliases, limits).isFailure)

        // Emoji length limit
        val maxEmoji = Deck(
            id = "emoji",
            name = "Emoji",
            objects = listOf(GameObject(name = "Star", picture = ObjectPicture.Emoji("⭐".repeat(8)))),
        )
        assertTrue(DeckRules.validate(maxEmoji, limits).isSuccess)

        val tooLongEmoji = Deck(
            id = "long-emoji",
            name = "Long Emoji",
            objects = listOf(GameObject(name = "Star", picture = ObjectPicture.Emoji("⭐".repeat(17)))),
        )
        assertTrue(DeckRules.validate(tooLongEmoji, limits).isFailure)
    }
}
