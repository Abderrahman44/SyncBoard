package org.abdat.syncboard.board.presentation

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableList
import org.abdat.syncboard.board.application.EditContext
import org.abdat.syncboard.board.application.MediaSource
import org.abdat.syncboard.board.domain.BoardEdit
import org.abdat.syncboard.board.domain.CanvasItem
import org.abdat.syncboard.board.domain.PenKind
import org.abdat.syncboard.board.domain.ShapeKind
import org.abdat.syncboard.board.domain.StrokeWidth
import org.abdat.syncboard.kernel.Bounds
import org.abdat.syncboard.kernel.HostAddress
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.InkColor
import org.abdat.syncboard.kernel.ItemId
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.kernel.Point
import org.abdat.syncboard.session.domain.ConnectionStatus
import org.abdat.syncboard.session.domain.Peer
import org.abdat.syncboard.session.domain.PresenceChange
import org.abdat.syncboard.session.domain.SessionRole

/**
 * The primary tools, in the one order shared by the phone pill and the desktop rail.
 * Pan exists only in Expanded layout: phones pan with two fingers.
 */
enum class Tool(
    val shortcut: Char,
    val hasOptions: Boolean = false,
    val expandedOnly: Boolean = false,
    val editsBoard: Boolean = true,
    /** A menu, not a mode: it opens its popover and leaves the active tool as it was. */
    val opensMenu: Boolean = false,
) {
    Select('V', editsBoard = false),
    Pan('H', expandedOnly = true, editsBoard = false),
    Pen('P', hasOptions = true),
    Shapes('R', hasOptions = true),
    Text('T'),
    Formula('F'),
    Graph('G'),
    Media('I', opensMenu = true),
    Eraser('E', hasOptions = true),
    Laser('L', editsBoard = false);

    companion object {
        val ordered: ImmutableList<Tool> = entries.toImmutableList()

        fun forShortcut(key: Char): Tool? = entries.firstOrNull { it.shortcut.equals(key, ignoreCase = true) }
    }
}

enum class StemTool { Formula, Graph }

/** What the Media menu inserts; each opens its own native picker (media-items spec). */
enum class MediaKind { Image, Sound }

enum class BoardPanel { Participants }

data class ToolbarState(
    val active: Tool = Tool.Pen,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    /** False for a view-only student: only Select and Pan stay enabled. */
    val canEdit: Boolean = true,
    /** True for the host in a session, and for a student when the host allows its laser pointer. */
    val canPoint: Boolean = false,
) {
    fun isEnabled(tool: Tool) = if (tool == Tool.Laser) canPoint else (canEdit || !tool.editsBoard)

    fun isVisible(tool: Tool, expanded: Boolean): Boolean =
        (expanded || !tool.expandedOnly) && (tool != Tool.Laser || canPoint)
}

data class ToolOptions(
    val penKind: PenKind = PenKind.Pen,
    val ink: InkColor = InkColor.Black,
    val width: StrokeWidth = StrokeWidth.Thin,
    val shape: ShapeKind = ShapeKind.Rectangle,
    val eraserWidth: StrokeWidth = StrokeWidth.Bold,
)

data class RemoteCursorUi(
    val peerId: PeerId,
    val name: String,
    val presenceSlot: Int,
    val position: Point,
)

/** Another peer's stroke in progress, drawn on the live-ink layer in its own ink (live-canvas spec). */
data class LiveStrokeUi(
    val key: String,
    val points: List<Point>,
    val ink: InkColor,
    val width: StrokeWidth,
)

/** An active laser pointer and its fading trail, drawn above the live-ink layer (live-canvas spec). */
data class LaserUi(
    val peerId: PeerId,
    val presenceSlot: Int,
    val trail: List<Point>,
    val down: Boolean,
)

/** Why a session board is read-only, shown on the "View only" chip. */
enum class ViewOnlyReason { DrawingOff, SessionEnded, OutboxFull }

data class BoardUiState(
    val boardId: BoardId,
    val title: String = "",
    val isLoading: Boolean = true,
    /** `null` for a board that is only on this device. */
    val role: SessionRole? = null,
    val connection: ConnectionStatus? = null,
    val showOfflineBanner: Boolean = false,
    val peers: ImmutableList<Peer> = persistentListOf(),
    val sessionAddress: HostAddress? = null,
    /** The host's other candidate addresses, for networks where [sessionAddress] is not the reachable one. */
    val otherAddresses: ImmutableList<HostAddress> = persistentListOf(),
    /** Host only, with a network address: the `syncboard://join` link its QR code encodes (join-link spec). */
    val joinLink: String? = null,
    /** No student has joined a minute after hosting started: suggest checking the Wi-Fi and firewall. */
    val showFirewallHint: Boolean = false,
    val items: ImmutableList<CanvasItem> = persistentListOf(),
    val toolbar: ToolbarState = ToolbarState(),
    val options: ToolOptions = ToolOptions(),
    val isToolOptionsOpen: Boolean = false,
    /** The Media tool's "Image / Sound" popover. */
    val isMediaMenuOpen: Boolean = false,
    val selection: CanvasItem? = null,
    val panel: BoardPanel? = null,
    val stemTool: StemTool? = null,
    val isLeaveConfirmationOpen: Boolean = false,
    /** Short-lived notice, e.g. "The host turned off drawing". */
    val notice: BoardNotice? = null,
    /** Set while a session board is read-only; null on local boards and while drawing is allowed. */
    val viewOnlyReason: ViewOnlyReason? = null,
    /** The text box being typed into; the canvas skips drawing its item meanwhile (text-editing spec). */
    val textEdit: TextEditState? = null,
    /** The session default for students; the host's "Students can draw" switch (session-moderation spec). */
    val studentsCanDraw: Boolean = true,
    /** The session PIN, host only, for the join info. */
    val sessionPin: String? = null,
    /** The student the host is asked to confirm removing. */
    val removeConfirmation: Peer? = null,
    val isClearConfirmationOpen: Boolean = false,
    /** "Ada joined", "3 people left": separate from [notice] so it never hides one (presence-notices spec). */
    val presenceNotice: PresenceChange? = null,
    /** Whether the host has Follow me turned on (spotlight spec). */
    val spotlightOn: Boolean = false,
    /** Student only: whether this board is actively following the host's viewport. */
    val isFollowingHost: Boolean = false,
    /** Student only: panned or zoomed away while Follow me is on; shows the "Follow host" chip. */
    val isDetachedFromHost: Boolean = false,
    /** Host only: students whose laser pointer is allowed. */
    val pointerPeers: ImmutableSet<PeerId> = persistentSetOf(),
) {
    val canEdit: Boolean get() = toolbar.canEdit
    val editContext: EditContext get() = EditContext(boardId, canEdit)
    val isHost: Boolean get() = role == SessionRole.Host
}

/** A short-lived message on the board. */
sealed interface BoardNotice {
    data object DrawingDisabledByHost : BoardNotice
    data object DrawingEnabledByHost : BoardNotice
    data object ItemTooLargeToShare : BoardNotice
    data object SessionEnded : BoardNotice
    data object RemovedByHost : BoardNotice

    /** Another peer deleted the text this user was editing. */
    data object TextDeletedRemotely : BoardNotice

    /** A picked or pasted file is neither a supported image nor MP3 or WAV. */
    data object MediaUnsupported : BoardNotice
    data object ImageUnreadable : BoardNotice
    data object SoundTooLarge : BoardNotice

    /** The board's distinct media would pass its budget. */
    data object BoardMediaFull : BoardNotice

    /** Some files of a drop were not media; the others were inserted. */
    data class FilesSkipped(val count: Int) : BoardNotice

    /** A student saved the session board to "My boards" (participant-copy spec). */
    data object CopySaved : BoardNotice
}

/**
 * An open text editor. [anchor] is the box's top-left corner and [width] × [height] the size the
 * editor last measured, all in world units. Nothing reaches the board until the edit is committed.
 */
data class TextEditState(
    /** The item being edited, or null for a new box that is not on the board yet. */
    val itemId: ItemId?,
    val anchor: Point,
    val text: String,
    val fontSize: Float,
    val ink: InkColor,
    val width: Float = 0f,
    val height: Float = 0f,
)

/** A live transform of the selection, applied while the user drags the gizmo. */
sealed interface ItemTransform {
    data class Move(val dx: Float, val dy: Float) : ItemTransform
    data class Scale(val anchor: Point, val factor: Float) : ItemTransform
}

sealed interface BoardAction {
    data class SelectTool(val tool: Tool) : BoardAction
    data object DismissToolOptions : BoardAction
    data class SetPenKind(val kind: PenKind) : BoardAction
    data class SetInk(val ink: InkColor) : BoardAction
    data class SetStrokeWidth(val width: StrokeWidth) : BoardAction
    data class SetShape(val kind: ShapeKind) : BoardAction
    data object Undo : BoardAction
    data object Redo : BoardAction

    data class StrokeDrawn(val points: List<Point>) : BoardAction

    /** Points added to the pen stroke in progress; [isStart] on the first report of a stroke. */
    data class StrokeProgress(val newPoints: List<Point>, val isStart: Boolean) : BoardAction

    /** The pointer moved over the board (hover or drag), in world units. Shared as our live cursor. */
    data class PointerMoved(val point: Point) : BoardAction
    data class ShapeDrawn(val start: Point, val end: Point) : BoardAction
    data class Erase(val path: List<Point>, val radius: Float) : BoardAction
    data class TapCanvas(val point: Point, val slop: Float) : BoardAction
    /** A second tap close to the first: opens the text editor on a text item under [point]. */
    data class DoubleTapCanvas(val point: Point, val slop: Float) : BoardAction
    /** Selects the item under [point] whatever the tool (right-click, long-press). */
    data class SelectAt(val point: Point, val slop: Float) : BoardAction

    data class TransformSelection(val transform: ItemTransform) : BoardAction
    data object TransformFinished : BoardAction
    data object DeleteSelection : BoardAction
    data class SetSelectionInk(val ink: InkColor) : BoardAction
    data object DuplicateSelection : BoardAction
    data class ReorderSelection(val toFront: Boolean) : BoardAction
    data object ClearSelection : BoardAction

    /** Enter or "Edit text" with a text item selected. */
    data object EditSelectedText : BoardAction

    /**
     * Files to insert as images or sounds (media-items spec). [visible] is the board area on screen
     * in world units; items go on [at] (a drop point) or the middle of [visible], 24 units apart.
     */
    class ImportMedia(val files: List<MediaSource>, val at: Point?, val visible: Bounds) : BoardAction
    /** The editor's text and its measured size in world units changed. */
    data class TextEditChanged(val text: String, val width: Float, val height: Float) : BoardAction
    /** Ctrl/Cmd+Enter in the editor. Taps outside it, Esc and switching tools commit too. */
    data object CommitTextEdit : BoardAction

    /** The seek bar of the loaded sound card was released or tapped at [millis] (sound-seeking spec). */
    data class SeekSound(val itemId: ItemId, val millis: Long) : BoardAction

    data object OpenParticipants : BoardAction
    data object ClosePanel : BoardAction
    data class SetPeerCanDraw(val peerId: PeerId, val canDraw: Boolean) : BoardAction

    // Moderation (host only) and the participant copy (students)
    data class SetEveryoneCanDraw(val canDraw: Boolean) : BoardAction
    data class RequestRemovePeer(val peerId: PeerId) : BoardAction
    data object ConfirmRemovePeer : BoardAction
    data object CancelRemovePeer : BoardAction
    data object RequestClearBoard : BoardAction
    data object ConfirmClearBoard : BoardAction
    data object CancelClearBoard : BoardAction
    data object SaveCopy : BoardAction
    data object SaveCopyAndLeave : BoardAction

    data object CloseStemTool : BoardAction
    data class StemItemInserted(val edit: BoardEdit.Added) : BoardAction

    data object DismissNotice : BoardAction
    data object RequestLeave : BoardAction
    data object ConfirmLeave : BoardAction
    data object CancelLeave : BoardAction

    /** The world rectangle now on screen, for board tools (board-tools spec); not an edit. */
    data class ViewChanged(val visibleArea: Bounds) : BoardAction

    /** The viewport center (world units) and zoom changed; shared by the host while Follow me is on. */
    data class ViewportChanged(val center: Point, val zoom: Float) : BoardAction

    /** The user panned or zoomed the board by hand; detaches a following student (spotlight spec). */
    data object ViewportMovedByUser : BoardAction

    /** Student only: taps the "Follow host" chip to rejoin Follow me. */
    data object RejoinSpotlight : BoardAction

    /** Host only: turns Follow me on or off for everyone in the session. */
    data class SetSpotlight(val on: Boolean) : BoardAction

    /** Host only: allows or blocks one student's laser pointer. */
    data class SetPeerCanPoint(val peerId: PeerId, val canPoint: Boolean) : BoardAction

    /** The laser pointer moved or lifted at [point] in world units (spotlight spec). */
    data class LaserMoved(val point: Point, val down: Boolean) : BoardAction

    /** System back / Esc: closes the innermost overlay first (design D7). */
    data object Back : BoardAction
}

/** Keeps [ItemId] resolution in one place for callers that only hold an id. */
internal fun List<CanvasItem>.find(id: ItemId?): CanvasItem? = id?.let { wanted -> firstOrNull { it.id == wanted } }
