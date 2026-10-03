package org.abdat.syncboard.latex.domain

import org.abdat.syncboard.kernel.SyncBoardError

/** Why a LaTeX source cannot be rendered yet; shown inline under the preview. */
sealed interface LatexIssue {
    data object Empty : LatexIssue
    data class MissingClosingBrace(val count: Int) : LatexIssue
    data class UnexpectedClosingBrace(val position: Int) : LatexIssue
    data class IncompleteCommand(val position: Int) : LatexIssue
    data class MissingScript(val symbol: Char, val position: Int) : LatexIssue
    data class TooLong(val max: Int) : LatexIssue
}

sealed class FormulaError : SyncBoardError() {
    class Invalid(val issue: LatexIssue) : FormulaError()
}
