package org.abdat.syncboard.game.domain

import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.session.domain.FeedEntryKind
import org.abdat.syncboard.session.domain.GameMessage
import org.abdat.syncboard.session.domain.GamePhase
import org.abdat.syncboard.session.domain.GameSettingsWire
import org.abdat.syncboard.session.domain.RevealInfo
import org.abdat.syncboard.session.domain.ScoreLine

/**
 * A line in the game chat / feed: public announcements, wrong guesses or private close hints.
 */
data class GameFeedLine(
    val kind: FeedEntryKind? = null,
    val peer: PeerId? = null,
    val text: String? = null,
    val isClose: Boolean = false,
)

/**
 * The unified UI view of the game state on both host and student devices (design D6).
 */
data class GameView(
    val phase: GamePhase = GamePhase.Lobby,
    val settings: GameSettingsWire = GameSettingsWire(
        rounds = GameLimits.DEFAULT_ROUNDS,
        seconds = GameLimits.DEFAULT_SECONDS,
        deck = GameSettings.DEFAULT_DECK_ID,
        hostPlays = true,
    ),
    val round: Int? = null,
    val deadlineEpochMillis: Long? = null,
    val drawer: PeerId? = null,
    val isDrawer: Boolean = false,
    val hint: String? = null,
    val secret: GameMessage.Secret? = null,
    val scores: List<ScoreLine> = emptyList(),
    val feed: List<GameFeedLine> = emptyList(),
    val reveal: RevealInfo? = null,
    val isStale: Boolean = false,
)
