package org.abdat.syncboard.kernel

/**
 * Which palette the app uses (theme-mode spec). [System] follows the OS and is the default.
 * Stored by name; anything unknown reads as [System].
 */
enum class ThemeMode {
    System,
    Light,
    Dark,
    ;

    /** The next mode for the Home theme block: System → Light → Dark → System. */
    fun next(): ThemeMode = entries[(ordinal + 1) % entries.size]

    companion object {
        fun parse(raw: String?): ThemeMode = entries.firstOrNull { it.name == raw } ?: System
    }
}
