package org.abdat.syncboard.session.domain

import org.abdat.syncboard.kernel.HostAddress
import org.abdat.syncboard.kernel.SessionId
import org.abdat.syncboard.kernel.SyncBoardError

sealed class SessionError : SyncBoardError() {
    class InvalidAddress(val input: String) : SessionError()
    class HostUnreachable(val address: HostAddress) : SessionError()
    class SessionNotFound(val id: SessionId) : SessionError()

    /** Discovery no longer knows the session (it ended, or its host left the network). */
    class SessionGone(val id: SessionId) : SessionError()
    class NotHost : SessionError()

    /** Something answered at [address], but it is not a SyncBoard host (for example a web server on 8080). */
    class NotSyncBoard(val address: HostAddress) : SessionError()

    /** The host needs a PIN and none was given; nothing was sent to it (session-pin spec). */
    class PinRequired : SessionError()

    /** The host refused the join: wrong protocol version, session full, removed, ended or a bad PIN. */
    class Rejected(val reason: RejectReason) : SessionError()
}
