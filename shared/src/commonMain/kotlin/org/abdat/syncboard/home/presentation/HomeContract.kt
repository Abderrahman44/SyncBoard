package org.abdat.syncboard.home.presentation

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import org.abdat.syncboard.board.application.BoardFileSource
import org.abdat.syncboard.board.application.ExportedBoard
import org.abdat.syncboard.board.domain.BoardSummary
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.InvalidText
import org.abdat.syncboard.kernel.SessionId
import org.abdat.syncboard.session.domain.LocalDevice
import org.abdat.syncboard.session.domain.Session

enum class HomeTab { Nearby, MyBoards }

enum class JoinStatus { Idle, Connecting, Failed }

data class NearbySessionUi(val session: Session, val status: JoinStatus)

enum class ManualJoinError { InvalidFormat, Unreachable, NotSyncBoard, VersionMismatch, Full, Rejected }

data class ManualJoinUi(
    val input: String = "",
    val error: ManualJoinError? = null,
    val isConnecting: Boolean = false,
)

data class HostFormUi(
    val name: String,
    val studentsCanDraw: Boolean = true,
    val nameError: InvalidText.Reason? = null,
    val isStarting: Boolean = false,
    /** Set by "Host from this board": the session uses this board instead of a new one. */
    val boardId: BoardId? = null,
)

/** The Rename dialog. [title] is the text being edited, not yet validated. */
data class RenameBoardUi(
    val boardId: BoardId,
    val title: String,
    val error: InvalidText.Reason? = null,
)

/** The Delete confirmation; it names the board so the user knows what goes. */
data class DeleteBoardUi(val boardId: BoardId, val title: String)

/** Why an import failed, one message each (board-files spec). */
enum class ImportError { TooLarge, Unreadable, NewerVersion, InvalidContent }

data class HomeUiState(
    val device: LocalDevice,
    val tab: HomeTab = HomeTab.Nearby,
    val isScanning: Boolean = true,
    /** True once discovery has run for 5 s without finding anything (spec: empty state). */
    val scanFoundNothing: Boolean = false,
    val sessions: ImmutableList<NearbySessionUi> = persistentListOf(),
    val boards: ImmutableList<BoardSummary> = persistentListOf(),
    val isManualJoinOpen: Boolean = false,
    val manualJoin: ManualJoinUi = ManualJoinUi(),
    /** Non-null while the Host sheet (Compact) or dialog (Expanded) is open. */
    val hostForm: HostFormUi? = null,
    val rename: RenameBoardUi? = null,
    val deleteConfirmation: DeleteBoardUi? = null,
    /** A file ready to hand to the save dialog or share sheet; cleared with [HomeAction.ExportHandled]. */
    val pendingExport: ExportedBoard? = null,
    val isImporting: Boolean = false,
    val importError: ImportError? = null,
) {
    val networkName: String? get() = device.networkName
}

sealed interface HomeAction {
    data class SelectTab(val tab: HomeTab) : HomeAction
    data class Join(val sessionId: SessionId) : HomeAction
    data object OpenManualJoin : HomeAction
    data object CloseManualJoin : HomeAction
    data class ManualAddressChanged(val input: String) : HomeAction
    data object SubmitManualAddress : HomeAction
    data object OpenHostForm : HomeAction
    data object DismissHostForm : HomeAction
    data class HostNameChanged(val name: String) : HomeAction
    data class StudentsCanDrawChanged(val enabled: Boolean) : HomeAction
    data object StartHosting : HomeAction
    data class OpenBoard(val boardId: BoardId) : HomeAction
    data object NewBoard : HomeAction

    // Library (board card menu)
    data class RenameBoard(val boardId: BoardId) : HomeAction
    data class RenameTitleChanged(val title: String) : HomeAction
    data object ConfirmRename : HomeAction
    data object DismissRename : HomeAction
    data class DuplicateBoard(val boardId: BoardId) : HomeAction
    data class RequestDeleteBoard(val boardId: BoardId) : HomeAction
    data object ConfirmDeleteBoard : HomeAction
    data object DismissDeleteBoard : HomeAction
    data class HostFromBoard(val boardId: BoardId) : HomeAction
    data class ExportBoard(val boardId: BoardId) : HomeAction
    data object ExportHandled : HomeAction

    // Files
    data class ImportBoard(val source: BoardFileSource) : HomeAction
    data object DismissImportError : HomeAction
}
