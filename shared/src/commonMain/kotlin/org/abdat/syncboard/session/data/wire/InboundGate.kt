package org.abdat.syncboard.session.data.wire

import org.abdat.syncboard.session.application.RawFrame
import org.abdat.syncboard.session.domain.ErrorCode
import org.abdat.syncboard.session.domain.SessionLimits

/** Which end of a link is reading: the host reads students' frames, a student reads the host's. */
enum class LinkSide { Host, Student }

sealed interface GateResult {
    class Pass(val inbound: Inbound) : GateResult

    /** An unknown message type: ignored without a reply. */
    data object Drop : GateResult

    /** Refused: the host answers `error(code)`, a student closes the link (design D8). */
    class Reply(val code: ErrorCode) : GateResult
}

/**
 * The inbound checks of domain_design §9.3, in a fixed order (design D4): text frame, size
 * before decoding, depth and syntax, type, then meaning through [WireMapper]. Origin and flood
 * stay in `HostSession`, which knows admission and counts the same on every transport.
 * It never throws.
 */
class InboundGate(
    private val limits: SessionLimits = SessionLimits(),
    private val codec: ProtocolCodec = ProtocolCodec(limits.maxJsonDepth),
    private val mapper: WireMapper = WireMapper(limits = limits),
) {

    /** Screens one frame read by [side]. */
    fun screen(frame: RawFrame, side: LinkSide): GateResult {
        val text = when (frame) {
            is RawFrame.Binary -> return GateResult.Reply(ErrorCode.INVALID)
            is RawFrame.Text -> frame.text
        }
        if (frame.byteSize > limits.maxMessageBytes) return GateResult.Reply(ErrorCode.TOO_LARGE)
        val msg = when (val decoded = codec.decode(text)) {
            is Decoded.Malformed -> return GateResult.Reply(ErrorCode.INVALID)
            is Decoded.UnknownType -> return GateResult.Drop
            is Decoded.Message -> decoded.msg
        }
        val inbound = when (side) {
            LinkSide.Host -> mapper.fromStudent(msg).map { if (it == null) Inbound.Ignored else Inbound.Message(it) }
            LinkSide.Student -> mapper.fromHost(msg)
        }
        return inbound.fold(
            onSuccess = { if (it is Inbound.Ignored) GateResult.Drop else GateResult.Pass(it) },
            onFailure = { GateResult.Reply((it as? WireError)?.code ?: ErrorCode.INVALID) },
        )
    }
}
