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
import org.abdat.syncboard.session.application.ObserveBoardSessionUseCase
import org.abdat.syncboard.session.application.SetPeerDrawingPermissionUseCase
import org.abdat.syncboard.session.data.FakeDeviceRepository
import org.abdat.syncboard.session.data.FakeSessionRepository

@OptIn(ExperimentalCoroutinesApi::class)
class BoardViewModelTest {

    private val boards = InMemoryBoardRepository(now = { 0L }, seed = false)
    private val sessions = FakeSessionRepository(
        FakeDeviceRepository("Test device"),
        now = { 0L },
        FakeSessionRepository.Timing(dropAfterMillis = 1_000_000_000),
    )
    private val navigator = Navigator()
    private val autosave = CountingAutosave()
    private val stroke = listOf(Point(0f, 0f), Point(10f, 10f))

    /** Clearing the store cancels viewModelScope, which stops the session simulation loops. */
    private val store = ViewModelStore()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @AfterTest
    fun tearDown() {
        store.clear()
        Dispatchers.resetMain()
    }

    private fun TestScope.viewModel(route: Route.Board = Route.Board(BoardId("t"), null)): BoardViewModel {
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
            flushBoards = FlushBoardsUseCase(autosave),
        )
        val viewModel = ViewModelProvider.create(store, viewModelFactory { initializer { BoardViewModel(route, useCases, navigator) } })[BoardViewModel::class]
        backgroundScope.launch { viewModel.state.collect {} }
        runCurrent()
        return viewModel
    }

    private fun BoardViewModel.act(vararg actions: BoardAction) = actions.forEach(::onAction)

    @Test
    fun `leaving the board saves before navigating back`() = runTest {
        navigator.navigate(Route.Board(BoardId("t"), null))
        val viewModel = viewModel()
        viewModel.act(BoardAction.StrokeDrawn(stroke), BoardAction.RequestLeave)
        runCurrent()
        assertEquals(1, autosave.flushes)
        assertEquals(listOf<Route>(Route.Home), navigator.backStack.value)
    }

    @Test
    fun `a stroke uses the current ink and width`() = runTest {
        val viewModel = viewModel()
        viewModel.act(BoardAction.SetInk(InkColor.Red), BoardAction.SetStrokeWidth(StrokeWidth.Bold), BoardAction.StrokeDrawn(stroke))
        runCurrent()
        val item = assertIs<FreehandStroke>(viewModel.state.value.items.single())
        assertEquals(InkColor.Red, item.ink)
        assertEquals(StrokeWidth.Bold, item.width)
        assertTrue(viewModel.state.value.toolbar.canUndo)
    }

    @Test
    fun `undo and redo a stroke`() = runTest {
        val viewModel = viewModel()
        viewModel.onAction(BoardAction.StrokeDrawn(stroke))
        runCurrent()
        viewModel.onAction(BoardAction.Undo)
        runCurrent()
        assertTrue(viewModel.state.value.items.isEmpty())
        assertTrue(viewModel.state.value.toolbar.canRedo)
        viewModel.onAction(BoardAction.Redo)
        runCurrent()
        assertEquals(1, viewModel.state.value.items.size)
        assertFalse(viewModel.state.value.toolbar.canRedo)
    }

    @Test
    fun `tapping the active tool again toggles its options`() = runTest {
        val viewModel = viewModel()
        viewModel.act(BoardAction.SelectTool(Tool.Select), BoardAction.SelectTool(Tool.Pen))
        runCurrent()
        assertFalse(viewModel.state.value.isToolOptionsOpen)
        viewModel.onAction(BoardAction.SelectTool(Tool.Pen))
        runCurrent()
        assertTrue(viewModel.state.value.isToolOptionsOpen)
        viewModel.onAction(BoardAction.SelectTool(Tool.Pen))
        runCurrent()
        assertFalse(viewModel.state.value.isToolOptionsOpen)
    }

    @Test
    fun `closing a STEM tool restores the previous tool`() = runTest {
        val viewModel = viewModel()
        viewModel.act(BoardAction.SelectTool(Tool.Eraser), BoardAction.SelectTool(Tool.Formula))
        runCurrent()
        assertEquals(StemTool.Formula, viewModel.state.value.stemTool)
        viewModel.onAction(BoardAction.CloseStemTool)
        runCurrent()
        assertNull(viewModel.state.value.stemTool)
        assertEquals(Tool.Eraser, viewModel.state.value.toolbar.active)
    }

    @Test
    fun `back closes the tool options first`() = runTest {
        val viewModel = viewModel()
        viewModel.onAction(BoardAction.SelectTool(Tool.Pen))
        runCurrent()
        assertTrue(viewModel.state.value.isToolOptionsOpen)
        viewModel.onAction(BoardAction.Back)
        runCurrent()
        assertFalse(viewModel.state.value.isToolOptionsOpen)
        assertEquals(Route.Home, navigator.current)
    }

    @Test
    fun `back closes STEM tool - then panel - then selection`() = runTest {
        val viewModel = viewModel()
        viewModel.onAction(BoardAction.StrokeDrawn(stroke))
        runCurrent()
        viewModel.act(
            BoardAction.SelectTool(Tool.Select),
            BoardAction.TapCanvas(Point(5f, 5f), slop = 4f),
            BoardAction.SelectTool(Tool.Formula),
            BoardAction.OpenParticipants,
        )
        runCurrent()
        with(viewModel.state.value) {
            assertEquals(StemTool.Formula, stemTool)
            assertEquals(BoardPanel.Participants, panel)
            assertTrue(selection != null)
        }
        viewModel.onAction(BoardAction.Back)
        runCurrent()
        assertNull(viewModel.state.value.stemTool)
        assertEquals(BoardPanel.Participants, viewModel.state.value.panel)
        viewModel.onAction(BoardAction.Back)
        runCurrent()
        assertNull(viewModel.state.value.panel)
        assertTrue(viewModel.state.value.selection != null)
        viewModel.onAction(BoardAction.Back)
        runCurrent()
        assertNull(viewModel.state.value.selection)
    }

    @Test
    fun `tapping with Select selects the item under the pointer`() = runTest {
        val viewModel = viewModel()
        viewModel.onAction(BoardAction.StrokeDrawn(stroke))
        runCurrent()
        viewModel.act(BoardAction.SelectTool(Tool.Select), BoardAction.TapCanvas(Point(5f, 5f), slop = 4f))
        runCurrent()
        assertEquals(viewModel.state.value.items.single(), viewModel.state.value.selection)
        viewModel.onAction(BoardAction.TapCanvas(Point(500f, 500f), slop = 4f))
        runCurrent()
        assertNull(viewModel.state.value.selection)
    }

    @Test
    fun `a move is one undoable change`() = runTest {
        val viewModel = viewModel()
        viewModel.onAction(BoardAction.StrokeDrawn(stroke))
        runCurrent()
        viewModel.act(BoardAction.SelectTool(Tool.Select), BoardAction.TapCanvas(Point(5f, 5f), slop = 4f))
        runCurrent()
        val original = viewModel.state.value.items.single().bounds
        viewModel.act(
            BoardAction.TransformSelection(ItemTransform.Move(5f, 0f)),
            BoardAction.TransformSelection(ItemTransform.Move(5f, 0f)),
            BoardAction.TransformFinished,
        )
        runCurrent()
        assertEquals(original.translate(10f, 0f), viewModel.state.value.items.single().bounds)
        viewModel.onAction(BoardAction.Undo)
        runCurrent()
        assertEquals(original, viewModel.state.value.items.single().bounds)
    }

    @Test
    fun `a view-only student cannot draw or pick drawing tools`() = runTest {
        val session = sessions.join(SessionId("linear-algebra")).getOrThrow()
        val viewModel = viewModel(Route.Board(session.boardId, session.id))
        advanceTimeBy(50)
        runCurrent()
        assertFalse(viewModel.state.value.canEdit)
        assertFalse(viewModel.state.value.toolbar.isEnabled(Tool.Pen))

        viewModel.onAction(BoardAction.StrokeDrawn(stroke))
        runCurrent()
        assertTrue(viewModel.state.value.items.isEmpty())

        viewModel.act(BoardAction.SelectTool(Tool.Select), BoardAction.SelectTool(Tool.Pen))
        runCurrent()
        assertEquals(Tool.Select, viewModel.state.value.toolbar.active)
        store.clear()
    }
}
