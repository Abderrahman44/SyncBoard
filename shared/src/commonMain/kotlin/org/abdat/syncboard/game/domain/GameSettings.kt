package org.abdat.syncboard.game.domain

import org.abdat.syncboard.kernel.TextRules
import org.abdat.syncboard.session.domain.GameSettingsWire

sealed class GameSettingsError(message: String) : Exception(message) {
    class InvalidRounds(val rounds: Int) : GameSettingsError("Rounds must be 1-20, had $rounds")
    class InvalidSeconds(val seconds: Int) : GameSettingsError("Seconds must be 30, 60, 90, or 120, had $seconds")
    class InvalidDeck(val deck: String) : GameSettingsError("Deck ID cannot be blank: $deck")
}

/**
 * Validated lobby settings for a game (design D2, SRS §3.11).
 */
data class GameSettings(
    val rounds: Int = GameLimits.DEFAULT_ROUNDS,
    val seconds: Int = GameLimits.DEFAULT_SECONDS,
    val deck: String = DEFAULT_DECK_ID,
    val hostPlays: Boolean = true,
    val customWords: Boolean = false,
) {
    fun toWire(): GameSettingsWire = GameSettingsWire(
        rounds = rounds,
        seconds = seconds,
        deck = deck,
        hostPlays = hostPlays,
        customWords = customWords,
    )

    companion object {
        const val DEFAULT_DECK_ID: String = "builtin-en"

        fun validate(
            rounds: Int,
            seconds: Int,
            deck: String,
            hostPlays: Boolean,
            customWords: Boolean = false,
            limits: GameLimits = GameLimits(),
        ): Result<GameSettings> {
            if (rounds !in limits.minRounds..limits.maxRounds) {
                return Result.failure(GameSettingsError.InvalidRounds(rounds))
            }
            if (seconds !in limits.allowedSeconds) {
                return Result.failure(GameSettingsError.InvalidSeconds(seconds))
            }
            val validDeck = TextRules.singleLine(deck, limits.maxNameLength).getOrElse {
                return Result.failure(GameSettingsError.InvalidDeck(deck))
            }
            return Result.success(GameSettings(rounds, seconds, validDeck, hostPlays, customWords))
        }

        fun fromWire(wire: GameSettingsWire, limits: GameLimits = GameLimits()): Result<GameSettings> =
            validate(wire.rounds, wire.seconds, wire.deck, wire.hostPlays, wire.customWords, limits)
    }
}
