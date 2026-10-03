package org.abdat.syncboard.board.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import kotlinx.coroutines.launch
import org.abdat.syncboard.board.domain.BoardEdit
import org.abdat.syncboard.board.domain.CanvasItem
import org.abdat.syncboard.board.presentation.BoardAction
import org.abdat.syncboard.board.presentation.BoardPanel
import org.abdat.syncboard.board.presentation.BoardUiState
import org.abdat.syncboard.board.presentation.BoardViewModel
import org.abdat.syncboard.board.presentation.ChromeVisibilityController
import org.abdat.syncboard.board.presentation.StemTool
import org.abdat.syncboard.board.presentation.Tool
import org.abdat.syncboard.designsystem.adaptive.LayoutMode
import org.abdat.syncboard.designsystem.adaptive.LocalLayoutMode
import org.abdat.syncboard.designsystem.adaptive.LocalPointerKind
import org.abdat.syncboard.designsystem.adaptive.plainTextClipEntry
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme
import org.abdat.syncboard.grapher.presentation.GrapherViewModel
import org.abdat.syncboard.grapher.ui.GrapherTool
import org.abdat.syncboard.kernel.Point
import org.abdat.syncboard.latex.presentation.LatexEditorViewModel
import org.abdat.syncboard.latex.ui.LatexEditorTool
import androidx.compose.runtime.State
import androidx.compose.ui.tooling.preview.Preview
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import org.abdat.syncboard.board.domain.PenKind
import org.abdat.syncboard.board.domain.ShapeItem
import org.abdat.syncboard.board.domain.ShapeKind
import org.abdat.syncboard.board.domain.StrokeWidth
import org.abdat.syncboard.board.domain.TextItem
import org.abdat.syncboard.kernel.Bounds
import org.abdat.syncboard.kernel.ItemId
import org.abdat.syncboard.board.presentation.LiveStrokeUi
import org.abdat.syncboard.board.presentation.RemoteCursorUi
import org.abdat.syncboard.board.presentation.ToolOptions
import org.abdat.syncboard.board.presentation.ToolbarState
import org.abdat.syncboard.designsystem.adaptive.PointerKind
import org.abdat.syncboard.designsystem.preview.PreviewDims
import org.abdat.syncboard.designsystem.preview.SyncBoardPreview
import org.abdat.syncboard.kernel.HostAddress
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.InkColor
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.session.domain.ConnectionStatus
import org.abdat.syncboard.session.domain.DisplayName
import org.abdat.syncboard.session.domain.Peer
import org.abdat.syncboard.session.domain.SessionRole

/**
 * The board, built as stacked layers over a canvas that always fills the window (design D4):
 * canvas → remote cursors → selection → chrome → panels → STEM tools → dialogs.
 * The canvas, the tool, the viewport and any open STEM tool survive a Compact ↔ Expanded switch
 * because they live above the layout branch.
 */
@Composable
fun BoardScreen(
    viewModel: BoardViewModel,
    latexViewModel: @Composable () -> LatexEditorViewModel,
    grapherViewModel: @Composable () -> GrapherViewModel,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val cursors = viewModel.cursors.collectAsStateWithLifecycle()
    val liveStrokes = viewModel.liveStrokes.collectAsStateWithLifecycle()
    val onAction: (BoardAction) -> Unit = viewModel::onAction

    val layoutMode = LocalLayoutMode.current
    val expanded = layoutMode == LayoutMode.Expanded
    val pointerKind = LocalPointerKind.current.current
    val density = LocalDensity.current.density
    val viewport = rememberViewportState()
    val scope = rememberCoroutineScope()
    val chrome = remember(scope) { ChromeVisibilityController(scope) }
    val chromeVisible by chrome.visible.collectAsState()
    val clipboard = LocalClipboard.current
    val focusRequester = remember { FocusRequester() }

    var boardSize by remember { mutableStateOf(Size.Zero) }
    var spaceHeld by remember { mutableStateOf(false) }
    var contextMenuAt by remember { mutableStateOf<Offset?>(null) }

    val fit = { viewport.fit(contentBounds(state.items.map(CanvasItem::bounds)), boardSize, chromeInsets(expanded, density)) }
    val center = { Offset(boardSize.width / 2f, boardSize.height / 2f) }

    // System back closes the innermost overlay first; the ViewModel decides (design D7).
    NavigationBackHandler(rememberNavigationEventState(NavigationEventInfo.None), onBackCompleted = { onAction(BoardAction.Back) })

    LaunchedEffect(state.isLoading, boardSize) {
        if (!state.isLoading && !viewport.isInitialized && boardSize != Size.Zero) fit()
    }
    // Keep keyboard shortcuts working once a text field (STEM tool) closes.
    LaunchedEffect(state.stemTool) {
        if (state.stemTool == null) focusRequester.requestFocus()
    }

    Box(
        Modifier
            .fillMaxSize()
            .focusRequester(focusRequester)
            .focusable()
            .onKeyEvent { event ->
                handleBoardKey(event, state, onAction, setSpaceHeld = { spaceHeld = it }, zoom = { factor -> viewport.zoomBy(factor, center()) }, fit = fit)
            },
    ) {
        BoardScreenContent(
            state = state,
            layoutMode = layoutMode,
            chromeVisible = chromeVisible,
            viewport = viewport,
            cursors = cursors,
            liveStrokes = liveStrokes,
            onAction = onAction,
            onGestureStart = { if (expanded) onAction(BoardAction.DismissToolOptions) else chrome.onGestureStart() },
            onGestureEnd = { if (!expanded) chrome.onGestureEnd() },
            stemTools = {
                StemTools(state, layoutMode, { viewport.worldCenter(boardSize) }, latexViewModel, grapherViewModel, onAction)
            },
        )
    }
}

@Composable
fun BoardScreenContent(
    state: BoardUiState,
    layoutMode: LayoutMode = LocalLayoutMode.current,
    chromeVisible: Boolean = true,
    viewport: ViewportState = rememberViewportState(),
    cursors: State<ImmutableList<RemoteCursorUi>> = remember { mutableStateOf(persistentListOf()) },
    liveStrokes: State<ImmutableList<LiveStrokeUi>> = remember { mutableStateOf(persistentListOf()) },
    onAction: (BoardAction) -> Unit = {},
    onGestureStart: () -> Unit = {},
    onGestureEnd: () -> Unit = {},
    stemTools: @Composable () -> Unit = {},
) {
    val expanded = layoutMode == LayoutMode.Expanded
    val pointerKind = if (expanded) PointerKind.Mouse else PointerKind.Touch
    val density = LocalDensity.current.density
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var boardSize by remember { mutableStateOf(Size.Zero) }
    var spaceHeld by remember { mutableStateOf(false) }
    var contextMenuAt by remember { mutableStateOf<Offset?>(null) }

    val fit = { viewport.fit(contentBounds(state.items.map(CanvasItem::bounds)), boardSize, chromeInsets(expanded, density)) }
    val center = { Offset(boardSize.width / 2f, boardSize.height / 2f) }

    LaunchedEffect(state.isLoading, boardSize) {
        if (!state.isLoading && !viewport.isInitialized && boardSize != Size.Zero) fit()
    }

    val callbacks = remember(onAction, expanded, density, onGestureStart, onGestureEnd) {
        CanvasCallbacks(
            onStroke = { onAction(BoardAction.StrokeDrawn(it)) },
            onShape = { start, end -> onAction(BoardAction.ShapeDrawn(start, end)) },
            onErase = { path, radius -> onAction(BoardAction.Erase(path, radius)) },
            onTap = { point, slop -> onAction(BoardAction.TapCanvas(point, slop)) },
            onSecondaryClick = { position ->
                onAction(BoardAction.SelectAt(viewport.toWorld(position), 8f / viewport.pxPerUnit * density))
                contextMenuAt = position
            },
            onGestureStart = onGestureStart,
            onGestureEnd = onGestureEnd,
            onStrokeProgress = { points, isStart -> onAction(BoardAction.StrokeProgress(points, isStart)) },
            onPointerMoved = { onAction(BoardAction.PointerMoved(it)) },
        )
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(SyncBoardTheme.colors.canvas)
            .onSizeChanged { boardSize = it.toSize() },
    ) {
        BoardCanvas(
            items = state.items,
            viewport = viewport,
            tool = state.toolbar.active,
            options = state.options,
            canEdit = state.canEdit,
            isPanOverride = { spaceHeld },
            callbacks = callbacks,
            modifier = Modifier.fillMaxSize(),
        )
        LiveInkLayer(liveStrokes, viewport)
        RemoteCursorLayer(cursors, viewport)
        SelectionOverlay(state.selection, viewport, pointerKind, state.canEdit, safeTop = 72.dp.value * density, onAction = onAction)

        if (expanded) {
            ExpandedBoardChrome(
                state, viewport, center, fit,
                rightInset = if (state.panel != null) PANEL_WIDTH + 16.dp else 0.dp,
                onAction = onAction,
            )
        } else {
            CompactBoardChrome(state, chromeVisible, onAction)
        }

        val copy: (String) -> Unit = { text -> scope.launch { clipboard.setClipEntry(plainTextClipEntry(text)) } }
        if (state.panel == BoardPanel.Participants) {
            if (expanded) ParticipantsPanel(state, copy, onAction) else ParticipantsSheet(state, copy, onAction)
        }

        stemTools()

        ItemContextMenu(contextMenuAt, state.selection != null, { contextMenuAt = null }, onAction)
        if (state.isLeaveConfirmationOpen) LeaveSessionDialog(onAction)
        BoardNoticeToast(
            state.notice,
            { onAction(BoardAction.DismissNotice) },
            Modifier.align(Alignment.TopCenter).windowInsetsPadding(WindowInsets.safeDrawing).padding(top = if (expanded) 76.dp else 72.dp),
        )
    }
}

@Composable
private fun StemTools(
    state: BoardUiState,
    layoutMode: LayoutMode,
    insertCenter: () -> Point,
    latexViewModel: @Composable () -> LatexEditorViewModel,
    grapherViewModel: @Composable () -> GrapherViewModel,
    onAction: (BoardAction) -> Unit,
) {
    val dismiss = { onAction(BoardAction.CloseStemTool) }
    val inserted = { edit: BoardEdit.Added -> onAction(BoardAction.StemItemInserted(edit)) }
    when (state.stemTool) {
        StemTool.Formula -> LatexEditorTool(latexViewModel(), layoutMode, state.editContext, insertCenter, dismiss, inserted)
        StemTool.Graph -> GrapherTool(grapherViewModel(), layoutMode, state.editContext, insertCenter, dismiss, inserted)
        null -> Unit
    }
}

/**
 * Board shortcuts (design D7). Uses bubbling key events, so keys typed into a text field
 * (LaTeX, grapher) are consumed there and never trigger tools.
 */
private fun handleBoardKey(
    event: KeyEvent,
    state: BoardUiState,
    onAction: (BoardAction) -> Unit,
    setSpaceHeld: (Boolean) -> Unit,
    zoom: (Float) -> Unit,
    fit: () -> Unit,
): Boolean {
    if (event.key == Key.Spacebar) {
        setSpaceHeld(event.type == KeyEventType.KeyDown)
        return true
    }
    if (event.type != KeyEventType.KeyDown) return false
    val command = event.isCtrlPressed || event.isMetaPressed
    when {
        command && event.key == Key.Z -> onAction(if (event.isShiftPressed) BoardAction.Redo else BoardAction.Undo)
        command && event.key == Key.Y -> onAction(BoardAction.Redo)
        command && event.key == Key.D -> onAction(BoardAction.DuplicateSelection)
        command && (event.key == Key.Equals || event.key == Key.Plus || event.key == Key.NumPadAdd) -> zoom(1.25f)
        command && (event.key == Key.Minus || event.key == Key.NumPadSubtract) -> zoom(0.8f)
        command && (event.key == Key.Zero || event.key == Key.NumPad0) -> fit()
        event.key == Key.Delete || event.key == Key.Backspace -> if (state.selection != null) onAction(BoardAction.DeleteSelection) else return false
        event.key == Key.Escape -> onAction(BoardAction.Back)
        !command -> {
            val tool = Tool.forShortcut(event.utf16CodePoint.toChar()) ?: return false
            onAction(BoardAction.SelectTool(tool))
        }
        else -> return false
    }
    return true
}

private fun sampleBoardState(
    tool: Tool = Tool.Pen,
    isToolOptionsOpen: Boolean = false,
    canEdit: Boolean = true,
    showOffline: Boolean = false,
): BoardUiState {
    val items: ImmutableList<CanvasItem> = persistentListOf(
        ShapeItem(ItemId("item-1"), ShapeKind.Arrow, Point(60f, 420f), Point(560f, 420f), InkColor.Black, StrokeWidth.Thin),
        ShapeItem(ItemId("item-2"), ShapeKind.Arrow, Point(60f, 420f), Point(60f, 60f), InkColor.Black, StrokeWidth.Thin),
        ShapeItem(ItemId("item-3"), ShapeKind.Arrow, Point(60f, 420f), Point(130f, 330f), InkColor.Red, StrokeWidth.Medium),
        TextItem(ItemId("item-4"), "Vectors & Planes", Bounds(290f, 70f, 450f, 98f), InkColor.Purple),
    )
    return BoardUiState(
        boardId = BoardId("kinematics"),
        title = "Kinematics & Projectiles",
        isLoading = false,
        role = SessionRole.Host,
        connection = if (showOffline) ConnectionStatus.Reconnecting(5000L) else ConnectionStatus.Hosting(2),
        showOfflineBanner = showOffline,
        peers = persistentListOf(
            Peer(PeerId("p1"), previewName("Marie"), SessionRole.Host, canDraw = true, presenceSlot = 0, isLocal = true),
            Peer(PeerId("p2"), previewName("Chen"), SessionRole.Student, canDraw = false, presenceSlot = 1, isLocal = false),
        ),
        sessionAddress = HostAddress("192.168.1.15", 8080),
        items = items,
        toolbar = ToolbarState(
            active = tool,
            canUndo = true,
            canRedo = false,
            canEdit = canEdit,
        ),
        options = ToolOptions(
            penKind = PenKind.Pen,
            ink = InkColor.Blue,
            width = StrokeWidth.Medium,
        ),
        isToolOptionsOpen = isToolOptionsOpen,
    )
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun BoardScreenPreviewMobileIdleLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    BoardScreenContent(sampleBoardState())
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun BoardScreenPreviewMobileIdleDark() = SyncBoardPreview(dark = true, LayoutMode.Compact) {
    BoardScreenContent(sampleBoardState())
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun BoardScreenPreviewDesktopIdleLight() = SyncBoardPreview(dark = false, LayoutMode.Expanded) {
    BoardScreenContent(sampleBoardState())
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun BoardScreenPreviewDesktopIdleDark() = SyncBoardPreview(dark = true, LayoutMode.Expanded) {
    BoardScreenContent(sampleBoardState())
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun BoardScreenPreviewMobileDrawing() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    BoardScreenContent(sampleBoardState(), chromeVisible = false)
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun BoardScreenPreviewDesktopOptions() = SyncBoardPreview(dark = false, LayoutMode.Expanded) {
    BoardScreenContent(sampleBoardState(tool = Tool.Pen, isToolOptionsOpen = true))
}

private fun previewName(raw: String) = DisplayName.parse(raw).getOrThrow()
