package org.abdat.syncboard.board.ui

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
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
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import kotlin.math.abs
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import org.abdat.syncboard.board.application.MediaSource
import org.abdat.syncboard.board.domain.BoardEdit
import org.abdat.syncboard.board.domain.CanvasItem
import org.abdat.syncboard.board.domain.PenKind
import org.abdat.syncboard.board.domain.ShapeItem
import org.abdat.syncboard.board.domain.ShapeKind
import org.abdat.syncboard.board.domain.SoundItem
import org.abdat.syncboard.board.domain.StrokeWidth
import org.abdat.syncboard.board.domain.TextItem
import org.abdat.syncboard.board.presentation.BoardAction
import org.abdat.syncboard.board.presentation.BoardPanel
import org.abdat.syncboard.board.presentation.BoardUiState
import org.abdat.syncboard.board.presentation.BoardViewModel
import org.abdat.syncboard.board.presentation.ChromeVisibilityController
import org.abdat.syncboard.board.presentation.LaserUi
import org.abdat.syncboard.board.presentation.LiveStrokeUi
import org.abdat.syncboard.board.presentation.InsertKind
import org.abdat.syncboard.board.presentation.MediaKind
import org.abdat.syncboard.board.presentation.PlaybackState
import org.abdat.syncboard.board.presentation.RemoteCursorUi
import org.abdat.syncboard.board.presentation.StemTool
import org.abdat.syncboard.board.presentation.TextEditState
import org.abdat.syncboard.board.presentation.Tool
import org.abdat.syncboard.board.presentation.ToolOptions
import org.abdat.syncboard.board.presentation.ToolbarState
import org.abdat.syncboard.designsystem.adaptive.LayoutMode
import org.abdat.syncboard.designsystem.adaptive.LocalLayoutMode
import org.abdat.syncboard.designsystem.adaptive.LocalPointerKind
import org.abdat.syncboard.designsystem.adaptive.PointerKind
import org.abdat.syncboard.designsystem.adaptive.plainTextClipEntry
import org.abdat.syncboard.designsystem.preview.PreviewDims
import org.abdat.syncboard.designsystem.preview.SyncBoardPreview
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme
import org.abdat.syncboard.grapher.presentation.GrapherViewModel
import org.abdat.syncboard.grapher.ui.GrapherTool
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.Bounds
import org.abdat.syncboard.kernel.HostAddress
import org.abdat.syncboard.kernel.InkColor
import org.abdat.syncboard.kernel.ItemId
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.kernel.Point
import org.abdat.syncboard.latex.presentation.LatexEditorViewModel
import org.abdat.syncboard.latex.ui.LatexEditorTool
import org.abdat.syncboard.session.domain.ConnectionStatus
import org.abdat.syncboard.session.domain.DisplayName
import org.abdat.syncboard.session.domain.LiveEvent
import org.abdat.syncboard.session.domain.Peer
import org.abdat.syncboard.session.domain.SessionLimits
import org.abdat.syncboard.session.domain.SessionRole
import org.abdat.syncboard.board.presentation.ViewOnlyReason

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
    KeepScreenOn(enabled = state.isHost)
    val cursors = viewModel.cursors.collectAsStateWithLifecycle()
    val liveStrokes = viewModel.liveStrokes.collectAsStateWithLifecycle()
    val lasers = viewModel.lasers.collectAsStateWithLifecycle()
    val followedViewport by viewModel.followedViewport.collectAsStateWithLifecycle()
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
    var dropHover by remember { mutableStateOf(false) }

    val fit = { viewport.fit(contentBounds(state.items.map(CanvasItem::bounds)), boardSize, chromeInsets(expanded, density)) }
    val center = { Offset(boardSize.width / 2f, boardSize.height / 2f) }

    // Media from the pickers, a drop or the clipboard (media-items spec).
    val visibleWorld = {
        val topLeft = viewport.toWorld(Offset.Zero)
        val bottomRight = viewport.toWorld(Offset(boardSize.width, boardSize.height))
        Bounds(topLeft.x, topLeft.y, bottomRight.x, bottomRight.y)
    }
    val importMedia: (List<MediaSource>, Offset?) -> Unit = { files, at ->
        onAction(BoardAction.ImportMedia(files, at?.let(viewport::toWorld), visibleWorld()))
    }
    val pickMedia = rememberMediaPickers { importMedia(listOf(it), null) }
    val paste = { scope.launch { readClipboardMedia().takeIf { it.isNotEmpty() }?.let { importMedia(it, null) } } }
    val fetches by viewModel.assetFetches.collectAsStateWithLifecycle()
    val playback = viewModel.playback.collectAsStateWithLifecycle()
    // Read only while drawing, so the elapsed time redraws the canvas and recomposes nothing.
    // Where the seek bar's thumb is being dragged; the card's time label follows it.
    val seekDrag = remember { mutableStateOf<Long?>(null) }
    val media = rememberBoardMedia(viewModel::loadAsset, fetches) {
        playback.value?.let { it.itemId to PlaybackUi(it.playing, it.positionMillis, it.durationMillis, seekDrag.value) }
    }

    // System back closes the innermost overlay first; the ViewModel decides (design D7).
    NavigationBackHandler(rememberNavigationEventState(NavigationEventInfo.None), onBackCompleted = { onAction(BoardAction.Back) })

    // Board tools place items where the user is looking (board-tools spec). snapshotFlow conflates,
    // so the pause sends at most four rectangles a second, always ending on the latest one.
    LaunchedEffect(viewport) {
        snapshotFlow { if (viewport.isInitialized && boardSize != Size.Zero) visibleWorld() else null }
            .collect { area ->
                if (area != null) onAction(BoardAction.ViewChanged(area))
                delay(VIEW_REPORT_MILLIS)
            }
    }
    LaunchedEffect(state.isLoading, boardSize) {
        if (!state.isLoading && !viewport.isInitialized && boardSize != Size.Zero) fit()
    }
    // Keep keyboard shortcuts working once a text field (STEM tool, text editor) closes.
    val isTyping = state.isTyping
    LaunchedEffect(isTyping) {
        if (!isTyping) focusRequester.requestFocus()
    }

    Box(
        Modifier
            .fillMaxSize()
            .onSizeChanged { boardSize = it.toSize() }
            .mediaDropTarget(state.canEdit, onHover = { dropHover = it }) { files, at -> importMedia(files, at) }
            .focusRequester(focusRequester)
            .focusable()
            .onKeyEvent { event ->
                handleBoardKey(
                    event, state, onAction,
                    setSpaceHeld = { spaceHeld = it },
                    zoom = { factor -> viewport.zoomBy(factor, center()); onAction(BoardAction.ViewportMovedByUser) },
                    fit = { fit(); onAction(BoardAction.ViewportMovedByUser) },
                    paste = { paste() },
                )
            },
    ) {
        BoardScreenContent(
            state = state,
            layoutMode = layoutMode,
            chromeVisible = chromeVisible,
            viewport = viewport,
            cursors = cursors,
            liveStrokes = liveStrokes,
            lasers = lasers,
            followedViewport = followedViewport,
            onAction = onAction,
            onGestureStart = { if (expanded) onAction(BoardAction.DismissToolOptions) else chrome.onGestureStart() },
            onGestureEnd = { if (!expanded) chrome.onGestureEnd() },
            stemTools = {
                StemTools(state, layoutMode, { viewport.worldCenter(boardSize) }, latexViewModel, grapherViewModel, onAction)
            },
            media = media,
            onPickMedia = pickMedia,
            isDropTarget = dropHover,
            playback = playback.value,
            seekDrag = seekDrag,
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
    lasers: State<ImmutableList<LaserUi>> = remember { mutableStateOf(persistentListOf()) },
    followedViewport: LiveEvent.Viewport? = null,
    onAction: (BoardAction) -> Unit = {},
    onGestureStart: () -> Unit = {},
    onGestureEnd: () -> Unit = {},
    stemTools: @Composable () -> Unit = {},
    media: CanvasMedia = CanvasMedia.None,
    onPickMedia: (MediaKind) -> Unit = {},
    /** A file is being dragged over the board: show where it will land. */
    isDropTarget: Boolean = false,
    /** The sound card loaded on this device, which gets the seek bar. */
    playback: PlaybackState? = null,
    seekDrag: MutableState<Long?> = remember { mutableStateOf(null) },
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

    // Host: report viewport changes so Follow me shares them (spotlight spec).
    LaunchedEffect(viewport, state.isHost, state.spotlightOn, boardSize) {
        if (!state.isHost) return@LaunchedEffect
        snapshotFlow {
            if (viewport.isInitialized && boardSize != Size.Zero) {
                viewport.worldCenter(boardSize) to viewport.spotlightZoom(boardSize)
            } else null
        }
            .filterNotNull()
            .distinctUntilChanged()
            .collect { (center, zoom) -> onAction(BoardAction.ViewportChanged(center, zoom)) }
    }

    // Student: smoothly animate to the host's viewport while following (spotlight spec).
    LaunchedEffect(followedViewport, boardSize) {
        val target = followedViewport ?: return@LaunchedEffect
        if (boardSize == Size.Zero) return@LaunchedEffect
        if (!viewport.isInitialized) {
            viewport.lookAt(target.center, target.zoom, boardSize)
            return@LaunchedEffect
        }
        val startCenter = viewport.worldCenter(boardSize)
        val startZoom = viewport.spotlightZoom(boardSize)
        if (abs(startCenter.x - target.center.x) < 0.5f && abs(startCenter.y - target.center.y) < 0.5f && abs(startZoom - target.zoom) < 0.005f) {
            viewport.lookAt(target.center, target.zoom, boardSize)
            return@LaunchedEffect
        }
        animate(0f, 1f, animationSpec = tween(SPOTLIGHT_TWEEN_MILLIS)) { fraction, _ ->
            val cx = startCenter.x + (target.center.x - startCenter.x) * fraction
            val cy = startCenter.y + (target.center.y - startCenter.y) * fraction
            val z = startZoom + (target.zoom - startZoom) * fraction
            viewport.lookAt(Point(cx, cy), z, boardSize)
        }
    }

    val callbacks = remember(onAction, expanded, density, onGestureStart, onGestureEnd) {
        CanvasCallbacks(
            onStroke = { onAction(BoardAction.StrokeDrawn(it)) },
            onShape = { start, end -> onAction(BoardAction.ShapeDrawn(start, end)) },
            onErase = { path, radius -> onAction(BoardAction.Erase(path, radius)) },
            onTap = { point, slop -> onAction(BoardAction.TapCanvas(point, slop)) },
            onDoubleTap = { point, slop -> onAction(BoardAction.DoubleTapCanvas(point, slop)) },
            onSecondaryClick = { position ->
                onAction(BoardAction.SelectAt(viewport.toWorld(position), 8f / viewport.pxPerUnit * density))
                contextMenuAt = position
            },
            onGestureStart = onGestureStart,
            onGestureEnd = onGestureEnd,
            onStrokeProgress = { points, isStart -> onAction(BoardAction.StrokeProgress(points, isStart)) },
            onPointerMoved = { onAction(BoardAction.PointerMoved(it)) },
            onLaser = { point, down -> onAction(BoardAction.LaserMoved(point, down)) },
            onViewportGesture = { onAction(BoardAction.ViewportMovedByUser) },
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
            hiddenItemId = state.textEdit?.itemId,
            media = media,
        )
        if (isDropTarget) {
            Box(Modifier.fillMaxSize().border(3.dp, SyncBoardTheme.colors.primary))
        }
        LiveInkLayer(liveStrokes, viewport)
        LaserLayer(lasers, viewport)
        RemoteCursorLayer(cursors, viewport)
        SelectionOverlay(
            state.selection, viewport, pointerKind, state.canEdit,
            safeTop = BoardToastTop.value * density,
            safeBottomInset = dockInset(expanded, density),
            onAction = onAction,
        )
        val loadedCard = playback?.let { p -> state.items.firstOrNull { it.id == p.itemId } as? SoundItem }
        if (loadedCard != null && state.textEdit == null) {
            SoundSeekOverlay(loadedCard, playback, viewport, seekDrag, onAction)
        }
        state.textEdit?.let { edit ->
            TextEditOverlay(edit, viewport, onAction)
            KeepAboveKeyboard(edit, viewport, boardSize)
        }

        val spacing = SyncBoardTheme.spacing
        // Insert (board-chrome spec): pickers and Frame need the screen, the rest is the view model's.
        val insert: InsertHandler = { kind ->
            onAction(BoardAction.InsertChosen(kind))
            when (kind) {
                InsertKind.Image -> onPickMedia(MediaKind.Image)
                InsertKind.Sound -> onPickMedia(MediaKind.Sound)
                InsertKind.Photo -> onPickMedia(MediaKind.Photo)
                InsertKind.Frame -> {
                    val topLeft = viewport.toWorld(Offset.Zero)
                    val bottomRight = viewport.toWorld(Offset(boardSize.width, boardSize.height))
                    onAction(BoardAction.InsertFrame(Bounds(topLeft.x, topLeft.y, bottomRight.x, bottomRight.y)))
                }
                InsertKind.Formula, InsertKind.Graph -> Unit
            }
        }
        if (expanded) {
            ExpandedBoardChrome(
                state, viewport, center, fit,
                rightInset = if (state.panel != null) PANEL_WIDTH + spacing.chromeInset else 0.dp,
                onAction = onAction,
                onInsert = insert,
            )
        } else {
            // The chrome stays out of the way while typing (text-editing spec).
            CompactBoardChrome(state, chromeVisible && state.textEdit == null, onAction)
            if (state.isInsertOpen) InsertSheet(onChoose = insert, onDismiss = { onAction(BoardAction.DismissToolOptions) })
        }

        val copy: (String) -> Unit = { text -> scope.launch { clipboard.setClipEntry(plainTextClipEntry(text)) } }
        if (state.panel == BoardPanel.Participants) {
            if (expanded) ParticipantsPanel(state, copy, onAction) else ParticipantsSheet(state, copy, onAction)
        }

        stemTools()

        ItemContextMenu(contextMenuAt, state.selection != null, { contextMenuAt = null }, onAction)
        if (state.isLeaveConfirmationOpen) LeaveSessionDialog(state.isHost, state.peers.size, onAction)
        state.removeConfirmation?.let { RemovePeerDialog(it, onAction) }
        if (state.isClearConfirmationOpen) ClearBoardDialog(onAction)
        PresenceToast(
            state.presenceNotice,
            Modifier.align(Alignment.TopEnd).windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(top = BoardToastTop, end = if (state.panel != null && expanded) PANEL_WIDTH + spacing.xxl else spacing.chromeInset),
        )
        BoardNoticeToast(
            state.notice,
            { onAction(BoardAction.DismissNotice) },
            Modifier.align(Alignment.TopCenter).windowInsetsPadding(WindowInsets.safeDrawing).padding(top = BoardToastTop, start = spacing.chromeInset, end = spacing.chromeInset),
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
 * Board shortcuts (design D7). Uses bubbling key events. On desktop a text field (text editor,
 * LaTeX, grapher) inserts text from KeyTyped and lets the KeyDown bubble up here, so plain-key
 * shortcuts are skipped while [BoardUiState.isTyping]; Ctrl/Cmd shortcuts still work.
 */
private fun handleBoardKey(
    event: KeyEvent,
    state: BoardUiState,
    onAction: (BoardAction) -> Unit,
    setSpaceHeld: (Boolean) -> Unit,
    zoom: (Float) -> Unit,
    fit: () -> Unit,
    paste: () -> Unit,
): Boolean {
    if (event.key == Key.Spacebar) {
        // Always release, so Space held on the board and let go in an editor cannot stick.
        if (event.type == KeyEventType.KeyUp) {
            setSpaceHeld(false)
            return !state.isTyping
        }
        if (state.isTyping) return false
        setSpaceHeld(event.type == KeyEventType.KeyDown)
        return true
    }
    if (event.type != KeyEventType.KeyDown) return false
    val command = event.isCtrlPressed || event.isMetaPressed
    if (!command && state.isTyping) return false
    when {
        command && event.key == Key.Z -> onAction(if (event.isShiftPressed) BoardAction.Redo else BoardAction.Undo)
        command && event.key == Key.Y -> onAction(BoardAction.Redo)
        command && event.key == Key.D -> onAction(BoardAction.DuplicateSelection)
        // Text fields consume their own paste, so this only sees a paste on the board itself.
        command && event.key == Key.V -> if (state.canEdit) paste() else return false
        command && (event.key == Key.Equals || event.key == Key.Plus || event.key == Key.NumPadAdd) -> zoom(1.25f)
        command && (event.key == Key.Minus || event.key == Key.NumPadSubtract) -> zoom(0.8f)
        command && (event.key == Key.Zero || event.key == Key.NumPad0) -> fit()
        event.key == Key.Delete || event.key == Key.Backspace -> if (state.selection != null) onAction(BoardAction.DeleteSelection) else return false
        event.key == Key.Enter || event.key == Key.NumPadEnter ->
            if (state.selection is TextItem) onAction(BoardAction.EditSelectedText) else return false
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
    isInsertOpen: Boolean = false,
    selectedIndex: Int? = null,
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
        isInsertOpen = isInsertOpen,
        selection = selectedIndex?.let { items[it] },
    )
}

/** A student whose drawing the host turned off, with the laser allowed (screen 15). */
private fun sampleViewOnlyState(): BoardUiState = sampleBoardState(tool = Tool.Select, canEdit = false).copy(
    role = SessionRole.Student,
    connection = ConnectionStatus.Live(2),
    viewOnlyReason = ViewOnlyReason.DrawingOff,
    toolbar = ToolbarState(active = Tool.Select, canEdit = false, canPoint = true),
    isFollowingHost = true,
    spotlightOn = true,
    peers = persistentListOf(
        Peer(PeerId("p1"), previewName("Ms. Haddad"), SessionRole.Host, canDraw = true, presenceSlot = 0, isLocal = false),
        Peer(PeerId("p2"), previewName("Chen"), SessionRole.Student, canDraw = false, presenceSlot = 1, isLocal = true),
    ),
)

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun BoardScreenPreviewMobileInsertLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    BoardScreenContent(sampleBoardState(isInsertOpen = true))
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun BoardScreenPreviewDesktopInsertDark() = SyncBoardPreview(dark = true, LayoutMode.Expanded) {
    BoardScreenContent(sampleBoardState(isInsertOpen = true))
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun BoardScreenPreviewMobileSelectionLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    BoardScreenContent(sampleBoardState(tool = Tool.Select, selectedIndex = 3))
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun BoardScreenPreviewMobileViewOnlyLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    BoardScreenContent(sampleViewOnlyState())
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun BoardScreenPreviewDesktopViewOnlyDark() = SyncBoardPreview(dark = true, LayoutMode.Expanded) {
    BoardScreenContent(sampleViewOnlyState())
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

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun BoardScreenPreviewMobileTextEdit() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    BoardScreenContent(sampleBoardState(tool = Tool.Text).copy(textEdit = sampleTextEdit))
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun BoardScreenPreviewDesktopTextEdit() = SyncBoardPreview(dark = true, LayoutMode.Expanded) {
    BoardScreenContent(sampleBoardState(tool = Tool.Text).copy(textEdit = sampleTextEdit))
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun BoardScreenPreviewFollowingHostIndicator() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    BoardScreenContent(
        sampleBoardState().copy(
            role = SessionRole.Student,
            connection = ConnectionStatus.Live(2),
            spotlightOn = true,
            isFollowingHost = true,
        ),
    )
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun BoardScreenPreviewFollowHostChip() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    BoardScreenContent(
        sampleBoardState().copy(
            role = SessionRole.Student,
            connection = ConnectionStatus.Live(2),
            spotlightOn = true,
            isDetachedFromHost = true,
        ),
    )
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun BoardScreenPreviewLaserLayer() = SyncBoardPreview(dark = false, LayoutMode.Expanded) {
    val sampleLasers = remember {
        mutableStateOf(
            persistentListOf(
                LaserUi(
                    peerId = PeerId("p1"),
                    presenceSlot = 0,
                    trail = listOf(Point(220f, 180f), Point(260f, 140f), Point(300f, 110f), Point(340f, 95f)),
                    down = true,
                ),
            ),
        )
    }
    BoardScreenContent(
        state = sampleBoardState(tool = Tool.Laser).copy(
            spotlightOn = true,
            toolbar = ToolbarState(active = Tool.Laser, canUndo = true, canEdit = true, canPoint = true),
        ),
        lasers = sampleLasers,
    )
}

/** The sample board's "Vectors & Planes" label, open in the editor. */
/** How often the board reports what it shows to board tools, at most. */
private const val VIEW_REPORT_MILLIS = 250L
private val SPOTLIGHT_TWEEN_MILLIS = SessionLimits().spotlightTweenMillis.toInt()

private val sampleTextEdit = TextEditState(ItemId("item-4"), Point(290f, 70f), "Vectors & Planes", 22f, InkColor.Purple)

private fun previewName(raw: String) = DisplayName.parse(raw).getOrThrow()

/**
 * Phones: when the software keyboard opens over the text being edited, pans (never zooms) the board
 * just enough to show the whole box above it (text-editing spec).
 */
@Composable
private fun KeepAboveKeyboard(edit: TextEditState, viewport: ViewportState, boardSize: Size) {
    val density = LocalDensity.current
    val spacing = SyncBoardTheme.spacing
    val keyboard = WindowInsets.ime.getBottom(density)
    val margin = with(density) { spacing.lg.toPx() }
    LaunchedEffect(keyboard, edit.height) {
        if (keyboard == 0 || boardSize == Size.Zero) return@LaunchedEffect
        val height = maxOf(edit.height, edit.fontSize * 1.25f)
        val bottom = viewport.toScreen(Point(edit.anchor.x, edit.anchor.y + height)).y
        val limit = boardSize.height - keyboard - margin
        if (bottom > limit) viewport.panBy(Offset(0f, limit - bottom))
    }
}
