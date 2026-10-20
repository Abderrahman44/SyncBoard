package org.abdat.syncboard.game.domain

import org.abdat.syncboard.kernel.TextRules
import org.abdat.syncboard.session.domain.ObjectPicture

sealed class DeckError(message: String) : Exception(message) {
    class InvalidName(val reason: String) : DeckError(reason)
    class InvalidObjectCount(val count: Int) : DeckError("Deck must have 1-200 objects, had $count")
    class InvalidObjectName(val name: String) : DeckError("Invalid object name: $name")
    class TooManyAliases(val count: Int) : DeckError("Object has too many aliases: $count")
    class InvalidAlias(val alias: String) : DeckError("Invalid alias: $alias")
    class InvalidEmoji(val emoji: String) : DeckError("Invalid emoji picture: $emoji")
    class DuplicateKey(val key: String) : DeckError("Duplicate guess key in deck: $key")
    class BuiltInImmutable(val id: String) : DeckError("Built-in deck cannot be modified: $id")
    class DeckNotFound(val id: String) : DeckError("Deck not found: $id")
    class DeckInUse(val id: String) : DeckError("Deck is currently in use: $id")
    class InvalidImage(val reason: String) : DeckError(reason)
}

/**
 * Validation rules for decks and game objects (design D11, game-decks spec).
 */
object DeckRules {

    fun validate(deck: Deck, limits: GameLimits = GameLimits()): Result<Unit> {
        TextRules.singleLine(deck.name, limits.maxNameLength).getOrElse {
            return Result.failure(DeckError.InvalidName(it.message ?: "Invalid deck name"))
        }

        if (deck.objects.size !in limits.minObjectsPerDeck..limits.maxObjectsPerDeck) {
            return Result.failure(DeckError.InvalidObjectCount(deck.objects.size))
        }

        val seenKeys = mutableMapOf<String, Int>()

        for ((index, obj) in deck.objects.withIndex()) {
            TextRules.singleLine(obj.name, limits.maxNameLength).getOrElse {
                return Result.failure(DeckError.InvalidObjectName(obj.name))
            }

            if (obj.aliases.size > limits.maxAliases) {
                return Result.failure(DeckError.TooManyAliases(obj.aliases.size))
            }

            for (alias in obj.aliases) {
                TextRules.singleLine(alias, limits.maxNameLength).getOrElse {
                    return Result.failure(DeckError.InvalidAlias(alias))
                }
            }

            when (val pic = obj.picture) {
                is ObjectPicture.Emoji -> {
                    val emoji = pic.text
                    if (emoji.isEmpty() || emoji.length > limits.maxEmojiLength || emoji.any { it.isLetter() || it.isDigit() || it.isISOControl() }) {
                        return Result.failure(DeckError.InvalidEmoji(emoji))
                    }
                }
                is ObjectPicture.Asset -> Unit
                null -> Unit
            }

            val objectKeys = obj.allKeys
            for (key in objectKeys) {
                val previousOwner = seenKeys[key]
                if (previousOwner != null && previousOwner != index) {
                    return Result.failure(DeckError.DuplicateKey(key))
                }
                seenKeys[key] = index
            }
        }

        return Result.success(Unit)
    }
}
