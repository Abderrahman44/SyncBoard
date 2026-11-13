package org.abdat.syncboard.home.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import org.abdat.syncboard.kernel.DarkPalette
import org.abdat.syncboard.kernel.LightPalette
import org.abdat.syncboard.kernel.ThemeChoice
import org.abdat.syncboard.kernel.ThemeMode

class ThemePickerTest {

    private val choice = ThemeChoice(ThemeMode.System, LightPalette.Ocean, DarkPalette.Chalkboard)

    @Test
    fun `the theme block names the resolved theme and its palette`() {
        assertEquals("light, Ocean", activeThemeLabel(choice, systemDark = false))
        assertEquals("dark, Chalkboard", activeThemeLabel(choice, systemDark = true))
        assertEquals("dark, Chalkboard", activeThemeLabel(choice.copy(mode = ThemeMode.Dark), systemDark = false))
        assertEquals("light, Ocean", activeThemeLabel(choice.copy(mode = ThemeMode.Light), systemDark = true))
    }
}
