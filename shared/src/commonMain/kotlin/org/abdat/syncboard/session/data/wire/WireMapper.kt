package org.abdat.syncboard.session.data.wire

import kotlin.math.abs
import org.abdat.syncboard.board.data.ItemDto
import org.abdat.syncboard.board.data.ItemMapper
import org.abdat.syncboard.board.data.StorageError
import org.abdat.syncboard.board.domain.BoardChange
import org.abdat.syncboard.board.domain.BoardLimits
import org.abdat.syncboard.board.domain.BoardTitle
import org.abdat.syncboard.board.domain.CanvasItem
import org.abdat.syncboard.board.domain.ChangeId
import org.abdat.syncboard.board.domain.StrokeWidth
import org.abdat.syncboard.kernel.InkColor
import org.abdat.syncboard.kernel.ItemId
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.kernel.Point
import org.abdat.syncboard.kernel.SyncBoardError
import org.abdat.syncboard.session.domain.DisplayName
import org.abdat.syncboard.session.domain.ErrorCode
import org.abdat.syncboard.session.domain.LiveEvent
import org.abdat.syncboard.session.domain.Peer
import org.abdat.syncboard.session.domain.RejectReason
import org.abdat.syncboard.session.domain.Seq
import org.abdat.syncboard.session.domain.SessionLimits
import org.abdat.syncboard.session.domain.SessionRole
import org.abdat.syncboard.session.domain.SyncMessage
import org.abdat.syncboard.session.domain.SyncMessage.CatchUp
import org.abdat.syncboard.session.domain.SyncMessage.ControlAction
import org.abdat.syncboard.session.domain.TaggedLiveEvent

/** A frame broke the protocol's meaning rules; the host answers `error(code)`. Carries the code only. */
class WireError(val code: ErrorCode) : SyncBoardError()

/** A validated frame from the host. A welcome arrives in parts that `FramedSyncLink` reassembles (design D6). */
sealed interface Inbound {
    class Message(val message: SyncMessage) : Inbound

    /** A welcome without its catch-up; [count] chunks ([board]) or ops follow. */
    class WelcomeHead(val welcome: SyncMessage.Welcome, val board: Boolean, val count: Int) : Inbound

    class Chunk(val index: Int, val items: List<CanvasItem>) : Inbound
}

/**
 * DTO ↔ domain, direction-aware (design D5). Reading is validation step 5 of domain_design §9.3:
 * items through [ItemMapper], names and titles through the text rules, ids of 1–64 characters,
 * change numbers ≥ 1, `Seq` ≥ 0, known enum names, finite bounded live points. It never throws.
 * Writing never fails, because domain values are already valid.
 */
class WireMapper(
    private val boardLimits: BoardLimits = BoardLimits(),
    private val limits: SessionLimits = SessionLimits(),
    private val items: ItemMapper = ItemMapper(boardLimits, limits),
) {

    // ---- reading ----

    /** What a student may send: `hello`, `op` without `seq`, `live` with one event, `hb`. */
    fun fromStudent(msg: WireMsg): Result<SyncMessage> = attempt {
        when (msg) {
            is HelloMsg -> {
                if (msg.pin != null && msg.pin.length > limits.maxIdLength) invalid()
                SyncMessage.Hello(msg.pv, peerId(msg.peerId), name(msg.name), msg.pin, msg.lastSeq?.let(::seq))
            }
            is OpMsg -> {
                if (msg.seq != null) invalid()
                SyncMessage.Op(change(msg.change), null)
            }
            is LiveMsg -> {
                val event = msg.events.singleOrNull() ?: invalid()
                // A sender is never taken from a student: the host binds the link's own peer.
                SyncMessage.Live(liveEvent(event))
            }
            is HeartbeatMsg -> SyncMessage.Heartbeat
            else -> invalid()
        }
    }

    /** What the host may send. A relayed or caught-up `op` carries its `seq`; a `live` event its `from`. */
    fun fromHost(msg: WireMsg): Result<Inbound> = attempt {
        when (msg) {
            is WelcomeMsg -> {
                val board = when (msg.catchUp) {
                    WireValues.CATCH_UP_BOARD -> true
                    WireValues.CATCH_UP_CHANGES -> false
                    else -> invalid()
                }
                val welcome = SyncMessage.Welcome(
                    role = enumOf<SessionRole>(msg.role),
                    canDraw = msg.canDraw,
                    presenceSlot = slot(msg.slot),
                    peers = peers(msg.peers),
                    title = BoardTitle.parse(msg.title).getOrElse { invalid() },
                    seq = seq(msg.seq),
                    catchUp = if (board) CatchUp.FullBoard(emptyList()) else CatchUp.Changes(emptyList()),
                    assetToken = msg.assetToken.takeIf(SyncMessage.Welcome::isToken) ?: invalid(),
                )
                if (msg.count < 0) invalid()
                Inbound.WelcomeHead(welcome, board, msg.count)
            }
            is SnapshotChunkMsg -> {
                if (msg.index < 0 || msg.items.size > boardLimits.maxItems) invalid()
                Inbound.Chunk(msg.index, msg.items.map(::item))
            }
            is RejectMsg -> Inbound.Message(SyncMessage.Reject(enumOf<RejectReason>(msg.reason)))
            is OpMsg -> Inbound.Message(SyncMessage.Op(change(msg.change), seq(msg.seq ?: invalid())))
            is AckMsg -> Inbound.Message(SyncMessage.Ack(changeId(msg.id), msg.seq?.let(::seq)))
            is ErrorMsg -> Inbound.Message(
                SyncMessage.Error(
                    code = enumOf<ErrorCode>(msg.code),
                    id = msg.id?.let(::changeId),
                    itemId = msg.itemId?.let(::itemId),
                    current = msg.current?.let(::item),
                ),
            )
            is PresenceMsg -> Inbound.Message(SyncMessage.Presence(peers(msg.peers)))
            is ControlMsg -> Inbound.Message(
                SyncMessage.Control(
                    when (msg.action) {
                        WireValues.CONTROL_PERMISSION -> ControlAction.Permission(msg.canDraw ?: invalid())
                        WireValues.CONTROL_REMOVED -> ControlAction.Removed
                        WireValues.CONTROL_ENDED -> ControlAction.Ended
                        else -> invalid()
                    },
                ),
            )
            is LiveMsg -> Inbound.Message(
                SyncMessage.LiveBatch(msg.events.map { TaggedLiveEvent(peerId(it.from ?: invalid()), liveEvent(it)) }),
            )
            is HeartbeatMsg -> Inbound.Message(SyncMessage.Heartbeat)
            is HelloMsg -> invalid()
        }
    }

    // ---- writing ----

    /**
     * The one frame that carries [message]. A [SyncMessage.Welcome] is never one frame: use
     * [welcomeHead], then [chunk] or [toWire] of each catch-up op (design D6).
     */
    fun toWire(message: SyncMessage): WireMsg = when (message) {
        is SyncMessage.Hello -> HelloMsg(message.pv, message.peerId.value, message.name.value, message.pin, message.lastSeq?.value)
        is SyncMessage.Welcome -> throw IllegalArgumentException("A welcome is split by FramedSyncLink")
        is SyncMessage.Reject -> RejectMsg(reason = message.reason.name)
        is SyncMessage.Op -> OpMsg(change = change(message.change), seq = message.seq?.value)
        is SyncMessage.Ack -> AckMsg(id = changeId(message.id), seq = message.seq?.value)
        is SyncMessage.Error -> ErrorMsg(
            code = message.code.name,
            id = message.id?.let(::changeId),
            itemId = message.itemId?.value,
            current = message.current?.let(items::toDto),
        )
        is SyncMessage.Presence -> PresenceMsg(peers = message.peers.map(::peer))
        is SyncMessage.Control -> when (val action = message.action) {
            is ControlAction.Permission -> ControlMsg(action = WireValues.CONTROL_PERMISSION, canDraw = action.canDraw)
            ControlAction.Removed -> ControlMsg(action = WireValues.CONTROL_REMOVED)
            ControlAction.Ended -> ControlMsg(action = WireValues.CONTROL_ENDED)
        }
        is SyncMessage.Live -> LiveMsg(events = listOf(liveEvent(null, message.event)))
        is SyncMessage.LiveBatch -> LiveMsg(events = message.events.map { liveEvent(it.from.value, it.event) })
        SyncMessage.Heartbeat -> HeartbeatMsg()
    }

    /** A welcome header announcing [count] frames of catch-up. */
    fun welcomeHead(welcome: SyncMessage.Welcome, count: Int): WelcomeMsg = WelcomeMsg(
        role = welcome.role.name,
        canDraw = welcome.canDraw,
        slot = welcome.presenceSlot,
        peers = welcome.peers.map(::peer),
        title = welcome.title.value,
        seq = welcome.seq.value,
        catchUp = when (welcome.catchUp) {
            is CatchUp.FullBoard -> WireValues.CATCH_UP_BOARD
            is CatchUp.Changes -> WireValues.CATCH_UP_CHANGES
        },
        count = count,
        assetToken = welcome.assetToken,
    )

    fun item(item: CanvasItem): ItemDto = items.toDto(item)

    fun chunk(index: Int, items: List<ItemDto>): SnapshotChunkMsg = SnapshotChunkMsg(index = index, items = items)

    // ---- reading helpers: each one fails the whole frame by throwing WireError, caught in attempt ----

    private fun change(dto: WireChange): BoardChange {
        val id = changeId(dto.id)
        return when (dto) {
            is AddChange -> BoardChange.Add(id, item(dto.item), dto.index?.also { if (it < 0) invalid() })
            is UpdateChange -> BoardChange.Update(id, item(dto.item))
            is RemoveChange -> BoardChange.Remove(id, itemId(dto.itemId))
            is ReorderChange -> BoardChange.Reorder(id, itemId(dto.itemId), dto.toFront)
            is ClearChange -> BoardChange.Clear(id)
        }
    }

    private fun changeId(dto: WireChangeId): ChangeId {
        if (dto.n < 1) invalid()
        return ChangeId(peerId(dto.peer), dto.n)
    }

    private fun item(dto: ItemDto): CanvasItem = items.toItem(dto).getOrElse { error ->
        throw WireError(if (error is StorageError.TooLarge) ErrorCode.TOO_LARGE else ErrorCode.INVALID)
    }

    private fun peers(dtos: List<WirePeer>): List<Peer> {
        if (dtos.size > limits.maxSockets + 1) invalid()
        return dtos.map { Peer(peerId(it.id), name(it.name), enumOf<SessionRole>(it.role), it.canDraw, slot(it.slot)) }
    }

    private fun liveEvent(dto: WireLiveEvent): LiveEvent = when (dto.kind) {
        WireValues.LIVE_STROKE -> {
            val flat = dto.points ?: invalid()
            if (flat.size % 2 != 0) invalid()
            if (flat.size / 2 > boardLimits.maxPointsPerStroke) throw WireError(ErrorCode.TOO_LARGE)
            if (!flat.all(::fits)) invalid()
            LiveEvent.StrokeProgress(
                strokeKey = dto.key ?: invalid(),
                newPoints = List(flat.size / 2) { Point(flat[2 * it], flat[2 * it + 1]) },
                ink = enumOf<InkColor>(dto.ink ?: invalid()),
                width = enumOf<StrokeWidth>(dto.width ?: invalid()),
            )
        }
        WireValues.LIVE_CURSOR -> {
            val x = dto.x ?: invalid()
            val y = dto.y ?: invalid()
            if (!fits(x) || !fits(y)) invalid()
            LiveEvent.Cursor(Point(x, y))
        }
        else -> invalid()
    }

    private fun fits(c: Float) = c.isFinite() && abs(c) <= boardLimits.maxCoordinate

    private fun peerId(raw: String): PeerId = if (items.isValidId(raw)) PeerId(raw) else invalid()

    private fun itemId(raw: String): ItemId = if (items.isValidId(raw)) ItemId(raw) else invalid()

    private fun name(raw: String): DisplayName = DisplayName.parse(raw).getOrElse { invalid() }

    private fun seq(raw: Long): Seq = if (raw >= 0) Seq(raw) else invalid()

    private fun slot(raw: Int): Int = if (raw >= 0) raw else invalid()

    private inline fun <reified E : Enum<E>> enumOf(name: String): E = enumValues<E>().firstOrNull { it.name == name } ?: invalid()

    private fun invalid(): Nothing = throw WireError(ErrorCode.INVALID)

    private inline fun <T> attempt(block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: WireError) {
        Result.failure(e)
    } catch (_: IllegalArgumentException) {
        // A domain constructor's own check (none is expected after the rules above).
        Result.failure(WireError(ErrorCode.INVALID))
    }

    // ---- writing helpers ----

    private fun change(change: BoardChange): WireChange {
        val id = changeId(change.id)
        return when (change) {
            is BoardChange.Add -> AddChange(id, items.toDto(change.item), change.index)
            is BoardChange.Update -> UpdateChange(id, items.toDto(change.item))
            is BoardChange.Remove -> RemoveChange(id, change.itemId.value)
            is BoardChange.Reorder -> ReorderChange(id, change.itemId.value, change.toFront)
            is BoardChange.Clear -> ClearChange(id)
        }
    }

    private fun changeId(id: ChangeId) = WireChangeId(id.peer.value, id.n)

    private fun peer(peer: Peer) = WirePeer(peer.id.value, peer.name.value, peer.role.name, peer.canDraw, peer.presenceSlot)

    private fun liveEvent(from: String?, event: LiveEvent): WireLiveEvent = when (event) {
        is LiveEvent.StrokeProgress -> WireLiveEvent(
            from = from,
            kind = WireValues.LIVE_STROKE,
            key = event.strokeKey,
            points = FloatArray(event.newPoints.size * 2).also { flat ->
                event.newPoints.forEachIndexed { i, p -> flat[2 * i] = p.x; flat[2 * i + 1] = p.y }
            },
            ink = event.ink.name,
            width = event.width.name,
        )
        is LiveEvent.Cursor -> WireLiveEvent(from = from, kind = WireValues.LIVE_CURSOR, x = event.position.x, y = event.position.y)
    }
}
