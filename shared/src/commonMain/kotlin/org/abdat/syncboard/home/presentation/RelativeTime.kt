package org.abdat.syncboard.home.presentation

/**
 * "10 min ago", coarse on purpose; exact times add noise (home-hub spec, Continue strip).
 * A time in the future (clock skew) reads as "Just now".
 */
fun relativeTime(epochMillis: Long, nowMillis: Long): String {
    val minutes = (nowMillis - epochMillis).coerceAtLeast(0) / 60_000
    val hours = minutes / 60
    val days = hours / 24
    val weeks = days / 7
    return when {
        minutes < 1 -> "Just now"
        minutes < 60 -> "$minutes min ago"
        hours < 24 -> "$hours h ago"
        days == 1L -> "Yesterday"
        days < 7 -> "$days days ago"
        else -> "$weeks ${if (weeks == 1L) "week" else "weeks"} ago"
    }
}

/** "Edited 10 min ago", for board cards. */
fun editedLabel(epochMillis: Long, nowMillis: Long): String =
    "Edited " + relativeTime(epochMillis, nowMillis).replaceFirstChar { it.lowercase() }
