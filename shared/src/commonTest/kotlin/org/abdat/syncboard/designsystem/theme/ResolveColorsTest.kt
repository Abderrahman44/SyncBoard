package org.abdat.syncboard.designsystem.theme

import kotlin.test.Test
import kotlin.test.assertSame
import org.abdat.syncboard.kernel.DarkPalette
import org.abdat.syncboard.kernel.LightPalette
import org.abdat.syncboard.kernel.ThemeMode

class ResolveColorsTest {

    private fun resolve(mode: ThemeMode, systemDark: Boolean) =
        resolveColors(mode, systemDark, LightPalette.Ocean, DarkPalette.Chalkboard)

    @Test
    fun `system mode follows the OS with the chosen palettes`() {
        assertSame(OceanColors, resolve(ThemeMode.System, systemDark = false))
        assertSame(ChalkboardColors, resolve(ThemeMode.System, systemDark = true))
    }

    @Test
    fun `light mode ignores the OS`() {
        assertSame(OceanColors, resolve(ThemeMode.Light, systemDark = false))
        assertSame(OceanColors, resolve(ThemeMode.Light, systemDark = true))
    }

    @Test
    fun `dark mode ignores the OS`() {
        assertSame(ChalkboardColors, resolve(ThemeMode.Dark, systemDark = false))
        assertSame(ChalkboardColors, resolve(ThemeMode.Dark, systemDark = true))
    }

    @Test
    fun `defaults are Paper and Midnight`() {
        assertSame(PaperColors, resolveColors(ThemeMode.Light, false, LightPalette.parse(null), DarkPalette.parse(null)))
        assertSame(MidnightColors, resolveColors(ThemeMode.Dark, false, LightPalette.parse("Graphite"), DarkPalette.parse("Graphite")))
    }
}
