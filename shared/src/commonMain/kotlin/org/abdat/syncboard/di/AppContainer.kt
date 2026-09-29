@file:OptIn(ExperimentalTime::class)

package org.abdat.syncboard.di

import org.abdat.syncboard.data.fake.FakeDeviceRepository
import org.abdat.syncboard.data.fake.FakeDiscoveryRepository
import org.abdat.syncboard.data.fake.FakeSessionRepository
import org.abdat.syncboard.data.fake.InMemoryBoardRepository
import org.abdat.syncboard.domain.repository.BoardRepository
import org.abdat.syncboard.domain.repository.DeviceRepository
import org.abdat.syncboard.domain.repository.DiscoveryRepository
import org.abdat.syncboard.domain.repository.SessionRepository
import org.abdat.syncboard.domain.usecase.AddItemUseCase
import org.abdat.syncboard.domain.usecase.ApplyEditUseCase
import org.abdat.syncboard.domain.usecase.CreateBoardUseCase
import org.abdat.syncboard.domain.usecase.DeleteItemUseCase
import org.abdat.syncboard.domain.usecase.DuplicateItemUseCase
import org.abdat.syncboard.domain.usecase.EraseItemsUseCase
import org.abdat.syncboard.domain.usecase.GetLocalDeviceUseCase
import org.abdat.syncboard.domain.usecase.HostSessionUseCase
import org.abdat.syncboard.domain.usecase.InsertFormulaUseCase
import org.abdat.syncboard.domain.usecase.InsertGraphUseCase
import org.abdat.syncboard.domain.usecase.JoinByAddressUseCase
import org.abdat.syncboard.domain.usecase.JoinSessionUseCase
import org.abdat.syncboard.domain.usecase.LeaveSessionUseCase
import org.abdat.syncboard.domain.usecase.ObserveBoardSessionUseCase
import org.abdat.syncboard.domain.usecase.ObserveBoardUseCase
import org.abdat.syncboard.domain.usecase.ObserveBoardsUseCase
import org.abdat.syncboard.domain.usecase.ObserveNearbySessionsUseCase
import org.abdat.syncboard.domain.usecase.ParseExpressionUseCase
import org.abdat.syncboard.domain.usecase.ReorderItemUseCase
import org.abdat.syncboard.domain.usecase.SetPeerDrawingPermissionUseCase
import org.abdat.syncboard.domain.usecase.UpdateItemUseCase
import org.abdat.syncboard.domain.usecase.ValidateLatexUseCase
import org.abdat.syncboard.presentation.board.BoardUseCases
import org.abdat.syncboard.presentation.board.BoardViewModel
import org.abdat.syncboard.presentation.home.HomeViewModel
import org.abdat.syncboard.presentation.navigation.Navigator
import org.abdat.syncboard.presentation.navigation.Route
import org.abdat.syncboard.presentation.stem.GrapherViewModel
import org.abdat.syncboard.presentation.stem.LatexEditorViewModel
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/**
 * Composition root (manual DI). The only place that knows which adapter implements each port;
 * swapping the fakes for mDNS/Ktor/Room later touches this file and the data layer only.
 */
class AppContainer(deviceName: String) {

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
