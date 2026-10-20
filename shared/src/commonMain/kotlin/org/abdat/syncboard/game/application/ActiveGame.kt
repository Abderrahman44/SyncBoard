package org.abdat.syncboard.game.application

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Holder for active game status and the deck in use (design D11, D12).
 * GameHost registers here on start and clears when its scope ends.
 */
class ActiveGame {

    data class PlayerScore(
        val peerId: String,
        val name: String,
        val score: Int,
    )

    data class Status(
        val deckId: String,
        val deckName: String? = null,
        val phase: String,
        val round: Int,
        val totalRounds: Int,
        val seconds: Int = 0,
        val drawer: String?,
        val drawerName: String?,
        val hint: String?,
        val scores: List<PlayerScore> = emptyList(),
    )

    private val _status = MutableStateFlow<Status?>(null)
    val status: StateFlow<Status?> = _status.asStateFlow()

    private val _lobbyDeckId = MutableStateFlow<String?>(null)
    val lobbyDeckId: StateFlow<String?> = _lobbyDeckId.asStateFlow()

    val deckInUse: String?
        get() = _status.value?.deckId ?: _lobbyDeckId.value

    fun isDeckInUse(deckId: String): Boolean =
        _status.value?.deckId == deckId || _lobbyDeckId.value == deckId

    fun setLobbyDeck(deckId: String?) {
        _lobbyDeckId.value = deckId
    }

    fun setGame(status: Status) {
        _status.value = status
    }

    fun updateGame(block: (Status?) -> Status?) {
        _status.update(block)
    }

    private val _host = MutableStateFlow<GameHost?>(null)
    val host: StateFlow<GameHost?> = _host.asStateFlow()

    fun registerHost(gameHost: GameHost) {
        _host.value = gameHost
    }

    fun clearGame() {
        _status.value = null
        _host.value = null
    }
}
