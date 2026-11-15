package org.abdat.syncboard.game.domain

/**
 * A themed deck of 1 to 200 objects (design D11).
 */
data class Deck(
    val id: String,
    val name: String,
    val objects: List<GameObject>,
    val isBuiltIn: Boolean = false,
    val language: String? = null,
) {
    val objectCount: Int get() = objects.size

    fun summary(): DeckSummary = DeckSummary(id, name, objects.size, isBuiltIn, language)
}

/**
 * Header summary of a deck with object count (design D11).
 */
data class DeckSummary(
    val id: String,
    val name: String,
    val objectCount: Int,
    val isBuiltIn: Boolean = false,
    val language: String? = null,
)
