package org.abdat.syncboard.session.domain

import org.abdat.syncboard.board.domain.BoardChange
import org.abdat.syncboard.board.domain.BoardContent
import org.abdat.syncboard.board.domain.BoardLimits
import org.abdat.syncboard.board.domain.CanvasItem
import org.abdat.syncboard.board.domain.ChangeId
import org.abdat.syncboard.board.domain.ChangeRules
import org.abdat.syncboard.board.domain.FreehandStroke
import org.abdat.syncboard.board.domain.check
import org.abdat.syncboard.board.domain.itemId
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.session.domain.ChangeVerdict.Refuse

/** The host's checks for one received change, in the order of domain_design §6.4. Confined to the session writer. */
class HostRules(
    private val limits: SessionLimits = SessionLimits(),
    private val boardLimits: BoardLimits = BoardLimits(),
    val kind: SessionKind = SessionKind.Board,
) {

    /**
     * @param applied the `Seq` of a change still in the change log.
     * @param highestApplied the highest change number applied from a peer, also for changes the log no longer holds.
     */
    fun check(
        sender: Peer,
        change: BoardChange,
        board: BoardContent,
        applied: (ChangeId) -> Seq?,
        highestApplied: (PeerId) -> Long,
    ): ChangeVerdict {
        // 1 Identity: a change speaks only for the peer bound to its link.
        if (change.id.peer != sender.id) return Refuse(ErrorCode.INVALID)
        // 2 Permission.
        val isHost = sender.role == SessionRole.Host
        if (!isHost && (!sender.canDraw || change is BoardChange.Clear)) return Refuse(ErrorCode.LOCKED)
        if (!isHost && kind == SessionKind.Game) {
            val allowed = (change is BoardChange.Add && change.item is FreehandStroke) || change is BoardChange.Remove
            if (!allowed) return Refuse(ErrorCode.LOCKED)
        }
        // 3 Duplicate.
        applied(change.id)?.let { return ChangeVerdict.Duplicate(it) }
        if (change.id.n <= highestApplied(sender.id)) return ChangeVerdict.Duplicate(null)
        // 4 Validity.
        validity(change, board)?.let { return Refuse(it) }
        // 5 Applicability.
        if (!ChangeRules.isApplicable(change, board)) return Refuse(ErrorCode.NOT_APPLICABLE)
        return ChangeVerdict.Accept
    }

    private fun validity(change: BoardChange, board: BoardContent): ErrorCode? {
        if (change.id.n <= 0) return ErrorCode.INVALID
        val id = change.itemId
        if (id != null && (id.value.isBlank() || id.value.length > limits.maxIdLength)) return ErrorCode.INVALID
        val item: CanvasItem = when (change) {
            is BoardChange.Add -> change.item
            is BoardChange.Update -> change.item
            else -> return null
        }
        if (boardLimits.check(item) != null) return ErrorCode.TOO_LARGE
        if (change is BoardChange.Add && board.items.size >= boardLimits.maxItems) return ErrorCode.TOO_LARGE
        return null
    }
}
