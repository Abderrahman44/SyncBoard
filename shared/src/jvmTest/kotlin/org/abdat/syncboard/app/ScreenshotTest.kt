package org.abdat.syncboard.app

import org.abdat.syncboard.designsystem.theme.AllPalettes
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.abdat.syncboard.board.data.PlatformSoundProbe
import org.abdat.syncboard.app.navigation.Navigator
import org.abdat.syncboard.app.navigation.Route
import org.abdat.syncboard.board.application.AddItemUseCase
import org.abdat.syncboard.board.application.ApplyEditUseCase
import org.abdat.syncboard.board.application.CreateBoardUseCase
import org.abdat.syncboard.board.application.DeleteBoardUseCase
import org.abdat.syncboard.board.application.DuplicateBoardUseCase
import org.abdat.syncboard.board.application.ExportBoardUseCase
import org.abdat.syncboard.board.application.ImportBoardUseCase
import org.abdat.syncboard.board.application.RenameBoardUseCase
import org.abdat.syncboard.board.application.DeleteItemUseCase
import org.abdat.syncboard.board.application.DuplicateItemUseCase
import org.abdat.syncboard.board.application.EraseItemsUseCase
import org.abdat.syncboard.board.application.FlushBoardsUseCase
import org.abdat.syncboard.board.application.ObserveBoardUseCase
import org.abdat.syncboard.board.application.ObserveBoardsUseCase
import org.abdat.syncboard.board.application.ReorderItemUseCase
import org.abdat.syncboard.board.application.UpdateItemUseCase
import org.abdat.syncboard.board.data.InMemoryBoardRepository
import org.abdat.syncboard.board.data.JsonBoardFileCodec
import org.abdat.syncboard.board.data.NoAutosave
import org.abdat.syncboard.board.application.ImportMediaUseCase
import org.abdat.syncboard.board.data.InMemoryAssetStore
import org.abdat.syncboard.board.data.PlatformImageProcessor
import org.abdat.syncboard.board.domain.BoardTitle
import org.abdat.syncboard.board.domain.ImageItem
import org.abdat.syncboard.board.domain.MediaType
import org.abdat.syncboard.board.domain.SoundItem
import org.abdat.syncboard.kernel.AssetId
import org.abdat.syncboard.kernel.Bounds
import org.abdat.syncboard.kernel.InkColor
import org.abdat.syncboard.kernel.ItemId
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Surface
import org.jetbrains.skia.Rect as SkRect
import org.abdat.syncboard.board.presentation.BoardAction
import org.abdat.syncboard.board.presentation.FakeSoundPlayer
import org.abdat.syncboard.board.presentation.BoardUseCases
import org.abdat.syncboard.board.presentation.BoardViewModel
import org.abdat.syncboard.board.presentation.ModerationUseCases
import org.abdat.syncboard.board.presentation.StemTool
import org.abdat.syncboard.board.presentation.Tool
import org.abdat.syncboard.board.ui.BoardScreen
import org.abdat.syncboard.designsystem.adaptive.LayoutMode
import org.abdat.syncboard.designsystem.components.ComponentGallery
import org.abdat.syncboard.designsystem.components.SyncBoardPreview
import org.abdat.syncboard.discovery.application.ObserveNearbySessionsUseCase
import org.abdat.syncboard.discovery.data.FakeDiscoveryRepository
import org.abdat.syncboard.grapher.application.InsertGraphUseCase
import org.abdat.syncboard.grapher.application.ParseExpressionUseCase
import org.abdat.syncboard.grapher.presentation.GrapherAction
import org.abdat.syncboard.grapher.presentation.GrapherViewModel
import org.abdat.syncboard.home.presentation.HomeAction
import org.abdat.syncboard.home.presentation.HomeViewModel
import org.abdat.syncboard.home.presentation.LibraryUseCases
import org.abdat.syncboard.assistant.presentation.AssistantUiState
import org.abdat.syncboard.assistant.ui.ConnectAiScreenContent
import org.abdat.syncboard.settings.ui.SettingsScreenContent
import org.abdat.syncboard.settings.ui.sampleSettingsState
import org.abdat.syncboard.home.ui.BoardsScreen
import org.abdat.syncboard.home.ui.HomeScreen
import org.abdat.syncboard.home.presentation.HostKind
import org.abdat.syncboard.home.presentation.JoinLinkPhase
import org.abdat.syncboard.home.presentation.JoinLinkUi
import org.abdat.syncboard.home.presentation.JoinTarget
import org.abdat.syncboard.home.presentation.PinPromptUi
import org.abdat.syncboard.home.ui.HomeScreenContent
import org.abdat.syncboard.home.ui.JoinLinkDialogContent
import org.abdat.syncboard.home.ui.PinPromptFullScreen
import org.abdat.syncboard.home.ui.QuickFind
import org.abdat.syncboard.home.ui.sampleFirstLaunchState
import org.abdat.syncboard.home.ui.sampleHomeStatePopulated
import org.abdat.syncboard.home.ui.sampleHostSheetState
import org.abdat.syncboard.kernel.HostAddress
import org.abdat.syncboard.home.ui.JoinScreen
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.Point
import org.abdat.syncboard.kernel.SessionId
import org.abdat.syncboard.latex.application.InsertFormulaUseCase
import org.abdat.syncboard.latex.application.ValidateLatexUseCase
import org.abdat.syncboard.latex.presentation.LatexEditorAction
import org.abdat.syncboard.latex.presentation.LatexEditorViewModel
import org.abdat.syncboard.session.application.GetLocalDeviceUseCase
import org.abdat.syncboard.session.application.HostSessionUseCase
import org.abdat.syncboard.session.application.JoinByAddressUseCase
import org.abdat.syncboard.session.application.JoinSessionUseCase
import org.abdat.syncboard.session.application.PreviewHostUseCase
import org.abdat.syncboard.session.application.LeaveSessionUseCase
import org.abdat.syncboard.session.application.SendLiveEventUseCase
import org.abdat.syncboard.session.application.ObserveSessionNoticesUseCase
import org.abdat.syncboard.session.application.ObserveLiveStrokesUseCase
import org.abdat.syncboard.session.application.ObserveBoardSessionUseCase
import org.abdat.syncboard.session.application.SetPeerDrawingPermissionUseCase
import org.abdat.syncboard.session.application.ClearBoardUseCase
import org.abdat.syncboard.session.application.RemovePeerUseCase
import org.abdat.syncboard.session.application.SaveSessionCopyUseCase
import org.abdat.syncboard.session.application.SetEveryoneCanDrawUseCase
import org.abdat.syncboard.session.domain.ReadOnlyReason
import org.abdat.syncboard.session.domain.SessionRole
import org.abdat.syncboard.session.data.FakeDeviceRepository
import org.abdat.syncboard.session.data.FakeSessionRepository
import org.abdat.syncboard.game.ui.GameScreenContent
import org.abdat.syncboard.game.ui.sampleDrawerChoosingState
import org.abdat.syncboard.game.ui.sampleDrawerRoundState
import org.abdat.syncboard.game.ui.sampleGuesserRoundState
import org.abdat.syncboard.game.ui.sampleGuesserWaitingState
import org.abdat.syncboard.game.ui.sampleHostLobbyState
import org.abdat.syncboard.game.ui.samplePodiumState
import org.abdat.syncboard.game.ui.sampleRevealState
import org.abdat.syncboard.game.ui.sampleStudentLobbyState
import org.jetbrains.skia.EncodedImageFormat

/**
 * Renders real screens offscreen (real ViewModels over the in-memory adapters) to
 * `shared/build/screenshots/`, to compare against the HTML mockups in `design/screens/`
 * (task 8.2). Phone frames are 390×844 dp at 2x; desktop frames 1280×800 dp at 1x.
 */
class ScreenshotTest {

    private val out = File("build/screenshots").apply { mkdirs() }

    @Test
    fun `component gallery`() {
        for (dark in listOf(false, true)) {
            val theme = if (dark) "dark" else "light"
            snapshot("components-compact-$theme", 400, 1800, 2f) { SyncBoardPreview(dark, LayoutMode.Compact) { ComponentGallery() } }
            snapshot("components-expanded-$theme", 720, 1800, 1f) { SyncBoardPreview(dark, LayoutMode.Expanded) { ComponentGallery() } }
        }
    }

    /** Temporary: Unbounded tile labels in English and French at phone width. Delete in redesign-home-blocks. */
    @Test
    fun `blocks tracer`() {
        for (dark in listOf(false, true)) {
            val theme = if (dark) "dark" else "light"
            snapshot("blocks-tracer-en-$theme", 360, 780, 2f) { SyncBoardPreview(dark, LayoutMode.Compact) { BlocksTracer(TracerEnglish) } }
            snapshot("blocks-tracer-fr-$theme", 360, 780, 2f) { SyncBoardPreview(dark, LayoutMode.Compact) { BlocksTracer(TracerFrench) } }
        }
    }

    @Test
    fun `draw and guess`() {
        for (dark in listOf(false, true)) {
            val theme = if (dark) "dark" else "light"
            snapshot("game-compact-host-lobby-$theme", 360, 780, 2f) {
                SyncBoardPreview(dark, LayoutMode.Compact) { GameScreenContent(sampleHostLobbyState()) }
            }
            snapshot("game-expanded-host-lobby-$theme", 1280, 800, 1f) {
                SyncBoardPreview(dark, LayoutMode.Expanded) { GameScreenContent(sampleHostLobbyState()) }
            }
            snapshot("game-compact-student-lobby-$theme", 360, 780, 2f) {
                SyncBoardPreview(dark, LayoutMode.Compact) { GameScreenContent(sampleStudentLobbyState()) }
            }
            snapshot("game-expanded-student-lobby-$theme", 1280, 800, 1f) {
                SyncBoardPreview(dark, LayoutMode.Expanded) { GameScreenContent(sampleStudentLobbyState()) }
            }
            snapshot("game-compact-drawer-choosing-$theme", 360, 780, 2f) {
                SyncBoardPreview(dark, LayoutMode.Compact) { GameScreenContent(sampleDrawerChoosingState()) }
            }
            snapshot("game-expanded-drawer-choosing-$theme", 1280, 800, 1f) {
                SyncBoardPreview(dark, LayoutMode.Expanded) { GameScreenContent(sampleDrawerChoosingState()) }
            }
            snapshot("game-compact-guesser-waiting-$theme", 360, 780, 2f) {
                SyncBoardPreview(dark, LayoutMode.Compact) { GameScreenContent(sampleGuesserWaitingState()) }
            }
            snapshot("game-expanded-guesser-waiting-$theme", 1280, 800, 1f) {
                SyncBoardPreview(dark, LayoutMode.Expanded) { GameScreenContent(sampleGuesserWaitingState()) }
            }
            snapshot("game-compact-drawer-round-$theme", 360, 780, 2f) {
                SyncBoardPreview(dark, LayoutMode.Compact) { GameScreenContent(sampleDrawerRoundState()) }
            }
            snapshot("game-expanded-drawer-round-$theme", 1280, 800, 1f) {
                SyncBoardPreview(dark, LayoutMode.Expanded) { GameScreenContent(sampleDrawerRoundState()) }
            }
            snapshot("game-compact-guesser-round-$theme", 360, 780, 2f) {
                SyncBoardPreview(dark, LayoutMode.Compact) { GameScreenContent(sampleGuesserRoundState()) }
            }
            snapshot("game-expanded-guesser-round-$theme", 1280, 800, 1f) {
                SyncBoardPreview(dark, LayoutMode.Expanded) { GameScreenContent(sampleGuesserRoundState()) }
            }
            snapshot("game-compact-reveal-$theme", 360, 780, 2f) {
                SyncBoardPreview(dark, LayoutMode.Compact) { GameScreenContent(sampleRevealState()) }
            }
            snapshot("game-expanded-reveal-$theme", 1280, 800, 1f) {
                SyncBoardPreview(dark, LayoutMode.Expanded) { GameScreenContent(sampleRevealState()) }
            }
            snapshot("game-compact-podium-$theme", 360, 780, 2f) {
                SyncBoardPreview(dark, LayoutMode.Compact) { GameScreenContent(samplePodiumState()) }
            }
            snapshot("game-expanded-podium-$theme", 1280, 800, 1f) {
                SyncBoardPreview(dark, LayoutMode.Expanded) { GameScreenContent(samplePodiumState()) }
            }
        }
    }

    @Test
    fun `home screens`() {
        for (dark in listOf(false, true)) {
            val theme = if (dark) "dark" else "light"
            val phone = Graph().homeViewModel()
            snapshot("home-compact-hub-$theme", 390, 844, 2f) { SyncBoardPreview(dark, LayoutMode.Compact) { HomeScreen(phone) } }
            snapshot("home-compact-boards-$theme", 390, 844, 2f) { SyncBoardPreview(dark, LayoutMode.Compact) { BoardsScreen(phone, onBack = {}) } }
            snapshot("home-compact-join-$theme", 390, 844, 2f) { SyncBoardPreview(dark, LayoutMode.Compact) { JoinScreen(phone, onBack = {}) } }
            snapshot("home-compact-connect-ai-$theme", 390, 844, 2f) { SyncBoardPreview(dark, LayoutMode.Compact) { ConnectAiScreenContent(AssistantUiState()) } }
            phone.onAction(HomeAction.OpenHostForm)
            snapshot("home-compact-host-$theme", 390, 844, 2f) { SyncBoardPreview(dark, LayoutMode.Compact) { HomeScreen(phone) } }

            val desktop = Graph().homeViewModel()
            snapshot("home-expanded-hub-$theme", 1280, 800, 1f) { SyncBoardPreview(dark, LayoutMode.Expanded) { HomeScreen(desktop, onConnectAi = {}) } }
            snapshot("home-expanded-boards-$theme", 1280, 800, 1f) { SyncBoardPreview(dark, LayoutMode.Expanded) { BoardsScreen(desktop, onBack = {}) } }
            snapshot("home-expanded-join-$theme", 1280, 800, 1f) { SyncBoardPreview(dark, LayoutMode.Expanded) { JoinScreen(desktop, onBack = {}) } }
            // Connect AI is an overlay route: Home stays drawn behind the side panel.
            snapshot("home-expanded-connect-ai-$theme", 1280, 800, 1f) {
                SyncBoardPreview(dark, LayoutMode.Expanded) {
                    HomeScreen(desktop, onConnectAi = {})
                    ConnectAiScreenContent(AssistantUiState())
                }
            }
            desktop.onAction(HomeAction.OpenHostForm)
            snapshot("home-expanded-host-$theme", 1280, 800, 1f) { SyncBoardPreview(dark, LayoutMode.Expanded) { HomeScreen(desktop) } }
        }
    }

    /** add-theme-palettes: Home and the theme picker in every palette, for visual QA. */
    @Test
    fun `theme palettes`() {
        val hub = sampleHomeStatePopulated()
        for ((name, colors) in AllPalettes) {
            val id = name.lowercase()
            snapshot("palette-$id-home-compact", 390, 844, 2f) {
                SyncBoardPreview(colors.isDark, LayoutMode.Compact, colors) { HomeScreenContent(hub, onOpenSettings = {}) }
            }
            snapshot("palette-$id-home-expanded", 1280, 800, 1f) {
                SyncBoardPreview(colors.isDark, LayoutMode.Expanded, colors) { HomeScreenContent(hub, onConnectAi = {}, onOpenSettings = {}) }
            }
            snapshot("palette-$id-settings", 390, 1700, 2f) {
                SyncBoardPreview(colors.isDark, LayoutMode.Compact, colors) { SettingsScreenContent(sampleSettingsState(dark = colors.isDark)) }
            }
            snapshot("palette-$id-gallery", 1024, 1800, 1f) { SyncBoardPreview(colors.isDark, LayoutMode.Expanded, colors) { ComponentGallery() } }
        }
    }

    /** The redesign-home-blocks states that need fixed sample data rather than a live view model. */
    @Test
    fun `home redesign states`() {
        for (dark in listOf(false, true)) {
            val theme = if (dark) "dark" else "light"
            val first = sampleFirstLaunchState()
            snapshot("home-compact-first-launch-$theme", 390, 844, 2f) { SyncBoardPreview(dark, LayoutMode.Compact) { HomeScreenContent(first) } }
            snapshot("home-expanded-first-launch-$theme", 1280, 800, 1f) { SyncBoardPreview(dark, LayoutMode.Expanded) { HomeScreenContent(first) } }
            val hub = sampleHomeStatePopulated()
            snapshot("settings-compact-$theme", 390, 1700, 2f) {
                SyncBoardPreview(dark, LayoutMode.Compact) { SettingsScreenContent(sampleSettingsState(dark = dark)) }
            }
            snapshot("settings-expanded-$theme", 1280, 1500, 1f) {
                SyncBoardPreview(dark, LayoutMode.Expanded) { SettingsScreenContent(sampleSettingsState(dark = dark, aiOn = true), onOpenConnectAi = {}) }
            }
            snapshot("home-compact-hub-sample-$theme", 390, 844, 2f) {
                SyncBoardPreview(dark, LayoutMode.Compact) { HomeScreenContent(hub, onOpenSettings = {}) }
            }
            snapshot("home-expanded-hub-sample-$theme", 1280, 800, 1f) {
                SyncBoardPreview(dark, LayoutMode.Expanded) { HomeScreenContent(hub, onConnectAi = {}, onOpenSettings = {}) }
            }
            for (kind in HostKind.entries) {
                val name = kind.name.lowercase()
                snapshot("home-compact-host-$name-$theme", 390, 844, 2f) {
                    SyncBoardPreview(dark, LayoutMode.Compact) { HomeScreenContent(sampleHostSheetState(kind, pinEnabled = true)) }
                }
            }
            snapshot("home-compact-quick-find-$theme", 390, 844, 2f) {
                SyncBoardPreview(dark, LayoutMode.Compact) { QuickFind(hub, "o", {}, {}, {}, LayoutMode.Compact) }
            }
            val prompt = PinPromptUi(JoinTarget.Nearby(SessionId("sess-1")), "Physics 2B", pin = "4821")
            snapshot("home-compact-pin-four-$theme", 390, 844, 2f) { SyncBoardPreview(dark, LayoutMode.Compact) { PinPromptFullScreen(prompt) } }
            snapshot("home-compact-pin-wrong-$theme", 390, 844, 2f) {
                SyncBoardPreview(dark, LayoutMode.Compact) { PinPromptFullScreen(prompt.copy(pin = "", wrongPin = true)) }
            }
            val link = JoinLinkUi(HostAddress("192.168.1.24", 8080), JoinLinkPhase.Ready("Physics 2B", 23))
            snapshot("home-compact-join-link-$theme", 390, 844, 2f) { SyncBoardPreview(dark, LayoutMode.Compact) { JoinLinkDialogContent(link) } }
        }
    }

    @Test
    fun `board screens`() {
        for (dark in listOf(false, true)) {
            val theme = if (dark) "dark" else "light"
            val graph = Graph()
            val local = graph.boardViewModel(Route.Board(BoardId("kinematics"), sessionId = null))
            snapshot("board-compact-idle-$theme", 390, 844, 2f) { SyncBoardPreview(dark, LayoutMode.Compact) { graph.board(local) } }
            snapshot("board-expanded-idle-$theme", 1280, 800, 1f) { SyncBoardPreview(dark, LayoutMode.Expanded) { graph.board(local) } }
            local.onAction(BoardAction.SelectTool(Tool.Pen))
            snapshot("board-compact-pen-options-$theme", 390, 844, 2f) { SyncBoardPreview(dark, LayoutMode.Compact) { graph.board(local) } }
            snapshot("board-expanded-pen-options-$theme", 1280, 800, 1f) { SyncBoardPreview(dark, LayoutMode.Expanded) { graph.board(local) } }
            local.onAction(BoardAction.DismissToolOptions)
            local.onAction(BoardAction.SelectTool(Tool.Insert))
            snapshot("board-compact-insert-$theme", 390, 844, 2f) { SyncBoardPreview(dark, LayoutMode.Compact) { graph.board(local) } }
            snapshot("board-expanded-insert-$theme", 1280, 800, 1f) { SyncBoardPreview(dark, LayoutMode.Expanded) { graph.board(local) } }
            local.onAction(BoardAction.DismissToolOptions)
            // The demo's "max height?" label, reopened in the text editor.
            local.onAction(BoardAction.SelectTool(Tool.Select))
            local.onAction(BoardAction.DoubleTapCanvas(Point(350f, 84f), 8f))
            snapshot("board-compact-text-edit-$theme", 390, 844, 2f) { SyncBoardPreview(dark, LayoutMode.Compact) { graph.board(local) } }
            snapshot("board-expanded-text-edit-$theme", 1280, 800, 1f) { SyncBoardPreview(dark, LayoutMode.Expanded) { graph.board(local) } }
            local.onAction(BoardAction.Back)

            val joined = graph.joinedBoard("physics-2b")
            joined.onAction(BoardAction.SelectTool(Tool.Select))
            joined.onAction(BoardAction.TapCanvas(Point(420f, 540f), 8f))
            snapshot("board-compact-selection-$theme", 390, 844, 2f) { SyncBoardPreview(dark, LayoutMode.Compact) { graph.board(joined) } }
            snapshot("board-expanded-selection-$theme", 1280, 800, 1f) { SyncBoardPreview(dark, LayoutMode.Expanded) { graph.board(joined) } }

            val hosted = graph.hostedBoard()
            hosted.onAction(BoardAction.OpenParticipants)
            snapshot("board-expanded-participants-$theme", 1280, 800, 1f, settleMillis = 3_000) { SyncBoardPreview(dark, LayoutMode.Expanded) { graph.board(hosted) } }
            snapshot("board-compact-participants-$theme", 390, 844, 2f) { SyncBoardPreview(dark, LayoutMode.Compact) { graph.board(hosted) } }
            hosted.onAction(BoardAction.ClosePanel)
            hosted.onAction(BoardAction.RequestLeave)
            snapshot("board-compact-end-session-$theme", 390, 844, 2f) { SyncBoardPreview(dark, LayoutMode.Compact) { graph.board(hosted) } }
            hosted.onAction(BoardAction.CancelLeave)

            val viewOnly = graph.joinedBoard("linear-algebra")
            snapshot("board-compact-view-only-$theme", 390, 844, 2f) { SyncBoardPreview(dark, LayoutMode.Compact) { graph.board(viewOnly) } }
            snapshot("board-expanded-view-only-$theme", 1280, 800, 1f) { SyncBoardPreview(dark, LayoutMode.Expanded) { graph.board(viewOnly) } }
        }
    }

    @Test
    fun `moderation screens`() {
        for (dark in listOf(false, true)) {
            val theme = if (dark) "dark" else "light"
            val graph = Graph()
            val hosted = graph.hostedBoard(pin = "4821")
            hosted.onAction(BoardAction.OpenParticipants)
            snapshot("board-expanded-host-moderation-$theme", 1280, 800, 1f, settleMillis = 2_000) { SyncBoardPreview(dark, LayoutMode.Expanded) { graph.board(hosted) } }
            snapshot("board-compact-host-moderation-$theme", 390, 844, 2f) { SyncBoardPreview(dark, LayoutMode.Compact) { graph.board(hosted) } }
            hosted.state.value.peers.firstOrNull { it.role == SessionRole.Student }?.let { hosted.onAction(BoardAction.RequestRemovePeer(it.id)) }
            snapshot("board-compact-remove-dialog-$theme", 390, 844, 2f) { SyncBoardPreview(dark, LayoutMode.Compact) { graph.board(hosted) } }
            hosted.onAction(BoardAction.CancelRemovePeer)
            hosted.onAction(BoardAction.RequestClearBoard)
            snapshot("board-expanded-clear-dialog-$theme", 1280, 800, 1f) { SyncBoardPreview(dark, LayoutMode.Expanded) { graph.board(hosted) } }

            val student = graph.joinedBoard("physics-2b")
            student.onAction(BoardAction.OpenParticipants)
            snapshot("board-compact-student-panel-$theme", 390, 844, 2f) { SyncBoardPreview(dark, LayoutMode.Compact) { graph.board(student) } }
            student.onAction(BoardAction.RequestLeave)
            snapshot("board-compact-student-leave-$theme", 390, 844, 2f) { SyncBoardPreview(dark, LayoutMode.Compact) { graph.board(student) } }

            val ended = graph.endedBoard("calculus-group")
            snapshot("board-compact-session-ended-$theme", 390, 844, 2f) { SyncBoardPreview(dark, LayoutMode.Compact) { graph.board(ended) } }

            val home = graph.homeViewModel()
            home.onAction(HomeAction.Join(SessionId("robotics-club")))
            snapshot("home-compact-pin-prompt-$theme", 390, 844, 2f) { SyncBoardPreview(dark, LayoutMode.Compact) { HomeScreen(home) } }
            snapshot("home-expanded-pin-prompt-$theme", 1280, 800, 1f) { SyncBoardPreview(dark, LayoutMode.Expanded) { HomeScreen(home) } }
        }
    }

    @Test
    fun `media on the board`() {
        for (dark in listOf(false, true)) {
            val theme = if (dark) "dark" else "light"
            val graph = Graph()
            val board = graph.mediaBoard()
            snapshot("board-expanded-media-$theme", 1280, 800, 1f) { SyncBoardPreview(dark, LayoutMode.Expanded) { graph.board(board) } }
            // The card's play control, then its seek bar.
            board.onAction(BoardAction.TapCanvas(Point(72f, 332f), 4f))
            snapshot("board-expanded-sound-playing-$theme", 1280, 800, 1f) { SyncBoardPreview(dark, LayoutMode.Expanded) { graph.board(board) } }
            snapshot("board-compact-sound-playing-$theme", 390, 844, 2f) { SyncBoardPreview(dark, LayoutMode.Compact) { graph.board(board) } }
            board.onAction(BoardAction.SelectTool(Tool.Insert))
            snapshot("board-expanded-media-insert-$theme", 1280, 800, 1f) { SyncBoardPreview(dark, LayoutMode.Expanded) { graph.board(board) } }
            snapshot("board-compact-media-insert-$theme", 390, 844, 2f) { SyncBoardPreview(dark, LayoutMode.Compact) { graph.board(board) } }
        }
    }

    @Test
    fun `stem tools`() {
        for (dark in listOf(false, true)) {
            val theme = if (dark) "dark" else "light"
            val graph = Graph()
            val board = graph.boardViewModel(Route.Board(BoardId("kinematics"), sessionId = null))
            val source = "\\int_0^1 x^2\\,dx = \\frac{1}{3}"
            graph.latex.onAction(LatexEditorAction.TextChanged(source, source.length, source.length))
            graph.grapher.onAction(GrapherAction.AddRow)
            graph.grapher.onAction(GrapherAction.ChangeSource(1, "2x - 1"))
            graph.grapher.onAction(GrapherAction.AddRow)
            graph.grapher.onAction(GrapherAction.ChangeSource(2, "sin(x)"))
            graph.grapher.onAction(GrapherAction.AddRow)
            graph.grapher.onAction(GrapherAction.ChangeSource(3, "x^^2"))

            board.onAction(BoardAction.SelectTool(Tool.Formula))
            snapshot("stem-expanded-latex-$theme", 1280, 800, 1f) { SyncBoardPreview(dark, LayoutMode.Expanded) { graph.board(board) } }
            snapshot("stem-compact-latex-$theme", 390, 844, 2f) { SyncBoardPreview(dark, LayoutMode.Compact) { graph.board(board) } }
            board.onAction(BoardAction.SelectTool(Tool.Graph))
            snapshot("stem-expanded-graph-$theme", 1280, 800, 1f) { SyncBoardPreview(dark, LayoutMode.Expanded) { graph.board(board) } }
            snapshot("stem-compact-graph-$theme", 390, 844, 2f) { SyncBoardPreview(dark, LayoutMode.Compact) { graph.board(board) } }
        }
    }

    /** Task 8.1: resizing across 600dp swaps the chrome but keeps the board, tool and open STEM tool. */
    @Test
    fun `layout switch keeps board state`() {
        val graph = Graph()
        val board = graph.boardViewModel(Route.Board(BoardId("kinematics"), sessionId = null))
        val source = "E = mc^2"
        graph.latex.onAction(LatexEditorAction.TextChanged(source, source.length, source.length))
        board.onAction(BoardAction.SelectTool(Tool.Formula))
        val mode = mutableStateOf(LayoutMode.Expanded)

        val scene = ImageComposeScene(1280, 800, Density(1f)) {
            CompositionLocalProvider(LocalLifecycleOwner provides ResumedOwner) {
                SyncBoardPreview(dark = false, mode.value) { graph.board(board) }
            }
        }
        try {
            settle(scene, "layout-switch-expanded")
            mode.value = LayoutMode.Compact
            settle(scene, "layout-switch-compact")
        } finally {
            scene.close()
        }
        val state = board.state.value
        assertTrue(state.stemTool == StemTool.Formula, "STEM tool closed by the layout switch")
        assertTrue(state.toolbar.active == Tool.Formula, "Active tool lost by the layout switch")
        assertTrue(state.items.isNotEmpty(), "Board content lost by the layout switch")
        assertTrue(graph.latex.state.value.text == source, "LaTeX input lost by the layout switch")
    }

    // region Harness

    private fun settle(scene: ImageComposeScene, name: String) {
        var nanos = 0L
        repeat(20) {
            Snapshot.sendApplyNotifications()
            scene.render(nanos)
            Thread.sleep(FRAME_MILLIS)
            nanos += FRAME_MILLIS * 1_000_000
        }
        scene.render(nanos).encodeToData(EncodedImageFormat.PNG)?.bytes?.let { File(out, "$name.png").writeBytes(it) }
    }

    /** Renders [content] for a while (letting flows, effects and animations settle), then writes a PNG. */
    private fun snapshot(name: String, widthDp: Int, heightDp: Int, scale: Float, settleMillis: Long = 1_200, content: @Composable () -> Unit) {
        val scene = ImageComposeScene((widthDp * scale).toInt(), (heightDp * scale).toInt(), Density(scale)) {
            CompositionLocalProvider(LocalLifecycleOwner provides ResumedOwner, content = content)
        }
        try {
            var nanos = 0L
            val frames = settleMillis / FRAME_MILLIS
            repeat(frames.toInt()) {
                Snapshot.sendApplyNotifications()
                scene.render(nanos)
                Thread.sleep(FRAME_MILLIS)
                nanos += FRAME_MILLIS * 1_000_000
            }
            Snapshot.sendApplyNotifications()
            val png = scene.render(nanos).encodeToData(EncodedImageFormat.PNG)?.bytes
            assertTrue(png != null && png.isNotEmpty(), "Empty render for $name")
            File(out, "$name.png").writeBytes(png)
        } finally {
            scene.close()
        }
    }

    private object ResumedOwner : LifecycleOwner {
        override val lifecycle: Lifecycle = LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }
    }

    /** The same wiring as AppGraph, with fast fakes, so each test gets a fresh app. */
    private class Graph {
        private val now = { System.currentTimeMillis() }
        val navigator = Navigator()
        private val devices = FakeDeviceRepository("Abderrahmane's ThinkPad")
        private val boards = InMemoryBoardRepository(now)
        private val files = JsonBoardFileCodec()
        val sessions = FakeSessionRepository(
            devices, now, FakeSessionRepository.Timing(hostStartMillis = 0, studentJoinEveryMillis = 300, dropAfterMillis = Long.MAX_VALUE / 4), boards = boards,
        )
        val assets = InMemoryAssetStore()
        private val addItem = AddItemUseCase(boards, assets = assets)
        private val validate = ValidateLatexUseCase()
        private val parse = ParseExpressionUseCase()

        val latex = LatexEditorViewModel(validate, InsertFormulaUseCase(validate, addItem))
        val grapher = GrapherViewModel(parse, InsertGraphUseCase(parse, addItem))

        fun homeViewModel() = HomeViewModel(
            ObserveNearbySessionsUseCase(FakeDiscoveryRepository(stepMillis = 0)),
            ObserveBoardsUseCase(boards),
            GetLocalDeviceUseCase(devices),
            HostSessionUseCase(sessions, boards),
            JoinSessionUseCase(sessions),
            JoinByAddressUseCase(sessions),
            PreviewHostUseCase(sessions),
            CreateBoardUseCase(boards),
            LibraryUseCases(
                RenameBoardUseCase(boards), DuplicateBoardUseCase(boards), DeleteBoardUseCase(boards),
                ExportBoardUseCase(files, boards), ImportBoardUseCase(files, boards),
            ),
            navigator,
        )

        fun boardViewModel(route: Route.Board) = BoardViewModel(
            route,
            BoardUseCases(
                ObserveBoardUseCase(boards), ObserveBoardSessionUseCase(sessions), addItem, UpdateItemUseCase(boards),
                DeleteItemUseCase(boards), DuplicateItemUseCase(addItem), ReorderItemUseCase(boards), EraseItemsUseCase(boards),
                ApplyEditUseCase(boards), SetPeerDrawingPermissionUseCase(sessions), LeaveSessionUseCase(sessions),
                FlushBoardsUseCase(NoAutosave), ObserveLiveStrokesUseCase(sessions), SendLiveEventUseCase(sessions),
                ObserveSessionNoticesUseCase(sessions),
                importMedia = ImportMediaUseCase(assets, PlatformImageProcessor(), addItem, sounds = PlatformSoundProbe()),
                assets = assets,
                // Silent: always 0:42 into a 3:10 clip.
                soundPlayer = FakeSoundPlayer().apply { durationMillis = 190_000; positionMillis = 42_000 },
                moderation = ModerationUseCases(
                    SetEveryoneCanDrawUseCase(sessions), RemovePeerUseCase(sessions), ClearBoardUseCase(sessions), SaveSessionCopyUseCase(boards, boards),
                ),
            ),
            navigator,
        )

        /** A board with a picture, a picture still downloading, and a sound card. */
        fun mediaBoard(): BoardViewModel = runBlocking {
            val photo = assets.put(gradientPng(), MediaType.Png)
            val clip = assets.put(SAMPLE_WAV, MediaType.Wav)
            val absent = AssetId.of(byteArrayOf(1))
            val items = listOf(
                ImageItem(ItemId("photo"), photo, Bounds(40f, 60f, 340f, 260f)),
                ImageItem(ItemId("pending"), absent, Bounds(380f, 60f, 580f, 200f)),
                SoundItem(ItemId("clip"), clip, "Lecture intro", Bounds(40f, 300f, 300f, 364f), InkColor.Blue, durationMillis = 190_000),
            )
            val id = boards.importBoard(BoardTitle.parse("Media").getOrThrow(), items)
            boardViewModel(Route.Board(id, sessionId = null))
        }

        fun joinedBoard(id: String): BoardViewModel {
            val session = runBlocking { sessions.join(SessionId(id)).getOrThrow() }
            return boardViewModel(Route.Board(session.boardId, session.id))
        }

        fun hostedBoard(pin: String? = null): BoardViewModel {
            val session = runBlocking { HostSessionUseCase(sessions, boards)("Physics 2B", studentsCanDraw = true, boardId = BoardId("kinematics"), pin = pin).getOrThrow() }
            return boardViewModel(Route.Board(session.boardId, session.id))
        }

        /** A joined board whose host ended the session: view only, with the "Save a copy" banner. */
        fun endedBoard(id: String): BoardViewModel {
            val session = runBlocking { sessions.join(SessionId(id)).getOrThrow() }
            sessions.setReadOnlyReason(session.id, ReadOnlyReason.HostGone)
            return boardViewModel(Route.Board(session.boardId, session.id))
        }

        @Composable
        fun board(viewModel: BoardViewModel) = BoardScreen(viewModel, { latex }, { grapher })
    }

    private companion object {
        const val FRAME_MILLIS = 50L
        val SAMPLE_WAV = "RIFF".encodeToByteArray() + byteArrayOf(36, 0, 0, 0) + "WAVE".encodeToByteArray() + ByteArray(32)

        /** A 300 × 200 picture of sky, sun and ground, so the screenshot shows a real image. */
        fun gradientPng(): ByteArray {
            val surface = Surface.makeRasterN32Premul(300, 200)
            val canvas = surface.canvas
            canvas.drawRect(SkRect.makeWH(300f, 200f), Paint().apply { color = 0xFF90CAF9.toInt() })
            canvas.drawCircle(220f, 60f, 32f, Paint().apply { color = 0xFFFFC107.toInt() })
            canvas.drawRect(SkRect.makeXYWH(0f, 140f, 300f, 60f), Paint().apply { color = 0xFF66BB6A.toInt() })
            return surface.makeImageSnapshot().encodeToData(EncodedImageFormat.PNG)!!.bytes
        }
    }

    // endregion
}
