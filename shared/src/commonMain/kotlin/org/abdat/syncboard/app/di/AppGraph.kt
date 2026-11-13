@file:OptIn(ExperimentalTime::class)

package org.abdat.syncboard.app.di

import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import org.abdat.syncboard.kernel.DarkPalette
import org.abdat.syncboard.kernel.LightPalette
import org.abdat.syncboard.kernel.ThemeChoice
import org.abdat.syncboard.kernel.ThemeMode
import org.abdat.syncboard.home.presentation.HubStats
import syncboard.shared.generated.resources.Res
import org.abdat.syncboard.assistant.application.ActiveBoard
import org.abdat.syncboard.assistant.application.AiEditJournal
import org.abdat.syncboard.assistant.application.AiGuard
import org.abdat.syncboard.assistant.application.AssistantScreenLink
import org.abdat.syncboard.assistant.application.BoardTools
import org.abdat.syncboard.assistant.application.ItemMeasurer
import org.abdat.syncboard.assistant.application.McpEndpoint
import org.abdat.syncboard.assistant.application.McpServerController
import org.abdat.syncboard.assistant.data.SqlDelightAssistantSettings
import org.abdat.syncboard.assistant.domain.AiPolicy
import org.abdat.syncboard.assistant.presentation.AssistantSettingsViewModel
import org.abdat.syncboard.board.data.PlatformSoundProbe
import org.abdat.syncboard.board.domain.AssetLimits
import org.abdat.syncboard.game.domain.GameLimits
import org.abdat.syncboard.game.application.ActiveGame
import org.abdat.syncboard.game.application.GameHostUseCases
import org.abdat.syncboard.game.application.GameTools
import org.abdat.syncboard.game.application.HostGameUseCase
import org.abdat.syncboard.game.application.ObserveGameUseCase
import org.abdat.syncboard.game.application.RequestClearUseCase
import org.abdat.syncboard.game.application.SendGuessUseCase
import org.abdat.syncboard.game.application.ChooseWordUseCase
import org.abdat.syncboard.game.data.SqlDelightGameDecks
import org.abdat.syncboard.game.data.SqlDelightGameSettings
import org.abdat.syncboard.game.presentation.GameScreenUseCases
import org.abdat.syncboard.game.presentation.GameViewModel
import org.abdat.syncboard.quiz.application.ActiveQuiz
import org.abdat.syncboard.quiz.application.HostQuizUseCase
import org.abdat.syncboard.quiz.application.ObserveQuizUseCase
import org.abdat.syncboard.quiz.application.QuizHostUseCases
import org.abdat.syncboard.quiz.application.SubmitAnswerUseCase
import org.abdat.syncboard.quiz.application.NavigateQuizUseCase
import org.abdat.syncboard.quiz.application.FinishQuizUseCase
import org.abdat.syncboard.quiz.application.QuizAnswerSheet
import org.abdat.syncboard.quiz.data.SqlDelightQuizBanks
import org.abdat.syncboard.quiz.presentation.QuizGameViewModel
import org.abdat.syncboard.quiz.presentation.QuizLobbyViewModel
import org.abdat.syncboard.app.DeepLinkInbox
import org.abdat.syncboard.app.PlatformServices
import org.abdat.syncboard.app.flushInBackground
import org.abdat.syncboard.app.navigation.Navigator
import org.abdat.syncboard.app.navigation.Route
import org.abdat.syncboard.board.application.AddItemUseCase
import org.abdat.syncboard.board.application.ApplyEditUseCase
import org.abdat.syncboard.board.application.AssetStore
import org.abdat.syncboard.board.application.BoardLibrary
import org.abdat.syncboard.board.application.BoardRepository
import org.abdat.syncboard.board.application.CollectUnusedAssetsUseCase
import org.abdat.syncboard.board.application.CreateBoardUseCase
import org.abdat.syncboard.board.application.DeleteBoardUseCase
import org.abdat.syncboard.board.application.DeleteItemUseCase
import org.abdat.syncboard.board.application.DuplicateBoardUseCase
import org.abdat.syncboard.board.application.DuplicateItemUseCase
import org.abdat.syncboard.board.application.EraseItemsUseCase
import org.abdat.syncboard.board.application.ExportBoardUseCase
import org.abdat.syncboard.board.application.FlushBoardsUseCase
import org.abdat.syncboard.board.application.ImportBoardUseCase
import org.abdat.syncboard.board.application.ImportMediaUseCase
import org.abdat.syncboard.board.application.ObserveBoardUseCase
import org.abdat.syncboard.board.application.ObserveBoardsUseCase
import org.abdat.syncboard.board.application.RenameBoardUseCase
import org.abdat.syncboard.board.application.ReorderItemUseCase
import org.abdat.syncboard.board.application.UpdateItemUseCase
import org.abdat.syncboard.board.data.JsonBoardFileCodec
import org.abdat.syncboard.board.data.PlatformImageProcessor
import org.abdat.syncboard.board.data.PlatformSoundPlayer
import org.abdat.syncboard.board.data.SqlDelightAssetStore
import org.abdat.syncboard.board.data.SqlDelightBoardRepository
import org.abdat.syncboard.board.data.TimedAutosaveCoordinator
import org.abdat.syncboard.board.presentation.BoardUseCases
import org.abdat.syncboard.board.presentation.BoardViewModel
import org.abdat.syncboard.board.presentation.ModerationUseCases
import org.abdat.syncboard.discovery.application.DiscoveryRepository
import org.abdat.syncboard.discovery.application.NearbyPreferenceUseCases
import org.abdat.syncboard.discovery.application.ObserveNearbySessionsUseCase
import org.abdat.syncboard.discovery.data.FakeDiscoveryRepository
import org.abdat.syncboard.discovery.data.MdnsDiscoveryRepository
import org.abdat.syncboard.discovery.data.MdnsSessionAdvertiser
import org.abdat.syncboard.grapher.application.InsertGraphUseCase
import org.abdat.syncboard.grapher.application.ParseExpressionUseCase
import org.abdat.syncboard.grapher.presentation.GrapherViewModel
import org.abdat.syncboard.home.presentation.HomeViewModel
import org.abdat.syncboard.home.presentation.LibraryUseCases
import org.abdat.syncboard.latex.application.InsertFormulaUseCase
import org.abdat.syncboard.latex.application.ValidateLatexUseCase
import org.abdat.syncboard.latex.presentation.LatexEditorViewModel
import org.abdat.syncboard.session.application.ClearBoardUseCase
import org.abdat.syncboard.session.application.DeviceRepository
import org.abdat.syncboard.session.application.GetLocalDeviceUseCase
import org.abdat.syncboard.session.application.HostSessionUseCase
import org.abdat.syncboard.session.application.JoinByAddressUseCase
import org.abdat.syncboard.session.application.JoinSessionUseCase
import org.abdat.syncboard.session.application.LeaveSessionUseCase
import org.abdat.syncboard.session.application.ObserveAssetFetchesUseCase
import org.abdat.syncboard.session.application.ObserveBoardSessionUseCase
import org.abdat.syncboard.session.application.ObserveLiveStrokesUseCase
import org.abdat.syncboard.session.application.ObserveSessionNoticesUseCase
import org.abdat.syncboard.session.application.PreviewHostUseCase
import org.abdat.syncboard.session.application.RemovePeerUseCase
import org.abdat.syncboard.session.application.SaveSessionCopyUseCase
import org.abdat.syncboard.session.application.SendLiveEventUseCase
import org.abdat.syncboard.session.application.SpotlightUseCases
import org.abdat.syncboard.session.application.SessionRepository
import org.abdat.syncboard.session.application.SetEveryoneCanDrawUseCase
import org.abdat.syncboard.session.application.SetPeerDrawingPermissionUseCase
import org.abdat.syncboard.session.data.FakeDeviceRepository
import org.abdat.syncboard.session.data.FakeSessionRepository
import org.abdat.syncboard.session.data.LanDeviceRepository
import org.abdat.syncboard.session.data.LanSessionRepository
import org.abdat.syncboard.session.data.SessionBoardRouter
import org.abdat.syncboard.session.data.SqlDelightOutboxStore
import org.abdat.syncboard.session.data.SqlDelightSettingsStore
import org.abdat.syncboard.session.data.ktor.KtorClientTransport
import org.abdat.syncboard.session.data.ktor.KtorHostTransport
import org.abdat.syncboard.session.data.wire.FramedSyncClientTransport
import org.abdat.syncboard.session.data.wire.FramedSyncHostTransport
import org.abdat.syncboard.storage.DatabaseDriverFactory
import org.abdat.syncboard.storage.createDatabase

/**
 * Composition root (manual DI). The only place that knows which adapter implements each port.
 * Sessions run on the real LAN (`LanSessionRepository` over Ktor) and are discovered over mDNS
 * through the platform's [PlatformServices]; [useFakeLan] swaps in the simulated LAN for demos on
 * a single device.
 */
class AppGraph(
    deviceName: String,
    driverFactory: DatabaseDriverFactory,
    platform: PlatformServices = PlatformServices.Fake,
    useFakeLan: Boolean = false,
) {

    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() }

    /** Lives as long as the app; autosave and background flushes run here, not in a screen's scope. */
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val navigator = Navigator()

    // Data layer
    private val driver = driverFactory.create()
    private val database = createDatabase(driver)
    private val settings = SqlDelightSettingsStore(database, appScope)
    private val devices: DeviceRepository =
        if (useFakeLan) FakeDeviceRepository(deviceName, settings) else LanDeviceRepository(deviceName, settings)
    private val autosave: TimedAutosaveCoordinator = TimedAutosaveCoordinator(appScope) { boardStore.flushDirty() }
    private val boardStore: SqlDelightBoardRepository = SqlDelightBoardRepository(database, now, autosave, log = { println("SyncBoard: $it") })
    /** The live board goes to the session's sync repository, every other board to the store (design D2). */
    private val router = SessionBoardRouter(boardStore)
    private val boards: BoardRepository = router
    private val library: BoardLibrary = boardStore
    private val boardFiles = JsonBoardFileCodec()
    /** Images and sounds, shared by every board on this device (board-assets spec). */
    private val assets: AssetStore = SqlDelightAssetStore(database, now, log = { println("SyncBoard: $it") })
    private val log: (String) -> Unit = { println("SyncBoard: $it") }
    private val client = KtorClientTransport()

    /** mDNS browsing, also the directory that joins and reconnects look sessions up in (design D11). */
    private val mdnsDiscovery = MdnsDiscoveryRepository(platform.mdns, client, appScope, now, log = log)
    private val lan: LanSessionRepository? = if (useFakeLan) null else lanSessions(platform)
    private val sessions: SessionRepository = lan ?: FakeSessionRepository(devices, now, boards = boards)
    private val discovery: DiscoveryRepository = if (useFakeLan) FakeDiscoveryRepository() else mdnsDiscovery
    private val nearbyPreference = if (useFakeLan) NearbyPreferenceUseCases.AlwaysOn else NearbyPreferenceUseCases(settings)

    /** The saved System / Light / Dark choice (theme-mode spec); App.kt resolves it to a palette. */
    val themeMode: StateFlow<ThemeMode> get() = settings.themeMode

    fun setThemeMode(mode: ThemeMode) {
        appScope.launch { settings.setThemeMode(mode) }
    }

    /** The saved light and dark palette choices (theme-palettes spec); App.kt picks one by the mode. */
    val lightPalette: StateFlow<LightPalette> get() = settings.lightPalette
    val darkPalette: StateFlow<DarkPalette> get() = settings.darkPalette

    fun setLightPalette(palette: LightPalette) {
        appScope.launch { settings.setLightPalette(palette) }
    }

    fun setDarkPalette(palette: DarkPalette) {
        appScope.launch { settings.setDarkPalette(palette) }
    }

    /** Saves only what changed in the theme picker. */
    fun setThemeChoice(choice: ThemeChoice) {
        appScope.launch {
            if (choice.mode != settings.themeMode.value) settings.setThemeMode(choice.mode)
            if (choice.light != settings.lightPalette.value) settings.setLightPalette(choice.light)
            if (choice.dark != settings.darkPalette.value) settings.setDarkPalette(choice.dark)
        }
    }

    private fun lanSessions(platform: PlatformServices): LanSessionRepository {
        return LanSessionRepository(
            devices = devices,
            settings = settings,
            local = boardStore,
            outbox = SqlDelightOutboxStore(database, log = log),
            hostTransport = { health ->
                val server = KtorHostTransport(health, onEngineError = { log("HostEngineError(${it::class.simpleName})") })
                FramedSyncHostTransport(server, decodeContext = Dispatchers.Default)
            },
            clientTransport = FramedSyncClientTransport(client, decodeContext = Dispatchers.Default),
            probe = client,
            router = router,
            scope = appScope,
            now = now,
            onShutdown = client::close,
            advertiser = MdnsSessionAdvertiser(platform.mdns, log),
            directory = mdnsDiscovery,
            keepAlive = platform.keepAlive,
            assets = assets,
            assetClient = client,
        )
    }

    // Game services
    val activeGame = ActiveGame()
    val gameDecks = SqlDelightGameDecks(
        database,
        assets,
        PlatformImageProcessor(AssetLimits(maxImageDimension = GameLimits.PICTURE_MAX_DIMENSION)),
        activeGame,
        now = now,
    )
    val gameSettings = SqlDelightGameSettings(database, gameDecks, appScope)
    val hostGameUseCase = HostGameUseCase(sessions, gameDecks, gameSettings, activeGame, now = now)
    val observeGameUseCase = ObserveGameUseCase(sessions, activeGame, now = now)
    val sendGuessUseCase = SendGuessUseCase(sessions, activeGame)
    val chooseWordUseCase = ChooseWordUseCase(sessions, activeGame)
    val requestClearUseCase = RequestClearUseCase(sessions, activeGame)
    val gameHostUseCases = GameHostUseCases(activeGame, gameSettings, RemovePeerUseCase(sessions))

    // Quiz services
    val quizBanks = SqlDelightQuizBanks(database, now = now)
    val activeQuiz = ActiveQuiz()
    val hostQuizUseCase = HostQuizUseCase(sessions, quizBanks, activeQuiz, now = now)
    val quizAnswerSheet = QuizAnswerSheet()
    val observeQuizUseCase = ObserveQuizUseCase(sessions, activeQuiz, quizAnswerSheet)
    val submitAnswerUseCase = SubmitAnswerUseCase(sessions, activeQuiz, quizAnswerSheet)
    val navigateQuizUseCase = NavigateQuizUseCase(quizAnswerSheet)
    val finishQuizUseCase = FinishQuizUseCase(sessions, activeQuiz, quizAnswerSheet)
    val quizHostUseCases = QuizHostUseCases(activeQuiz, RemovePeerUseCase(sessions))

    /** Unused images and sounds go at start and after a board is deleted, never while one is open. */
    private val collectAssets = CollectUnusedAssetsUseCase(boards, library, assets, decks = gameDecks)

    // No demo boards are seeded: a fresh install starts on the first launch screen, which offers the
    // bundled sample board instead (redesign-home-blocks D9).
    init {
        appScope.launch { collectAssets() }
    }

    // Domain layer
    private val flushBoards = FlushBoardsUseCase(autosave)
    private val addItem = AddItemUseCase(boards, assets = assets)
    private val validateLatex = ValidateLatexUseCase()
    private val parseExpression = ParseExpressionUseCase()

    // Board and game tools for AI agents on this computer (board-tools, game-tools and mcp-server specs).
    private val aiPolicy = AiPolicy()
    private val aiGuard = AiGuard(aiPolicy, now)
    private val activeBoard = ActiveBoard(sessions, appScope)
    private val aiJournal = AiEditJournal(aiPolicy, now)
    private val assistantSettings = SqlDelightAssistantSettings(database, appScope)
    private val boardTools = BoardTools(
        targets = activeBoard,
        observeBoard = ObserveBoardUseCase(boards),
        addItem = addItem,
        updateItem = UpdateItemUseCase(boards),
        deleteItem = DeleteItemUseCase(boards),
        validateLatex = validateLatex,
        parseExpression = parseExpression,
        measurer = platform.assistant?.measurer ?: ItemMeasurer.Estimating,
        guard = aiGuard,
        journal = aiJournal,
        policy = aiPolicy,
    )
    val gameTools = GameTools(
        decks = gameDecks,
        activeGame = activeGame,
        guard = aiGuard,
    )
    private val mcpEndpoint: McpEndpoint? = platform.assistant?.endpoint?.invoke(boardTools, gameTools)
    private val clientConfigs = platform.assistant?.clientConfigs
    private val bridgeLauncher = platform.assistant?.bridgeLauncher

    init {
        mcpEndpoint?.let { McpServerController(assistantSettings, it).launchIn(appScope) }
    }

    private val boardUseCases = BoardUseCases(
        observeBoard = ObserveBoardUseCase(boards),
        observeBoardSession = ObserveBoardSessionUseCase(sessions),
        addItem = addItem,
        updateItem = UpdateItemUseCase(boards),
        deleteItem = DeleteItemUseCase(boards),
        duplicateItem = DuplicateItemUseCase(addItem),
        reorderItem = ReorderItemUseCase(boards),
        eraseItems = EraseItemsUseCase(boards),
        applyEdit = ApplyEditUseCase(boards),
        setPeerDrawingPermission = SetPeerDrawingPermissionUseCase(sessions),
        leaveSession = LeaveSessionUseCase(sessions),
        flushBoards = flushBoards,
        observeLiveStrokes = ObserveLiveStrokesUseCase(sessions),
        sendLiveEvent = SendLiveEventUseCase(sessions),
        observeNotices = ObserveSessionNoticesUseCase(sessions),
        spotlight = SpotlightUseCases(sessions),
        importMedia = ImportMediaUseCase(assets, PlatformImageProcessor(), addItem, sounds = PlatformSoundProbe()),
        assets = assets,
        soundPlayer = PlatformSoundPlayer(),
        observeAssetFetches = ObserveAssetFetchesUseCase(sessions),
        moderation = ModerationUseCases(
            setEveryoneCanDraw = SetEveryoneCanDrawUseCase(sessions),
            removePeer = RemovePeerUseCase(sessions),
            clearBoard = ClearBoardUseCase(sessions),
            saveCopy = SaveSessionCopyUseCase(boards, library),
        ),
        screenLink = AssistantScreenLink(activeBoard, aiJournal),
    )

    // Presentation layer factories
    fun homeViewModel() = HomeViewModel(
        observeNearbySessions = ObserveNearbySessionsUseCase(discovery),
        observeBoards = ObserveBoardsUseCase(boards),
        getLocalDevice = GetLocalDeviceUseCase(devices),
        hostSession = HostSessionUseCase(sessions, boards),
        joinSession = JoinSessionUseCase(sessions),
        joinByAddress = JoinByAddressUseCase(sessions),
        previewHost = PreviewHostUseCase(sessions),
        createBoard = CreateBoardUseCase(boards),
        library = LibraryUseCases(
            rename = RenameBoardUseCase(library),
            duplicate = DuplicateBoardUseCase(library),
            delete = DeleteBoardUseCase(library, collectAssets),
            export = ExportBoardUseCase(boardFiles, library, assets = assets),
            import = ImportBoardUseCase(boardFiles, library, assets = assets),
        ),
        navigator = navigator,
        nearby = nearbyPreference,
        deepLinks = DeepLinkInbox.links,
        onDeepLinkHandled = DeepLinkInbox::consume,
        hostGame = hostGameUseCase,
        hubStats = hubStats(),
        sampleBoard = { Res.readBytes(SAMPLE_BOARD) },
    )

    /** Status lines of the hub tiles (redesign-home-blocks D2); AI state only where the assistant exists. */
    private fun hubStats() = combine(gameDecks.observeDecks(), quizBanks.observeBanks(), assistantSettings.mcp) { decks, banks, mcp ->
        HubStats(decks = decks.size, banks = banks.size, aiOn = if (hasAssistant) mcp.enabled else null)
    }

    fun boardViewModel(route: Route.Board) = BoardViewModel(route, boardUseCases, navigator)

    fun gameViewModel(route: Route.Game) = GameViewModel(
        route = route,
        useCases = GameScreenUseCases(
            observeGame = observeGameUseCase,
            sendGuess = sendGuessUseCase,
            chooseWord = chooseWordUseCase,
            requestClear = requestClearUseCase,
            gameHost = gameHostUseCases,
            observeBoard = ObserveBoardUseCase(boards),
            observeBoardSession = ObserveBoardSessionUseCase(sessions),
            observeLiveStrokes = ObserveLiveStrokesUseCase(sessions),
            sendLiveEvent = SendLiveEventUseCase(sessions),
            observeNotices = ObserveSessionNoticesUseCase(sessions),
            addItem = addItem,
            eraseItems = EraseItemsUseCase(boards),
            applyEdit = ApplyEditUseCase(boards),
            leaveSession = LeaveSessionUseCase(sessions),
            decks = gameDecks,
            assets = assets,
        ),
        navigator = navigator,
        now = now,
    )

    fun quizLobbyViewModel() = QuizLobbyViewModel(quizBanks, hostQuizUseCase)

    fun quizGameViewModel(route: Route.Quiz) = QuizGameViewModel(
        sessionId = route.sessionId,
        observeBoardSession = ObserveBoardSessionUseCase(sessions),
        observeQuiz = observeQuizUseCase,
        submitAnswerUseCase = submitAnswerUseCase,
        navigateQuiz = navigateQuizUseCase,
        finishQuizUseCase = finishQuizUseCase,
        quizHostUseCases = quizHostUseCases,
        leaveSessionUseCase = LeaveSessionUseCase(sessions),
        navigator = navigator,
    )

    fun latexEditorViewModel() = LatexEditorViewModel(validateLatex, InsertFormulaUseCase(validateLatex, addItem))

    fun grapherViewModel() = GrapherViewModel(parseExpression, InsertGraphUseCase(parseExpression, addItem))

    /** True where the Connect AI panel exists (desktop). */
    val hasAssistant: Boolean get() = mcpEndpoint != null

    fun assistantSettingsViewModel() = AssistantSettingsViewModel(
        assistantSettings,
        checkNotNull(mcpEndpoint) { "No MCP endpoint on this platform" },
        clientConfigs = clientConfigs,
        bridgeLauncher = bridgeLauncher,
    )

    /** Writes every unsaved edit now (REQ-3.9.1). */
    suspend fun flushAll() = flushBoards()

    /** Ends a hosted session or leaves a joined one, then releases the network client. */
    suspend fun shutdownSessions() {
        lan?.shutdown()
    }

    /** For lifecycle callbacks that can't suspend: the app went to the background. */
    fun flushInBackground() = flushInBackground(appScope) { flushAll() }

    /** The app is finishing: save what is left, then release the database. */
    fun close() {
        appScope.launch {
            mcpEndpoint?.stop()
            shutdownSessions()
            flushAll()
            driver.close()
            appScope.cancel()
        }
    }
}

/** The bundled first-launch sample (redesign-home-blocks D8), opened through the normal import. */
internal const val SAMPLE_BOARD = "files/samples/kinematics.syncboard"

