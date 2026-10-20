package org.abdat.syncboard.game.domain

import org.abdat.syncboard.session.domain.ObjectPicture

/**
 * An item in a deck of objects to be drawn and guessed (design D2, D11).
 *
 * @param name the primary display name in this deck's language
 * @param aliases optional synonyms in this deck's language (up to 5)
 * @param picture optional emoji or image asset
 */
data class GameObject(
    val name: String,
    val aliases: List<String> = emptyList(),
    val picture: ObjectPicture? = null,
) {
    val key: String get() = GuessKey.of(name)
    val aliasKeys: List<String> get() = aliases.map(GuessKey::of)
    val allKeys: Set<String> get() = (listOf(key) + aliasKeys).filter { it.isNotEmpty() }.toSet()
}
