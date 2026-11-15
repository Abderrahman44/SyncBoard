package org.abdat.syncboard.game.presentation

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import org.abdat.syncboard.board.domain.CanvasItem
import org.abdat.syncboard.board.domain.StrokeWidth
import org.abdat.syncboard.board.presentation.LiveStrokeUi
import org.abdat.syncboard.game.domain.GameLimits
import org.abdat.syncboard.game.domain.GameSettings
import org.abdat.syncboard.game.domain.RankedScore
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.HostAddress
import org.abdat.syncboard.kernel.InkColor
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.kernel.Point
import org.abdat.syncboard.kernel.SessionId
import org.abdat.syncboard.session.domain.GameMessage
import org.abdat.syncboard.session.domain.GamePhase
import org.abdat.syncboard.session.domain.ObjectPicture
import org.abdat.syncboard.session.domain.RevealInfo
import org.abdat.syncboard.session.domain.SessionRole

enum class GameTool { Pen, Eraser }

data class ScoreLineUi(
    val peerId: PeerId,
    val name: String,
    val points: Int,
    val isDrawer: Boolean = false,
    val isLocal: Boolean = false,
    val isOffline: Boolean = false,
    val canRemove: Boolean = false,
)

data class FeedLineUi(
    val text: String,
    val isClose: Boolean = false,
    val isSystem: Boolean = false,
)

data class DeckOptionUi(
    val id: String,
    val name: String,
    val objectCount: Int,
    val isBuiltIn: Boolean,
    val language: String? = null,
)

data class GameUiState(
    val sessionId: SessionId,
    val boardId: BoardId,
    val sessionName: String = "",
    val phase: GamePhase = GamePhase.Lobby,
    val role: SessionRole = SessionRole.Student,
    val isHost: Boolean = false,
    val isDrawer: Boolean = false,
    val isReconnecting: Boolean = false,
    val isChoosing: Boolean = false,
    val canChooseWord: Boolean = false,
    val drawerName: String = "",
    val customWordInput: String = "",

    // Top Bar
    val currentRound: Int = 1,
    val totalRounds: Int = GameLimits.DEFAULT_ROUNDS,
    val remainingMillis: Long? = null,
    val hint: String? = null,
    val secret: GameMessage.Secret? = null,

    // Board & Tools
    val items: ImmutableList<CanvasItem> = persistentListOf(),
    val liveStrokes: ImmutableList<LiveStrokeUi> = persistentListOf(),
    val activeTool: GameTool = GameTool.Pen,
    val penInk: InkColor = InkColor.Black,
    val penWidth: StrokeWidth = StrokeWidth.Thin,
    val canUndo: Boolean = false,
    val canClear: Boolean = false,
    val isObjectCardCollapsed: Boolean = false,
    val isScoreStripExpanded: Boolean = false,

    // Guessing
    val guessText: String = "",
    val isGuessFieldEnabled: Boolean = false,

    // Scoreboard & Feed
    val scores: ImmutableList<ScoreLineUi> = persistentListOf(),
    val feed: ImmutableList<FeedLineUi> = persistentListOf(),
    val reveal: RevealInfo? = null,
    val podiumScores: ImmutableList<RankedScore> = persistentListOf(),

    // Lobby
    val settingsRounds: Int = GameLimits.DEFAULT_ROUNDS,
    val settingsSeconds: Int = GameLimits.DEFAULT_SECONDS,
    val settingsDeckId: String = GameSettings.DEFAULT_DECK_ID,
    val settingsHostPlays: Boolean = true,
    val settingsCustomWords: Boolean = false,
    val availableDecks: ImmutableList<DeckOptionUi> = persistentListOf(),
    val canStart: Boolean = false,
    val startDisabledReason: String? = null,
    val sessionAddress: HostAddress? = null,
    val otherAddresses: ImmutableList<HostAddress> = persistentListOf(),
    val joinLink: String? = null,

    // Dialogs / Overlays
    val isLeaveConfirmationOpen: Boolean = false,
    val isEndGameConfirmationOpen: Boolean = false,
    val removeConfirmation: ScoreLineUi? = null,

    // Full-screen Student States
    val isEnded: Boolean = false,
    val isRemoved: Boolean = false,
)

sealed interface GameAction {
    // Drawer Tools
    data class SelectTool(val tool: GameTool) : GameAction
    data class SetInk(val ink: InkColor) : GameAction
    data class SetStrokeWidth(val width: StrokeWidth) : GameAction
    data object Undo : GameAction
    data object RequestClear : GameAction
    data class StrokeDrawn(val points: List<Point>) : GameAction
    data class StrokeProgress(val isStart: Boolean, val newPoints: List<Point>) : GameAction
    data class Erase(val path: List<Point>, val radius: Float) : GameAction

    // UI Toggles
    data object ToggleObjectCardCollapse : GameAction
    data object ToggleScoreStrip : GameAction

    // Guessing
    data class GuessTextChanged(val text: String) : GameAction
    data object SendGuess : GameAction

    // Host Lobby Controls
    data class SetRounds(val rounds: Int) : GameAction
    data class SetSeconds(val seconds: Int) : GameAction
    data class SetDeck(val deckId: String) : GameAction
    data class SetHostPlays(val hostPlays: Boolean) : GameAction
    data class SetCustomWords(val customWords: Boolean) : GameAction
    data object StartGame : GameAction

    // Word Selection
    data class CustomWordInputChanged(val text: String) : GameAction
    data object SubmitCustomWord : GameAction

    // Host Game Controls
    data object SkipRound : GameAction
    data object PlayAgain : GameAction
    data class RequestRemovePlayer(val peerId: PeerId) : GameAction
    data object ConfirmRemovePlayer : GameAction
    data object DismissRemoveConfirmation : GameAction

    // Navigation / Confirmations
    data object Back : GameAction
    data object ConfirmLeave : GameAction
    data object DismissLeaveConfirmation : GameAction
    data object ConfirmEndGame : GameAction
    data object DismissEndGameConfirmation : GameAction
    data object BackToHome : GameAction
}
