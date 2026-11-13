package org.abdat.syncboard.kernel

/**
 * The light palette the user picked (theme-palettes spec). Shown whenever the resolved theme is light.
 * Stored by name; anything unknown reads as [Paper].
 */
enum class LightPalette {
    Paper,
    Ocean,
    ;

    companion object {
        fun parse(raw: String?): LightPalette = entries.firstOrNull { it.name == raw } ?: Paper
    }
}

/**
 * The dark palette the user picked (theme-palettes spec). Shown whenever the resolved theme is dark.
 * Stored by name; anything unknown reads as [Midnight].
 */
enum class DarkPalette {
    Midnight,
    Chalkboard,
    ;

    companion object {
        fun parse(raw: String?): DarkPalette = entries.firstOrNull { it.name == raw } ?: Midnight
    }
}

/** Everything the theme picker shows and changes: the mode plus the light and dark palette choices. */
data class ThemeChoice(
    val mode: ThemeMode = ThemeMode.System,
    val light: LightPalette = LightPalette.Paper,
    val dark: DarkPalette = DarkPalette.Midnight,
)
