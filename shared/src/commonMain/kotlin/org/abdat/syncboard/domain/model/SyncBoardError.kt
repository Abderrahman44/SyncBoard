package org.abdat.syncboard.domain.model

/**
 * Domain failures. They carry data only; wording is decided by the presentation layer.
 */
sealed class SyncBoardError : Exception() {
    class InvalidAddress(val input: String) : SyncBoardError()
    class InvalidSessionName(val reason: Reason) : SyncBoardError() {
        enum class Reason { Blank, TooLong }
    }
    class HostUnreachable(val address: HostAddress) : SyncBoardError()
    class SessionNotFound(val id: SessionId) : SyncBoardError()
    class ReadOnly : SyncBoardError()
    class NotHost : SyncBoardError()
    class InvalidFormula(val issue: LatexIssue) : SyncBoardError()
    class NothingToInsert : SyncBoardError()
}

/** Why a LaTeX source cannot be rendered yet; shown inline under the preview. */
sealed interface LatexIssue {
    data object Empty : LatexIssue
    data class MissingClosingBrace(val count: Int) : LatexIssue
    data class UnexpectedClosingBrace(val position: Int) : LatexIssue
    data class IncompleteCommand(val position: Int) : LatexIssue
    data class MissingScript(val symbol: Char, val position: Int) : LatexIssue
}
