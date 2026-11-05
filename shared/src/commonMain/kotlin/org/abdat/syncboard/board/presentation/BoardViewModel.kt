package org.abdat.syncboard.board.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableSet
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.abdat.syncboard.app.navigation.Navigator
import org.abdat.syncboard.app.navigation.Route
import org.abdat.syncboard.board.application.AddItemUseCase
import org.abdat.syncboard.board.application.ApplyEditUseCase
import org.abdat.syncboard.board.application.AssetFetchState
import org.abdat.syncboard.board.application.AssetStore
import org.abdat.syncboard.board.application.BoardScreenLink
import org.abdat.syncboard.board.application.DeleteItemUseCase
import org.abdat.syncboard.board.application.DuplicateItemUseCase
import org.abdat.syncboard.board.application.EditContext
import org.abdat.syncboard.board.application.EraseItemsUseCase
import org.abdat.syncboard.board.application.FlushBoardsUseCase
import org.abdat.syncboard.board.application.ImportMediaUseCase
import org.abdat.syncboard.board.application.ObserveBoardUseCase
import org.abdat.syncboard.board.application.ReorderItemUseCase
import org.abdat.syncboard.board.application.SoundPlayer
import org.abdat.syncboard.board.application.UpdateItemUseCase
import org.abdat.syncboard.board.domain.BoardContent
import org.abdat.syncboard.board.domain.BoardEdit
import org.abdat.syncboard.board.domain.BoardError
import org.abdat.syncboard.board.domain.BoardLimits
import org.abdat.syncboard.board.domain.CanvasItem
import org.abdat.syncboard.board.domain.EditHistory
import org.abdat.syncboard.board.domain.FreehandStroke
import org.abdat.syncboard.board.domain.MediaError
import org.abdat.syncboard.board.domain.ShapeItem
import org.abdat.syncboard.board.domain.ShapeKind
import org.abdat.syncboard.board.domain.StrokeWidth
import org.abdat.syncboard.board.domain.SoundItem
import org.abdat.syncboard.board.domain.TextItem
import org.abdat.syncboard.board.domain.hitTest
import org.abdat.syncboard.discovery.domain.JoinLink
import org.abdat.syncboard.kernel.AssetId
import org.abdat.syncboard.kernel.Bounds
import org.abdat.syncboard.kernel.HostAddress
import org.abdat.syncboard.kernel.InkColor
import org.abdat.syncboard.kernel.ItemId
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.kernel.Point
import org.abdat.syncboard.kernel.TextRules
import org.abdat.syncboard.session.application.ClearBoardUseCase
import org.abdat.syncboard.session.application.LeaveSessionUseCase
import org.abdat.syncboard.session.application.ObserveAssetFetchesUseCase
import org.abdat.syncboard.session.application.ObserveBoardSessionUseCase
import org.abdat.syncboard.session.application.ObserveLiveStrokesUseCase
import org.abdat.syncboard.session.application.ObserveSessionNoticesUseCase
import org.abdat.syncboard.session.application.SendLiveEventUseCase
import org.abdat.syncboard.session.application.SpotlightUseCases
import org.abdat.syncboard.session.application.RemovePeerUseCase
import org.abdat.syncboard.session.application.SaveSessionCopyUseCase
import org.abdat.syncboard.session.application.SetEveryoneCanDrawUseCase
import org.abdat.syncboard.session.application.SetPeerDrawingPermissionUseCase
import org.abdat.syncboard.session.domain.BoardSession
import org.abdat.syncboard.session.domain.ConnectionStatus
import org.abdat.syncboard.session.domain.ErrorCode
import org.abdat.syncboard.session.domain.LiveEvent
import org.abdat.syncboard.session.domain.Peer
import org.abdat.syncboard.session.domain.PeerLaser
import org.abdat.syncboard.session.domain.PresenceChange
import org.abdat.syncboard.session.domain.PresenceTracker
import org.abdat.syncboard.session.domain.ReadOnlyReason
import org.abdat.syncboard.session.domain.SessionLimits
import org.abdat.syncboard.session.domain.SessionNotice
import org.abdat.syncboard.session.domain.SessionRole
import org.abdat.syncboard.session.domain.SpotlightState

/** The host's moderation and the student's copy (session-moderation, participant-copy specs). */
class ModerationUseCases(
    val setEveryoneCanDraw: SetEveryoneCanDrawUseCase,
    val removePeer: RemovePeerUseCase,
    val clearBoard: ClearBoardUseCase,
    val saveCopy: SaveSessionCopyUseCase,
)

/** The board feature's view of the domain, grouped so the ViewModel constructor stays readable. */
class BoardUseCases(
    val observeBoard: ObserveBoardUseCase,
    val observeBoardSession: ObserveBoardSessionUseCase,
    val addItem: AddItemUseCase,
    val updateItem: UpdateItemUseCase,
    val deleteItem: DeleteItemUseCase,
    val duplicateItem: DuplicateItemUseCase,
    val reorderItem: ReorderItemUseCase,
    val eraseItems: EraseItemsUseCase,
    val applyEdit: ApplyEditUseCase,
    val setPeerDrawingPermission: SetPeerDrawingPermissionUseCase,
    val leaveSession: LeaveSessionUseCase,
    val flushBoards: FlushBoardsUseCase,
    val observeLiveStrokes: ObserveLiveStrokesUseCase,
    val sendLiveEvent: SendLiveEventUseCase,
    val observeNotices: ObserveSessionNoticesUseCase,
    /** Null where media is unavailable (previews, some tests). */
    val importMedia: ImportMediaUseCase? = null,
    val assets: AssetStore? = null,
    /** Plays sound cards on this device only; null where there is no audio. */
    val soundPlayer: SoundPlayer? = null,
    val observeAssetFetches: ObserveAssetFetchesUseCase? = null,
    /** Null where sessions can't be moderated (some previews and tests). */
    val moderation: ModerationUseCases? = null,
    /** Follow me and the laser pointer; null where there is no live session (previews, some tests). */
    val spotlight: SpotlightUseCases? = null,
    /** Board tools follow the open board through this, and hand their edits back for undo. */
    val screenLink: BoardScreenLink = BoardScreenLink.None,
)

class BoardViewModel(
    private val route: Route.Board,
    private val useCases: BoardUseCases,
    private val navigator: Navigator,
) : ViewModel() {

    private data class LocalState(
        val tool: Tool = Tool.Pen,
        val toolBeforeStem: Tool = Tool.Pen,
        val options: ToolOptions = ToolOptions(),
        val isToolOptionsOpen: Boolean = false,
        val isInsertOpen: Boolean = false,
        val selectedId: ItemId? = null,
        val panel: BoardPanel? = null,
        val stemTool: StemTool? = null,
        val isLeaveConfirmationOpen: Boolean = false,
        val canUndo: Boolean = false,
        val canRedo: Boolean = false,
        val notice: BoardNotice? = null,
        /** No student 60 s after hosting started (app-screens: host session flow). */
        val showFirewallHint: Boolean = false,
        val textEdit: TextEditState? = null,
        val removeConfirmation: Peer? = null,
        val isClearConfirmationOpen: Boolean = false,
        val presenceNotice: PresenceChange? = null,
        val isDetachedFromHost: Boolean = false,
        val pointerPeers: ImmutableSet<PeerId> = persistentSetOf(),
    )

    private val local = MutableStateFlow(LocalState())
    private val history = EditHistory()

    /** Working copy of the selection while it is dragged, so fast deltas never read stale state. */
    private var transformBefore: CanvasItem? = null
    private var transformWorking: CanvasItem? = null

    /** The last text commit, awaited before leaving so the text is saved before the board closes. */
    private var textCommit: Job? = null

    private val board: StateFlow<BoardContent?> = useCases.observeBoard(route.boardId)
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** One upstream subscription feeds both the UI state and the cursor layer. */
    private val session: StateFlow<BoardSession?> = (route.sessionId?.let(useCases.observeBoardSession::invoke) ?: flowOf(null))
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Session without cursors: cursor movement must not recompose the whole board. */
    private val sessionWithoutCursors: Flow<BoardSession?> = session
        .map { it?.copy(cursors = emptyList()) }
        .distinctUntilChanged()

    private val spotlight: StateFlow<SpotlightState> =
        (route.sessionId?.let { id -> useCases.spotlight?.observe(id) } ?: flowOf(SpotlightState()))
            .stateIn(viewModelScope, SharingStarted.Eagerly, SpotlightState())

    /** Spotlight flags without the 30 Hz viewport, so host pans never recompose the board chrome. */
    private val spotlightFlags: Flow<Pair<Boolean, Boolean>> = spotlight
        .map { it.on to it.canPoint }
        .distinctUntilChanged()

    val state: StateFlow<BoardUiState> = combine(board, sessionWithoutCursors, local, spotlightFlags) { board, session, local, (spotlightOn, canPoint) ->
        buildState(board, session, local, spotlightOn, canPoint)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BoardUiState(boardId = route.boardId))

    /**
     * The host's viewport to follow on a student's board (spotlight spec); null when Follow me is
     * off, the student detached, or the session ended. Read in a LaunchedEffect, apart from [state].
     */
    val followedViewport: StateFlow<LiveEvent.Viewport?> = combine(
        sessionWithoutCursors,
        spotlight,
        local.map { it.isDetachedFromHost }.distinctUntilChanged(),
    ) { s, sp, detached ->
        if (s != null && s.role == SessionRole.Student && s.readOnlyReason != ReadOnlyReason.HostGone && sp.on && !detached) {
            sp.viewport
        } else {
            null
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val cursors: StateFlow<ImmutableList<RemoteCursorUi>> = session
        .map { s ->
            s?.cursors.orEmpty().mapNotNull { cursor ->
                val peer = s?.peers?.firstOrNull { it.id == cursor.peerId } ?: return@mapNotNull null
                RemoteCursorUi(peer.id, peer.name.value, peer.presenceSlot, cursor.position)
            }.toImmutableList()
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), persistentListOf())

    /** Other peers' strokes in progress, apart from [state] so 30 Hz updates never recompose the board. */
    val liveStrokes: StateFlow<ImmutableList<LiveStrokeUi>> = (route.sessionId?.let(useCases.observeLiveStrokes::invoke) ?: flowOf(emptyList()))
        .map { strokes ->
            strokes.map { LiveStrokeUi("${it.from.value}/${it.strokeKey}", it.points, it.ink, it.width) }.toImmutableList()
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), persistentListOf())

    private val localLaser = MutableStateFlow<PeerLaser?>(null)

    /** Active laser pointers (remote and our own), apart from [state] so 30 Hz updates never recompose the board. */
    val lasers: StateFlow<ImmutableList<LaserUi>> = combine(
        route.sessionId?.let { id -> useCases.spotlight?.observeLasers(id) } ?: flowOf(emptyList()),
        localLaser,
        sessionWithoutCursors.map { it?.peers.orEmpty() }.distinctUntilChanged(),
    ) { remote, own, peers ->
        val all = if (own != null) remote.filterNot { it.peerId == own.peerId } + own else remote
        all.map { laser ->
            val slot = peers.firstOrNull { it.id == laser.peerId }?.presenceSlot ?: 0
            LaserUi(laser.peerId, slot, laser.trail, laser.down)
        }.toImmutableList()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), persistentListOf())

    /** The bytes of a picture or clip on this device, for the canvas and the player. */
    suspend fun loadAsset(id: AssetId): ByteArray? = useCases.assets?.get(id)?.bytes

    private val sounds = useCases.soundPlayer?.let { SoundPlaybackController(it, viewModelScope) }

    /** The sound card playing on this device, if any (media-items spec: playback is local). */
    val playback: StateFlow<PlaybackState?> = sounds?.state ?: MutableStateFlow(null)

    /** Downloads in progress on a student (asset-transfer spec); empty elsewhere. */
    val assetFetches: StateFlow<Map<AssetId, AssetFetchState>> =
        (route.sessionId?.let { id -> useCases.observeAssetFetches?.invoke(id) } ?: flowOf(emptyMap()))
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** Our live stroke: its key, and whether one is open. */
    private var liveStrokeKey = 0
    private var pendingCursor: Point? = null
    private var cursorJob: Job? = null
    private var lastViewport: LiveEvent.Viewport? = null
    private var sentViewport: LiveEvent.Viewport? = null
    private var pendingViewport: LiveEvent.Viewport? = null
    private var viewportJob: Job? = null
    private var pendingLaser: Point? = null
    private var laserJob: Job? = null
    private var laserFadeJob: Job? = null

    init {
        watchDrawingPermission()
        watchSpotlight()
        watchNotices()
        watchHosting()
        watchEditedText()
        watchPresence()
        followDelegatedEdits()
    }

    /**
     * A host's board opens on the join info (QR code and address), and hints at the network and
     * firewall if nobody has joined after a minute (join-link spec, design D12).
     */
    private fun watchHosting() {
        if (route.sessionId == null) return
        viewModelScope.launch {
            val first = session.filterNotNull().first()
            if (first.role != SessionRole.Host) return@launch
            if (first.peers.size <= 1) local.update { it.copy(panel = BoardPanel.Participants) }
            val hasStudent: (BoardSession?) -> Boolean = { (it?.peers?.size ?: 0) > 1 }
            if (withTimeoutOrNull(FIREWALL_HINT_MILLIS) { session.first(hasStudent) } == null) {
                local.update { it.copy(showFirewallHint = true) }
                session.first(hasStudent)
                local.update { it.copy(showFirewallHint = false) }
            }
        }
    }

    fun onAction(action: BoardAction) {
        if (local.value.textEdit != null && commitsTextEdit(action)) {
            // A tap outside, Esc or Ctrl+Enter only closes the editor, and selects the result. Any
            // other action (a tool, Undo, leaving) closes it and then runs, keeping its own tool.
            val closesOnly = action is BoardAction.TapCanvas || action == BoardAction.Back || action == BoardAction.CommitTextEdit
            commitTextEdit(selectResult = closesOnly)
            if (closesOnly) return
        }
        when (action) {
            is BoardAction.SelectTool -> selectTool(action.tool)
            BoardAction.DismissToolOptions -> local.update { it.copy(isToolOptionsOpen = false, isInsertOpen = false) }
            is BoardAction.InsertChosen -> insertChosen(action.kind)
            is BoardAction.InsertFrame -> addFrame(action.visible)
            is BoardAction.SetPenKind -> updateOptions { it.copy(penKind = action.kind) }
            is BoardAction.SetInk -> updateOptions { it.copy(ink = action.ink) }
            is BoardAction.SetStrokeWidth -> updateOptions {
                if (local.value.tool == Tool.Eraser) it.copy(eraserWidth = action.width) else it.copy(width = action.width)
            }
            is BoardAction.SetShape -> updateOptions { it.copy(shape = action.kind) }
            BoardAction.Undo -> undo()
            BoardAction.Redo -> redo()

            is BoardAction.StrokeDrawn -> addStroke(action.points)
            is BoardAction.StrokeProgress -> shareStrokeProgress(action)
            is BoardAction.PointerMoved -> shareCursor(action.point)
            is BoardAction.ShapeDrawn -> addShape(action.start, action.end)
            is BoardAction.Erase -> erase(action.path, action.radius)
            is BoardAction.TapCanvas -> tap(action.point, action.slop)
            is BoardAction.DoubleTapCanvas -> doubleTap(action.point, action.slop)
            is BoardAction.SelectAt -> items().hitTest(action.point, action.slop)?.let { hit ->
                local.update { it.copy(tool = Tool.Select, selectedId = hit.id, isToolOptionsOpen = false, stemTool = null) }
            }

            is BoardAction.TransformSelection -> transform(action.transform)
            BoardAction.TransformFinished -> finishTransform()
            BoardAction.DeleteSelection -> deleteSelection()
            is BoardAction.SetSelectionInk -> recolorSelection(action.ink)
            BoardAction.DuplicateSelection -> duplicateSelection()
            is BoardAction.ReorderSelection -> reorderSelection(action.toFront)
            BoardAction.ClearSelection -> local.update { it.copy(selectedId = null) }

            BoardAction.EditSelectedText -> (items().find(local.value.selectedId) as? TextItem)?.let(::beginTextEdit)
            is BoardAction.TextEditChanged -> local.update { state ->
                state.copy(textEdit = state.textEdit?.copy(text = action.text, width = action.width, height = action.height))
            }
            BoardAction.CommitTextEdit -> Unit
            is BoardAction.ImportMedia -> importMedia(action)
            // Local playback, not an edit: allowed on read-only boards.
            is BoardAction.SeekSound -> sounds?.seekTo(action.itemId, action.millis)
            is BoardAction.ViewChanged -> useCases.screenLink.viewed(route.boardId, action.visibleArea)
            is BoardAction.ViewportChanged -> shareViewport(action.center, action.zoom)
            BoardAction.ViewportMovedByUser -> detachFromSpotlight()
            BoardAction.RejoinSpotlight -> rejoinSpotlight()
            is BoardAction.SetSpotlight -> setSpotlight(action.on)
            is BoardAction.SetPeerCanPoint -> setPeerCanPoint(action.peerId, action.canPoint)
            is BoardAction.SetEveryoneCanPoint -> session.value?.peers.orEmpty()
                .filter { it.role == SessionRole.Student && !it.isLocal }
                .forEach { setPeerCanPoint(it.id, action.canPoint) }
            is BoardAction.LaserMoved -> shareLaser(action)

            BoardAction.OpenParticipants -> local.update { it.copy(panel = BoardPanel.Participants, isToolOptionsOpen = false) }
            BoardAction.ClosePanel -> local.update { it.copy(panel = null) }
            is BoardAction.SetPeerCanDraw -> setPeerCanDraw(action)
            is BoardAction.SetEveryoneCanDraw -> moderate { session, moderation -> moderation.setEveryoneCanDraw(session, action.canDraw) }
            is BoardAction.RequestRemovePeer -> requestRemove(action.peerId)
            BoardAction.ConfirmRemovePeer -> confirmRemove()
            BoardAction.CancelRemovePeer -> local.update { it.copy(removeConfirmation = null) }
            BoardAction.RequestClearBoard -> if (session.value?.role == SessionRole.Host) {
                local.update { it.copy(isClearConfirmationOpen = true) }
            }
            BoardAction.ConfirmClearBoard -> confirmClear()
            BoardAction.CancelClearBoard -> local.update { it.copy(isClearConfirmationOpen = false) }
            BoardAction.SaveCopy -> saveCopy(thenLeave = false)
            BoardAction.SaveCopyAndLeave -> saveCopy(thenLeave = true)

            BoardAction.CloseStemTool -> closeStemTool()
            is BoardAction.StemItemInserted -> {
                record(action.edit)
                closeStemTool()
                local.update { it.copy(tool = Tool.Select, selectedId = action.edit.item.id) }
            }

            BoardAction.DismissNotice -> local.update { it.copy(notice = null) }
            BoardAction.RequestLeave -> requestLeave()
            BoardAction.ConfirmLeave -> leave()
            BoardAction.CancelLeave -> local.update { it.copy(isLeaveConfirmationOpen = false) }
            BoardAction.Back -> back()
        }
    }

    // region State assembly

    private fun buildState(
        board: BoardContent?,
        session: BoardSession?,
        local: LocalState,
        spotlightOn: Boolean,
        canPointFlag: Boolean,
    ): BoardUiState {
        val items = board?.items.orEmpty()
        val canEdit = canEdit(session)
        val canPoint = canPoint(session, canPointFlag)
        // A view-only student keeps browsing with Select even if their last tool was Pen; losing laser permission drops Laser.
        val tool = when {
            local.tool == Tool.Laser && !canPoint -> Tool.Select
            !canEdit && local.tool.editsBoard -> Tool.Select
            else -> local.tool
        }
        val sessionActive = session != null && session.readOnlyReason != ReadOnlyReason.HostGone
        val activeSpotlight = sessionActive && spotlightOn
        val studentSpotlight = activeSpotlight && session.role == SessionRole.Student
        return BoardUiState(
            boardId = route.boardId,
            title = session?.session?.name?.value ?: board?.title?.value.orEmpty(),
            isLoading = board == null || (route.sessionId != null && session == null),
            role = session?.role,
            connection = session?.connection,
            showOfflineBanner = session?.connection.isOfflineLongEnough(),
            peers = session?.peers.orEmpty().toImmutableList(),
            sessionAddress = session?.session?.address,
            otherAddresses = session?.session?.otherAddresses.orEmpty().toImmutableList(),
            joinLink = session?.takeIf { it.role == SessionRole.Host && it.session.address.host != HostAddress.LOOPBACK }
                ?.let { JoinLink(it.session.address, it.session.name).toUri() },
            showFirewallHint = local.showFirewallHint,
            items = items.toImmutableList(),
            toolbar = ToolbarState(tool, local.canUndo && canEdit, local.canRedo && canEdit, canEdit, canPoint),
            options = local.options,
            isToolOptionsOpen = local.isToolOptionsOpen && canEdit,
            isInsertOpen = local.isInsertOpen && canEdit,
            selection = items.find(local.selectedId),
            panel = local.panel,
            stemTool = local.stemTool,
            isLeaveConfirmationOpen = local.isLeaveConfirmationOpen,
            notice = local.notice,
            viewOnlyReason = viewOnlyReason(session, canEdit),
            textEdit = local.textEdit?.takeIf { canEdit },
            studentsCanDraw = session?.session?.studentsCanDraw ?: true,
            sessionPin = session?.pin?.value,
            removeConfirmation = local.removeConfirmation,
            isClearConfirmationOpen = local.isClearConfirmationOpen,
            presenceNotice = local.presenceNotice,
            spotlightOn = activeSpotlight,
            isFollowingHost = studentSpotlight && !local.isDetachedFromHost,
            isDetachedFromHost = studentSpotlight && local.isDetachedFromHost,
            pointerPeers = local.pointerPeers,
        )
    }

    private fun canPoint(session: BoardSession? = this.session.value, flag: Boolean = this.spotlight.value.canPoint): Boolean =
        route.sessionId != null && session != null && session.readOnlyReason != ReadOnlyReason.HostGone &&
            (session.role == SessionRole.Host || flag)

    private fun viewOnlyReason(session: BoardSession?, canEdit: Boolean): ViewOnlyReason? = when {
        session == null || canEdit -> null
        session.readOnlyReason == ReadOnlyReason.HostGone -> ViewOnlyReason.SessionEnded
        session.readOnlyReason == ReadOnlyReason.OutboxFull -> ViewOnlyReason.OutboxFull
        else -> ViewOnlyReason.DrawingOff
    }

    private fun canEdit(session: BoardSession? = this.session.value): Boolean =
        if (route.sessionId == null) true else session?.canDraw == true

    private fun context() = EditContext(route.boardId, canEdit())

    private fun items(): List<CanvasItem> = board.value?.items.orEmpty()

    private fun ConnectionStatus?.isOfflineLongEnough() = when (this) {
        is ConnectionStatus.Reconnecting -> disconnectedForMillis >= OFFLINE_BANNER_DELAY_MILLIS
        ConnectionStatus.Offline -> true
        else -> false
    }

    /** When the host flips this student's permission, adapt the tools and tell the user once. */
    private fun watchDrawingPermission() {
        if (route.sessionId == null) return
        viewModelScope.launch {
            session.filterNotNull()
                .map { it.canDraw }
                .distinctUntilChanged()
                .drop(1)
                .collect { canDraw ->
                    local.update { state ->
                        if (canDraw) state.copy(notice = BoardNotice.DrawingEnabledByHost)
                        else state.copy(
                            notice = BoardNotice.DrawingDisabledByHost,
                            tool = if (state.tool.editsBoard) Tool.Select else state.tool,
                            isToolOptionsOpen = false,
                            stemTool = null,
                            // A read-only board closes the editor without committing (text-editing spec).
                            textEdit = null,
                        )
                    }
                }
        }
    }

    /**
     * Resets the student's detached state whenever Follow me is toggled on or off, or when the
     * host leaves, and drops the Laser tool if pointer permission is revoked (spotlight spec).
     */
    private fun watchSpotlight() {
        if (route.sessionId == null) return
        viewModelScope.launch {
            spotlight.map { it.on }.distinctUntilChanged().collect {
                local.update { state -> state.copy(isDetachedFromHost = false) }
            }
        }
        viewModelScope.launch {
            spotlight.map { it.canPoint }.distinctUntilChanged().collect { allowed ->
                if (!allowed) {
                    local.update { state -> if (state.tool == Tool.Laser) state.copy(tool = Tool.Select) else state }
                }
            }
        }
        viewModelScope.launch {
            session.filterNotNull().map { it.readOnlyReason }.distinctUntilChanged().collect { reason ->
                if (reason == ReadOnlyReason.HostGone) {
                    local.update { state ->
                        state.copy(
                            isDetachedFromHost = false,
                            tool = if (state.tool == Tool.Laser) Tool.Select else state.tool,
                        )
                    }
                }
            }
        }
    }

    /** Session events shown once: a refused edit, the end of the session (design D7). */
    private fun watchNotices() {
        val sessionId = route.sessionId ?: return
        viewModelScope.launch {
            useCases.observeNotices(sessionId).collect { notice ->
                val shown = when (notice) {
                    is SessionNotice.EditRefused -> when (notice.code) {
                        ErrorCode.LOCKED -> BoardNotice.DrawingDisabledByHost
                        ErrorCode.TOO_LARGE -> BoardNotice.ItemTooLargeToShare
                        else -> null
                    }
                    SessionNotice.Ended -> BoardNotice.SessionEnded
                    SessionNotice.Removed -> BoardNotice.RemovedByHost
                }
                if (shown != null) local.update { it.copy(notice = shown) }
            }
        }
    }

    /**
     * Another peer deleted the text being edited: close the editor and say why. A sound card that
     * leaves the board stops playing.
     */
    private fun watchEditedText() {
        viewModelScope.launch {
            board.filterNotNull().collect { content ->
                sounds?.stopUnless { id -> content.items.any { it.id == id } }
                val id = local.value.textEdit?.itemId ?: return@collect
                if (content.items.none { it.id == id }) {
                    local.update { it.copy(textEdit = null, notice = BoardNotice.TextDeletedRemotely) }
                }
            }
        }
    }

    // endregion

    // region Live

    /** Shares the pen stroke in progress while this device may draw (live-canvas spec). */
    private fun shareStrokeProgress(action: BoardAction.StrokeProgress) {
        val sessionId = route.sessionId ?: return
        if (!canEdit() || local.value.tool != Tool.Pen || action.newPoints.isEmpty()) return
        if (action.isStart) liveStrokeKey++
        val options = local.value.options
        val event = LiveEvent.StrokeProgress(liveStrokeKey, action.newPoints, options.ink, options.width)
        viewModelScope.launch { useCases.sendLiveEvent(sessionId, event) }
    }

    /** Shares the pointer at most once per live tick; the latest position wins. */
    private fun shareCursor(point: Point) {
        val sessionId = route.sessionId ?: return
        pendingCursor = point
        if (cursorJob?.isActive == true) return
        cursorJob = viewModelScope.launch {
            while (true) {
                val position = pendingCursor ?: break
                pendingCursor = null
                useCases.sendLiveEvent(sessionId, LiveEvent.Cursor(position))
                delay(LIVE_TICK_MILLIS)
            }
        }
    }

    /**
     * Shares the host's viewport while Follow me is on, at most once per live tick and only when
     * it changed (spotlight spec). Remembers the latest viewport so turning Follow me on sends it at once.
     */
    private fun shareViewport(center: Point, zoom: Float) {
        if (!center.x.isFinite() || !center.y.isFinite() || !zoom.isFinite() || zoom <= 0f) return
        val viewport = LiveEvent.Viewport(center, zoom)
        lastViewport = viewport
        if (session.value?.role != SessionRole.Host || !spotlight.value.on) return
        enqueueViewport(viewport)
    }

    private fun enqueueViewport(viewport: LiveEvent.Viewport) {
        val sessionId = route.sessionId ?: return
        if (viewport == (pendingViewport ?: sentViewport)) return
        pendingViewport = viewport
        if (viewportJob?.isActive == true) return
        viewportJob = viewModelScope.launch {
            while (true) {
                val next = pendingViewport ?: break
                pendingViewport = null
                if (next != sentViewport) {
                    sentViewport = next
                    useCases.sendLiveEvent(sessionId, next)
                }
                delay(LIVE_TICK_MILLIS)
            }
        }
    }

    private fun setSpotlight(on: Boolean) {
        val sessionId = route.sessionId ?: return
        if (session.value?.role != SessionRole.Host) return
        val spotlightUseCases = useCases.spotlight ?: return
        if (!on) {
            pendingViewport = null
            sentViewport = null
            viewportJob?.cancel()
        }
        viewModelScope.launch {
            spotlightUseCases.setSpotlight(sessionId, on)
            if (on) lastViewport?.let(::enqueueViewport)
        }
    }

    private fun detachFromSpotlight() {
        val current = session.value ?: return
        if (current.role != SessionRole.Student || current.readOnlyReason == ReadOnlyReason.HostGone) return
        if (!spotlight.value.on || local.value.isDetachedFromHost) return
        local.update { it.copy(isDetachedFromHost = true) }
    }

    private fun rejoinSpotlight() {
        if (session.value?.role != SessionRole.Student || !spotlight.value.on) return
        local.update { it.copy(isDetachedFromHost = false) }
    }

    private fun setPeerCanPoint(peerId: PeerId, canPoint: Boolean) {
        val sessionId = route.sessionId ?: return
        if (session.value?.role != SessionRole.Host) return
        val spotlightUseCases = useCases.spotlight ?: return
        local.update { state ->
            val updated = if (canPoint) state.pointerPeers + peerId else state.pointerPeers - peerId
            state.copy(pointerPeers = updated.toImmutableSet())
        }
        viewModelScope.launch { spotlightUseCases.setCanPoint(sessionId, peerId, canPoint) }
    }

    /**
     * Shares the laser pointer once per live tick while the pen is down, plus a final `down=false`
     * when lifted (spotlight spec). Never touches the board, undo history, outbox or logs.
     */
    private fun shareLaser(action: BoardAction.LaserMoved) {
        val sessionId = route.sessionId ?: return
        if (!canPoint()) return
        val me = session.value?.localPeerId ?: PeerId("local")
        laserFadeJob?.cancel()
        localLaser.update { old ->
            val base = if (old != null && old.down) old.trail else emptyList()
            PeerLaser(me, (base + action.point).takeLast(LASER_TRAIL_POINTS), action.down, 0L)
        }
        if (action.down) {
            pendingLaser = action.point
            if (laserJob?.isActive == true) return
            laserJob = viewModelScope.launch {
                while (true) {
                    val point = pendingLaser ?: break
                    pendingLaser = null
                    useCases.sendLiveEvent(sessionId, LiveEvent.Laser(point, down = true))
                    delay(LIVE_TICK_MILLIS)
                }
            }
        } else {
            pendingLaser = null
            laserJob?.cancel()
            viewModelScope.launch {
                useCases.sendLiveEvent(sessionId, LiveEvent.Laser(action.point, down = false))
            }
            laserFadeJob = viewModelScope.launch {
                delay(LASER_FADE_MILLIS)
                localLaser.value = null
            }
        }
    }

    // endregion

    // region Tools

    private fun selectTool(tool: Tool) {
        if (tool == Tool.Laser && !canPoint()) return
        if (tool.editsBoard && !canEdit()) return
        if (tool.opensMenu) {
            local.update { it.copy(isInsertOpen = !it.isInsertOpen, isToolOptionsOpen = false) }
            return
        }
        local.update { it.copy(isInsertOpen = false) }
        when (tool) {
            Tool.Formula, Tool.Graph -> local.update {
                it.copy(
                    stemTool = if (tool == Tool.Formula) StemTool.Formula else StemTool.Graph,
                    toolBeforeStem = if (it.stemTool == null) it.tool else it.toolBeforeStem,
                    tool = tool,
                    isToolOptionsOpen = false,
                    panel = null,
                )
            }
            else -> local.update {
                val sameTool = it.tool == tool
                it.copy(
                    tool = tool,
                    isToolOptionsOpen = sameTool && tool.hasOptions && !it.isToolOptionsOpen,
                    selectedId = if (tool == Tool.Select) it.selectedId else null,
                    stemTool = null,
                )
            }
        }
    }

    private fun closeStemTool() = local.update {
        if (it.stemTool == null) it else it.copy(stemTool = null, tool = it.toolBeforeStem)
    }

    private fun updateOptions(transform: (ToolOptions) -> ToolOptions) =
        local.update { it.copy(options = transform(it.options)) }

    // endregion

    // region Editing

    private fun addStroke(points: List<Point>) {
        if (points.isEmpty()) return
        val options = local.value.options
        edit { context ->
            useCases.addItem(context) { id -> FreehandStroke(id, points, options.ink, options.width, options.penKind) }
        }
    }

    /** Closes Insert; Formula and Graph open their editors. Media tiles launch their picker in the UI. */
    private fun insertChosen(kind: InsertKind) {
        local.update { it.copy(isInsertOpen = false) }
        when (kind) {
            InsertKind.Formula -> selectTool(Tool.Formula)
            InsertKind.Graph -> selectTool(Tool.Graph)
            InsertKind.Photo, InsertKind.Image, InsertKind.Sound, InsertKind.Frame -> Unit
        }
    }

    /** Insert → Frame: a thin rectangle in the current ink around the middle of the view, then selected. */
    private fun addFrame(visible: Bounds) {
        if (!canEdit()) return
        local.update { it.copy(isInsertOpen = false) }
        val ink = local.value.options.ink
        val frame = frameBoundsOf(visible)
        viewModelScope.launch {
            useCases.addItem(context()) { id ->
                ShapeItem(id, ShapeKind.Rectangle, Point(frame.left, frame.top), Point(frame.right, frame.bottom), ink, StrokeWidth.Thin)
            }.onSuccess { added ->
                record(added)
                local.update { it.copy(tool = Tool.Select, selectedId = added.item.id, isToolOptionsOpen = false, stemTool = null) }
            }
        }
    }

    private fun addShape(start: Point, end: Point) {
        val options = local.value.options
        edit { context ->
            useCases.addItem(context) { id -> ShapeItem(id, options.shape, start, end, options.ink, options.width) }
        }
    }

    private fun erase(path: List<Point>, radius: Float) = edit { context ->
        useCases.eraseItems(context, items(), path, radius)
    }

    private fun tap(point: Point, slop: Float) {
        // A sound card's play button works with any tapping tool and on read-only boards.
        val hit = items().hitTest(point, slop)
        if (hit is SoundItem && point in hit.playControl.inflate(slop)) {
            sounds?.toggle(hit.id, hit.durationMillis) { loadAsset(hit.asset) }
            return
        }
        when (local.value.tool) {
            Tool.Select, Tool.Pan -> local.update { it.copy(selectedId = items().hitTest(point, slop)?.id, isToolOptionsOpen = false) }
            Tool.Text -> when (val hit = items().hitTest(point, slop)) {
                is TextItem -> beginTextEdit(hit)
                else -> beginNewText(point)
            }
            else -> local.update { it.copy(isToolOptionsOpen = false) }
        }
    }

    private fun doubleTap(point: Point, slop: Float) {
        if (local.value.textEdit != null) return
        if (local.value.tool != Tool.Select && local.value.tool != Tool.Text) return
        (items().hitTest(point, slop) as? TextItem)?.let(::beginTextEdit)
    }

    /**
     * Inserts up to [MAX_FILES_PER_DROP] files, each [CASCADE] units after the last. Selects the last
     * one inserted, and tells the user about the others: one count for unsupported files in a
     * drop, or the reason a single file was refused.
     */
    private fun importMedia(action: BoardAction.ImportMedia) {
        val import = useCases.importMedia ?: return
        if (!canEdit()) return
        val files = action.files.take(MAX_FILES_PER_DROP)
        if (files.isEmpty()) return
        val ink = local.value.options.ink
        viewModelScope.launch {
            var unsupported = 0
            var refusal: BoardNotice? = null
            var last: ItemId? = null
            var placed = 0
            for (file in files) {
                val at = (action.at ?: action.visible.center).let { Point(it.x + placed * CASCADE, it.y + placed * CASCADE) }
                import(context(), file, at, action.visible, ink)
                    .onSuccess { added ->
                        record(added)
                        last = added.item.id
                        placed++
                    }
                    .onFailure { error ->
                        if (error is MediaError.Unsupported) unsupported++
                        refusal = noticeFor(error) ?: refusal
                    }
            }
            val notice = if (files.size > 1 && unsupported > 0) BoardNotice.FilesSkipped(unsupported) else refusal
            local.update { state ->
                val selected = last
                if (selected != null) state.copy(tool = Tool.Select, selectedId = selected, notice = notice ?: state.notice)
                else state.copy(notice = notice ?: state.notice)
            }
        }
    }

    private fun noticeFor(error: Throwable): BoardNotice? = when (error) {
        is MediaError.Unsupported, is MediaError.FileTooLarge -> BoardNotice.MediaUnsupported
        is MediaError.ImageUnreadable -> BoardNotice.ImageUnreadable
        is MediaError.SoundTooLarge -> BoardNotice.SoundTooLarge
        is BoardError.TooLarge -> if (error.limit == BoardError.TooLarge.Limit.BoardAssets) BoardNotice.BoardMediaFull else null
        else -> null
    }

    // endregion

    // region Text editing

    /** Opens an empty editor whose first line is centred on [point]. */
    private fun beginNewText(point: Point) {
        if (!canEdit()) return
        val size = TextItem.DEFAULT_FONT_SIZE
        val edit = TextEditState(null, Point(point.x, point.y - size * 0.6f), "", size, local.value.options.ink)
        local.update { it.copy(textEdit = edit, selectedId = null, isToolOptionsOpen = false) }
    }

    private fun beginTextEdit(item: TextItem) {
        if (!canEdit()) return
        val edit = TextEditState(
            itemId = item.id,
            anchor = Point(item.bounds.left, item.bounds.top),
            text = item.text,
            fontSize = item.effectiveFontSize,
            ink = item.ink,
            width = item.bounds.width,
            height = item.bounds.height,
        )
        local.update { it.copy(textEdit = edit, selectedId = null, isToolOptionsOpen = false) }
    }

    /**
     * Closes the editor and turns it into at most one edit (text-editing spec): add a new non-blank
     * box, change an edited item, or remove an item whose text was cleared. Nothing is sent while typing.
     */
    private fun commitTextEdit(selectResult: Boolean) {
        val edit = local.value.textEdit ?: return
        local.update { it.copy(textEdit = null) }
        val text = TextRules.boardText(edit.text).take(MAX_TEXT_LENGTH)
        val bounds = Bounds(
            edit.anchor.x,
            edit.anchor.y,
            edit.anchor.x + maxOf(edit.width, edit.fontSize * MIN_BOX_WIDTH_EMS),
            edit.anchor.y + maxOf(edit.height, edit.fontSize * MIN_BOX_HEIGHT_EMS),
        )
        val existing = edit.itemId?.let { items().find(it) as? TextItem }
        val blank = text.isBlank()
        textCommit = when {
            edit.itemId == null && blank -> null
            edit.itemId == null -> viewModelScope.launch {
                useCases.addItem(context()) { id -> TextItem(id, text, bounds, edit.ink, edit.fontSize) }
                    .onSuccess { added -> record(added); if (selectResult) selectCommitted(added.item.id) }
            }
            // Deleted by someone else meanwhile; watchEditedText already told the user.
            existing == null -> null
            blank -> viewModelScope.launch {
                useCases.deleteItem(context(), existing.id).onSuccess { removed -> if (removed != null) record(removed) }
            }
            text == existing.text -> { if (selectResult) selectCommitted(existing.id); null }
            else -> {
                val after = existing.copy(text = text, bounds = bounds, fontSize = edit.fontSize)
                viewModelScope.launch {
                    useCases.updateItem(context(), after).onSuccess { record(BoardEdit.Changed(existing, after)) }
                }.also { if (selectResult) selectCommitted(existing.id) }
            }
        }
    }

    private fun selectCommitted(id: ItemId) = local.update { it.copy(tool = Tool.Select, selectedId = id) }

    /** Everything except typing itself and passive events closes the editor first. */
    private fun commitsTextEdit(action: BoardAction): Boolean = when (action) {
        is BoardAction.TextEditChanged, is BoardAction.PointerMoved, is BoardAction.StrokeProgress, is BoardAction.DoubleTapCanvas, is BoardAction.SeekSound,
        is BoardAction.ViewChanged, is BoardAction.ViewportChanged, BoardAction.ViewportMovedByUser, is BoardAction.LaserMoved,
        BoardAction.DismissNotice, BoardAction.DismissToolOptions, BoardAction.EditSelectedText -> false
        else -> true
    }

    private fun transform(transform: ItemTransform) {
        if (!canEdit()) return
        val current = transformWorking ?: items().find(local.value.selectedId) ?: return
        if (transformBefore == null) transformBefore = current
        val next = when (transform) {
            is ItemTransform.Move -> current.translate(transform.dx, transform.dy)
            is ItemTransform.Scale -> current.scale(transform.anchor, transform.factor)
        }
        transformWorking = next
        viewModelScope.launch { useCases.updateItem(context(), next) }
    }

    private fun finishTransform() {
        val before = transformBefore
        val after = transformWorking
        transformBefore = null
        transformWorking = null
        if (before != null && after != null && before != after) record(BoardEdit.Changed(before, after))
    }

    private fun deleteSelection() {
        val id = local.value.selectedId ?: return
        edit { context -> useCases.deleteItem(context, id) }
        local.update { it.copy(selectedId = null) }
    }

    private fun recolorSelection(ink: InkColor) {
        val before = items().find(local.value.selectedId) ?: return
        val after = before.recolor(ink)
        if (after == before) return
        viewModelScope.launch {
            useCases.updateItem(context(), after).onSuccess { record(BoardEdit.Changed(before, after)) }
        }
        updateOptions { it.copy(ink = ink) }
    }

    private fun duplicateSelection() {
        val item = items().find(local.value.selectedId) ?: return
        viewModelScope.launch {
            useCases.duplicateItem(context(), item).onSuccess { edit ->
                record(edit)
                local.update { it.copy(selectedId = edit.item.id) }
            }
        }
    }

    private fun reorderSelection(toFront: Boolean) {
        val id = local.value.selectedId ?: return
        viewModelScope.launch { useCases.reorderItem(context(), id, toFront) }
    }

    /** Runs a mutating use case and records its edit for undo. */
    private fun edit(block: suspend (EditContext) -> Result<BoardEdit?>) {
        viewModelScope.launch {
            block(context()).onSuccess { edit -> if (edit != null) record(edit) }
        }
    }

    private fun record(edit: BoardEdit) {
        history.record(edit)
        syncHistoryFlags()
    }

    /** Edits the user's AI agent made here are the user's own, grouped into answers (board-undo spec). */
    private fun followDelegatedEdits() {
        useCases.screenLink.shown(route.boardId, route.sessionId)
        viewModelScope.launch {
            useCases.screenLink.delegatedEdits(route.boardId).collect { delegated ->
                history.recordGrouped(delegated.edit, delegated.group)
                syncHistoryFlags()
            }
        }
    }

    private fun undo() {
        val edit = history.undo() ?: return
        syncHistoryFlags()
        viewModelScope.launch { useCases.applyEdit.undo(context(), edit) }
        local.update { it.copy(selectedId = null) }
    }

    private fun redo() {
        val edit = history.redo() ?: return
        syncHistoryFlags()
        viewModelScope.launch { useCases.applyEdit.redo(context(), edit) }
    }

    private fun syncHistoryFlags() = local.update { it.copy(canUndo = history.canUndo, canRedo = history.canRedo) }

    // endregion

    // region Session

    private fun setPeerCanDraw(action: BoardAction.SetPeerCanDraw) {
        val current = session.value ?: return
        viewModelScope.launch { useCases.setPeerDrawingPermission(current, action.peerId, action.canDraw) }
    }

    /** Leaving a session always asks first: it ends the session (host) or drops the board (student). */
    private fun requestLeave() {
        if (session.value != null) {
            local.update { it.copy(isLeaveConfirmationOpen = true, panel = null) }
        } else {
            leave()
        }
    }

    /** Runs a moderation use case for the current session; the use case refuses a student (design D1). */
    private fun moderate(block: suspend (BoardSession, ModerationUseCases) -> Unit) {
        val current = session.value ?: return
        val moderation = useCases.moderation ?: return
        viewModelScope.launch { block(current, moderation) }
    }

    private fun requestRemove(peerId: PeerId) {
        val current = session.value?.takeIf { it.role == SessionRole.Host } ?: return
        val peer = current.peers.firstOrNull { it.id == peerId && it.role == SessionRole.Student } ?: return
        local.update { it.copy(removeConfirmation = peer) }
    }

    private fun confirmRemove() {
        val target = local.value.removeConfirmation ?: return
        local.update { it.copy(removeConfirmation = null) }
        moderate { current, moderation -> moderation.removePeer(current, target.id) }
    }

    /** One `Clear` for everyone; the host's undo history gets it as one step (design D4). */
    private fun confirmClear() {
        local.update { it.copy(isClearConfirmationOpen = false, selectedId = null) }
        moderate { current, moderation ->
            moderation.clearBoard(current).getOrNull()?.let(::record)
        }
    }

    /** Saves the session board to "My boards" (participant-copy spec), then leaves if asked to. */
    private fun saveCopy(thenLeave: Boolean) {
        val current = session.value ?: return
        val save = useCases.moderation?.saveCopy ?: return
        viewModelScope.launch {
            textCommit?.join()
            save(current)
            if (thenLeave) leave() else local.update { it.copy(notice = BoardNotice.CopySaved) }
        }
    }

    /**
     * Join and leave notices (design D9): changes are gathered for [PRESENCE_GATHER_MILLIS] after
     * the first one, shown for [PRESENCE_SHOW_MILLIS], and never across this device's own reconnect.
     */
    private fun watchPresence() {
        if (route.sessionId == null) return
        viewModelScope.launch {
            val tracker = PresenceTracker(session.filterNotNull().first().localPeerId)
            var gather: Job? = null
            var hide: Job? = null
            session.filterNotNull()
                .map { it.peers to (it.connection is ConnectionStatus.Hosting || it.connection is ConnectionStatus.Live) }
                .distinctUntilChanged()
                .collect { (peers, connected) ->
                    if (!connected) gather?.cancel()
                    if (tracker.observe(peers, connected)) {
                        gather = viewModelScope.launch {
                            delay(PRESENCE_GATHER_MILLIS)
                            val change = tracker.flush() ?: return@launch
                            hide?.cancel()
                            local.update { it.copy(presenceNotice = change) }
                            hide = viewModelScope.launch {
                                delay(PRESENCE_SHOW_MILLIS)
                                local.update { it.copy(presenceNotice = null) }
                            }
                        }
                    }
                }
        }
    }

    private fun leave() {
        local.update { it.copy(isLeaveConfirmationOpen = false) }
        sounds?.stop()
        viewModelScope.launch {
            textCommit?.join()
            // Closing the board or leaving its session saves at once (REQ-3.9.1).
            useCases.flushBoards()
            route.sessionId?.let { useCases.leaveSession(it) }
            navigator.back()
        }
    }

    /** Closes the innermost thing first: popover → STEM tool → panel → selection → leave. */
    private fun back() {
        val state = local.value
        when {
            state.isLeaveConfirmationOpen -> local.update { it.copy(isLeaveConfirmationOpen = false) }
            state.removeConfirmation != null -> local.update { it.copy(removeConfirmation = null) }
            state.isClearConfirmationOpen -> local.update { it.copy(isClearConfirmationOpen = false) }
            state.isToolOptionsOpen -> local.update { it.copy(isToolOptionsOpen = false) }
            state.isInsertOpen -> local.update { it.copy(isInsertOpen = false) }
            state.stemTool != null -> closeStemTool()
            state.panel != null -> local.update { it.copy(panel = null) }
            state.selectedId != null -> local.update { it.copy(selectedId = null) }
            else -> requestLeave()
        }
    }

    // endregion

    override fun onCleared() {
        sounds?.stop()
        useCases.screenLink.hidden(route.boardId)
    }

    private companion object {
        const val OFFLINE_BANNER_DELAY_MILLIS = 2_000L
        const val FIREWALL_HINT_MILLIS = 60_000L
        const val PRESENCE_GATHER_MILLIS = 2_000L
        const val PRESENCE_SHOW_MILLIS = 3_000L
        val LIVE_TICK_MILLIS = SessionLimits().liveTickMillis
        val LASER_FADE_MILLIS = SessionLimits().laserFadeMillis
        val LASER_TRAIL_POINTS = SessionLimits().laserTrailPoints
        val MAX_TEXT_LENGTH = BoardLimits().maxTextLength

        /** A box never collapses below about one character, even before the editor has measured it. */
        const val MIN_BOX_WIDTH_EMS = 0.5f
        const val MIN_BOX_HEIGHT_EMS = 1.2f

        /** Media drops (media-items spec). */
        const val MAX_FILES_PER_DROP = 10
        const val CASCADE = 24f
    }
}
