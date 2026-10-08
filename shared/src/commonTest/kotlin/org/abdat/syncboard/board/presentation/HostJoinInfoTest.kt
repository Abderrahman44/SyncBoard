package org.abdat.syncboard.board.presentation

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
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
import org.abdat.syncboard.app.navigation.Navigator
import org.abdat.syncboard.app.navigation.Route
import org.abdat.syncboard.board.application.AddItemUseCase
import org.abdat.syncboard.board.application.ApplyEditUseCase
import org.abdat.syncboard.board.application.DeleteItemUseCase
import org.abdat.syncboard.board.application.DuplicateItemUseCase
import org.abdat.syncboard.board.application.EraseItemsUseCase
import org.abdat.syncboard.board.application.FlushBoardsUseCase
import org.abdat.syncboard.board.application.ObserveBoardUseCase
import org.abdat.syncboard.board.application.ReorderItemUseCase
import org.abdat.syncboard.board.application.UpdateItemUseCase
import org.abdat.syncboard.board.data.InMemoryBoardRepository
import org.abdat.syncboard.board.domain.FreehandStroke
import org.abdat.syncboard.board.domain.StrokeWidth
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.InkColor
import org.abdat.syncboard.kernel.Point
import org.abdat.syncboard.kernel.SessionId
import org.abdat.syncboard.session.application.LeaveSessionUseCase
import org.abdat.syncboard.session.application.SendLiveEventUseCase
import org.abdat.syncboard.session.application.ObserveSessionNoticesUseCase
import org.abdat.syncboard.session.application.ObserveLiveStrokesUseCase
import org.abdat.syncboard.session.application.ObserveBoardSessionUseCase
import org.abdat.syncboard.session.application.SetPeerDrawingPermissionUseCase
import org.abdat.syncboard.session.data.FakeDeviceRepository
import org.abdat.syncboard.session.data.FakeSessionRepository
import org.abdat.syncboard.session.domain.SessionNotice
import org.abdat.syncboard.session.domain.ReadOnlyReason
import org.abdat.syncboard.session.domain.LiveEvent
import org.abdat.syncboard.session.domain.ErrorCode
import kotlinx.coroutines.async
import org.abdat.syncboard.discovery.domain.JoinLink
import org.abdat.syncboard.kernel.HostAddress
import org.abdat.syncboard.session.domain.SessionName

/** The host's join info opens by itself, carries the QR link, and hints at the firewall after a minute alone (task 8.3). */
@OptIn(ExperimentalCoroutinesApi::class)
class HostJoinInfoTest {

    private val boards = InMemoryBoardRepository(now = { 0L }, seed = false)

    /** Students would join every 2.5 s by default; here they join only when a test says so. */
    private val sessions = FakeSessionRepository(
        FakeDeviceRepository("Test device"),
        now = { 0L },
        FakeSessionRepository.Timing(studentJoinEveryMillis = 90_000, dropAfterMillis = 1_000_000_000),
    )
    private val navigator = Navigator()
    private val store = ViewModelStore()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @AfterTest
    fun tearDown() {
        store.clear()
        Dispatchers.resetMain()
    }

    private fun TestScope.viewModel(route: Route.Board): BoardViewModel {
        val addItem = AddItemUseCase(boards)
        val useCases = BoardUseCases(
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
            flushBoards = FlushBoardsUseCase(CountingAutosave()),
            observeLiveStrokes = ObserveLiveStrokesUseCase(sessions),
            sendLiveEvent = SendLiveEventUseCase(sessions),
            observeNotices = ObserveSessionNoticesUseCase(sessions),
        )
        val viewModel = ViewModelProvider.create(store, viewModelFactory { initializer { BoardViewModel(route, useCases, navigator) } })[BoardViewModel::class]
        backgroundScope.launch { viewModel.state.collect {} }
        runCurrent()
        return viewModel
    }

    private fun hostTest(block: suspend TestScope.(BoardViewModel) -> Unit) = runTest {
        try {
            val board = boards.createBoard(org.abdat.syncboard.board.domain.BoardTitle.UNTITLED)
            val session = async { sessions.host(SessionName.parse("Physics 2B").getOrThrow(), studentsCanDraw = true, boardId = board) }
            advanceTimeBy(500); runCurrent()
            val hosted = session.await().getOrThrow()
            block(viewModel(Route.Board(hosted.boardId, hosted.id)))
        } finally {
            store.clear()
        }
    }

    @Test
    fun `hosting opens the join info with the qr link`() = hostTest { vm ->
        val state = vm.state.value
        assertEquals(BoardPanel.Participants, state.panel)
        assertEquals(JoinLink(HostAddress("192.168.1.24", 8080), SessionName.parse("Physics 2B").getOrThrow()).toUri(), state.joinLink)
        assertFalse(state.showFirewallHint)
    }

    @Test
    fun `the firewall hint appears after a minute alone and goes when a student joins`() = hostTest { vm ->
        advanceTimeBy(59_000); runCurrent()
        assertFalse(vm.state.value.showFirewallHint, "not before 60 s")
        advanceTimeBy(1_500); runCurrent()
        assertTrue(vm.state.value.showFirewallHint)
        advanceTimeBy(30_000); runCurrent() // the fake's first student arrives at 90 s
        assertFalse(vm.state.value.showFirewallHint)
    }

    @Test
    fun `a student never sees the join info open or the qr link`() = runTest {
        try {
            val joined = sessions.join(org.abdat.syncboard.session.data.FakeLan.sessions.first().session.id).getOrThrow()
            val vm = viewModel(Route.Board(joined.boardId, joined.id))
            advanceTimeBy(61_000); runCurrent()
            assertNull(vm.state.value.panel)
            assertNull(vm.state.value.joinLink)
            assertFalse(vm.state.value.showFirewallHint)
        } finally {
            store.clear()
        }
    }
}
