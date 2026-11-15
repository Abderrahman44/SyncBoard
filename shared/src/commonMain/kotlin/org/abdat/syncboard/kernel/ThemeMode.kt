package org.abdat.syncboard.kernel

/**
 * Whether the app shows its light or dark palette (theme-mode spec). [System] follows the OS and is the default.
 * Stored by name; anything unknown reads as [System].
 */
enum class ThemeMode {
    System,
    Light,
    Dark,
    ;

    companion object {
        fun parse(raw: String?): ThemeMode = entries.firstOrNull { it.name == raw } ?: System
    }
}
