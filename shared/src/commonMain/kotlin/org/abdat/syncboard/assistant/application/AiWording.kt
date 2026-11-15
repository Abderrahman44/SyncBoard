package org.abdat.syncboard.assistant.application

import org.abdat.syncboard.board.domain.BoardError
import org.abdat.syncboard.board.domain.BoardError.TooLarge.Limit
import org.abdat.syncboard.board.domain.BoardLimits
import org.abdat.syncboard.latex.domain.LatexIssue

/** The words an agent reads back. They are the agent's UI, so they say what to do next. */
internal object AiWording {
    const val NO_TARGET = "Open a board first"
    const val READ_ONLY = "You can't draw on this board right now"
    const val NOT_OWNED = "Only items added by the AI can be moved or deleted"

    // The stdio bridge while SyncBoard can't be reached (mcp-stdio-bridge spec "Clear degradation").
    /** A refused connection can't tell a closed app from Connect AI being off or on another port, so it names both. */
    fun bridgeNotOpen(port: Int) = "SyncBoard isn't open. Open it and turn on Connect AI on port $port."
    const val BRIDGE_REJECTED = "SyncBoard rejected the token; set up this client again from Connect AI."
    const val BRIDGE_NO_TOKEN = "SYNCBOARD_MCP_TOKEN is not set; set up this client again from Connect AI."
    const val BRIDGE_STATUS_TOOL = "Says why SyncBoard's board tools are missing and what to do. The tools appear by " +
        "themselves once SyncBoard is reachable; if they don't, list the tools again."

    fun bridgeWaiting(reason: String) = "$reason SyncBoard's board tools will appear once it is reachable; then list the tools again."

    fun rateLimited(seconds: Long) = "Too many board edits; wait $seconds s"

    fun noItem(id: String) = "No item with id $id"

    fun latex(issue: LatexIssue): String = "Invalid LaTeX: " + when (issue) {
        LatexIssue.Empty -> "the formula is empty"
        is LatexIssue.MissingClosingBrace -> if (issue.count == 1) "missing closing brace }" else "missing ${issue.count} closing braces }"
        is LatexIssue.UnexpectedClosingBrace -> "unexpected } at position ${issue.position}"
        is LatexIssue.IncompleteCommand -> "incomplete command after \\ at position ${issue.position}"
        is LatexIssue.MissingScript -> if (issue.symbol == '^') "missing exponent after ^" else "missing subscript after _"
        is LatexIssue.TooLong -> "longer than ${issue.max} characters"
    }

    fun curve(index: Int, message: String, position: Int) =
        "curve $index: $message at position $position. Write only the right-hand side of y = f(x) using x, numbers, pi, e, " +
            "+ - * / ^, parentheses, |x| and sin cos tan sqrt abs ln log exp, for example x^2"

    fun board(error: Throwable, limits: BoardLimits): String = when (error) {
        is BoardError.ReadOnly -> READ_ONLY
        is BoardError.TooLarge -> when (error.limit) {
            Limit.Items -> "The board is full (${limits.maxItems} items)"
            Limit.StrokePoints -> "The stroke has too many points"
            Limit.TextLength -> "Text is too long (text ${limits.maxTextLength}, LaTeX ${limits.maxLatexLength}, curve ${limits.maxExpressionLength} characters)"
            Limit.GraphCurves -> "A graph holds at most ${limits.maxGraphCurves} curves"
            Limit.Coordinates -> "Coordinates must be finite and within ±${limits.maxCoordinate.toLong()}"
            Limit.FontSize -> "Font size must be between ${limits.minFontSize.toInt()} and ${limits.maxFontSize.toInt()}"
            Limit.BoardAssets -> "The board's media budget is full"
        }
        else -> "The board refused the change"
    }

    fun names(what: String, allowed: List<String>) = "Unknown $what; use one of ${allowed.joinToString(", ")}"
}
