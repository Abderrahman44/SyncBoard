package org.abdat.syncboard.presentation.home

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import org.abdat.syncboard.domain.model.BoardId
import org.abdat.syncboard.domain.model.BoardSummary
import org.abdat.syncboard.domain.model.LocalDevice
import org.abdat.syncboard.domain.model.Session
import org.abdat.syncboard.domain.model.SessionId

enum class HomeTab { Nearby, MyBoards }

enum class JoinStatus { Idle, Connecting, Failed }

data class NearbySessionUi(val session: Session, val status: JoinStatus)

enum class ManualJoinError { InvalidFormat, Unreachable }

data class ManualJoinUi(
    val input: String = "",
    val error: ManualJoinError? = null,
    val isConnecting: Boolean = false,
)

enum class HostNameError { Blank, TooLong }

data class HostFormUi(
    val name: String,
    val studentsCanDraw: Boolean = true,
    val nameError: HostNameError? = null,
    val isStarting: Boolean = false,
)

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
}
