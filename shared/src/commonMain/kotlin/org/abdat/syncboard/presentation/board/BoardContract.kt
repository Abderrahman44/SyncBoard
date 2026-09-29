package org.abdat.syncboard.presentation.board

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import org.abdat.syncboard.domain.history.BoardEdit
import org.abdat.syncboard.domain.model.BoardId
import org.abdat.syncboard.domain.model.CanvasItem
import org.abdat.syncboard.domain.model.ConnectionStatus
import org.abdat.syncboard.domain.model.HostAddress
import org.abdat.syncboard.domain.model.InkColor
import org.abdat.syncboard.domain.model.ItemId
import org.abdat.syncboard.domain.model.Peer
import org.abdat.syncboard.domain.model.PeerId
import org.abdat.syncboard.domain.model.PenKind
import org.abdat.syncboard.domain.model.Point
import org.abdat.syncboard.domain.model.SessionRole
import org.abdat.syncboard.domain.model.ShapeKind
import org.abdat.syncboard.domain.model.StrokeWidth
import org.abdat.syncboard.domain.usecase.EditContext

/**
 * The primary tools, in the one order shared by the phone pill and the desktop rail.
 * Pan exists only in Expanded layout: phones pan with two fingers.
 */
enum class Tool(
    val shortcut: Char,
    val hasOptions: Boolean = false,
    val expandedOnly: Boolean = false,
    val editsBoard: Boolean = true,
) {
    Select('V', editsBoard = false),
    Pan('H', expandedOnly = true, editsBoard = false),
    Pen('P', hasOptions = true),
    Shapes('R', hasOptions = true),
    Text('T'),
    Formula('F'),
    Graph('G'),
    Eraser('E', hasOptions = true);

    companion object {
        val ordered: ImmutableList<Tool> = entries.toImmutableList()

        fun forShortcut(key: Char): Tool? = entries.firstOrNull { it.shortcut.equals(key, ignoreCase = true) }
    }
}

enum class StemTool { Formula, Graph }

enum class BoardPanel { Participants }

data class ToolbarState(
    val active: Tool = Tool.Pen,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    /** False for a view-only student: only Select and Pan stay enabled. */
    val canEdit: Boolean = true,
) {
    fun isEnabled(tool: Tool) = canEdit || !tool.editsBoard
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
    val items: ImmutableList<CanvasItem> = persistentListOf(),
    val toolbar: ToolbarState = ToolbarState(),
    val options: ToolOptions = ToolOptions(),
    val isToolOptionsOpen: Boolean = false,
    val selection: CanvasItem? = null,
    val panel: BoardPanel? = null,
    val stemTool: StemTool? = null,
    val isLeaveConfirmationOpen: Boolean = false,
    /** Short-lived notice, e.g. "The host turned off drawing". */
    val notice: BoardNotice? = null,
) {
    val canEdit: Boolean get() = toolbar.canEdit
    val editContext: EditContext get() = EditContext(boardId, canEdit)
    val isHost: Boolean get() = role == SessionRole.Host
}

enum class BoardNotice { DrawingDisabledByHost, DrawingEnabledByHost }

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
    data class ShapeDrawn(val start: Point, val end: Point) : BoardAction
    data class Erase(val path: List<Point>, val radius: Float) : BoardAction
    data class TapCanvas(val point: Point, val slop: Float) : BoardAction
    /** Selects the item under [point] whatever the tool (right-click, long-press). */
    data class SelectAt(val point: Point, val slop: Float) : BoardAction

    data class TransformSelection(val transform: ItemTransform) : BoardAction
    data object TransformFinished : BoardAction
    data object DeleteSelection : BoardAction
    data class SetSelectionInk(val ink: InkColor) : BoardAction
    data object DuplicateSelection : BoardAction
    data class ReorderSelection(val toFront: Boolean) : BoardAction
    data object ClearSelection : BoardAction

    data object OpenParticipants : BoardAction
    data object ClosePanel : BoardAction
    data class SetPeerCanDraw(val peerId: PeerId, val canDraw: Boolean) : BoardAction

    data object CloseStemTool : BoardAction
    data class StemItemInserted(val edit: BoardEdit.Added) : BoardAction

    data object DismissNotice : BoardAction
    data object RequestLeave : BoardAction
    data object ConfirmLeave : BoardAction
    data object CancelLeave : BoardAction

    /** System back / Esc: closes the innermost overlay first (design D7). */
    data object Back : BoardAction
}

/** Keeps [ItemId] resolution in one place for callers that only hold an id. */
internal fun List<CanvasItem>.find(id: ItemId?): CanvasItem? = id?.let { wanted -> firstOrNull { it.id == wanted } }
