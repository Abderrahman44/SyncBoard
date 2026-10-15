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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.abdat.syncboard.app.navigation.Navigator
import org.abdat.syncboard.app.navigation.Route
import org.abdat.syncboard.assistant.application.ActiveBoard
import org.abdat.syncboard.assistant.application.AiEditJournal
import org.abdat.syncboard.assistant.application.AiGuard
import org.abdat.syncboard.assistant.application.AssistantScreenLink
import org.abdat.syncboard.assistant.application.BoardTools
import org.abdat.syncboard.assistant.application.ItemMeasurer
import org.abdat.syncboard.assistant.domain.AiPolicy
import org.abdat.syncboard.assistant.domain.ItemSpec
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
import org.abdat.syncboard.board.domain.CanvasItem
import org.abdat.syncboard.grapher.application.ParseExpressionUseCase
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.Point
import org.abdat.syncboard.latex.application.ValidateLatexUseCase
import org.abdat.syncboard.session.application.LeaveSessionUseCase
import org.abdat.syncboard.session.application.ObserveBoardSessionUseCase
import org.abdat.syncboard.session.application.ObserveLiveStrokesUseCase
import org.abdat.syncboard.session.application.ObserveSessionNoticesUseCase
import org.abdat.syncboard.session.application.SendLiveEventUseCase
import org.abdat.syncboard.session.application.SetPeerDrawingPermissionUseCase
import org.abdat.syncboard.session.data.FakeDeviceRepository
import org.abdat.syncboard.session.data.FakeSessionRepository

/** AI edits in the open board's undo history (board-undo spec delta, task 4.4). */
@OptIn(ExperimentalCoroutinesApi::class)
class AiUndoTest {

    private var clock = 0L
    private val board = BoardId("t")
    private val boards = InMemoryBoardRepository(now = { 0L }, seed = false)
    private val sessions = FakeSessionRepository(FakeDeviceRepository("Test device"), now = { 0L }, boards = boards)
    private val policy = AiPolicy()
    private val journal = AiEditJournal(policy) { clock }
    private val store = ViewModelStore()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @AfterTest
    fun tearDown() {
        store.clear()
        Dispatchers.resetMain()
    }

    private class Harness(val viewModel: BoardViewModel, val tools: BoardTools)

    private fun TestScope.open(): Harness {
        val active = ActiveBoard(sessions, backgroundScope)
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
            screenLink = AssistantScreenLink(active, journal),
        )
        val viewModel = ViewModelProvider.create(store, viewModelFactory {
            initializer { BoardViewModel(Route.Board(board, null), useCases, Navigator()) }
        })[BoardViewModel::class]
        backgroundScope.launch { viewModel.state.collect {} }
        val tools = BoardTools(
            targets = active::target,
            observeBoard = ObserveBoardUseCase(boards),
            addItem = addItem,
            updateItem = UpdateItemUseCase(boards),
            deleteItem = DeleteItemUseCase(boards),
            validateLatex = ValidateLatexUseCase(),
            parseExpression = ParseExpressionUseCase(),
            measurer = ItemMeasurer.Estimating,
            guard = AiGuard(policy) { clock },
            journal = journal,
            policy = policy,
        )
        runCurrent()
        return Harness(viewModel, tools)
    }

    private suspend fun items(): List<CanvasItem> = boards.observeBoard(board).first().items

    private fun TestScope.undo(h: Harness) {
        h.viewModel.onAction(BoardAction.Undo)
        runCurrent()
    }

    private fun latex(source: String) = ItemSpec.Latex(source, 0.0, 0.0)

    @Test
    fun `one undo removes an AI formula`() = runTest {
        val h = open()
        assertFalse(h.tools.add(latex("x^2")).isError)
        runCurrent()
        assertEquals(1, items().size)
        undo(h)
        assertEquals(emptyList(), items())
    }

    @Test
    fun `a worked example made within seconds is undone at once`() = runTest {
        val h = open()
        h.tools.add(ItemSpec.Text("Integration by parts", 0.0, 0.0))
        listOf("u = x", "dv = e^x dx", "x e^x - e^x + C").forEach {
            clock += 1_000
            h.tools.add(latex(it))
        }
        runCurrent()
        assertEquals(4, items().size)
        undo(h)
        assertEquals(emptyList(), items())
    }

    @Test
    fun `answers ten seconds apart are separate steps`() = runTest {
        val h = open()
        h.tools.add(latex("x^2"))
        clock += 10_000
        h.tools.add(ItemSpec.Graph(listOf(ItemSpec.Graph.Curve("x^2")), 0.0, 100.0))
        runCurrent()
        undo(h)
        assertEquals(listOf("LatexFormula"), items().map { it::class.simpleName })
    }

    @Test
    fun `the user's own edit splits the AI's answers`() = runTest {
        val h = open()
        h.tools.add(latex("x^2"))
        runCurrent()
        clock += 1_000
        h.viewModel.onAction(BoardAction.StrokeDrawn(listOf(Point(0f, 0f), Point(10f, 10f))))
        runCurrent()
        clock += 1_000
        h.tools.add(ItemSpec.Graph(listOf(ItemSpec.Graph.Curve("x^2")), 0.0, 100.0))
        runCurrent()
        assertEquals(listOf("LatexFormula", "FreehandStroke", "FunctionGraph"), items().map { it::class.simpleName })

        undo(h)
        assertEquals(listOf("LatexFormula", "FreehandStroke"), items().map { it::class.simpleName })
        undo(h)
        assertEquals(listOf("LatexFormula"), items().map { it::class.simpleName })
        undo(h)
        assertEquals(emptyList(), items())
    }
}
