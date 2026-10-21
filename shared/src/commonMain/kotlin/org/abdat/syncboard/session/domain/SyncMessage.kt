package org.abdat.syncboard.session.domain

import org.abdat.syncboard.board.domain.BoardChange
import org.abdat.syncboard.board.domain.BoardTitle
import org.abdat.syncboard.board.domain.CanvasItem
import org.abdat.syncboard.board.domain.ChangeId
import org.abdat.syncboard.board.domain.StrokeWidth
import org.abdat.syncboard.kernel.InkColor
import org.abdat.syncboard.kernel.ItemId
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.kernel.Point

/** Live previews; relayed by the host, never stored or logged (domain_design §6.7). */
sealed interface LiveEvent {
    /** New points of a stroke in progress; [strokeKey] tells the sender's strokes apart. */
    data class StrokeProgress(val strokeKey: Int, val newPoints: List<Point>, val ink: InkColor, val width: StrokeWidth) : LiveEvent

    data class Cursor(val position: Point) : LiveEvent
}

/** A live event tagged by the host with the peer bound to the link it came from. */
data class TaggedLiveEvent(val from: PeerId, val event: LiveEvent)

/**
 * The SyncBoard protocol (SRS §4.4) as domain values. Sessions exchange these through a `SyncLink`;
 * the wire adapter maps them to and from JSON frames. Domain code never sees a DTO (design D2).
 */
sealed interface SyncMessage {

    /** Student → host: the first message on a link. [lastSeq] is null on a first join. */
    data class Hello(
        val pv: Int,
        val peerId: PeerId,
        val name: DisplayName,
        val pin: String?,
        val lastSeq: Seq?,
    ) : SyncMessage {
        override fun toString(): String =
            "Hello(pv=$pv, peerId=$peerId, name=$name, pin=${if (pin == null) "none" else "***"}, lastSeq=$lastSeq)"
    }

    /** Host → student: admitted. The peers include the student itself. */
    data class Welcome(
        val role: SessionRole,
        val canDraw: Boolean,
        val presenceSlot: Int,
        val peers: List<Peer>,
        val title: BoardTitle,
        val seq: Seq,
        val catchUp: CatchUp,
        /** This link's key to the host's `/asset` routes: 32 lowercase hex, valid while the link lasts (asset-transfer spec). */
        val assetToken: String,
        /** The session kind; defaults to [SessionKind.Board]. */
        val kind: SessionKind = SessionKind.Board,
    ) : SyncMessage {
        override fun toString(): String =
            "Welcome(role=$role, canDraw=$canDraw, presenceSlot=$presenceSlot, peers=$peers, title=$title, seq=$seq, catchUp=$catchUp, assetToken=***, kind=$kind)"

        companion object {
            const val TOKEN_LENGTH = 32

            fun isToken(raw: String): Boolean = raw.length == TOKEN_LENGTH && raw.all { it in '0'..'9' || it in 'a'..'f' }
        }
    }

    sealed interface CatchUp {
        /** The relays after the student's `lastSeq`, in `Seq` order. */
        data class Changes(val ops: List<Op>) : CatchUp

        /** The whole board at [Welcome.seq]. The wire adapter splits it into chunks under 1 MiB. */
        data class FullBoard(val items: List<CanvasItem>) : CatchUp
    }

    data class Reject(val reason: RejectReason) : SyncMessage

    /** A change: student → host without [seq]; host → students with it. */
    data class Op(val change: BoardChange, val seq: Seq?) : SyncMessage

    /** Host → sender: [id] was applied as [seq]; null when an old duplicate has left the log. */
    data class Ack(val id: ChangeId, val seq: Seq?) : SyncMessage

    /** Host → sender: refused. [current] is the host's copy of [itemId], or null when it has none. */
    data class Error(val code: ErrorCode, val id: ChangeId?, val itemId: ItemId?, val current: CanvasItem?) : SyncMessage

    /** Host → students: who is connected. */
    data class Presence(val peers: List<Peer>) : SyncMessage

    data class Control(val action: ControlAction) : SyncMessage

    sealed interface ControlAction {
        data class Permission(val canDraw: Boolean) : ControlAction
        data object Removed : ControlAction
        data object Ended : ControlAction
    }

    /** Student → host: one live event; the host fills in the sender. */
    data class Live(val event: LiveEvent) : SyncMessage

    /** Host → everyone: the live events of one tick. Lossy. */
    data class LiveBatch(val events: List<TaggedLiveEvent>) : SyncMessage

    /** A game message that rides on the session (design D2, D5). Reliable lane. */
    data class Game(val message: GameMessage) : SyncMessage

    data object Heartbeat : SyncMessage
}
