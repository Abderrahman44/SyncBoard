package org.abdat.syncboard.home.presentation

import org.abdat.syncboard.board.domain.BoardSummary

/** What Quick find lists for a query: boards first, then sessions (home-hub spec, design D10). */
data class QuickFindResults(val boards: List<BoardSummary>, val sessions: List<NearbySessionUi>) {
    val isEmpty: Boolean get() = boards.isEmpty() && sessions.isEmpty()
}

/**
 * Case-insensitive match on board titles and on session or host names, over what Home already has.
 * A blank query lists the newest boards and every session.
 */
fun quickFind(state: HomeUiState, query: String): QuickFindResults {
    val q = query.trim()
    val boards = state.boards.sortedByDescending { it.editedAtEpochMillis }
    if (q.isEmpty()) return QuickFindResults(boards.take(BLANK_QUERY_BOARDS), state.sessions)
    return QuickFindResults(
        boards = boards.filter { it.title.value.contains(q, ignoreCase = true) },
        sessions = state.sessions.filter {
            it.session.name.value.contains(q, ignoreCase = true) || it.session.hostName.value.contains(q, ignoreCase = true)
        },
    )
}

private const val BLANK_QUERY_BOARDS = 6
