package org.abdat.syncboard.session.domain

/** A one-shot session event the board shows once (live-canvas spec). Carries codes only. */
sealed interface SessionNotice {
    /** The host refused one of our edits; the board already fell back to the host's version. */
    data class EditRefused(val code: ErrorCode) : SessionNotice

    /** The host ended the session. */
    data object Ended : SessionNotice

    /** The host removed us from the session. */
    data object Removed : SessionNotice
}
