package org.abdat.syncboard.session.data.wire

import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.abdat.syncboard.board.data.ItemDto
import org.abdat.syncboard.board.data.utf8Size
import org.abdat.syncboard.board.domain.BoardLimits
import org.abdat.syncboard.board.domain.CanvasItem
import org.abdat.syncboard.session.application.CloseCode
import org.abdat.syncboard.session.application.Connection
import org.abdat.syncboard.session.application.SyncLink
import org.abdat.syncboard.session.domain.ErrorCode
import org.abdat.syncboard.session.domain.SessionLimits
import org.abdat.syncboard.session.domain.SyncMessage
import org.abdat.syncboard.session.domain.SyncMessage.CatchUp

/**
 * A [SyncLink] over a frame-level [Connection] (design D1). Inbound frames go through the
 * [InboundGate] (on [decodeContext], off the session writer), then welcome reassembly, then
 * reach the session as [SyncMessage]s. Outbound messages are encoded by the shared [encoder];
 * a welcome is announced, then streamed as chunks or ops, each frame under 1 MiB (design D6).
 *
 * Failures by side (design D8): the host answers a refused frame with `error(code)` and keeps
 * the link; a student closes the link, so the reconnect resyncs from the host. An unknown type
 * is ignored on both sides.
 */
class FramedSyncLink(
    private val connection: Connection,
    private val side: LinkSide,
    private val codec: ProtocolCodec,
    private val gate: InboundGate,
    private val mapper: WireMapper,
    private val encoder: FrameEncoder,
    private val decodeContext: CoroutineContext = EmptyCoroutineContext,
    private val limits: SessionLimits = SessionLimits(),
    private val boardLimits: BoardLimits = BoardLimits(),
    /** A snapshot chunk closes before its items pass this, leaving room for the envelope. */
    private val chunkBudgetBytes: Int = CHUNK_BUDGET_BYTES,
) : SyncLink {

    private val sendLock = Mutex()

    override val peerAddress: String get() = connection.remoteAddress

    override val incoming: Flow<SyncMessage> = flow {
        val assembler = WelcomeAssembler(limits.logMaxChanges, boardLimits.maxItems)
        emitAll(
            connection.incoming
                .map { gate.screen(it, side) }
                .flowOn(decodeContext)
                .transformWhile { handle(it, assembler) }
                .catch {
                    // A failure below the link (never the collector's own cancellation, which catch
                    // rethrows) closes only this link, and its messages end normally.
                    connection.close(if (side == LinkSide.Host) CloseCode.INTERNAL else CloseCode.NORMAL)
                },
        )
    }

    /** Handles one screened frame; false once a student has closed the link. */
    private suspend fun FlowCollector<SyncMessage>.handle(result: GateResult, assembler: WelcomeAssembler): Boolean =
        when (result) {
            GateResult.Drop -> true
            is GateResult.Reply -> refuse(result.code)
            is GateResult.Pass -> when (val step = assembler.accept(result.inbound)) {
                is Step.Emit -> { emit(step.message); true }
                Step.Wait -> true
                Step.Malformed -> refuse(ErrorCode.INVALID)
            }
        }

    private suspend fun refuse(code: ErrorCode): Boolean {
        if (side == LinkSide.Student) {
            // A student never answers the host with an error (SRS §4.4): it resyncs instead.
            connection.close(CloseCode.NORMAL)
            return false
        }
        sendLock.withLock { connection.send(codec.encode(mapper.toWire(SyncMessage.Error(code, null, null, null)))) }
        return true
    }

    override suspend fun send(message: SyncMessage) = sendLock.withLock {
        if (message is SyncMessage.Welcome) return@withLock sendWelcome(message)
        val text = try {
            encoder.encode(message)
        } catch (e: IllegalArgumentException) {
            // Live previews are unchecked user input (a NaN from a stylus) and lossy anyway.
            if (message is SyncMessage.Live || message is SyncMessage.LiveBatch) return@withLock
            throw e
        }
        connection.send(text)
    }

    override suspend fun close(code: CloseCode) = connection.close(code)

    /** Announce, then stream (design D6). Runs under [sendLock], so no other frame interleaves. */
    private suspend fun sendWelcome(welcome: SyncMessage.Welcome) {
        when (val catchUp = welcome.catchUp) {
            is CatchUp.Changes -> {
                connection.send(codec.encode(mapper.welcomeHead(welcome, catchUp.ops.size)))
                catchUp.ops.forEach { connection.send(encoder.encode(it)) }
            }
            is CatchUp.FullBoard -> {
                val chunks = pack(catchUp.items)
                connection.send(codec.encode(mapper.welcomeHead(welcome, chunks.size)))
                chunks.forEachIndexed { index, items -> connection.send(codec.encode(mapper.chunk(index, items))) }
            }
        }
    }

    /** Greedy packing: each item's JSON is measured once, and a chunk closes before it would pass the budget. */
    private fun pack(items: List<CanvasItem>): List<List<ItemDto>> {
        val chunks = mutableListOf<List<ItemDto>>()
        var current = mutableListOf<ItemDto>()
        var size = 0
        for (item in items) {
            val dto = mapper.item(item)
            val bytes = utf8Size(WireJson.encodeToString(ItemDto.serializer(), dto)) + 1
            if (current.isNotEmpty() && size + bytes > chunkBudgetBytes) {
                chunks += current
                current = mutableListOf()
                size = 0
            }
            current += dto
            size += bytes
        }
        if (current.isNotEmpty()) chunks += current
        return chunks
    }

    private sealed interface Step {
        class Emit(val message: SyncMessage) : Step
        data object Wait : Step
        data object Malformed : Step
    }

    /**
     * Rebuilds one welcome from its header and the [Inbound.WelcomeHead.count] frames after it.
     * A wrong index, another frame before the count is complete, or a count over the limits is
     * malformed. State is per link: a dropped link discards a half-received welcome.
     */
    private class WelcomeAssembler(private val maxChanges: Int, private val maxItems: Int) {
        private var head: Inbound.WelcomeHead? = null
        private val items = mutableListOf<CanvasItem>()
        private val ops = mutableListOf<SyncMessage.Op>()
        private var chunks = 0

        fun accept(inbound: Inbound): Step {
            val pending = head
            if (pending == null) {
                return when (inbound) {
                    is Inbound.Message -> Step.Emit(inbound.message)
                    is Inbound.Chunk -> Step.Malformed
                    is Inbound.WelcomeHead -> {
                        if (inbound.count > (if (inbound.board) maxItems else maxChanges)) return Step.Malformed
                        head = inbound
                        complete()
                    }
                    Inbound.Ignored -> Step.Wait
                }
            }
            if (pending.board) {
                if (inbound !is Inbound.Chunk || inbound.index != chunks) return Step.Malformed
                chunks++
                items += inbound.items
                if (items.size > maxItems) return Step.Malformed
            } else {
                val op = (inbound as? Inbound.Message)?.message as? SyncMessage.Op ?: return Step.Malformed
                ops += op
            }
            return complete()
        }

        private fun complete(): Step {
            val pending = head ?: return Step.Wait
            if ((if (pending.board) chunks else ops.size) < pending.count) return Step.Wait
            val catchUp = if (pending.board) CatchUp.FullBoard(items.toList()) else CatchUp.Changes(ops.toList())
            head = null
            items.clear()
            ops.clear()
            chunks = 0
            return Step.Emit(pending.welcome.copy(catchUp = catchUp))
        }
    }

    companion object {
        const val CHUNK_BUDGET_BYTES: Int = 960 * 1024
    }
}
