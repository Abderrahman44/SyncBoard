package org.abdat.syncboard.session.domain

import kotlin.jvm.JvmInline
import org.abdat.syncboard.kernel.SyncBoardError

/** Why a typed PIN is not a [SessionPin]. */
class InvalidPin(val reason: Reason) : SyncBoardError() {
    enum class Reason { TooShort, TooLong, NotDigits }
}

/**
 * An optional session PIN (SRS REQ-3.1.3): 4 to 6 ASCII digits, leading zeros kept. It lives in
 * memory for one session only, so [toString] never shows it (session-pin spec).
 */
@JvmInline
value class SessionPin private constructor(val value: String) {

    override fun toString(): String = "SessionPin(***)"

    companion object {
        const val MIN_LENGTH = 4
        const val MAX_LENGTH = 6

        /** Fails with [InvalidPin]. Only `0`–`9` count as digits, never other scripts' digits. */
        fun parse(raw: String): Result<SessionPin> {
            val reason = when {
                raw.any { it !in '0'..'9' } -> InvalidPin.Reason.NotDigits
                raw.length < MIN_LENGTH -> InvalidPin.Reason.TooShort
                raw.length > MAX_LENGTH -> InvalidPin.Reason.TooLong
                else -> return Result.success(SessionPin(raw))
            }
            return Result.failure(InvalidPin(reason))
        }
    }
}
