package org.abdat.syncboard.game.application

import kotlinx.coroutines.flow.Flow
import org.abdat.syncboard.game.domain.Deck
import org.abdat.syncboard.game.domain.DeckSummary
import org.abdat.syncboard.game.domain.GameObject

/**
 * Port for accessing, observing and managing game decks (design D11, game-decks spec).
 */
interface GameDecks {

    /**
     * Lists built-in decks first, then custom decks alphabetically by name, each with its object count.
     */
    fun observeDecks(): Flow<List<DeckSummary>>

    /**
     * Returns the objects in the deck with [id] in order, or null if the deck does not exist.
     */
    suspend fun objects(id: String): List<GameObject>?

    /**
     * Returns the full deck with [id], or null if the deck does not exist.
     */
    suspend fun getDeck(id: String): Deck?

    /**
     * Creates a new custom deck with the given [name] and [objects].
     * Refuses invalid names, object counts outside 1..200, invalid objects or duplicate keys.
     * All or nothing.
     */
    suspend fun create(name: String, objects: List<GameObject>): Result<Deck>

    /**
     * Appends [newObjects] to the custom deck [deckId].
     * Refuses built-in decks, decks where the total object count would exceed 200,
     * duplicate keys, or invalid objects. All or nothing.
     */
    suspend fun addObjects(deckId: String, newObjects: List<GameObject>): Result<Deck>

    /**
     * Removes objects matching any key in [keys] from the custom deck [deckId].
     * Refuses built-in decks, or operations that would leave fewer than 1 object.
     * All or nothing.
     */
    suspend fun removeObjects(deckId: String, keys: Set<String>): Result<Deck>

    /**
     * Deletes the custom deck [deckId] and its objects.
     * Refuses built-in decks or decks currently in use (selected in lobby or in a running game).
     */
    suspend fun delete(deckId: String): Result<Unit>

    /**
     * Resizes and encodes [bytes] to at most 512 px on its longer side and stores it in the asset store.
     * Returns the resulting asset hash string.
     */
    suspend fun importImage(bytes: ByteArray): Result<String>
}
