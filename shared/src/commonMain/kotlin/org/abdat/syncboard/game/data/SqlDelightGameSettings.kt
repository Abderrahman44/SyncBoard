package org.abdat.syncboard.game.data

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToOneOrNull
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import org.abdat.syncboard.game.application.GameDecks
import org.abdat.syncboard.game.application.GameSettingsStore
import org.abdat.syncboard.game.domain.GameLimits
import org.abdat.syncboard.game.domain.GameSettings
import org.abdat.syncboard.storage.SyncBoardDatabase

/**
 * Persisted lobby settings in the `setting` key-value table (design D11).
 */
class SqlDelightGameSettings(
    private val db: SyncBoardDatabase,
    private val decks: GameDecks? = null,
    scope: CoroutineScope,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : GameSettingsStore {

    private fun key(name: String): Flow<String?> =
        db.settingQueries.get(name).asFlow().mapToOneOrNull(io)

    private val availableDecks: Flow<Set<String>> = decks?.observeDecks()?.map { list ->
        list.map { it.id }.toSet()
    } ?: flowOf(BuiltInDecks.all.map { it.id }.toSet())

    override val settings: StateFlow<GameSettings> = combine(
        key(KEY_ROUNDS),
        key(KEY_SECONDS),
        key(KEY_DECK),
        key(KEY_HOST_PLAYS),
        availableDecks,
    ) { roundsRaw, secondsRaw, deckRaw, hostPlaysRaw, availableDeckIds ->
        val rounds = roundsRaw?.toIntOrNull()?.takeIf { it in GameLimits.MIN_ROUNDS..GameLimits.MAX_ROUNDS }
            ?: GameLimits.DEFAULT_ROUNDS
        val seconds = secondsRaw?.toIntOrNull()?.takeIf { it in GameLimits.ALLOWED_SECONDS }
            ?: GameLimits.DEFAULT_SECONDS
        val requestedDeck = deckRaw?.takeIf { it.isNotBlank() } ?: GameSettings.DEFAULT_DECK_ID
        val resolvedDeck = if (requestedDeck in availableDeckIds) {
            requestedDeck
        } else {
            GameSettings.DEFAULT_DECK_ID
        }
        val hostPlays = hostPlaysRaw?.let { it == "1" } ?: true

        GameSettings(
            rounds = rounds,
            seconds = seconds,
            deck = resolvedDeck,
            hostPlays = hostPlays,
        )
    }.stateIn(scope, SharingStarted.Eagerly, GameSettings())

    override suspend fun update(settings: GameSettings) {
        setRounds(settings.rounds)
        setSeconds(settings.seconds)
        setDeck(settings.deck)
        setHostPlays(settings.hostPlays)
    }

    override suspend fun setRounds(rounds: Int) {
        if (rounds in GameLimits.MIN_ROUNDS..GameLimits.MAX_ROUNDS) {
            put(KEY_ROUNDS, rounds.toString())
        }
    }

    override suspend fun setSeconds(seconds: Int) {
        if (seconds in GameLimits.ALLOWED_SECONDS) {
            put(KEY_SECONDS, seconds.toString())
        }
    }

    override suspend fun setDeck(deckId: String) {
        if (deckId.isNotBlank()) {
            put(KEY_DECK, deckId)
        }
    }

    override suspend fun setHostPlays(hostPlays: Boolean) {
        put(KEY_HOST_PLAYS, if (hostPlays) "1" else "0")
    }

    private suspend fun put(key: String, value: String) {
        withContext(io) { db.settingQueries.put(key, value) }
    }

    companion object {
        const val KEY_ROUNDS = "game.rounds"
        const val KEY_SECONDS = "game.seconds"
        const val KEY_DECK = "game.deck"
        const val KEY_HOST_PLAYS = "game.hostPlays"
    }
}
