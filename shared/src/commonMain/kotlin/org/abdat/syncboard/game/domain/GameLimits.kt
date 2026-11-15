package org.abdat.syncboard.game.domain

/**
 * All fixed numerical limits for the Draw & Guess classroom game (design D2, SRS §3.11).
 */
data class GameLimits(
    val minRounds: Int = MIN_ROUNDS,
    val maxRounds: Int = MAX_ROUNDS,
    val defaultRounds: Int = DEFAULT_ROUNDS,
    val allowedSeconds: Set<Int> = ALLOWED_SECONDS,
    val defaultSeconds: Int = DEFAULT_SECONDS,
    val revealSeconds: Int = REVEAL_SECONDS,
    val drawerGraceSeconds: Int = DRAWER_GRACE_SECONDS,
    val selectionDurationSeconds: Int = SELECTION_DURATION_SECONDS,
    val maxGuessLength: Int = MAX_GUESS_LENGTH,
    val guessIntervalMillis: Long = GUESS_INTERVAL_MILLIS,
    val maxFeedEntries: Int = MAX_FEED_ENTRIES,
    val minPlayers: Int = MIN_PLAYERS,
    val frameSize: Float = FRAME_SIZE,
    val minObjectsPerDeck: Int = MIN_OBJECTS_PER_DECK,
    val maxObjectsPerDeck: Int = MAX_OBJECTS_PER_DECK,
    val maxNameLength: Int = MAX_NAME_LENGTH,
    val maxAliases: Int = MAX_ALIASES,
    val maxEmojiLength: Int = MAX_EMOJI_LENGTH,
    val pictureMaxDimension: Int = PICTURE_MAX_DIMENSION,
    val maxEntriesPerToolCall: Int = MAX_ENTRIES_PER_TOOL_CALL,
) {
    val maxScore: Int get() = maxRounds * 100 // 2000
    val revealMillis: Long get() = revealSeconds * 1000L
    val drawerGraceMillis: Long get() = drawerGraceSeconds * 1000L
    val selectionDurationMillis: Long get() = selectionDurationSeconds * 1000L

    companion object {
        const val MIN_ROUNDS = 1
        const val MAX_ROUNDS = 20
        const val DEFAULT_ROUNDS = 8
        val ALLOWED_SECONDS = setOf(30, 60, 90, 120)
        const val DEFAULT_SECONDS = 60
        const val REVEAL_SECONDS = 5
        const val DRAWER_GRACE_SECONDS = 10
        const val SELECTION_DURATION_SECONDS = 15
        const val SELECTION_DURATION_MILLIS = 15_000L
        const val MIN_CUSTOM_WORD_LENGTH = 2
        const val MAX_CUSTOM_WORD_LENGTH = 30
        const val MAX_GUESS_LENGTH = 40
        const val GUESS_INTERVAL_MILLIS = 1_000L
        const val MAX_FEED_ENTRIES = 20
        const val MIN_PLAYERS = 2
        const val FRAME_SIZE = 1000f
        const val MIN_OBJECTS_PER_DECK = 1
        const val MAX_OBJECTS_PER_DECK = 200
        const val MAX_NAME_LENGTH = 40
        const val MAX_ALIASES = 5
        const val MAX_EMOJI_LENGTH = 16
        const val PICTURE_MAX_DIMENSION = 512
        const val MAX_ENTRIES_PER_TOOL_CALL = 50
        const val MAX_SCORE = MAX_ROUNDS * 100 // 2000
    }
}
