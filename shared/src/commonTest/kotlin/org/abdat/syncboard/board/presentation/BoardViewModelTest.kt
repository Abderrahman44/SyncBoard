package org.abdat.syncboard.board.presentation

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.assertContentEquals
import org.abdat.syncboard.board.domain.SoundItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.abdat.syncboard.board.application.ImageProcessor
import org.abdat.syncboard.board.application.ImportMediaUseCase
import org.abdat.syncboard.board.application.InMemoryMediaSource
import org.abdat.syncboard.board.application.ProcessedImage
import org.abdat.syncboard.board.data.InMemoryAssetStore
import org.abdat.syncboard.board.domain.ImageItem
import org.abdat.syncboard.board.domain.MediaType
import org.abdat.syncboard.kernel.Bounds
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
import org.abdat.syncboard.board.domain.ShapeItem
import org.abdat.syncboard.board.domain.ShapeKind
import org.abdat.syncboard.board.domain.StrokeWidth
import org.abdat.syncboard.board.domain.TextItem
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.InkColor
import org.abdat.syncboard.kernel.ItemId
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
import org.abdat.syncboard.session.domain.PresenceChange
import org.abdat.syncboard.session.domain.SessionName
import org.abdat.syncboard.session.domain.SessionRole
import org.abdat.syncboard.session.application.ClearBoardUseCase
import org.abdat.syncboard.session.application.RemovePeerUseCase
import org.abdat.syncboard.session.application.SaveSessionCopyUseCase
import org.abdat.syncboard.session.application.SetEveryoneCanDrawUseCase
import org.abdat.syncboard.session.application.SpotlightUseCases
import org.abdat.syncboard.session.domain.ReadOnlyReason
import org.abdat.syncboard.session.domain.LiveEvent
import org.abdat.syncboard.session.domain.ErrorCode

@OptIn(ExperimentalCoroutinesApi::class)
class BoardViewModelTest {

    private val boards = InMemoryBoardRepository(now = { 0L }, seed = false)
    private val sessions = FakeSessionRepository(
        FakeDeviceRepository("Test device"),
        now = { 0L },
        FakeSessionRepository.Timing(dropAfterMillis = 1_000_000_000),
        boards = boards,
    )
    private val navigator = Navigator()
    private val autosave = CountingAutosave()
    private val stroke = listOf(Point(0f, 0f), Point(10f, 10f))
    private val assets = InMemoryAssetStore()
    private val player = FakeSoundPlayer()

    /** Every image decodes as a 200 × 100 picture. */
    private object FakeImages : ImageProcessor {
        override suspend fun process(bytes: ByteArray) =
            ProcessedImage(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), bytes.size.toByte()), MediaType.Jpeg, 200, 100)
    }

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
            observeLiveStrokes = ObserveLiveStrokesUseCase(sessions),
            sendLiveEvent = SendLiveEventUseCase(sessions),
            observeNotices = ObserveSessionNoticesUseCase(sessions),
            importMedia = ImportMediaUseCase(assets, FakeImages, AddItemUseCase(boards, assets = assets), sounds = { _, _ -> CLIP_MILLIS }, cpu = Dispatchers.Main),
            assets = assets,
            soundPlayer = player,
            moderation = ModerationUseCases(
                SetEveryoneCanDrawUseCase(sessions), RemovePeerUseCase(sessions), ClearBoardUseCase(sessions), SaveSessionCopyUseCase(boards, boards),
            ),
            spotlight = SpotlightUseCases(sessions),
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

    // region Live session (task 7.5)

    private suspend fun TestScope.joinedViewModel(id: String): Pair<BoardViewModel, SessionId> {
        val session = sessions.join(SessionId(id)).getOrThrow()
        val viewModel = viewModel(Route.Board(session.boardId, session.id))
        advanceTimeBy(50)
        runCurrent()
        return viewModel to session.id
    }

    /**
     * A test with a joined fake session. The fake simulates cursors forever on Main, so the store is
     * always cleared, even when an assertion fails; otherwise runTest's final cleanup never ends.
     */
    private fun liveTest(block: suspend TestScope.() -> Unit) = runTest {
        try {
            block()
        } finally {
            store.clear()
        }
    }

    @Test
    fun `stroke progress is shared only while drawing is allowed`() = liveTest {
        val (viewModel, _) = joinedViewModel("calculus-group")
        viewModel.act(BoardAction.SetInk(InkColor.Blue))
        viewModel.act(
            BoardAction.StrokeProgress(listOf(Point(0f, 0f), Point(1f, 1f)), isStart = true),
            BoardAction.StrokeProgress(listOf(Point(2f, 2f)), isStart = false),
            BoardAction.StrokeDrawn(stroke),
            BoardAction.StrokeProgress(listOf(Point(5f, 5f)), isStart = true),
        )
        runCurrent()
        val sent = sessions.sentLive.value.filterIsInstance<LiveEvent.StrokeProgress>()
        assertEquals(listOf(1, 1, 2), sent.map { it.strokeKey })
        assertEquals(listOf(Point(0f, 0f), Point(1f, 1f)), sent.first().newPoints)
        assertTrue(sent.all { it.ink == InkColor.Blue })
        store.clear()

        val (viewOnly, _) = joinedViewModel("linear-algebra")
        viewOnly.act(BoardAction.StrokeProgress(listOf(Point(0f, 0f)), isStart = true))
        runCurrent()
        assertEquals(3, sessions.sentLive.value.filterIsInstance<LiveEvent.StrokeProgress>().size)
        store.clear()
    }

    @Test
    fun `a local board shares nothing`() = liveTest {
        val viewModel = viewModel()
        viewModel.act(BoardAction.StrokeProgress(stroke, isStart = true), BoardAction.PointerMoved(Point(1f, 1f)))
        runCurrent()
        assertTrue(sessions.sentLive.value.isEmpty())
    }

    @Test
    fun `cursors are throttled to one per live tick and the latest wins`() = liveTest {
        val (viewModel, _) = joinedViewModel("calculus-group")
        fun sent() = sessions.sentLive.value.filterIsInstance<LiveEvent.Cursor>().map { it.position }
        repeat(10) { viewModel.onAction(BoardAction.PointerMoved(Point(it.toFloat(), 0f))) }
        runCurrent()
        assertEquals(listOf(Point(9f, 0f)), sent()) // one send for the burst: the latest
        repeat(3) { viewModel.onAction(BoardAction.PointerMoved(Point(10f + it, 0f))) }
        advanceTimeBy(10)
        runCurrent()
        assertEquals(listOf(Point(9f, 0f)), sent()) // still inside the tick: nothing more
        advanceTimeBy(100)
        runCurrent()
        assertEquals(listOf(Point(9f, 0f), Point(12f, 0f)), sent())
        store.clear()
    }

    @Test
    fun `session notices show once with their own text`() = liveTest {
        val (viewModel, _) = joinedViewModel("calculus-group")
        val expected = mapOf(
            SessionNotice.EditRefused(ErrorCode.LOCKED) to BoardNotice.DrawingDisabledByHost,
            SessionNotice.EditRefused(ErrorCode.TOO_LARGE) to BoardNotice.ItemTooLargeToShare,
            SessionNotice.Ended to BoardNotice.SessionEnded,
            SessionNotice.Removed to BoardNotice.RemovedByHost,
        )
        expected.forEach { (notice, shown) ->
            sessions.emitNotice(notice)
            runCurrent()
            assertEquals(shown, viewModel.state.value.notice, "$notice")
            viewModel.onAction(BoardAction.DismissNotice)
        }
        sessions.emitNotice(SessionNotice.EditRefused(ErrorCode.NOT_APPLICABLE))
        runCurrent()
        assertNull(viewModel.state.value.notice)
        store.clear()
    }

    @Test
    fun `each read-only reason is named`() = liveTest {
        val (viewOnly, _) = joinedViewModel("linear-algebra")
        assertEquals(ViewOnlyReason.DrawingOff, viewOnly.state.value.viewOnlyReason)
        store.clear()

        val (viewModel, id) = joinedViewModel("calculus-group")
        assertNull(viewModel.state.value.viewOnlyReason)
        sessions.setReadOnlyReason(id, ReadOnlyReason.OutboxFull)
        runCurrent()
        assertEquals(ViewOnlyReason.OutboxFull, viewModel.state.value.viewOnlyReason)
        sessions.setReadOnlyReason(id, ReadOnlyReason.HostGone)
        runCurrent()
        assertEquals(ViewOnlyReason.SessionEnded, viewModel.state.value.viewOnlyReason)
        assertFalse(viewModel.state.value.canEdit)
        store.clear()
    }

    // endregion

    // region Text editing (text-editing spec)

    private val textAt = Point(100f, 100f)

    /** Places a box with the Text tool, types [text] as the editor would report it, and commits. */
    private fun TestScope.typeNewText(viewModel: BoardViewModel, text: String) {
        viewModel.act(BoardAction.SelectTool(Tool.Text), BoardAction.TapCanvas(textAt, 4f))
        viewModel.act(BoardAction.TextEditChanged(text, 120f, 30f), BoardAction.CommitTextEdit)
        runCurrent()
    }

    @Test
    fun `placing a text box opens an empty editor and adds nothing`() = runTest {
        val viewModel = viewModel()
        viewModel.act(BoardAction.SelectTool(Tool.Text), BoardAction.TapCanvas(textAt, 4f))
        runCurrent()
        val edit = assertNotNull(viewModel.state.value.textEdit)
        assertNull(edit.itemId)
        assertEquals("", edit.text)
        assertEquals(TextItem.DEFAULT_FONT_SIZE, edit.fontSize)
        assertTrue(viewModel.state.value.items.isEmpty())
    }

    @Test
    fun `typed text is added once on commit and selected`() = runTest {
        val viewModel = viewModel()
        typeNewText(viewModel, "Newton's 2nd law")
        val state = viewModel.state.value
        val item = assertIs<TextItem>(state.items.single())
        assertEquals("Newton's 2nd law", item.text)
        assertEquals(TextItem.DEFAULT_FONT_SIZE, item.fontSize)
        assertEquals(120f, item.bounds.width)
        assertNull(state.textEdit)
        assertEquals(Tool.Select, state.toolbar.active)
        assertEquals(item.id, state.selection?.id)
        viewModel.onAction(BoardAction.Undo)
        runCurrent()
        assertTrue(viewModel.state.value.items.isEmpty())
        assertFalse(viewModel.state.value.toolbar.canUndo)
    }

    @Test
    fun `a blank new box adds and records nothing`() = runTest {
        val viewModel = viewModel()
        viewModel.act(BoardAction.SelectTool(Tool.Text), BoardAction.TapCanvas(textAt, 4f), BoardAction.Back)
        runCurrent()
        assertNull(viewModel.state.value.textEdit)
        assertTrue(viewModel.state.value.items.isEmpty())
        assertFalse(viewModel.state.value.toolbar.canUndo)
    }

    @Test
    fun `a tap outside commits without placing another box`() = runTest {
        val viewModel = viewModel()
        viewModel.act(BoardAction.SelectTool(Tool.Text), BoardAction.TapCanvas(textAt, 4f))
        viewModel.act(BoardAction.TextEditChanged("a", 20f, 30f), BoardAction.TapCanvas(Point(500f, 500f), 4f))
        runCurrent()
        assertEquals(1, viewModel.state.value.items.size)
        assertNull(viewModel.state.value.textEdit)
    }

    @Test
    fun `double tap reopens text and an edit is one undo step`() = runTest {
        val viewModel = viewModel()
        typeNewText(viewModel, "F = ma")
        val original = assertIs<TextItem>(viewModel.state.value.items.single())
        viewModel.act(BoardAction.DoubleTapCanvas(original.bounds.center, 4f))
        runCurrent()
        assertEquals(original.id, viewModel.state.value.textEdit?.itemId)
        assertEquals("F = ma", viewModel.state.value.textEdit?.text)
        viewModel.act(BoardAction.TextEditChanged("F = m·a", 140f, 30f), BoardAction.CommitTextEdit)
        runCurrent()
        assertEquals("F = m·a", assertIs<TextItem>(viewModel.state.value.items.single()).text)
        viewModel.onAction(BoardAction.Undo)
        runCurrent()
        assertEquals(original, viewModel.state.value.items.single())
    }

    @Test
    fun `enter on a selected text opens the editor`() = runTest {
        val viewModel = viewModel()
        typeNewText(viewModel, "label")
        viewModel.onAction(BoardAction.EditSelectedText)
        runCurrent()
        assertEquals("label", viewModel.state.value.textEdit?.text)
    }

    @Test
    fun `the Text tool on an existing text edits it`() = runTest {
        val viewModel = viewModel()
        typeNewText(viewModel, "label")
        val item = viewModel.state.value.items.single()
        viewModel.act(BoardAction.SelectTool(Tool.Text), BoardAction.TapCanvas(item.bounds.center, 4f))
        runCurrent()
        assertEquals(item.id, viewModel.state.value.textEdit?.itemId)
    }

    @Test
    fun `an unchanged commit records nothing`() = runTest {
        val viewModel = viewModel()
        typeNewText(viewModel, "same")
        val item = viewModel.state.value.items.single()
        viewModel.act(BoardAction.DoubleTapCanvas(item.bounds.center, 4f), BoardAction.CommitTextEdit)
        runCurrent()
        viewModel.onAction(BoardAction.Undo)
        runCurrent()
        assertTrue(viewModel.state.value.items.isEmpty())
    }

    @Test
    fun `clearing an existing text removes it and undo restores it`() = runTest {
        val viewModel = viewModel()
        typeNewText(viewModel, "gone")
        val item = viewModel.state.value.items.single()
        viewModel.act(BoardAction.DoubleTapCanvas(item.bounds.center, 4f), BoardAction.TextEditChanged("  ", 10f, 30f), BoardAction.CommitTextEdit)
        runCurrent()
        assertTrue(viewModel.state.value.items.isEmpty())
        viewModel.onAction(BoardAction.Undo)
        runCurrent()
        assertEquals(item, viewModel.state.value.items.single())
    }

    @Test
    fun `committed text keeps line breaks and drops control characters`() = runTest {
        val viewModel = viewModel()
        typeNewText(viewModel, "a\r\nb\u0007")
        assertEquals("a\nb", assertIs<TextItem>(viewModel.state.value.items.single()).text)
    }

    @Test
    fun `switching tool commits and keeps the chosen tool`() = runTest {
        val viewModel = viewModel()
        viewModel.act(BoardAction.SelectTool(Tool.Text), BoardAction.TapCanvas(textAt, 4f))
        viewModel.act(BoardAction.TextEditChanged("x", 20f, 30f), BoardAction.SelectTool(Tool.Pen))
        runCurrent()
        assertEquals(1, viewModel.state.value.items.size)
        assertEquals(Tool.Pen, viewModel.state.value.toolbar.active)
    }

    @Test
    fun `text deleted by someone else closes the editor with a notice`() = runTest {
        val viewModel = viewModel()
        typeNewText(viewModel, "shared")
        val item = viewModel.state.value.items.single()
        viewModel.act(BoardAction.DoubleTapCanvas(item.bounds.center, 4f), BoardAction.TextEditChanged("shared!", 130f, 30f))
        boards.remove(BoardId("t"), item.id)
        runCurrent()
        assertNull(viewModel.state.value.textEdit)
        assertEquals(BoardNotice.TextDeletedRemotely, viewModel.state.value.notice)
        viewModel.onAction(BoardAction.CommitTextEdit)
        runCurrent()
        assertTrue(viewModel.state.value.items.isEmpty())
    }

    @Test
    fun `a view-only student cannot open the editor`() = liveTest {
        val (viewModel, _) = joinedViewModel("linear-algebra")
        viewModel.act(BoardAction.SelectTool(Tool.Text), BoardAction.TapCanvas(textAt, 4f))
        runCurrent()
        assertNull(viewModel.state.value.textEdit)
        store.clear()
    }

    @Test
    fun `losing drawing rights closes the editor without committing`() = liveTest {
        val (viewModel, id) = joinedViewModel("calculus-group")
        val before = viewModel.state.value.items.size
        viewModel.act(BoardAction.SelectTool(Tool.Text), BoardAction.TapCanvas(textAt, 4f), BoardAction.TextEditChanged("draft", 60f, 30f))
        runCurrent()
        assertNotNull(viewModel.state.value.textEdit)
        sessions.setReadOnlyReason(id, ReadOnlyReason.OutboxFull)
        runCurrent()
        assertNull(viewModel.state.value.textEdit)
        sessions.setReadOnlyReason(id, null)
        runCurrent()
        assertNull(viewModel.state.value.textEdit)
        assertEquals(before, viewModel.state.value.items.size)
        store.clear()
    }

    // endregion

    // region Insert (board-chrome spec)

    @Test
    fun `plus toggles insert and closing it keeps the active tool`() = runTest {
        val viewModel = viewModel()
        viewModel.onAction(BoardAction.SelectTool(Tool.Insert))
        runCurrent()
        assertTrue(viewModel.state.value.isInsertOpen)
        assertEquals(Tool.Pen, viewModel.state.value.toolbar.active)
        viewModel.onAction(BoardAction.Back)
        runCurrent()
        assertFalse(viewModel.state.value.isInsertOpen)
        assertEquals(Tool.Pen, viewModel.state.value.toolbar.active)
        viewModel.act(BoardAction.SelectTool(Tool.Insert), BoardAction.SelectTool(Tool.Insert))
        runCurrent()
        assertFalse(viewModel.state.value.isInsertOpen)
    }

    @Test
    fun `choosing a tile closes insert and formula opens its editor`() = runTest {
        val viewModel = viewModel()
        viewModel.act(BoardAction.SelectTool(Tool.Insert), BoardAction.InsertChosen(InsertKind.Image))
        runCurrent()
        assertFalse(viewModel.state.value.isInsertOpen)
        assertNull(viewModel.state.value.stemTool)
        viewModel.act(BoardAction.SelectTool(Tool.Insert), BoardAction.InsertChosen(InsertKind.Formula))
        runCurrent()
        assertFalse(viewModel.state.value.isInsertOpen)
        assertEquals(StemTool.Formula, viewModel.state.value.stemTool)
    }

    @Test
    fun `frame adds a selected rectangle that undo removes`() = runTest {
        val viewModel = viewModel()
        viewModel.act(BoardAction.SetInk(InkColor.Blue), BoardAction.InsertFrame(Bounds(0f, 0f, 1000f, 1000f)))
        runCurrent()
        val frame = assertIs<ShapeItem>(viewModel.state.value.items.single())
        assertEquals(ShapeKind.Rectangle, frame.kind)
        assertEquals(InkColor.Blue, frame.ink)
        assertEquals(StrokeWidth.Thin, frame.width)
        assertEquals(frame, viewModel.state.value.selection)
        assertEquals(Tool.Select, viewModel.state.value.toolbar.active)
        viewModel.onAction(BoardAction.Undo)
        runCurrent()
        assertTrue(viewModel.state.value.items.isEmpty())
    }

    @Test
    fun `frame is refused on a view-only board`() = liveTest {
        val (viewModel, _) = joinedViewModel("linear-algebra")
        val before = viewModel.state.value.items.size
        viewModel.onAction(BoardAction.InsertFrame(Bounds(0f, 0f, 100f, 100f)))
        runCurrent()
        assertEquals(before, viewModel.state.value.items.size)
    }

    // endregion

    // region Media (media-items spec)

    private val pngBytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1)
    private val visible = Bounds(0f, 0f, 800f, 600f)

    private fun media(vararg files: InMemoryMediaSource, at: Point? = null) = BoardAction.ImportMedia(files.toList(), at, visible)

    @Test
    fun `an inserted picture is selected with the Select tool`() = runTest {
        val viewModel = viewModel()
        viewModel.onAction(media(InMemoryMediaSource("photo.jpg", pngBytes)))
        runCurrent()
        val state = viewModel.state.value
        val item = assertIs<ImageItem>(state.items.single())
        assertEquals(item.id, state.selection?.id)
        assertEquals(Tool.Select, state.toolbar.active)
        assertTrue(state.toolbar.canUndo)
    }

    @Test
    fun `a drop inserts the media and counts the skipped files`() = runTest {
        val viewModel = viewModel()
        val pdf = InMemoryMediaSource("notes.pdf", "%PDF-1.7".encodeToByteArray())
        val second = InMemoryMediaSource("b.png", pngBytes + 2)
        viewModel.onAction(media(InMemoryMediaSource("a.png", pngBytes), pdf, second, at = Point(100f, 100f)))
        runCurrent()
        val state = viewModel.state.value
        assertEquals(listOf(Point(100f, 100f), Point(124f, 124f)), state.items.map { it.bounds.center })
        assertEquals(BoardNotice.FilesSkipped(1), state.notice)
    }

    @Test
    fun `a single unsupported file explains why`() = runTest {
        val viewModel = viewModel()
        viewModel.onAction(media(InMemoryMediaSource("notes.png", "%PDF".encodeToByteArray())))
        runCurrent()
        assertEquals(BoardNotice.MediaUnsupported, viewModel.state.value.notice)
        assertTrue(viewModel.state.value.items.isEmpty())
    }

    @Test
    fun `at most ten files are taken from one drop`() = runTest {
        val viewModel = viewModel()
        viewModel.onAction(media(*Array(12) { InMemoryMediaSource("$it.png", pngBytes + it.toByte()) }))
        runCurrent()
        assertEquals(10, viewModel.state.value.items.size)
    }

    @Test
    fun `a view-only student cannot insert media`() = liveTest {
        val (viewModel, _) = joinedViewModel("linear-algebra")
        val before = viewModel.state.value.items.size
        viewModel.onAction(media(InMemoryMediaSource("a.png", pngBytes)))
        runCurrent()
        assertEquals(before, viewModel.state.value.items.size)
        store.clear()
    }

    // endregion

    // region Sound playback (media-items spec)

    private val wavBytes = "RIFF".encodeToByteArray() + byteArrayOf(36, 0, 0, 0) + "WAVE".encodeToByteArray() + ByteArray(8)

    private fun TestScope.boardWithClip(viewModel: BoardViewModel): SoundItem {
        viewModel.onAction(media(InMemoryMediaSource("intro.wav", wavBytes), at = Point(200f, 200f)))
        runCurrent()
        return assertIs<SoundItem>(viewModel.state.value.items.single())
    }

    @Test
    fun `tapping the play button plays the clip without selecting the card`() = liveTest {
        val viewModel = viewModel()
        val card = boardWithClip(viewModel)
        viewModel.act(BoardAction.ClearSelection, BoardAction.TapCanvas(card.playControl.center, 4f))
        runCurrent()
        assertEquals(PlaybackState(card.id, playing = true, positionMillis = 0, durationMillis = CLIP_MILLIS), viewModel.playback.value)
        assertContentEquals(wavBytes, player.started)
        assertNull(viewModel.state.value.selection)
    }

    @Test
    fun `tapping the card's title selects it instead`() = liveTest {
        val viewModel = viewModel()
        val card = boardWithClip(viewModel)
        viewModel.act(BoardAction.ClearSelection, BoardAction.TapCanvas(Point(card.bounds.right - 10f, card.bounds.center.y), 4f))
        runCurrent()
        assertNull(viewModel.playback.value)
        assertEquals(card.id, viewModel.state.value.selection?.id)
    }

    @Test
    fun `deleting a playing card stops it`() = liveTest {
        val viewModel = viewModel()
        val card = boardWithClip(viewModel)
        viewModel.act(BoardAction.TapCanvas(card.playControl.center, 4f))
        runCurrent()
        viewModel.act(BoardAction.TapCanvas(Point(card.bounds.right - 10f, card.bounds.center.y), 4f), BoardAction.DeleteSelection)
        runCurrent()
        assertNull(viewModel.playback.value)
    }

    @Test
    fun `leaving the board stops the clip`() = liveTest {
        navigator.navigate(Route.Board(BoardId("t"), null))
        val viewModel = viewModel()
        val card = boardWithClip(viewModel)
        viewModel.act(BoardAction.TapCanvas(card.playControl.center, 4f))
        runCurrent()
        viewModel.onAction(BoardAction.RequestLeave)
        runCurrent()
        assertNull(viewModel.playback.value)
    }

    // endregion

    @Test
    fun `an imported clip carries its length`() = liveTest {
        val viewModel = viewModel()
        assertEquals(CLIP_MILLIS, boardWithClip(viewModel).durationMillis)
        store.clear()
    }

    @Test
    fun `seeking moves the playing clip`() = liveTest {
        val viewModel = viewModel()
        val card = boardWithClip(viewModel)
        viewModel.act(BoardAction.TapCanvas(card.playControl.center, 4f))
        runCurrent()
        viewModel.onAction(BoardAction.SeekSound(card.id, 60_000))
        assertEquals(PlaybackState(card.id, playing = true, positionMillis = 60_000, durationMillis = CLIP_MILLIS), viewModel.playback.value)
        store.clear()
    }

    @Test
    fun `seeking a card that is not loaded does nothing`() = liveTest {
        val viewModel = viewModel()
        val card = boardWithClip(viewModel)
        viewModel.onAction(BoardAction.SeekSound(card.id, 60_000))
        runCurrent()
        assertNull(viewModel.playback.value)
        assertTrue(player.calls.isEmpty())
        store.clear()
    }

    @Test
    fun `a view-only student can play and seek a clip`() = liveTest {
        val session = sessions.join(SessionId("linear-algebra")).getOrThrow()
        // The card is already on the session board, as if the host had added it.
        val asset = assets.put(wavBytes, MediaType.Wav)
        val card = SoundItem(ItemId("clip"), asset, "intro", Bounds(0f, 0f, 260f, 64f), InkColor.Blue, CLIP_MILLIS)
        boards.upsert(session.boardId, card)
        val viewModel = viewModel(Route.Board(session.boardId, session.id))
        advanceTimeBy(50)
        runCurrent()
        assertFalse(viewModel.state.value.canEdit)
        viewModel.act(BoardAction.TapCanvas(card.playControl.center, 4f))
        runCurrent()
        viewModel.onAction(BoardAction.SeekSound(card.id, 30_000))
        assertEquals(30_000, viewModel.playback.value?.positionMillis)
        store.clear()
    }

    private companion object {
        /** Every clip in these tests lasts three minutes. */
        const val CLIP_MILLIS = 180_000L
    }

    // region Moderation, participant copy, presence

    private suspend fun TestScope.hostedViewModel(pin: String? = null): Pair<BoardViewModel, SessionId> {
        val session = sessions.host(
            SessionName.parse("Physics 2B").getOrThrow(), studentsCanDraw = true, boardId = BoardId("t"),
            pin = pin?.let { org.abdat.syncboard.session.domain.SessionPin.parse(it).getOrThrow() },
        ).getOrThrow()
        val viewModel = viewModel(Route.Board(session.boardId, session.id))
        runCurrent()
        return viewModel to session.id
    }

    @Test
    fun `the host sees the pin and the qr link never carries it`() = liveTest {
        val (viewModel, _) = hostedViewModel(pin = "4821")
        assertEquals("4821", viewModel.state.value.sessionPin)
        val link = assertNotNull(viewModel.state.value.joinLink)
        assertFalse("4821" in link)
        assertFalse("pin" in link.substringAfter('?'))
    }

    @Test
    fun `a student is never offered moderation`() = liveTest {
        val (viewModel, _) = joinedViewModel("physics-2b")
        val other = viewModel.state.value.peers.first { !it.isLocal && it.role == SessionRole.Student }
        viewModel.act(BoardAction.RequestClearBoard, BoardAction.RequestRemovePeer(other.id))
        runCurrent()
        assertFalse(viewModel.state.value.isClearConfirmationOpen)
        assertNull(viewModel.state.value.removeConfirmation)
    }

    @Test
    fun `clearing and undoing are one step each way`() = liveTest {
        val (viewModel, _) = hostedViewModel()
        repeat(3) { viewModel.onAction(BoardAction.StrokeDrawn(stroke)) }
        runCurrent()
        viewModel.onAction(BoardAction.RequestClearBoard)
        runCurrent()
        assertTrue(viewModel.state.value.isClearConfirmationOpen)
        viewModel.onAction(BoardAction.ConfirmClearBoard)
        runCurrent()
        assertTrue(viewModel.state.value.items.isEmpty())
        assertFalse(viewModel.state.value.isClearConfirmationOpen)

        viewModel.onAction(BoardAction.Undo)
        runCurrent()
        assertEquals(3, viewModel.state.value.items.size)
        viewModel.onAction(BoardAction.Redo)
        runCurrent()
        assertTrue(viewModel.state.value.items.isEmpty())
    }

    @Test
    fun `cancelling the clear keeps the board`() = liveTest {
        val (viewModel, _) = hostedViewModel()
        viewModel.onAction(BoardAction.StrokeDrawn(stroke))
        viewModel.act(BoardAction.RequestClearBoard, BoardAction.CancelClearBoard)
        runCurrent()
        assertEquals(1, viewModel.state.value.items.size)
    }

    @Test
    fun `the host removes a student after confirming`() = liveTest {
        val (viewModel, _) = hostedViewModel()
        advanceTimeBy(2_600)
        runCurrent()
        val student = viewModel.state.value.peers.first { it.role == SessionRole.Student }
        viewModel.onAction(BoardAction.RequestRemovePeer(student.id))
        runCurrent()
        assertEquals(student, viewModel.state.value.removeConfirmation)
        viewModel.onAction(BoardAction.ConfirmRemovePeer)
        runCurrent()
        assertNull(viewModel.state.value.removeConfirmation)
        assertTrue(viewModel.state.value.peers.none { it.id == student.id })
    }

    @Test
    fun `the class laser switch allows every connected student but not later joiners`() = liveTest {
        val (viewModel, _) = hostedViewModel()
        advanceTimeBy(2_600)
        runCurrent()
        val students = viewModel.state.value.peers.filter { it.role == SessionRole.Student }
        assertTrue(students.isNotEmpty())
        assertFalse(viewModel.state.value.allStudentsCanPoint)

        viewModel.onAction(BoardAction.SetEveryoneCanPoint(true))
        runCurrent()
        assertTrue(viewModel.state.value.allStudentsCanPoint)
        assertEquals(students.map { it.id }.toSet(), viewModel.state.value.pointerPeers)

        viewModel.onAction(BoardAction.SetEveryoneCanPoint(false))
        runCurrent()
        assertFalse(viewModel.state.value.allStudentsCanPoint)
        assertTrue(viewModel.state.value.pointerPeers.isEmpty())
    }

    @Test
    fun `a student cannot use the class laser switch`() = liveTest {
        val (viewModel, _) = joinedViewModel("physics-2b")
        viewModel.onAction(BoardAction.SetEveryoneCanPoint(true))
        runCurrent()
        assertTrue(viewModel.state.value.pointerPeers.isEmpty())
    }

    @Test
    fun `drawing off for everyone turns the switch off`() = liveTest {
        val (viewModel, _) = hostedViewModel()
        assertTrue(viewModel.state.value.studentsCanDraw)
        viewModel.onAction(BoardAction.SetEveryoneCanDraw(false))
        runCurrent()
        assertFalse(viewModel.state.value.studentsCanDraw)
    }

    @Test
    fun `a student's leave asks first and save and leave keeps a copy`() = liveTest {
        val session = sessions.join(SessionId("physics-2b")).getOrThrow()
        boards.upsert(session.boardId, org.abdat.syncboard.board.domain.TestItems.text("a"))
        navigator.navigate(Route.Board(session.boardId, session.id))
        val viewModel = viewModel(Route.Board(session.boardId, session.id))
        runCurrent()

        viewModel.onAction(BoardAction.RequestLeave)
        runCurrent()
        assertTrue(viewModel.state.value.isLeaveConfirmationOpen)
        assertEquals(Route.Board(session.boardId, session.id), navigator.current)

        viewModel.onAction(BoardAction.SaveCopyAndLeave)
        runCurrent()
        val copy = boards.observeBoards().first().single { it.title.value == session.name.value }
        assertEquals(1, boards.observeBoard(copy.id).first().items.size)
        assertEquals(Route.Home, navigator.current)
    }

    @Test
    fun `saving a copy says so`() = liveTest {
        val (viewModel, _) = joinedViewModel("physics-2b")
        viewModel.onAction(BoardAction.SaveCopy)
        runCurrent()
        assertEquals(BoardNotice.CopySaved, viewModel.state.value.notice)
    }

    @Test
    fun `a join shows a presence notice that goes away`() = liveTest {
        val (viewModel, _) = hostedViewModel()
        assertNull(viewModel.state.value.presenceNotice)
        advanceTimeBy(4_600) // Amina joins at 2.5 s; the burst is gathered for 2 s
        runCurrent()
        val change = assertIs<PresenceChange.Joined>(viewModel.state.value.presenceNotice)
        assertEquals(listOf("Amina"), change.names.map { it.value })
        advanceTimeBy(400) // Yacine joins at 5 s and starts a new burst
        runCurrent()
        advanceTimeBy(2_000)
        runCurrent()
        assertEquals(listOf("Yacine"), assertIs<PresenceChange.Joined>(viewModel.state.value.presenceNotice).names.map { it.value })
    }

    @Test
    fun `joining a full room shows no presence notice`() = liveTest {
        val (viewModel, _) = joinedViewModel("physics-2b")
        advanceTimeBy(3_000)
        runCurrent()
        assertNull(viewModel.state.value.presenceNotice)
    }

    @Test
    fun `a join during a drawing notice keeps both`() = liveTest {
        val (viewModel, _) = hostedViewModel()
        sessions.emitNotice(SessionNotice.EditRefused(ErrorCode.LOCKED))
        runCurrent()
        advanceTimeBy(4_600)
        runCurrent()
        assertEquals(BoardNotice.DrawingDisabledByHost, viewModel.state.value.notice)
        assertIs<PresenceChange.Joined>(viewModel.state.value.presenceNotice)
    }

    // endregion

    // region Follow-me spotlight and laser pointer (spotlight spec)

    @Test
    fun `student follows host viewport then detaches on gesture then rejoins on chip and resets when host toggles off and on`() = liveTest {
        val (viewModel, id) = joinedViewModel("physics-2b")
        backgroundScope.launch { viewModel.followedViewport.collect {} }
        runCurrent()

        assertFalse(viewModel.state.value.spotlightOn)
        assertFalse(viewModel.state.value.isFollowingHost)
        assertFalse(viewModel.state.value.isDetachedFromHost)
        assertNull(viewModel.followedViewport.value)

        // Host turns Follow me on and broadcasts a viewport
        val hostView = LiveEvent.Viewport(Point(100f, 200f), 1.5f)
        sessions.setRemoteSpotlight(id, true)
        sessions.setRemoteViewport(id, hostView)
        runCurrent()
        assertTrue(viewModel.state.value.spotlightOn)
        assertTrue(viewModel.state.value.isFollowingHost)
        assertFalse(viewModel.state.value.isDetachedFromHost)
        assertEquals(hostView, viewModel.followedViewport.value)

        // Student pans or zooms manually -> detaches and shows "Follow host" chip
        viewModel.onAction(BoardAction.ViewportMovedByUser)
        runCurrent()
        assertFalse(viewModel.state.value.isFollowingHost)
        assertTrue(viewModel.state.value.isDetachedFromHost)
        assertNull(viewModel.followedViewport.value)

        // Student taps "Follow host" chip -> rejoins immediately
        viewModel.onAction(BoardAction.RejoinSpotlight)
        runCurrent()
        assertTrue(viewModel.state.value.isFollowingHost)
        assertFalse(viewModel.state.value.isDetachedFromHost)
        assertEquals(hostView, viewModel.followedViewport.value)

        // Student detaches again; host turns Follow me off and on again -> detached state resets
        viewModel.onAction(BoardAction.ViewportMovedByUser)
        runCurrent()
        assertTrue(viewModel.state.value.isDetachedFromHost)

        sessions.setRemoteSpotlight(id, false)
        runCurrent()
        assertFalse(viewModel.state.value.spotlightOn)
        assertFalse(viewModel.state.value.isFollowingHost)
        assertFalse(viewModel.state.value.isDetachedFromHost)

        sessions.setRemoteSpotlight(id, true, viewport = hostView)
        runCurrent()
        assertTrue(viewModel.state.value.isFollowingHost)
        assertFalse(viewModel.state.value.isDetachedFromHost)
        assertEquals(hostView, viewModel.followedViewport.value)

        // Host leaves -> following stops cleanly
        sessions.setReadOnlyReason(id, ReadOnlyReason.HostGone)
        runCurrent()
        assertFalse(viewModel.state.value.isFollowingHost)
        assertFalse(viewModel.state.value.isDetachedFromHost)
        assertNull(viewModel.followedViewport.value)
    }

    @Test
    fun `a late-joining student with spotlight already on follows immediately`() = liveTest {
        val hostView = LiveEvent.Viewport(Point(40f, 80f), 2.0f)
        val sessionId = SessionId("physics-2b")
        sessions.setRemoteSpotlight(sessionId, true)
        sessions.setRemoteViewport(sessionId, hostView)
        val (viewModel, _) = joinedViewModel("physics-2b")
        backgroundScope.launch { viewModel.followedViewport.collect {} }
        runCurrent()

        assertTrue(viewModel.state.value.spotlightOn)
        assertTrue(viewModel.state.value.isFollowingHost)
        assertFalse(viewModel.state.value.isDetachedFromHost)
        assertEquals(hostView, viewModel.followedViewport.value)
    }

    @Test
    fun `the host shares viewport changes at most once per tick while Follow me is on`() = liveTest {
        val (viewModel, _) = hostedViewModel()
        fun sentViewports() = sessions.sentLive.value.filterIsInstance<LiveEvent.Viewport>()

        viewModel.onAction(BoardAction.ViewportChanged(Point(10f, 20f), 1.0f))
        runCurrent()
        assertTrue(sentViewports().isEmpty()) // Follow me is off

        viewModel.onAction(BoardAction.SetSpotlight(true))
        runCurrent()
        assertTrue(viewModel.state.value.spotlightOn)
        // Turning Follow me on immediately sends the current known viewport
        assertEquals(listOf(LiveEvent.Viewport(Point(10f, 20f), 1.0f)), sentViewports())

        // Unchanged viewport sends nothing
        advanceTimeBy(100)
        runCurrent()
        viewModel.onAction(BoardAction.ViewportChanged(Point(10f, 20f), 1.0f))
        runCurrent()
        assertEquals(1, sentViewports().size)

        // Burst of changes within one tick coalesces to the latest
        viewModel.onAction(BoardAction.ViewportChanged(Point(30f, 40f), 1.5f))
        viewModel.onAction(BoardAction.ViewportChanged(Point(50f, 60f), 2.0f))
        runCurrent()
        assertEquals(
            listOf(
                LiveEvent.Viewport(Point(10f, 20f), 1.0f),
                LiveEvent.Viewport(Point(50f, 60f), 2.0f),
            ),
            sentViewports(),
        )
    }

    @Test
    fun `laser pointer obeys canPoint and throttles to one per tick plus final down=false and never touches the board`() = liveTest {
        val (viewModel, id) = joinedViewModel("calculus-group")
        fun sentLasers() = sessions.sentLive.value.filterIsInstance<LiveEvent.Laser>()

        // Default student cannot use the laser pointer
        assertFalse(viewModel.state.value.toolbar.canPoint)
        assertFalse(viewModel.state.value.toolbar.isEnabled(Tool.Laser))
        assertFalse(DockSlot.ToolSlot(Tool.Laser) in dockSlotsOf(expanded = true, viewModel.state.value.toolbar))
        viewModel.onAction(BoardAction.SelectTool(Tool.Laser))
        viewModel.onAction(BoardAction.LaserMoved(Point(1f, 2f), down = true))
        runCurrent()
        assertNotEquals(Tool.Laser, viewModel.state.value.toolbar.active)
        assertTrue(sentLasers().isEmpty())

        // Host grants laser pointer permission
        sessions.setLocalCanPoint(id, true)
        runCurrent()
        assertTrue(viewModel.state.value.toolbar.canPoint)
        assertTrue(viewModel.state.value.toolbar.isEnabled(Tool.Laser))
        assertTrue(DockSlot.ToolSlot(Tool.Laser) in dockSlotsOf(expanded = true, viewModel.state.value.toolbar))

        viewModel.onAction(BoardAction.SelectTool(Tool.Laser))
        runCurrent()
        assertEquals(Tool.Laser, viewModel.state.value.toolbar.active)

        // Burst of down=true within one tick coalesces, followed by immediate down=false on lift
        viewModel.onAction(BoardAction.LaserMoved(Point(1f, 1f), down = true))
        viewModel.onAction(BoardAction.LaserMoved(Point(2f, 2f), down = true))
        runCurrent()
        assertEquals(listOf(LiveEvent.Laser(Point(2f, 2f), down = true)), sentLasers())

        viewModel.onAction(BoardAction.LaserMoved(Point(3f, 3f), down = false))
        runCurrent()
        assertEquals(
            listOf(
                LiveEvent.Laser(Point(2f, 2f), down = true),
                LiveEvent.Laser(Point(3f, 3f), down = false),
            ),
            sentLasers(),
        )

        // Laser never adds board items or undo history
        assertTrue(viewModel.state.value.items.isEmpty())
        assertFalse(viewModel.state.value.toolbar.canUndo)

        // Revoking canPoint drops the active Laser tool back to Select
        sessions.setLocalCanPoint(id, false)
        runCurrent()
        assertEquals(Tool.Select, viewModel.state.value.toolbar.active)
    }

    // endregion
}
