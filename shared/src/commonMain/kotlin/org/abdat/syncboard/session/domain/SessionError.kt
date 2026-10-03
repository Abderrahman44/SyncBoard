package org.abdat.syncboard.session.domain

import org.abdat.syncboard.kernel.HostAddress
import org.abdat.syncboard.kernel.SessionId
import org.abdat.syncboard.kernel.SyncBoardError

sealed class SessionError : SyncBoardError() {
    class InvalidAddress(val input: String) : SessionError()
    class HostUnreachable(val address: HostAddress) : SessionError()
    class SessionNotFound(val id: SessionId) : SessionError()
    class NotHost : SessionError()
}
