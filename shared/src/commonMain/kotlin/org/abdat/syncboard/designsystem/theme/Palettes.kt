package org.abdat.syncboard.designsystem.theme

import org.abdat.syncboard.kernel.DarkPalette
import org.abdat.syncboard.kernel.LightPalette
import org.abdat.syncboard.kernel.ThemeMode

/** The colors of a light palette choice (theme-palettes spec). */
val LightPalette.colors: SyncBoardColors
    get() = when (this) {
        LightPalette.Paper -> PaperColors
        LightPalette.Ocean -> OceanColors
    }

/** The colors of a dark palette choice (theme-palettes spec). */
val DarkPalette.colors: SyncBoardColors
    get() = when (this) {
        DarkPalette.Midnight -> MidnightColors
        DarkPalette.Chalkboard -> ChalkboardColors
    }

/** Every palette in the catalog, by name. ContrastTest checks each one. */
val AllPalettes: List<Pair<String, SyncBoardColors>> =
    LightPalette.entries.map { it.name to it.colors } + DarkPalette.entries.map { it.name to it.colors }

/**
 * The active palette: the [light] choice when the resolved theme is light, the [dark] choice when it is dark.
 * [ThemeMode.System] follows [systemDark].
 */
fun resolveColors(mode: ThemeMode, systemDark: Boolean, light: LightPalette, dark: DarkPalette): SyncBoardColors {
    val isDark = when (mode) {
        ThemeMode.System -> systemDark
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
    return if (isDark) dark.colors else light.colors
}
