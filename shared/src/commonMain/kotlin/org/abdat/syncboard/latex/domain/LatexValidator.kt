package org.abdat.syncboard.latex.domain

import org.abdat.syncboard.board.domain.BoardLimits

/**
 * Structural checks that decide whether a LaTeX source is complete enough to insert.
 * Full typesetting is the renderer's job; this only catches what the user must fix.
 */
object LatexValidator {

    /** Checks the length first, so an oversized source is never scanned. */
    fun validate(source: String, limits: BoardLimits = BoardLimits()): LatexIssue? {
        if (source.length > limits.maxLatexLength) return LatexIssue.TooLong(limits.maxLatexLength)
        if (source.isBlank()) return LatexIssue.Empty
        var depth = 0
        var i = 0
        while (i < source.length) {
            when (source[i]) {
                '\\' -> {
                    val next = source.getOrNull(i + 1) ?: return LatexIssue.IncompleteCommand(i + 1)
                    // Skip the escaped character or the whole command name.
                    i += if (next.isLetter()) {
                        var j = i + 1
                        while (source.getOrNull(j)?.isLetter() == true) j++
                        j - i - 1
                    } else 1
                }
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth < 0) return LatexIssue.UnexpectedClosingBrace(i + 1)
                }
                '^', '_' -> {
                    val rest = source.substring(i + 1).trimStart()
                    if (rest.isEmpty() || rest.first() == '}') return LatexIssue.MissingScript(source[i], i + 1)
                }
            }
            i++
        }
        return if (depth > 0) LatexIssue.MissingClosingBrace(depth) else null
    }
}
