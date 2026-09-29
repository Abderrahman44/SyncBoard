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
import org.abdat.syncboard.board.application.ObserveBoardsUseCase
import org.abdat.syncboard.discovery.application.ObserveNearbySessionsUseCase
import org.abdat.syncboard.kernel.SessionId
import org.abdat.syncboard.session.application.GetLocalDeviceUseCase
import org.abdat.syncboard.session.application.HostSessionUseCase
import org.abdat.syncboard.session.application.JoinByAddressUseCase
import org.abdat.syncboard.session.application.JoinSessionUseCase
import org.abdat.syncboard.session.domain.SessionError

class HomeViewModel(
    observeNearbySessions: ObserveNearbySessionsUseCase,
    observeBoards: ObserveBoardsUseCase,
    getLocalDevice: GetLocalDeviceUseCase,
    private val hostSession: HostSessionUseCase,
    private val joinSession: JoinSessionUseCase,
    private val joinByAddress: JoinByAddressUseCase,
    private val createBoard: CreateBoardUseCase,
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
                    val reason = if (error is SessionError.InvalidAddress) ManualJoinError.InvalidFormat else ManualJoinError.Unreachable
                    local.update { it.copy(manualJoin = it.manualJoin.copy(error = reason, isConnecting = false)) }
                }
        }
    }

    private fun startHosting() {
        val form = local.value.hostForm ?: return
        if (form.isStarting) return
        updateHostForm { it.copy(isStarting = true) }
        viewModelScope.launch {
            hostSession(form.name, form.studentsCanDraw)
                .onSuccess { session ->
                    local.update { it.copy(hostForm = null) }
                    navigator.navigate(Route.Board(session.boardId, session.id))
                }
                .onFailure { error ->
                    val nameError = (error as? SessionError.InvalidSessionName)?.let {
                        if (it.reason == SessionError.InvalidSessionName.Reason.Blank) HostNameError.Blank else HostNameError.TooLong
                    }
                    updateHostForm { it.copy(isStarting = false, nameError = nameError) }
                }
        }
    }

    private fun defaultSessionName() = "My class"

    private fun setJoinStatus(id: SessionId, status: JoinStatus) =
        local.update { it.copy(joinStatus = it.joinStatus + (id to status)) }

    private fun updateHostForm(transform: (HostFormUi) -> HostFormUi) =
        local.update { state -> state.copy(hostForm = state.hostForm?.let(transform)) }
}
