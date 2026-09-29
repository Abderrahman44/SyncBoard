@file:OptIn(ExperimentalTime::class)

package org.abdat.syncboard.app.di

import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import org.abdat.syncboard.app.navigation.Navigator
import org.abdat.syncboard.app.navigation.Route
import org.abdat.syncboard.board.application.AddItemUseCase
import org.abdat.syncboard.board.application.ApplyEditUseCase
import org.abdat.syncboard.board.application.BoardRepository
import org.abdat.syncboard.board.application.CreateBoardUseCase
import org.abdat.syncboard.board.application.DeleteItemUseCase
import org.abdat.syncboard.board.application.DuplicateItemUseCase
import org.abdat.syncboard.board.application.EraseItemsUseCase
import org.abdat.syncboard.board.application.ObserveBoardUseCase
import org.abdat.syncboard.board.application.ObserveBoardsUseCase
import org.abdat.syncboard.board.application.ReorderItemUseCase
import org.abdat.syncboard.board.application.UpdateItemUseCase
import org.abdat.syncboard.board.data.InMemoryBoardRepository
import org.abdat.syncboard.board.presentation.BoardUseCases
import org.abdat.syncboard.board.presentation.BoardViewModel
import org.abdat.syncboard.discovery.application.DiscoveryRepository
import org.abdat.syncboard.discovery.application.ObserveNearbySessionsUseCase
import org.abdat.syncboard.discovery.data.FakeDiscoveryRepository
import org.abdat.syncboard.grapher.application.InsertGraphUseCase
import org.abdat.syncboard.grapher.application.ParseExpressionUseCase
import org.abdat.syncboard.grapher.presentation.GrapherViewModel
import org.abdat.syncboard.home.presentation.HomeViewModel
import org.abdat.syncboard.latex.application.InsertFormulaUseCase
import org.abdat.syncboard.latex.application.ValidateLatexUseCase
import org.abdat.syncboard.latex.presentation.LatexEditorViewModel
import org.abdat.syncboard.session.application.DeviceRepository
import org.abdat.syncboard.session.application.GetLocalDeviceUseCase
import org.abdat.syncboard.session.application.HostSessionUseCase
import org.abdat.syncboard.session.application.JoinByAddressUseCase
import org.abdat.syncboard.session.application.JoinSessionUseCase
import org.abdat.syncboard.session.application.LeaveSessionUseCase
import org.abdat.syncboard.session.application.ObserveBoardSessionUseCase
import org.abdat.syncboard.session.application.SessionRepository
import org.abdat.syncboard.session.application.SetPeerDrawingPermissionUseCase
import org.abdat.syncboard.session.data.FakeDeviceRepository
import org.abdat.syncboard.session.data.FakeSessionRepository

/**
 * Composition root (manual DI). The only place that knows which adapter implements each port;
 * swapping the fakes for mDNS, Ktor and SQLDelight later touches this file and each feature's `data` package only.
 */
class AppGraph(deviceName: String) {

    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() }

    val navigator = Navigator()

    // Data layer
    private val devices: DeviceRepository = FakeDeviceRepository(deviceName)
    private val boards: BoardRepository = InMemoryBoardRepository(now)
    private val sessions: SessionRepository = FakeSessionRepository(devices, now)
    private val discovery: DiscoveryRepository = FakeDiscoveryRepository()

    // Domain layer
    private val addItem = AddItemUseCase(boards)
    private val validateLatex = ValidateLatexUseCase()
    private val parseExpression = ParseExpressionUseCase()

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
    )

    // Presentation layer factories
    fun homeViewModel() = HomeViewModel(
        observeNearbySessions = ObserveNearbySessionsUseCase(discovery),
        observeBoards = ObserveBoardsUseCase(boards),
        getLocalDevice = GetLocalDeviceUseCase(devices),
        hostSession = HostSessionUseCase(sessions, boards),
        joinSession = JoinSessionUseCase(sessions),
        joinByAddress = JoinByAddressUseCase(sessions),
        createBoard = CreateBoardUseCase(boards),
        navigator = navigator,
    )

    fun boardViewModel(route: Route.Board) = BoardViewModel(route, boardUseCases, navigator)

    fun latexEditorViewModel() = LatexEditorViewModel(validateLatex, InsertFormulaUseCase(validateLatex, addItem))

    fun grapherViewModel() = GrapherViewModel(parseExpression, InsertGraphUseCase(parseExpression, addItem))
}
