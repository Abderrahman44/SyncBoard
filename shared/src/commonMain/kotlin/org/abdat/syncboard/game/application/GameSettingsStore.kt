package org.abdat.syncboard.game.application

import kotlinx.coroutines.flow.StateFlow
import org.abdat.syncboard.game.domain.GameSettings

/**
 * Port for accessing and updating persisted Draw & Guess lobby settings (design D11).
 */
interface GameSettingsStore {

    /**
     * Currently remembered game settings. Invalid or missing values fall back to defaults.
     */
    val settings: StateFlow<GameSettings>

    suspend fun get(): GameSettings = settings.value

    suspend fun update(settings: GameSettings)

    suspend fun setRounds(rounds: Int)

    suspend fun setSeconds(seconds: Int)

    suspend fun setDeck(deckId: String)

    suspend fun setHostPlays(hostPlays: Boolean)
}
