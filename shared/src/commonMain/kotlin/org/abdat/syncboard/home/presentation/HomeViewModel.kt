package org.abdat.syncboard.home.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.abdat.syncboard.app.navigation.Navigator
import org.abdat.syncboard.app.navigation.Route
import org.abdat.syncboard.board.application.CreateBoardUseCase
import org.abdat.syncboard.board.application.DeleteBoardUseCase
import org.abdat.syncboard.board.application.DuplicateBoardUseCase
import org.abdat.syncboard.board.application.ExportBoardUseCase
import org.abdat.syncboard.board.application.ExportedBoard
import org.abdat.syncboard.board.application.ImportBoardUseCase
import org.abdat.syncboard.board.application.RenameBoardUseCase
import org.abdat.syncboard.board.domain.BoardFileError
import org.abdat.syncboard.board.domain.BoardSummary
import org.abdat.syncboard.board.domain.BoardTitle
import org.abdat.syncboard.board.application.ObserveBoardsUseCase
import org.abdat.syncboard.discovery.application.ObserveNearbySessionsUseCase
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.InvalidText
import org.abdat.syncboard.kernel.SessionId
import org.abdat.syncboard.kernel.TextLimits
import org.abdat.syncboard.session.application.GetLocalDeviceUseCase
import org.abdat.syncboard.session.application.HostSessionUseCase
import org.abdat.syncboard.session.application.JoinByAddressUseCase
import org.abdat.syncboard.session.application.JoinSessionUseCase
import org.abdat.syncboard.session.domain.RejectReason
import org.abdat.syncboard.session.domain.SessionError

/** The board library actions on Home (REQ-3.9.2, REQ-3.9.4). */
class LibraryUseCases(
    val rename: RenameBoardUseCase,
    val duplicate: DuplicateBoardUseCase,
    val delete: DeleteBoardUseCase,
    val export: ExportBoardUseCase,
    val import: ImportBoardUseCase,
)

class HomeViewModel(
    observeNearbySessions: ObserveNearbySessionsUseCase,
    observeBoards: ObserveBoardsUseCase,
    getLocalDevice: GetLocalDeviceUseCase,
    private val hostSession: HostSessionUseCase,
    private val joinSession: JoinSessionUseCase,
    private val joinByAddress: JoinByAddressUseCase,
    private val createBoard: CreateBoardUseCase,
    private val library: LibraryUseCases,
    private val navigator: Navigator,
    private val scanTimeoutMillis: Long = 5_000,
) : ViewModel() {

    /** State owned by this screen; everything else is derived from the domain flows. */
    private data class LocalState(
        val tab: HomeTab = HomeTab.Nearby,
        val joinStatus: Map<SessionId, JoinStatus> = emptyMap(),
        val isManualJoinOpen: Boolean = false,
        val manualJoin: ManualJoinUi = ManualJoinUi(),
        val hostForm: HostFormUi? = null,
        val rename: RenameBoardUi? = null,
        val deleteConfirmation: DeleteBoardUi? = null,
        val pendingExport: ExportedBoard? = null,
        val isImporting: Boolean = false,
        val importError: ImportError? = null,
    )

    private val local = MutableStateFlow(LocalState())
    private val device = getLocalDevice()

    private val scanTimedOut = flow {
        emit(false)
        delay(scanTimeoutMillis)
        emit(true)
    }

    val state: StateFlow<HomeUiState> = combine(
        observeNearbySessions(), observeBoards(), scanTimedOut, local,
    ) { nearby, boards, timedOut, local ->
        HomeUiState(
            device = device,
            tab = local.tab,
            isScanning = nearby.isScanning,
            scanFoundNothing = timedOut && nearby.sessions.isEmpty(),
            sessions = nearby.sessions
                .map { NearbySessionUi(it, local.joinStatus[it.id] ?: JoinStatus.Idle) }
                .toImmutableList(),
            boards = boards.toImmutableList(),
            isManualJoinOpen = local.isManualJoinOpen,
            manualJoin = local.manualJoin,
            hostForm = local.hostForm,
            rename = local.rename,
            deleteConfirmation = local.deleteConfirmation,
            pendingExport = local.pendingExport,
            isImporting = local.isImporting,
            importError = local.importError,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState(device = device))

    fun onAction(action: HomeAction) {
        when (action) {
            is HomeAction.SelectTab -> local.update { it.copy(tab = action.tab) }
            is HomeAction.Join -> join(action.sessionId)
            HomeAction.OpenManualJoin -> local.update { it.copy(isManualJoinOpen = true) }
            HomeAction.CloseManualJoin -> local.update { it.copy(isManualJoinOpen = false, manualJoin = ManualJoinUi()) }
            is HomeAction.ManualAddressChanged -> local.update { it.copy(manualJoin = ManualJoinUi(input = action.input)) }
            HomeAction.SubmitManualAddress -> submitManualAddress()
            HomeAction.OpenHostForm -> local.update { it.copy(hostForm = HostFormUi(name = defaultSessionName())) }
            HomeAction.DismissHostForm -> local.update { it.copy(hostForm = null) }
            is HomeAction.HostNameChanged -> updateHostForm { it.copy(name = action.name, nameError = null) }
            is HomeAction.StudentsCanDrawChanged -> updateHostForm { it.copy(studentsCanDraw = action.enabled) }
            HomeAction.StartHosting -> startHosting()
            is HomeAction.OpenBoard -> navigator.navigate(Route.Board(action.boardId, sessionId = null))
            HomeAction.NewBoard -> viewModelScope.launch {
                navigator.navigate(Route.Board(createBoard(), sessionId = null))
            }
            is HomeAction.RenameBoard -> board(action.boardId)?.let { board ->
                local.update { it.copy(rename = RenameBoardUi(board.id, board.title.value)) }
            }
            is HomeAction.RenameTitleChanged -> local.update { state ->
                state.copy(rename = state.rename?.copy(title = action.title, error = null))
            }
            HomeAction.ConfirmRename -> confirmRename()
            HomeAction.DismissRename -> local.update { it.copy(rename = null) }
            is HomeAction.DuplicateBoard -> board(action.boardId)?.let(::duplicate)
            is HomeAction.RequestDeleteBoard -> board(action.boardId)?.let { board ->
                local.update { it.copy(deleteConfirmation = DeleteBoardUi(board.id, board.title.value)) }
            }
            HomeAction.ConfirmDeleteBoard -> confirmDelete()
            HomeAction.DismissDeleteBoard -> local.update { it.copy(deleteConfirmation = null) }
            is HomeAction.HostFromBoard -> board(action.boardId)?.let { board ->
                val name = board.title.value.take(TextLimits().sessionName).trim()
                local.update { it.copy(hostForm = HostFormUi(name = name, boardId = board.id)) }
            }
            is HomeAction.ExportBoard -> viewModelScope.launch {
                library.export(action.boardId)?.let { file -> local.update { it.copy(pendingExport = file) } }
            }
            HomeAction.ExportHandled -> local.update { it.copy(pendingExport = null) }
            is HomeAction.ImportBoard -> import(action)
            HomeAction.DismissImportError -> local.update { it.copy(importError = null) }
        }
    }

    private fun board(id: BoardId): BoardSummary? = state.value.boards.firstOrNull { it.id == id }

    private fun confirmRename() {
        val rename = local.value.rename ?: return
        viewModelScope.launch {
            library.rename(rename.boardId, rename.title)
                .onSuccess { local.update { it.copy(rename = null) } }
                .onFailure { error ->
                    local.update { state -> state.copy(rename = state.rename?.copy(error = (error as? InvalidText)?.reason)) }
                }
        }
    }

    /** "<title> (copy)", or the same title when that would be too long. */
    private fun duplicate(board: BoardSummary) {
        val title = BoardTitle.parse("${board.title.value} (copy)").getOrDefault(board.title)
        viewModelScope.launch { library.duplicate(board.id, title) }
    }

    private fun confirmDelete() {
        val target = local.value.deleteConfirmation ?: return
        local.update { it.copy(deleteConfirmation = null) }
        viewModelScope.launch { library.delete(target.boardId) }
    }

    private fun import(action: HomeAction.ImportBoard) {
        if (local.value.isImporting) return
        local.update { it.copy(isImporting = true, importError = null) }
        viewModelScope.launch {
            library.import(action.source)
                .onSuccess { local.update { it.copy(isImporting = false, tab = HomeTab.MyBoards) } }
                .onFailure { error ->
                    val reason = when (error) {
                        is BoardFileError.TooLarge -> ImportError.TooLarge
                        is BoardFileError.NewerVersion -> ImportError.NewerVersion
                        is BoardFileError.InvalidContent -> ImportError.InvalidContent
                        else -> ImportError.Unreadable
                    }
                    local.update { it.copy(isImporting = false, importError = reason) }
                }
        }
    }

    /** Only one card connects at a time; the rest of the list stays usable. */
    private fun join(sessionId: SessionId) {
        if (local.value.joinStatus.values.any { it == JoinStatus.Connecting }) return
        setJoinStatus(sessionId, JoinStatus.Connecting)
        viewModelScope.launch {
            joinSession(sessionId)
                .onSuccess { session ->
                    setJoinStatus(sessionId, JoinStatus.Idle)
                    navigator.navigate(Route.Board(session.boardId, session.id))
                }
                .onFailure { setJoinStatus(sessionId, JoinStatus.Failed) }
        }
    }

    private fun submitManualAddress() {
        val input = local.value.manualJoin.input
        local.update { it.copy(manualJoin = it.manualJoin.copy(error = null, isConnecting = true)) }
        viewModelScope.launch {
            joinByAddress(input)
                .onSuccess { session ->
                    local.update { it.copy(isManualJoinOpen = false, manualJoin = ManualJoinUi()) }
                    navigator.navigate(Route.Board(session.boardId, session.id))
                }
                .onFailure { error ->
                    val reason = manualJoinError(error)
                    local.update { it.copy(manualJoin = it.manualJoin.copy(error = reason, isConnecting = false)) }
                }
        }
    }

    private fun manualJoinError(error: Throwable): ManualJoinError = when (error) {
        is SessionError.InvalidAddress -> ManualJoinError.InvalidFormat
        is SessionError.NotSyncBoard -> ManualJoinError.NotSyncBoard
        is SessionError.Rejected -> when (error.reason) {
            RejectReason.VERSION_MISMATCH -> ManualJoinError.VersionMismatch
            RejectReason.SESSION_FULL -> ManualJoinError.Full
            else -> ManualJoinError.Rejected
        }
        else -> ManualJoinError.Unreachable
    }

    private fun startHosting() {
        val form = local.value.hostForm ?: return
        if (form.isStarting) return
        updateHostForm { it.copy(isStarting = true) }
        viewModelScope.launch {
            hostSession(form.name, form.studentsCanDraw, form.boardId)
                .onSuccess { session ->
                    local.update { it.copy(hostForm = null) }
                    navigator.navigate(Route.Board(session.boardId, session.id))
                }
                .onFailure { error ->
                    updateHostForm { it.copy(isStarting = false, nameError = (error as? InvalidText)?.reason) }
                }
        }
    }

    private fun defaultSessionName() = "My class"

    private fun setJoinStatus(id: SessionId, status: JoinStatus) =
        local.update { it.copy(joinStatus = it.joinStatus + (id to status)) }

    private fun updateHostForm(transform: (HostFormUi) -> HostFormUi) =
        local.update { state -> state.copy(hostForm = state.hostForm?.let(transform)) }
}
