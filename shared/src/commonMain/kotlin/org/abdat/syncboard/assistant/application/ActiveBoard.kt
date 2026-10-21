package org.abdat.syncboard.assistant.application

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import org.abdat.syncboard.board.application.EditContext
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.Bounds
import org.abdat.syncboard.kernel.SessionId
import org.abdat.syncboard.session.application.SessionRepository
import org.abdat.syncboard.session.domain.SessionRole

/**
 * Which board the board tools act on, decided when a call runs (board-tools spec "Target board",
 * design D8): the hosted session's board, else the board on the Board screen, else none.
 */
class ActiveBoard(sessions: SessionRepository, scope: CoroutineScope) : BoardTargets {

    data class Target(
        val boardId: BoardId,
        val context: EditContext,
        val live: Boolean,
        /** Everyone in the session, this device included; null when not live. */
        val participants: Int?,
        val visibleArea: Bounds?,
    )

    private data class OnScreen(val boardId: BoardId, val sessionId: SessionId?, val visibleArea: Bounds? = null)

    private data class Live(val sessionId: SessionId, val boardId: BoardId, val role: SessionRole, val participants: Int, val canDraw: Boolean)

    private val onScreen = MutableStateFlow<OnScreen?>(null)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val live: StateFlow<Live?> = sessions.observeActiveSession()
        .flatMapLatest { session ->
            if (session == null) flowOf(null)
            else sessions.observeBoardSession(session.id).map { Live(session.id, session.boardId, it.role, it.peers.size, it.canDraw) }
        }
        .stateIn(scope, SharingStarted.Eagerly, null)

    /** The Board screen opened [boardId]; [sessionId] is set when the board belongs to a session. */
    fun show(boardId: BoardId, sessionId: SessionId?) {
        onScreen.value = OnScreen(boardId, sessionId)
    }

    /** The world rectangle the Board screen shows for [boardId]. */
    fun view(boardId: BoardId, visibleArea: Bounds) {
        onScreen.update { if (it?.boardId == boardId) it.copy(visibleArea = visibleArea) else it }
    }

    /** The Board screen for [boardId] closed; a newer screen for another board is left alone. */
    fun hide(boardId: BoardId) {
        onScreen.update { if (it?.boardId == boardId) null else it }
    }

    override fun target(): Target? {
        val live = live.value
        val screen = onScreen.value
        if (live != null && live.role == SessionRole.Host) {
            val area = screen?.visibleArea?.takeIf { screen.boardId == live.boardId }
            return Target(live.boardId, EditContext(live.boardId, canEdit = true), live = true, live.participants, area)
        }
        screen ?: return null
        if (screen.sessionId == null) return Target(screen.boardId, EditContext(screen.boardId, canEdit = true), live = false, null, screen.visibleArea)
        val joined = live?.takeIf { it.sessionId == screen.sessionId }
        return Target(
            screen.boardId,
            EditContext(screen.boardId, canEdit = joined?.canDraw == true),
            live = joined != null,
            joined?.participants,
            screen.visibleArea,
        )
    }
}
