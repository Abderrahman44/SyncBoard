package org.abdat.syncboard.presentation.home

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.abdat.syncboard.data.fake.FakeDeviceRepository
import org.abdat.syncboard.data.fake.FakeDiscoveryRepository
import org.abdat.syncboard.data.fake.FakeSessionRepository
import org.abdat.syncboard.data.fake.InMemoryBoardRepository
import org.abdat.syncboard.domain.model.BoardId
import org.abdat.syncboard.domain.model.SessionId
import org.abdat.syncboard.domain.usecase.CreateBoardUseCase
import org.abdat.syncboard.domain.usecase.GetLocalDeviceUseCase
import org.abdat.syncboard.domain.usecase.HostSessionUseCase
import org.abdat.syncboard.domain.usecase.JoinByAddressUseCase
import org.abdat.syncboard.domain.usecase.JoinSessionUseCase
import org.abdat.syncboard.domain.usecase.ObserveBoardsUseCase
import org.abdat.syncboard.domain.usecase.ObserveNearbySessionsUseCase
import org.abdat.syncboard.presentation.navigation.Navigator
import org.abdat.syncboard.presentation.navigation.Route
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {

    private val navigator = Navigator()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.viewModel(): HomeViewModel {
        val devices = FakeDeviceRepository("Test device")
        val boards = InMemoryBoardRepository(now = { 0L })
        val sessions = FakeSessionRepository(devices, now = { 0L }, FakeSessionRepository.Timing(dropAfterMillis = 1_000_000_000))
        val viewModel = HomeViewModel(
            observeNearbySessions = ObserveNearbySessionsUseCase(FakeDiscoveryRepository(stepMillis = 10)),
            observeBoards = ObserveBoardsUseCase(boards),
            getLocalDevice = GetLocalDeviceUseCase(devices),
            hostSession = HostSessionUseCase(sessions, boards),
            joinSession = JoinSessionUseCase(sessions),
            joinByAddress = JoinByAddressUseCase(sessions),
            createBoard = CreateBoardUseCase(boards),
            navigator = navigator,
        )
        backgroundScope.launch { viewModel.state.collect {} }
        return viewModel
    }

    @Test
    fun `nearby sessions appear as discovery finds them`() = runTest {
        val viewModel = viewModel()
        advanceTimeBy(100)
        runCurrent()
        assertEquals(4, viewModel.state.value.sessions.size)
        assertEquals(false, viewModel.state.value.scanFoundNothing)
    }

    @Test
    fun `joining an unreachable host fails inline and stays on Home`() = runTest {
        val viewModel = viewModel()
        advanceTimeBy(100)
        viewModel.onAction(HomeAction.Join(SessionId("chemistry-lab")))
        runCurrent()
        assertEquals(JoinStatus.Connecting, status(viewModel, "chemistry-lab"))
        advanceTimeBy(1_500)
        runCurrent()
        assertEquals(JoinStatus.Failed, status(viewModel, "chemistry-lab"))
        assertEquals(Route.Home, navigator.current)
    }

    @Test
    fun `manual join rejects a malformed address`() = runTest {
        val viewModel = viewModel()
        viewModel.onAction(HomeAction.OpenManualJoin)
        viewModel.onAction(HomeAction.ManualAddressChanged("192.168.1."))
        viewModel.onAction(HomeAction.SubmitManualAddress)
        runCurrent()
        assertEquals(ManualJoinError.InvalidFormat, viewModel.state.value.manualJoin.error)
        assertEquals(Route.Home, navigator.current)
    }

    @Test
    fun `hosting with a blank name shows an inline error`() = runTest {
        val viewModel = viewModel()
        viewModel.onAction(HomeAction.OpenHostForm)
        viewModel.onAction(HomeAction.HostNameChanged(" "))
        viewModel.onAction(HomeAction.StartHosting)
        runCurrent()
        assertEquals(HostNameError.Blank, viewModel.state.value.hostForm?.nameError)
    }

    @Test
    fun `hosting opens the board of the new session`() = runTest {
        val viewModel = viewModel()
        viewModel.onAction(HomeAction.OpenHostForm)
        viewModel.onAction(HomeAction.HostNameChanged("Physics 2B"))
        viewModel.onAction(HomeAction.StartHosting)
        advanceTimeBy(1_000)
        runCurrent()
        assertNotNull(assertIs<Route.Board>(navigator.current).sessionId)
        assertNull(viewModel.state.value.hostForm)
    }

    @Test
    fun `opening a saved board is local only`() = runTest {
        val viewModel = viewModel()
        viewModel.onAction(HomeAction.OpenBoard(BoardId("kinematics")))
        assertEquals(Route.Board(BoardId("kinematics"), sessionId = null), navigator.current)
    }

    private fun status(viewModel: HomeViewModel, id: String) =
        viewModel.state.value.sessions.first { it.session.id == SessionId(id) }.status
}
