package org.abdat.syncboard.game.application

import org.abdat.syncboard.game.domain.GameFeedLine
import org.abdat.syncboard.game.domain.GameLimits
import org.abdat.syncboard.game.domain.GameView
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.session.domain.FeedEntry
import org.abdat.syncboard.session.domain.GameMessage
import org.abdat.syncboard.session.domain.PublicGameState

/**
 * Pure reducer folding network messages and local state into [GameView] (design D6).
 */
class GameViewReducer(private val localPeerId: PeerId) {

    fun reduceState(
        current: GameView,
        state: PublicGameState,
        now: Long,
    ): GameView {
        val isDrawer = state.drawer == localPeerId
        val deadline = state.remaining?.let { now + it }
        val secret = if (isDrawer && current.secret?.round == state.round) {
            current.secret
        } else {
            null
        }
        val publicLines = state.feed.map {
            GameFeedLine(kind = it.kind, peer = it.peer, text = it.text, isClose = false)
        }
        val closeLines = current.feed.filter { it.isClose }
        val mergedFeed = (publicLines + closeLines).takeLast(GameLimits.MAX_FEED_ENTRIES)

        return current.copy(
            phase = state.phase,
            settings = state.settings,
            round = state.round,
            deadlineEpochMillis = deadline,
            drawer = state.drawer,
            isDrawer = isDrawer,
            hint = state.hint,
            secret = secret,
            scores = state.scores,
            feed = mergedFeed,
            reveal = state.reveal,
        )
    }

    fun reduceFeed(current: GameView, entry: FeedEntry): GameView {
        val newLine = GameFeedLine(kind = entry.kind, peer = entry.peer, text = entry.text, isClose = false)
        return current.copy(
            feed = (current.feed + newLine).takeLast(GameLimits.MAX_FEED_ENTRIES),
        )
    }

    fun reduceSecret(current: GameView, secret: GameMessage.Secret): GameView {
        val currentRound = current.round
        return if (currentRound != null && secret.round < currentRound) {
            current.copy(secret = null)
        } else if (currentRound != null && secret.round == currentRound) {
            if (current.isDrawer) current.copy(secret = secret) else current.copy(secret = null)
        } else if (currentRound == null && secret.round <= 0) {
            current.copy(secret = null)
        } else {
            current.copy(secret = secret)
        }
    }

    fun reduceClose(current: GameView, close: GameMessage.Close): GameView {
        val newLine = GameFeedLine(kind = null, text = close.text, isClose = true)
        return current.copy(
            feed = (current.feed + newLine).takeLast(GameLimits.MAX_FEED_ENTRIES),
        )
    }

    fun reduceConnection(current: GameView, isReconnecting: Boolean): GameView {
        return current.copy(isStale = isReconnecting)
    }

    fun reduceMessage(current: GameView, message: GameMessage, now: Long): GameView = when (message) {
        is GameMessage.State -> reduceState(current, message.state, now)
        is GameMessage.Feed -> reduceFeed(current, message.entry)
        is GameMessage.Secret -> reduceSecret(current, message)
        is GameMessage.Close -> reduceClose(current, message)
        is GameMessage.Guess, is GameMessage.ChooseWord, is GameMessage.ClearRequest -> current
    }
}
