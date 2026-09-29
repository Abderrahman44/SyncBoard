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

    val callbacks = remember(onAction, chrome, expanded, density) {
        CanvasCallbacks(
            onStroke = { onAction(BoardAction.StrokeDrawn(it)) },
            onShape = { start, end -> onAction(BoardAction.ShapeDrawn(start, end)) },
            onErase = { path, radius -> onAction(BoardAction.Erase(path, radius)) },
            onTap = { point, slop -> onAction(BoardAction.TapCanvas(point, slop)) },
            onSecondaryClick = { position ->
                onAction(BoardAction.SelectAt(viewport.toWorld(position), 8f / viewport.pxPerUnit * density))
                contextMenuAt = position
            },
            onGestureStart = {
                if (expanded) onAction(BoardAction.DismissToolOptions) else chrome.onGestureStart()
            },
            onGestureEnd = { if (!expanded) chrome.onGestureEnd() },
        )
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(SyncBoardTheme.colors.canvas)
            .onSizeChanged { boardSize = it.toSize() }
            .focusRequester(focusRequester)
            .focusable()
            .onKeyEvent { event ->
                handleBoardKey(event, state, onAction, setSpaceHeld = { spaceHeld = it }, zoom = { factor -> viewport.zoomBy(factor, center()) }, fit = fit)
            },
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

        StemTools(state, layoutMode, { viewport.worldCenter(boardSize) }, latexViewModel, grapherViewModel, onAction)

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
