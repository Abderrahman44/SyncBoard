package org.abdat.syncboard.assistant.domain

/** The guard rails on what an AI agent may do to a board (board-tools spec), named once. */
data class AiPolicy(
    /** Edit-tool calls accepted in any 60-second window; `get_board` is free. */
    val maxEditsPerMinute: Int = 30,
    /** Item descriptions in one `add_items` call. */
    val maxBatchItems: Int = 50,
    /** AI edits less than this apart form one undo step (board-undo spec). */
    val groupWindowMillis: Long = 3_000,
    /** Items listed by `get_board`; the front-most are kept. */
    val maxSummaryItems: Int = 300,
    /** Characters kept of any string in the summary. */
    val maxSummaryString: Int = 500,
) {
    val rateWindowMillis: Long get() = 60_000
}

/** What one tool call answers: text for the agent, flagged when the call changed nothing because of a problem. */
data class ToolResult(val text: String, val isError: Boolean = false) {
    companion object {
        fun error(text: String) = ToolResult(text, isError = true)
    }
}
