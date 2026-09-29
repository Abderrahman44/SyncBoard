package org.abdat.syncboard.session.domain

import org.abdat.syncboard.discovery.domain.HostAddress
import org.abdat.syncboard.kernel.SessionId
import org.abdat.syncboard.kernel.SyncBoardError

sealed class SessionError : SyncBoardError() {
    class InvalidAddress(val input: String) : SessionError()
    class InvalidSessionName(val reason: Reason) : SessionError() {
        enum class Reason { Blank, TooLong }
    }
    class HostUnreachable(val address: HostAddress) : SessionError()
    class SessionNotFound(val id: SessionId) : SessionError()
    class NotHost : SessionError()
}
