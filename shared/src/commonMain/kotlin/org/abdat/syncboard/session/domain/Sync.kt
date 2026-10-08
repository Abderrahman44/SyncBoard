package org.abdat.syncboard.session.domain

import kotlin.jvm.JvmInline
import org.abdat.syncboard.board.domain.BoardChange
import org.abdat.syncboard.board.domain.CanvasItem
import org.abdat.syncboard.board.domain.FreehandStroke
import org.abdat.syncboard.board.domain.FunctionGraph
import org.abdat.syncboard.board.domain.ImageItem
import org.abdat.syncboard.board.domain.LatexFormula
import org.abdat.syncboard.board.domain.ShapeItem
import org.abdat.syncboard.board.domain.SoundItem
import org.abdat.syncboard.board.domain.TextItem

/** The SyncBoard protocol version this build speaks (SRS §4.4). */
const val PROTOCOL_VERSION: Int = 2

/** The host's change number: 1 for the first accepted change, then +1. Zero means "nothing yet". */
@JvmInline
value class Seq(val value: Long) : Comparable<Seq> {
    init {
        require(value >= 0) { "Seq must not be negative" }
    }

    operator fun inc(): Seq = Seq(value + 1)

    override fun compareTo(other: Seq): Int = value.compareTo(other.value)

    companion object {
        val ZERO = Seq(0)
    }
}

/** Why the host refused a join. Peers only ever see these codes (domain_design §9.4). */
enum class RejectReason { BAD_PIN, VERSION_MISMATCH, SESSION_FULL, REMOVED, SESSION_ENDED }

/** Why the host refused one message or change. */
enum class ErrorCode { LOCKED, INVALID, TOO_LARGE, RATE_LIMITED, NOT_APPLICABLE }

/** The host's verdict on one received change (domain_design §6.4). */
sealed interface ChangeVerdict {
    data object Accept : ChangeVerdict

    /** Already applied: re-acknowledge. [seq] is null when the change has left the bounded log. */
    data class Duplicate(val seq: Seq?) : ChangeVerdict

    /** Reply with the host's current copy of the item. */
    data class Refuse(val code: ErrorCode) : ChangeVerdict
}

/** Why a student's board is read-only although its permission allows drawing. */
enum class ReadOnlyReason {
    /** Too many changes wait for the host; editing resumes once they are acknowledged. */
    OutboxFull,

    /** The host is gone: the session ended, this student was rejected, or reconnecting gave up. */
    HostGone,
}

/**
 * A rough size of a change in bytes, used for the change log and outbox budgets (design D10).
 * Close to the JSON size: a fixed envelope, ~16 bytes per point, 2 per text character.
 */
object ChangeSize {
    private const val ENVELOPE = 96
    private const val ITEM = 96
    private const val PER_POINT = 16
    private const val PER_CHAR = 2
    private const val ASSET_REF = 96

    fun estimate(change: BoardChange): Int = ENVELOPE + when (change) {
        is BoardChange.Add -> estimate(change.item)
        is BoardChange.Update -> estimate(change.item)
        is BoardChange.Remove, is BoardChange.Reorder, is BoardChange.Clear -> 0
    }

    fun estimate(item: CanvasItem): Int = ITEM + when (item) {
        is FreehandStroke -> item.points.size * PER_POINT
        is ShapeItem -> 4 * PER_POINT
        is TextItem -> item.text.length * PER_CHAR
        is LatexFormula -> item.source.length * PER_CHAR
        is FunctionGraph -> item.curves.sumOf { it.source.length * PER_CHAR + 24 }
        // An asset id and a box: the bytes travel separately (asset-transfer spec).
        is ImageItem -> ASSET_REF
        is SoundItem -> ASSET_REF + item.title.length * PER_CHAR
    }
}
