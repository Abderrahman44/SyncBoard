package org.abdat.syncboard.game.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlin.time.Clock
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.abdat.syncboard.app.navigation.Navigator
import org.abdat.syncboard.app.navigation.Route
import org.abdat.syncboard.board.application.AddItemUseCase
import org.abdat.syncboard.board.application.ApplyEditUseCase
import org.abdat.syncboard.board.application.AssetStore
import org.abdat.syncboard.board.application.EditContext
import org.abdat.syncboard.board.application.EraseItemsUseCase
import org.abdat.syncboard.board.application.ObserveBoardUseCase
import org.abdat.syncboard.board.domain.BoardContent
import org.abdat.syncboard.board.domain.BoardEdit
import org.abdat.syncboard.board.domain.CanvasItem
import org.abdat.syncboard.board.domain.EditHistory
import org.abdat.syncboard.board.domain.FreehandStroke
import org.abdat.syncboard.board.domain.PenKind
import org.abdat.syncboard.board.domain.StrokeWidth
import org.abdat.syncboard.board.presentation.BoardNotice
import org.abdat.syncboard.board.presentation.LiveStrokeUi
import org.abdat.syncboard.game.application.GameDecks
import org.abdat.syncboard.game.application.GameHostUseCases
import org.abdat.syncboard.game.application.ObserveGameUseCase
import org.abdat.syncboard.game.application.RequestClearUseCase
import org.abdat.syncboard.game.application.SendGuessUseCase
import org.abdat.syncboard.game.application.ChooseWordUseCase
import org.abdat.syncboard.game.domain.GameFeedLine
import org.abdat.syncboard.game.domain.GameLimits
import org.abdat.syncboard.game.domain.GameSettings
import org.abdat.syncboard.game.domain.GameView
import org.abdat.syncboard.game.domain.Scoring
import org.abdat.syncboard.kernel.InkColor
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.kernel.Point
import org.abdat.syncboard.session.application.LeaveSessionUseCase
import org.abdat.syncboard.session.application.ObserveBoardSessionUseCase
import org.abdat.syncboard.session.application.ObserveLiveStrokesUseCase
import org.abdat.syncboard.session.application.ObserveSessionNoticesUseCase
import org.abdat.syncboard.session.application.SendLiveEventUseCase
import org.abdat.syncboard.session.domain.BoardSession
import org.abdat.syncboard.session.domain.ConnectionStatus
import org.abdat.syncboard.session.domain.FeedEntryKind
import org.abdat.syncboard.session.domain.GameMessage
import org.abdat.syncboard.session.domain.GamePhase
import org.abdat.syncboard.session.domain.LiveEvent
import org.abdat.syncboard.session.domain.SessionRole

data class GameScreenUseCases(
    val observeGame: ObserveGameUseCase,
    val sendGuess: SendGuessUseCase,
    val chooseWord: ChooseWordUseCase,
    val requestClear: RequestClearUseCase,
    val gameHost: GameHostUseCases,
    val observeBoard: ObserveBoardUseCase,
    val observeBoardSession: ObserveBoardSessionUseCase,
    val observeLiveStrokes: ObserveLiveStrokesUseCase,
    val sendLiveEvent: SendLiveEventUseCase,
    val observeNotices: ObserveSessionNoticesUseCase,
    val addItem: AddItemUseCase,
    val eraseItems: EraseItemsUseCase,
    val applyEdit: ApplyEditUseCase,
    val leaveSession: LeaveSessionUseCase,
    val decks: GameDecks,
    val assets: AssetStore,
)

class GameViewModel(
    private val route: Route.Game,
    private val useCases: GameScreenUseCases,
    private val navigator: Navigator,
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) : ViewModel() {

    private data class LocalState(
        val activeTool: GameTool = GameTool.Pen,
        val penInk: InkColor = InkColor.Black,
        val penWidth: StrokeWidth = StrokeWidth.Thin,
        val guessText: String = "",
        val customWordInput: String = "",
        val isGuessRateLimited: Boolean = false,
        val isObjectCardCollapsed: Boolean = false,
        val isScoreStripExpanded: Boolean = false,
        val isLeaveConfirmationOpen: Boolean = false,
        val isEndGameConfirmationOpen: Boolean = false,
        val removeConfirmation: ScoreLineUi? = null,
        val isEnded: Boolean = false,
        val isRemoved: Boolean = false,
        val canUndo: Boolean = false,
    )

    private val local = MutableStateFlow(LocalState())
    private val history = EditHistory()
    private var liveStrokeKey = 0
    private var rateLimitJob: Job? = null

    private val gameView: StateFlow<GameView> = useCases.observeGame(route.sessionId)
        .stateIn(viewModelScope, SharingStarted.Eagerly, GameView())

    private val board: StateFlow<BoardContent?> = useCases.observeBoard(route.boardId)
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val session: StateFlow<BoardSession?> = useCases.observeBoardSession(route.sessionId)
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val liveStrokes: StateFlow<List<LiveStrokeUi>> = useCases.observeLiveStrokes(route.sessionId)
        .map { events ->
            events.map { event ->
                LiveStrokeUi(
                    key = "${event.from.value}-${event.strokeKey}",
                    points = event.points,
                    ink = event.ink,
                    width = event.width,
                )
            }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val availableDecks: StateFlow<List<DeckOptionUi>> = useCases.decks.observeDecks()
        .map { list ->
            list.map {
                DeckOptionUi(
                    id = it.id,
                    name = it.name,
                    objectCount = it.objectCount,
                    isBuiltIn = it.isBuiltIn,
                    language = it.language,
                )
            }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val boardAndLive = combine(board, liveStrokes) { b, live -> b to live }
    private val sessionAndDecks = combine(session, availableDecks) { s, d -> s to d }

    init {
        // Clear edit history on round transitions
        gameView.map { it.phase to it.round }
            .distinctUntilChanged()
            .onEach {
                history.clear()
                local.update { it.copy(canUndo = false) }
            }
            .launchIn(viewModelScope)

        // Observe notices (ignore permission notices, handle ended / removed)
        useCases.observeNotices(route.sessionId)
            .onEach { notice ->
                when (notice) {
                    BoardNotice.RemovedByHost -> local.update { it.copy(isRemoved = true) }
                    BoardNotice.SessionEnded -> local.update { it.copy(isEnded = true) }
                    else -> Unit
                }
            }
            .launchIn(viewModelScope)
    }

    val state: StateFlow<GameUiState> = combine(
        gameView,
        boardAndLive,
        sessionAndDecks,
        local,
    ) { gv, (b, live), (sess, decks), loc ->
        buildState(gv, b, sess, live, decks, loc)
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        GameUiState(sessionId = route.sessionId, boardId = route.boardId),
    )

    private fun buildState(
        gv: GameView,
        b: BoardContent?,
        sess: BoardSession?,
        live: List<LiveStrokeUi>,
        decks: List<DeckOptionUi>,
        loc: LocalState,
    ): GameUiState {
        val isHost = sess?.role == SessionRole.Host
        val isDrawer = gv.isDrawer
        val hostPlays = gv.settings.hostPlays
        val hostPeerId = sess?.peers?.firstOrNull { it.role == SessionRole.Host }?.id ?: sess?.localPeerId
        val activePlayerCount = gv.scores.count { it.online && (hostPlays || it.peer != hostPeerId) }
        val canStart = isHost && gv.phase == GamePhase.Lobby && activePlayerCount >= GameLimits.MIN_PLAYERS
        val startDisabledReason = if (isHost && gv.phase == GamePhase.Lobby && activePlayerCount < GameLimits.MIN_PLAYERS) {
            "Waiting for at least 2 players"
        } else null

        val isReconnecting = sess?.connection is ConnectionStatus.Reconnecting || gv.isStale
        val isGuessFieldEnabled = gv.phase == GamePhase.Round && !isDrawer && !loc.isGuessRateLimited && !isReconnecting

        val scoresUi = gv.scores.map { score ->
            ScoreLineUi(
                peerId = score.peer,
                name = score.name.value,
                points = score.points,
                isDrawer = score.peer == gv.drawer,
                isLocal = score.peer == sess?.localPeerId,
                isOffline = !score.online,
                canRemove = isHost && score.peer != sess.localPeerId,
            )
        }.toImmutableList()

        val feedUi = gv.feed.map { line -> formatFeedLine(line, sess) }.toImmutableList()

        val podiumScores = if (gv.phase == GamePhase.Podium) {
            Scoring.rank(gv.scores).toImmutableList()
        } else {
            persistentListOf()
        }

        val remainingMillis = gv.deadlineEpochMillis?.let { deadline ->
            (deadline - now()).coerceAtLeast(0L)
        }

        val formattedHint = gv.hint?.map { it }?.joinToString(" ")

        val isChoosing = gv.phase == GamePhase.Choosing
        val canChooseWord = isChoosing && isDrawer
        val drawerPlayer = gv.drawer?.let { id -> sess?.peers?.firstOrNull { it.id == id }?.name?.value }
            ?: gv.scores.firstOrNull { it.peer == gv.drawer }?.name?.value ?: "Drawer"

        return GameUiState(
            sessionId = route.sessionId,
            boardId = route.boardId,
            sessionName = sess?.session?.name?.value.orEmpty(),
            phase = gv.phase,
            role = sess?.role ?: SessionRole.Student,
            isHost = isHost,
            isDrawer = isDrawer,
            isReconnecting = isReconnecting,
            isChoosing = isChoosing,
            canChooseWord = canChooseWord,
            drawerName = drawerPlayer,
            customWordInput = loc.customWordInput,
            currentRound = gv.round ?: 1,
            totalRounds = gv.settings.rounds,
            remainingMillis = remainingMillis,
            hint = formattedHint,
            secret = gv.secret,
            items = b?.items.orEmpty().toImmutableList(),
            liveStrokes = live.toImmutableList(),
            activeTool = loc.activeTool,
            penInk = loc.penInk,
            penWidth = loc.penWidth,
            canUndo = loc.canUndo && isDrawer,
            canClear = isDrawer && gv.phase == GamePhase.Round,
            isObjectCardCollapsed = loc.isObjectCardCollapsed,
            isScoreStripExpanded = loc.isScoreStripExpanded,
            guessText = loc.guessText,
            isGuessFieldEnabled = isGuessFieldEnabled,
            scores = scoresUi,
            feed = feedUi,
            reveal = gv.reveal,
            podiumScores = podiumScores,
            settingsRounds = gv.settings.rounds,
            settingsSeconds = gv.settings.seconds,
            settingsDeckId = gv.settings.deck,
            settingsHostPlays = gv.settings.hostPlays,
            settingsCustomWords = gv.settings.customWords,
            availableDecks = decks.toImmutableList(),
            canStart = canStart,
            startDisabledReason = startDisabledReason,
            sessionAddress = sess?.session?.address,
            otherAddresses = persistentListOf(),
            joinLink = sess?.session?.address?.let { "syncboard://join?host=${it.host}&port=${it.port}" },
            isLeaveConfirmationOpen = loc.isLeaveConfirmationOpen,
            isEndGameConfirmationOpen = loc.isEndGameConfirmationOpen,
            removeConfirmation = loc.removeConfirmation,
            isEnded = loc.isEnded,
            isRemoved = loc.isRemoved,
        )
    }

    private fun formatFeedLine(line: GameFeedLine, session: BoardSession?): FeedLineUi {
        if (line.isClose) {
            return FeedLineUi(text = "${line.text} is close!", isClose = true, isSystem = false)
        }
        val peerName = line.peer?.let { peerId ->
            session?.peers?.firstOrNull { it.id == peerId }?.name?.value
        } ?: "Player"
        return when (line.kind) {
            FeedEntryKind.Guessed -> FeedLineUi(text = "$peerName guessed it!", isClose = false, isSystem = true)
            FeedEntryKind.Wrong -> FeedLineUi(text = "$peerName: ${line.text.orEmpty()}", isClose = false, isSystem = false)
            FeedEntryKind.Drawing -> FeedLineUi(text = "$peerName is drawing", isClose = false, isSystem = true)
            FeedEntryKind.Timeout -> FeedLineUi(text = "Time's up!", isClose = false, isSystem = true)
            FeedEntryKind.Skipped -> FeedLineUi(text = "Round skipped", isClose = false, isSystem = true)
            FeedEntryKind.DrawerLeft -> FeedLineUi(text = "$peerName left", isClose = false, isSystem = true)
            FeedEntryKind.DrawerSkipped -> FeedLineUi(text = "$peerName took too long to choose", isClose = false, isSystem = true)
            null -> FeedLineUi(text = line.text.orEmpty(), isClose = false, isSystem = false)
        }
    }

    fun onAction(action: GameAction) {
        when (action) {
            is GameAction.SelectTool -> local.update { it.copy(activeTool = action.tool) }
            is GameAction.SetInk -> local.update { it.copy(penInk = action.ink) }
            is GameAction.SetStrokeWidth -> local.update { it.copy(penWidth = action.width) }
            is GameAction.StrokeDrawn -> onStrokeDrawn(action.points)
            is GameAction.StrokeProgress -> onStrokeProgress(action)
            is GameAction.Erase -> onErase(action.path, action.radius)
            GameAction.Undo -> onUndo()
            GameAction.RequestClear -> onRequestClear()
            GameAction.ToggleObjectCardCollapse -> local.update { it.copy(isObjectCardCollapsed = !it.isObjectCardCollapsed) }
            GameAction.ToggleScoreStrip -> local.update { it.copy(isScoreStripExpanded = !it.isScoreStripExpanded) }
            is GameAction.GuessTextChanged -> local.update { it.copy(guessText = action.text) }
            GameAction.SendGuess -> onSendGuess()
            is GameAction.SetRounds -> configureSettings { it.copy(rounds = action.rounds) }
            is GameAction.SetSeconds -> configureSettings { it.copy(seconds = action.seconds) }
            is GameAction.SetDeck -> configureSettings { it.copy(deck = action.deckId) }
            is GameAction.SetHostPlays -> configureSettings { it.copy(hostPlays = action.hostPlays) }
            is GameAction.SetCustomWords -> configureSettings { it.copy(customWords = action.customWords) }
            is GameAction.CustomWordInputChanged -> local.update { it.copy(customWordInput = action.text) }
            GameAction.SubmitCustomWord -> onSubmitCustomWord()
            GameAction.StartGame -> onStartGame()
            GameAction.SkipRound -> onSkipRound()
            GameAction.PlayAgain -> onPlayAgain()
            is GameAction.RequestRemovePlayer -> onRequestRemove(action.peerId)
            GameAction.ConfirmRemovePlayer -> onConfirmRemove()
            GameAction.DismissRemoveConfirmation -> local.update { it.copy(removeConfirmation = null) }
            GameAction.Back -> onBack()
            GameAction.ConfirmLeave -> onConfirmLeave()
            GameAction.DismissLeaveConfirmation -> local.update { it.copy(isLeaveConfirmationOpen = false) }
            GameAction.ConfirmEndGame -> onConfirmEndGame()
            GameAction.DismissEndGameConfirmation -> local.update { it.copy(isEndGameConfirmationOpen = false) }
            GameAction.BackToHome -> onBackToHome()
        }
    }

    private fun isDrawer(): Boolean = gameView.value.isDrawer

    private fun clampPoint(p: Point): Point =
        Point(p.x.coerceIn(0f, GameLimits.FRAME_SIZE), p.y.coerceIn(0f, GameLimits.FRAME_SIZE))

    private fun onStrokeDrawn(points: List<Point>) {
        if (!isDrawer()) return
        val clamped = points.map(::clampPoint)
        if (clamped.isEmpty()) return
        val ink = local.value.penInk
        val width = local.value.penWidth
        viewModelScope.launch {
            useCases.addItem(EditContext(route.boardId, canEdit = true)) { id ->
                FreehandStroke(id, clamped, ink, width, PenKind.Pen)
            }.onSuccess { edit ->
                history.record(edit)
                local.update { it.copy(canUndo = history.canUndo) }
            }
        }
    }

    private fun onStrokeProgress(action: GameAction.StrokeProgress) {
        if (!isDrawer() || action.newPoints.isEmpty()) return
        if (action.isStart) liveStrokeKey++
        val clamped = action.newPoints.map(::clampPoint)
        val event = LiveEvent.StrokeProgress(liveStrokeKey, clamped, local.value.penInk, local.value.penWidth)
        viewModelScope.launch {
            useCases.sendLiveEvent(route.sessionId, event)
        }
    }

    private fun onErase(path: List<Point>, radius: Float) {
        if (!isDrawer()) return
        val currentItems = board.value?.items ?: return
        viewModelScope.launch {
            useCases.eraseItems(EditContext(route.boardId, canEdit = true), currentItems, path, radius)
                .onSuccess { edit ->
                    if (edit != null) {
                        history.record(edit)
                        local.update { it.copy(canUndo = history.canUndo) }
                    }
                }
        }
    }

    private fun onUndo() {
        if (!isDrawer()) return
        val edit = history.undo() ?: return
        local.update { it.copy(canUndo = history.canUndo) }
        viewModelScope.launch {
            useCases.applyEdit.undo(EditContext(route.boardId, canEdit = true), edit)
        }
    }

    private fun onRequestClear() {
        if (!isDrawer()) return
        val role = session.value?.role ?: SessionRole.Student
        viewModelScope.launch {
            useCases.requestClear(route.sessionId, role)
        }
    }

    private fun onSendGuess() {
        val text = local.value.guessText.trim()
        if (text.isEmpty() || !state.value.isGuessFieldEnabled) return
        local.update { it.copy(guessText = "", isGuessRateLimited = true) }
        rateLimitJob?.cancel()
        rateLimitJob = viewModelScope.launch {
            delay(GameLimits.GUESS_INTERVAL_MILLIS)
            local.update { it.copy(isGuessRateLimited = false) }
        }
        val role = session.value?.role ?: SessionRole.Student
        viewModelScope.launch {
            useCases.sendGuess(route.sessionId, role, text)
        }
    }

    private fun onSubmitCustomWord() {
        val word = local.value.customWordInput.trim()
        if (word.length < GameLimits.MIN_CUSTOM_WORD_LENGTH) return
        val role = session.value?.role ?: SessionRole.Student
        viewModelScope.launch {
            useCases.chooseWord(route.sessionId, role, word)
            local.update { it.copy(customWordInput = "") }
        }
    }

    private fun configureSettings(transform: (GameSettings) -> GameSettings) {
        val sess = session.value ?: return
        val gv = gameView.value
        val current = GameSettings(
            rounds = gv.settings.rounds,
            seconds = gv.settings.seconds,
            deck = gv.settings.deck,
            hostPlays = gv.settings.hostPlays,
            customWords = gv.settings.customWords,
        )
        val updated = transform(current)
        viewModelScope.launch {
            useCases.gameHost.configure(sess, updated)
        }
    }

    private fun onStartGame() {
        val sess = session.value ?: return
        viewModelScope.launch {
            useCases.gameHost.start(sess)
        }
    }

    private fun onSkipRound() {
        val sess = session.value ?: return
        viewModelScope.launch {
            useCases.gameHost.skip(sess)
        }
    }

    private fun onPlayAgain() {
        val sess = session.value ?: return
        viewModelScope.launch {
            useCases.gameHost.playAgain(sess)
        }
    }

    private fun onRequestRemove(peerId: PeerId) {
        val target = state.value.scores.firstOrNull { it.peerId == peerId } ?: return
        local.update { it.copy(removeConfirmation = target) }
    }

    private fun onConfirmRemove() {
        val target = local.value.removeConfirmation ?: return
        local.update { it.copy(removeConfirmation = null) }
        val sess = session.value ?: return
        viewModelScope.launch {
            useCases.gameHost.removePeer(sess, target.peerId)
        }
    }

    private fun onBack() {
        if (state.value.isHost) {
            local.update { it.copy(isEndGameConfirmationOpen = true) }
        } else {
            local.update { it.copy(isLeaveConfirmationOpen = true) }
        }
    }

    private fun onConfirmLeave() {
        local.update { it.copy(isLeaveConfirmationOpen = false) }
        viewModelScope.launch {
            useCases.leaveSession(route.sessionId)
            navigator.back()
        }
    }

    private fun onConfirmEndGame() {
        local.update { it.copy(isEndGameConfirmationOpen = false) }
        val sess = session.value
        viewModelScope.launch {
            sess?.let { useCases.gameHost.end(it) }
            useCases.leaveSession(route.sessionId)
            navigator.back()
        }
    }

    private fun onBackToHome() {
        viewModelScope.launch {
            useCases.leaveSession(route.sessionId)
            navigator.back()
        }
    }
}
