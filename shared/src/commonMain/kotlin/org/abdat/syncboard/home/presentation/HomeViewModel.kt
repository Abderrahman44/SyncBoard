package org.abdat.syncboard.home.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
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
import org.abdat.syncboard.discovery.application.NearbyPreferenceUseCases
import org.abdat.syncboard.discovery.application.ObserveNearbySessionsUseCase
import org.abdat.syncboard.discovery.domain.JoinLink
import org.abdat.syncboard.discovery.domain.NearbySessions
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.InvalidText
import org.abdat.syncboard.kernel.SessionId
import org.abdat.syncboard.kernel.TextLimits
import org.abdat.syncboard.session.application.GetLocalDeviceUseCase
import org.abdat.syncboard.session.application.HostSessionUseCase
import org.abdat.syncboard.session.application.JoinByAddressUseCase
import org.abdat.syncboard.session.application.JoinSessionUseCase
import org.abdat.syncboard.session.application.PreviewHostUseCase
import org.abdat.syncboard.game.application.HostGameUseCase
import org.abdat.syncboard.session.domain.PROTOCOL_VERSION
import org.abdat.syncboard.session.domain.InvalidPin
import org.abdat.syncboard.session.domain.RejectReason
import org.abdat.syncboard.session.domain.Session
import org.abdat.syncboard.session.domain.SessionError
import org.abdat.syncboard.session.domain.SessionKind
import org.abdat.syncboard.session.domain.SessionName
import org.abdat.syncboard.session.domain.SessionPin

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
    private val previewHost: PreviewHostUseCase,
    private val createBoard: CreateBoardUseCase,
    private val library: LibraryUseCases,
    private val navigator: Navigator,
    private val scanTimeoutMillis: Long = 5_000,
    private val nearby: NearbyPreferenceUseCases = NearbyPreferenceUseCases.AlwaysOn,
    /** `syncboard://` links from the OS, untrusted (design D8); [onDeepLinkHandled] takes each one once. */
    deepLinks: StateFlow<String?> = MutableStateFlow(null),
    private val onDeepLinkHandled: (String) -> Unit = {},
    private val hostGame: HostGameUseCase? = null,
) : ViewModel() {

    /** State owned by this screen; everything else is derived from the domain flows. */
    private data class LocalState(
        val tab: HomeTab = HomeTab.Nearby,
        val joinStatus: Map<SessionId, JoinStatus> = emptyMap(),
        val joinFailure: Map<SessionId, ManualJoinError> = emptyMap(),
        val isManualJoinOpen: Boolean = false,
        val manualJoin: ManualJoinUi = ManualJoinUi(),
        val hostForm: HostFormUi? = null,
        val hostGameForm: HostGameFormUi? = null,
        val rename: RenameBoardUi? = null,
        val deleteConfirmation: DeleteBoardUi? = null,
        val pendingExport: ExportedBoard? = null,
        val isImporting: Boolean = false,
        val importError: ImportError? = null,
        val joinLink: JoinLinkUi? = null,
        /** The session board a join link took the user away from; Cancel goes back to it. */
        val returnTo: Route.Board? = null,
        val pinPrompt: PinPromptUi? = null,
    )

    private val local = MutableStateFlow(LocalState())
    private val device = getLocalDevice()

    /** Browsing runs only once Nearby is on (design D9). */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val nearbySessions = nearby.enabled.flatMapLatest { enabled ->
        if (enabled) observeNearbySessions() else flowOf(NearbySessions(networkName = null, isScanning = false, sessions = emptyList()))
    }

    /** The 5 s empty-state timer starts when browsing does. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val scanTimedOut = nearby.enabled.flatMapLatest { enabled ->
        if (!enabled) {
            flowOf(false)
        } else {
            flow {
                emit(false)
                delay(scanTimeoutMillis)
                emit(true)
            }
        }
    }

    val state: StateFlow<HomeUiState> = combine(
        nearbySessions, observeBoards(), scanTimedOut, local, nearby.enabled,
    ) { nearby, boards, timedOut, local, nearbyEnabled ->
        HomeUiState(
            device = device,
            tab = local.tab,
            nearbyEnabled = nearbyEnabled,
            discoveryBlocked = nearby.blocked,
            isScanning = nearby.isScanning,
            scanFoundNothing = timedOut && nearby.sessions.isEmpty() && nearby.blocked == null,
            sessions = nearby.sessions
                .map { found ->
                    NearbySessionUi(
                        session = found.session,
                        status = local.joinStatus[found.session.id] ?: JoinStatus.Idle,
                        reachable = found.reachable,
                        compatibility = found.compatibility(PROTOCOL_VERSION),
                        requiresPin = found.requiresPin,
                        failure = local.joinFailure[found.session.id],
                    )
                }
                .toImmutableList(),
            boards = boards.toImmutableList(),
            isManualJoinOpen = local.isManualJoinOpen,
            manualJoin = local.manualJoin,
            hostForm = local.hostForm,
            hostGameForm = local.hostGameForm,
            rename = local.rename,
            deleteConfirmation = local.deleteConfirmation,
            pendingExport = local.pendingExport,
            isImporting = local.isImporting,
            importError = local.importError,
            joinLink = local.joinLink,
            pinPrompt = local.pinPrompt,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState(device = device))

    init {
        viewModelScope.launch {
            deepLinks.filterNotNull().collect { uri ->
                onDeepLinkHandled(uri)
                openJoinLink(uri)
            }
        }
    }

    fun onAction(action: HomeAction) {
        when (action) {
            is HomeAction.SelectTab -> local.update { it.copy(tab = action.tab) }
            HomeAction.EnableNearby -> viewModelScope.launch { nearby.enable() }
            HomeAction.ConfirmJoinLink -> confirmJoinLink()
            HomeAction.CancelJoinLink -> cancelJoinLink()
            is HomeAction.Join -> join(action.sessionId)
            HomeAction.OpenManualJoin -> local.update { it.copy(isManualJoinOpen = true) }
            HomeAction.CloseManualJoin -> local.update { it.copy(isManualJoinOpen = false, manualJoin = ManualJoinUi()) }
            is HomeAction.ManualAddressChanged -> local.update { it.copy(manualJoin = ManualJoinUi(input = action.input)) }
            HomeAction.SubmitManualAddress -> submitManualAddress()
            HomeAction.OpenHostForm -> local.update { it.copy(hostForm = HostFormUi(name = defaultSessionName())) }
            HomeAction.DismissHostForm -> local.update { it.copy(hostForm = null) }
            is HomeAction.HostNameChanged -> updateHostForm { it.copy(name = action.name, nameError = null) }
            is HomeAction.StudentsCanDrawChanged -> updateHostForm { it.copy(studentsCanDraw = action.enabled) }
            is HomeAction.HostPinEnabledChanged -> updateHostForm { it.copy(pinEnabled = action.enabled, pin = "", pinError = null) }
            is HomeAction.HostPinChanged -> updateHostForm { it.copy(pin = digits(action.pin), pinError = null) }
            HomeAction.OpenHostGameForm -> local.update { it.copy(hostGameForm = HostGameFormUi()) }
            HomeAction.DismissHostGameForm -> local.update { it.copy(hostGameForm = null) }
            is HomeAction.HostGameNameChanged -> local.update { state ->
                state.copy(hostGameForm = state.hostGameForm?.copy(name = action.name, nameError = null))
            }
            is HomeAction.HostGamePinEnabledChanged -> local.update { state ->
                state.copy(hostGameForm = state.hostGameForm?.copy(pinEnabled = action.enabled, pin = if (action.enabled) state.hostGameForm.pin else "", pinError = null))
            }
            is HomeAction.HostGamePinChanged -> local.update { state ->
                state.copy(hostGameForm = state.hostGameForm?.copy(pin = digits(action.pin), pinError = null))
            }
            HomeAction.SubmitHostGame -> submitHostGame()
            HomeAction.OpenQuizSetup -> navigator.navigate(Route.QuizSetup)
            is HomeAction.PromptPinChanged -> local.update { state ->
                state.copy(pinPrompt = state.pinPrompt?.copy(pin = digits(action.pin)))
            }
            HomeAction.SubmitPin -> submitPin()
            HomeAction.CancelPin -> cancelPin()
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
            val target = JoinTarget.Nearby(sessionId)
            joinSession(sessionId)
                .onSuccess { session ->
                    setJoinStatus(sessionId, JoinStatus.Idle)
                    navigator.navigate(routeFor(session))
                }
                .onFailure { error ->
                    if (needsPin(error, pinSent = false)) {
                        setJoinStatus(sessionId, JoinStatus.Idle)
                        openPinPrompt(target)
                    } else {
                        failJoin(target, error)
                    }
                }
        }
    }

    // ---- PIN (session-pin spec, design D6) ----

    /** The host wants a PIN: none was sent, or an older host refused the missing one. */
    private fun needsPin(error: Throwable, pinSent: Boolean): Boolean =
        error is SessionError.PinRequired || (!pinSent && (error as? SessionError.Rejected)?.reason == RejectReason.BAD_PIN)

    private fun openPinPrompt(target: JoinTarget) {
        val name = when (target) {
            is JoinTarget.Nearby -> state.value.sessions.firstOrNull { it.session.id == target.sessionId }?.session?.name?.value
            is JoinTarget.Link -> (local.value.joinLink?.phase as? JoinLinkPhase.Ready)?.sessionName
            is JoinTarget.Address -> null
        }
        local.update { it.copy(pinPrompt = PinPromptUi(target, name)) }
    }

    private suspend fun runJoin(target: JoinTarget, pin: SessionPin?): Result<Session> = when (target) {
        is JoinTarget.Nearby -> joinSession(target.sessionId, pin)
        is JoinTarget.Address -> joinByAddress(target.input, pin)
        is JoinTarget.Link -> joinByAddress(target.address.toString(), pin)
    }

    private fun submitPin() {
        val prompt = local.value.pinPrompt ?: return
        if (!prompt.canSubmit) return
        val pin = SessionPin.parse(prompt.pin).getOrNull() ?: return
        local.update { it.copy(pinPrompt = prompt.copy(isConnecting = true, wrongPin = false)) }
        viewModelScope.launch {
            runJoin(prompt.target, pin)
                .onSuccess { session ->
                    local.update {
                        it.copy(pinPrompt = null, joinLink = null, returnTo = null, isManualJoinOpen = false, manualJoin = ManualJoinUi())
                    }
                    navigator.navigate(routeFor(session))
                }
                .onFailure { error ->
                    if (error is SessionError.PinRequired || (error as? SessionError.Rejected)?.reason == RejectReason.BAD_PIN) {
                        // The host refused this PIN; lockout is the host's business, not ours.
                        local.update { it.copy(pinPrompt = prompt.copy(pin = "", wrongPin = true, isConnecting = false)) }
                    } else {
                        local.update { it.copy(pinPrompt = null) }
                        failJoin(prompt.target, error)
                    }
                }
        }
    }

    private fun cancelPin() {
        val prompt = local.value.pinPrompt ?: return
        local.update { it.copy(pinPrompt = null) }
        if (prompt.target is JoinTarget.Link) cancelJoinLink()
    }

    /** Shows a join failure where the join started: on the card, in the manual form, or in the link confirmation. */
    private fun failJoin(target: JoinTarget, error: Throwable) {
        val reason = manualJoinError(error)
        when (target) {
            is JoinTarget.Nearby -> local.update {
                it.copy(
                    joinStatus = it.joinStatus + (target.sessionId to JoinStatus.Failed),
                    joinFailure = it.joinFailure + (target.sessionId to reason),
                )
            }
            is JoinTarget.Address -> local.update {
                it.copy(isManualJoinOpen = true, manualJoin = ManualJoinUi(target.input, reason, isConnecting = false))
            }
            is JoinTarget.Link -> local.update { state ->
                state.copy(joinLink = state.joinLink?.copy(phase = JoinLinkPhase.Failed(reason), isConnecting = false))
            }
        }
    }

    private fun submitManualAddress() {
        val input = local.value.manualJoin.input
        local.update { it.copy(manualJoin = it.manualJoin.copy(error = null, isConnecting = true)) }
        viewModelScope.launch {
            joinByAddress(input)
                .onSuccess { session ->
                    local.update { it.copy(isManualJoinOpen = false, manualJoin = ManualJoinUi()) }
                    navigator.navigate(routeFor(session))
                }
                .onFailure { error ->
                    if (needsPin(error, pinSent = false)) {
                        // The prompt takes over from the address form.
                        local.update { it.copy(isManualJoinOpen = false, manualJoin = ManualJoinUi(input)) }
                        openPinPrompt(JoinTarget.Address(input))
                    } else {
                        failJoin(JoinTarget.Address(input), error)
                    }
                }
        }
    }

    private fun manualJoinError(error: Throwable): ManualJoinError = when (error) {
        is SessionError.InvalidAddress -> ManualJoinError.InvalidFormat
        is SessionError.NotSyncBoard -> ManualJoinError.NotSyncBoard
        is SessionError.Rejected -> when (error.reason) {
            RejectReason.VERSION_MISMATCH -> ManualJoinError.VersionMismatch
            RejectReason.SESSION_FULL -> ManualJoinError.Full
            RejectReason.REMOVED -> ManualJoinError.Removed
            else -> ManualJoinError.Rejected
        }
        else -> ManualJoinError.Unreachable
    }

    private fun startHosting() {
        val form = local.value.hostForm ?: return
        if (form.isStarting) return
        // Both fields are checked at once, so the host sees every error in one go.
        val pinError = if (form.pinEnabled) (SessionPin.parse(form.pin).exceptionOrNull() as? InvalidPin)?.reason else null
        if (pinError != null) {
            updateHostForm { it.copy(pinError = pinError, nameError = (SessionName.parse(form.name).exceptionOrNull() as? InvalidText)?.reason) }
            return
        }
        updateHostForm { it.copy(isStarting = true) }
        viewModelScope.launch {
            hostSession(form.name, form.studentsCanDraw, form.boardId, pin = form.pin.takeIf { form.pinEnabled })
                .onSuccess { session ->
                    local.update { it.copy(hostForm = null) }
                    navigator.navigate(routeFor(session))
                }
                .onFailure { error ->
                    updateHostForm {
                        it.copy(isStarting = false, nameError = (error as? InvalidText)?.reason, pinError = (error as? InvalidPin)?.reason)
                    }
                }
        }
    }

    private fun submitHostGame() {
        val form = local.value.hostGameForm ?: return
        if (form.isStarting) return
        val pinError = if (form.pinEnabled) (SessionPin.parse(form.pin).exceptionOrNull() as? InvalidPin)?.reason else null
        val nameError = (SessionName.parse(form.name).exceptionOrNull() as? InvalidText)?.reason
        if (nameError != null || pinError != null) {
            local.update { state ->
                state.copy(hostGameForm = state.hostGameForm?.copy(nameError = nameError, pinError = pinError))
            }
            return
        }
        val hostGameUseCase = hostGame ?: return
        local.update { state -> state.copy(hostGameForm = state.hostGameForm?.copy(isStarting = true)) }
        viewModelScope.launch {
            hostGameUseCase(form.name, form.pin.takeIf { form.pinEnabled })
                .onSuccess { session ->
                    local.update { it.copy(hostGameForm = null) }
                    navigator.navigate(routeFor(session))
                }
                .onFailure { error ->
                    local.update { state ->
                        state.copy(
                            hostGameForm = state.hostGameForm?.copy(
                                isStarting = false,
                                nameError = (error as? InvalidText)?.reason,
                                pinError = (error as? InvalidPin)?.reason,
                                error = error.message,
                            )
                        )
                    }
                }
        }
    }

    private fun routeFor(session: Session): Route =
        when (session.kind) {
            SessionKind.Game -> Route.Game(session.id, session.boardId)
            SessionKind.Quiz -> Route.Quiz(session.id, session.boardId)
            else -> Route.Board(session.boardId, session.id)
        }

    /**
     * A join link never connects by itself (design D8): Home shows what the host reports about
     * itself, and only Join connects. A malformed link is ignored.
     */
    private fun openJoinLink(uri: String) {
        val link = JoinLink.parse(uri) ?: return
        val current = navigator.current
        val returnTo = (current as? Route.Board)?.takeIf { it.sessionId != null }
        while (navigator.back()) Unit
        val ui = JoinLinkUi(link.address, JoinLinkPhase.Checking, leavesCurrentSession = returnTo != null)
        local.update { it.copy(joinLink = ui, returnTo = returnTo) }
        viewModelScope.launch {
            val phase = previewHost(link.address).fold(
                onSuccess = { preview ->
                    if (preview.protocolVersion != PROTOCOL_VERSION) {
                        JoinLinkPhase.Failed(ManualJoinError.VersionMismatch)
                    } else {
                        JoinLinkPhase.Ready(preview.name?.value ?: link.sessionName?.value, (preview.participants - 1).coerceAtLeast(0))
                    }
                },
                onFailure = { JoinLinkPhase.Failed(manualJoinError(it)) },
            )
            local.update { state -> state.copy(joinLink = state.joinLink?.takeIf { it.address == link.address }?.copy(phase = phase)) }
        }
    }

    private fun confirmJoinLink() {
        val link = local.value.joinLink ?: return
        if (link.phase !is JoinLinkPhase.Ready || link.isConnecting) return
        local.update { it.copy(joinLink = link.copy(isConnecting = true)) }
        viewModelScope.launch {
            joinByAddress(link.address.toString())
                .onSuccess { session ->
                    local.update { it.copy(joinLink = null, returnTo = null) }
                    navigator.navigate(routeFor(session))
                }
                .onFailure { error ->
                    if (needsPin(error, pinSent = false)) {
                        local.update { it.copy(joinLink = link.copy(isConnecting = false)) }
                        openPinPrompt(JoinTarget.Link(link.address))
                    } else {
                        failJoin(JoinTarget.Link(link.address), error)
                    }
                }
        }
    }

    private fun cancelJoinLink() {
        val returnTo = local.value.returnTo
        local.update { it.copy(joinLink = null, returnTo = null) }
        returnTo?.let(navigator::navigate)
    }

    private fun defaultSessionName() = "My class"

    private fun setJoinStatus(id: SessionId, status: JoinStatus) =
        local.update { it.copy(joinStatus = it.joinStatus + (id to status), joinFailure = it.joinFailure - id) }

    /** What a PIN field keeps of typed text: ASCII digits, at most 6. */
    private fun digits(raw: String) = raw.filter { it in '0'..'9' }.take(SessionPin.MAX_LENGTH)

    private fun updateHostForm(transform: (HostFormUi) -> HostFormUi) =
        local.update { state -> state.copy(hostForm = state.hostForm?.let(transform)) }
}
