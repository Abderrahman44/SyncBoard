package org.abdat.syncboard.home.presentation

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import org.abdat.syncboard.board.application.BoardFileSource
import org.abdat.syncboard.board.application.ExportedBoard
import org.abdat.syncboard.board.domain.BoardSummary
import org.abdat.syncboard.discovery.domain.DiscoveryBlock
import org.abdat.syncboard.discovery.domain.NearbySession
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.HostAddress
import org.abdat.syncboard.kernel.InvalidText
import org.abdat.syncboard.kernel.SessionId
import org.abdat.syncboard.session.domain.InvalidPin
import org.abdat.syncboard.session.domain.LocalDevice
import org.abdat.syncboard.session.domain.Session
import org.abdat.syncboard.session.domain.SessionPin

enum class JoinStatus { Idle, Connecting, Failed }

data class NearbySessionUi(
    val session: Session,
    val status: JoinStatus,
    /** False while the host fails its `/health` probes ("Not responding"). */
    val reachable: Boolean = true,
    /** Anything but Compatible shows a version label and no Join action. */
    val compatibility: NearbySession.Compatibility = NearbySession.Compatibility.Compatible,
    /** The host asks for a PIN; the card shows a lock (session-pin spec). */
    val requiresPin: Boolean = false,
    /** Why the last join failed, while [status] is Failed. */
    val failure: ManualJoinError? = null,
)

enum class ManualJoinError { InvalidFormat, Unreachable, NotSyncBoard, VersionMismatch, Full, Removed, Rejected }

/** Where a join started, so the PIN prompt can retry it the same way (design D6). */
sealed interface JoinTarget {
    data class Nearby(val sessionId: SessionId) : JoinTarget
    data class Address(val input: String) : JoinTarget
    data class Link(val address: HostAddress) : JoinTarget
}

/**
 * The PIN prompt, opened before connecting to a host that needs one. [pin] is what is typed, digits
 * only; [wrongPin] is set after the host refused the last one. Never stored.
 */
data class PinPromptUi(
    val target: JoinTarget,
    val sessionName: String?,
    val pin: String = "",
    val wrongPin: Boolean = false,
    val isConnecting: Boolean = false,
) {
    val canSubmit: Boolean get() = pin.length >= SessionPin.MIN_LENGTH && !isConnecting

    override fun toString(): String = "PinPromptUi(target=$target, pin=***, wrongPin=$wrongPin, isConnecting=$isConnecting)"
}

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
    val pinEnabled: Boolean = false,
    /** Digits only, at most 6; validated when the session starts. */
    val pin: String = "",
    val pinError: InvalidPin.Reason? = null,
) {
    override fun toString(): String =
        "HostFormUi(name=$name, studentsCanDraw=$studentsCanDraw, nameError=$nameError, isStarting=$isStarting, boardId=$boardId, pinEnabled=$pinEnabled, pin=***, pinError=$pinError)"
}

data class HostGameFormUi(
    val name: String = "Draw & Guess",
    val pinEnabled: Boolean = false,
    val pin: String = "",
    val nameError: InvalidText.Reason? = null,
    val pinError: InvalidPin.Reason? = null,
    val isStarting: Boolean = false,
    val error: String? = null,
) {
    override fun toString(): String =
        "HostGameFormUi(name=$name, pinEnabled=$pinEnabled, pin=***, nameError=$nameError, pinError=$pinError, isStarting=$isStarting, error=$error)"
}

/** The Rename dialog. [title] is the text being edited, not yet validated. */
data class RenameBoardUi(
    val boardId: BoardId,
    val title: String,
    val error: InvalidText.Reason? = null,
)

/** The Delete confirmation; it names the board so the user knows what goes. */
data class DeleteBoardUi(val boardId: BoardId, val title: String)

/** The join-link confirmation (join-link spec): what the host says about itself, before connecting. */
data class JoinLinkUi(
    val address: HostAddress,
    val phase: JoinLinkPhase,
    val isConnecting: Boolean = false,
    /** Joining leaves the session the user is in; Cancel returns to it. */
    val leavesCurrentSession: Boolean = false,
)

sealed interface JoinLinkPhase {
    data object Checking : JoinLinkPhase

    /** [participants] counts students, like a session card; [sessionName] is what the host reports. */
    data class Ready(val sessionName: String?, val participants: Int) : JoinLinkPhase

    data class Failed(val reason: ManualJoinError) : JoinLinkPhase
}

/** Why an import failed, one message each (board-files spec). */
enum class ImportError { TooLarge, Unreadable, NewerVersion, InvalidContent }

data class HomeUiState(
    val device: LocalDevice,
    /** False until the user turns Nearby on once; nothing browses before that (design D9). */
    val nearbyEnabled: Boolean = true,
    /** Set when the platform refuses discovery, for example denied local-network access. */
    val discoveryBlocked: DiscoveryBlock? = null,
    val isScanning: Boolean = true,
    /** True once discovery has run for 5 s without finding anything (spec: empty state). */
    val scanFoundNothing: Boolean = false,
    val sessions: ImmutableList<NearbySessionUi> = persistentListOf(),
    val boards: ImmutableList<BoardSummary> = persistentListOf(),
    val isManualJoinOpen: Boolean = false,
    val manualJoin: ManualJoinUi = ManualJoinUi(),
    /** The New and Saved kinds' fields; filled while the Host sheet is open. */
    val hostForm: HostFormUi? = null,
    /** The Draw kind's fields; filled while the Host sheet is open. */
    val hostGameForm: HostGameFormUi? = null,
    val rename: RenameBoardUi? = null,
    val deleteConfirmation: DeleteBoardUi? = null,
    /** A file ready to hand to the save dialog or share sheet; cleared with [HomeAction.ExportHandled]. */
    val pendingExport: ExportedBoard? = null,
    val isImporting: Boolean = false,
    val importError: ImportError? = null,
    val joinLink: JoinLinkUi? = null,
    val pinPrompt: PinPromptUi? = null,
    /** Which kind the Host sheet shows; the sheet is open while this is non-null (design D5). */
    val hostKind: HostKind? = null,
    /** Counts for the hub tiles' status lines; unknown values hide the line (design D2). */
    val hubStats: HubStats = HubStats.Unknown,
    val isOpeningSample: Boolean = false,
) {
    val networkName: String? get() = device.networkName

    /** No boards and Nearby never turned on: Home shows the first launch layout (design D9). */
    val isFirstLaunch: Boolean get() = boards.isEmpty() && !nearbyEnabled

    /** What the hub's top card shows (design D1). */
    val liveCard: LiveCardMood get() = liveCardOf(this)

    /** Sessions this device can join right now: compatible and answering. */
    val joinableSessions: List<NearbySessionUi>
        get() = sessions.filter { it.reachable && it.compatibility == NearbySession.Compatibility.Compatible }
}

/** The four kinds of the single Host sheet (design D5). */
enum class HostKind { New, Saved, Draw, Quiz }

/** Status-line data for the hub tiles. Null means unknown, which hides the line rather than showing 0. */
data class HubStats(val decks: Int? = null, val banks: Int? = null, val aiOn: Boolean? = null) {
    companion object {
        val Unknown = HubStats()
    }
}

/** The moods of the hub's live card, in the order [liveCardOf] checks them (design D1). */
sealed interface LiveCardMood {
    data class Blocked(val block: DiscoveryBlock) : LiveCardMood

    data object FindClass : LiveCardMood

    /** [more] counts the other joinable sessions ("+2 more"). */
    data class Live(val session: NearbySessionUi, val more: Int) : LiveCardMood

    data object Looking : LiveCardMood

    data object Quiet : LiveCardMood
}

/**
 * Picks the live card mood: Blocked, then Find my class, then the busiest joinable session (ties by
 * name), then Looking while the scan is young, else Quiet. Pure, so the order is unit tested.
 */
fun liveCardOf(state: HomeUiState): LiveCardMood {
    state.discoveryBlocked?.let { return LiveCardMood.Blocked(it) }
    if (!state.nearbyEnabled) return LiveCardMood.FindClass
    val joinable = state.joinableSessions
    if (joinable.isNotEmpty()) {
        val best = joinable.sortedWith(
            compareByDescending<NearbySessionUi> { it.session.participantCount }.thenBy { it.session.name.value },
        ).first()
        return LiveCardMood.Live(best, more = joinable.size - 1)
    }
    return if (state.scanFoundNothing) LiveCardMood.Quiet else LiveCardMood.Looking
}

sealed interface HomeAction {
    /** Opens My boards (`Route.Boards`). */
    data object OpenBoards : HomeAction
    /** Opens Join (`Route.Join`). */
    data object OpenJoin : HomeAction
    /** "Find sessions on this Wi-Fi"; the UI asks for the platform permission first. */
    data object EnableNearby : HomeAction
    data object ConfirmJoinLink : HomeAction
    data object CancelJoinLink : HomeAction
    data class Join(val sessionId: SessionId) : HomeAction
    data object OpenManualJoin : HomeAction
    data object CloseManualJoin : HomeAction
    data class ManualAddressChanged(val input: String) : HomeAction
    data object SubmitManualAddress : HomeAction
    /** Opens the Host sheet on the New kind. */
    data object OpenHostForm : HomeAction
    /** Closes the Host sheet, whatever kind is shown. */
    data object DismissHostForm : HomeAction
    data class HostNameChanged(val name: String) : HomeAction
    data class StudentsCanDrawChanged(val enabled: Boolean) : HomeAction
    data class HostPinEnabledChanged(val enabled: Boolean) : HomeAction
    data class HostPinChanged(val pin: String) : HomeAction
    // Host Draw & Guess game
    /** Opens the Host sheet on the Draw kind. */
    data object OpenHostGameForm : HomeAction
    /** Same as [DismissHostForm]; kept for existing callers. */
    data object DismissHostGameForm : HomeAction
    data class HostGameNameChanged(val name: String) : HomeAction
    data class HostGamePinEnabledChanged(val enabled: Boolean) : HomeAction
    data class HostGamePinChanged(val pin: String) : HomeAction
    data object SubmitHostGame : HomeAction
    // Host Quiz game
    /** "Set up quiz": closes the Host sheet and opens Quiz setup. */
    data object OpenQuizSetup : HomeAction
    // The single Host sheet (design D5)
    data class SelectHostKind(val kind: HostKind) : HomeAction
    /** Saved kind: host this board; the session name becomes its title. */
    data class PickHostBoard(val boardId: BoardId) : HomeAction
    /** The dice: a new random 4-digit PIN for the kind on screen (design D6). */
    data object RollHostPin : HomeAction
    /** First launch: import the bundled sample board and open it (design D8). */
    data object OpenSample : HomeAction
    data class PromptPinChanged(val pin: String) : HomeAction
    data object SubmitPin : HomeAction
    data object CancelPin : HomeAction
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
