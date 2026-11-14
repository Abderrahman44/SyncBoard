package org.abdat.syncboard.session.application

import kotlinx.coroutines.flow.StateFlow
import org.abdat.syncboard.kernel.DarkPalette
import org.abdat.syncboard.kernel.LightPalette
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.kernel.ThemeMode
import org.abdat.syncboard.session.domain.DisplayName

/** Small per-install settings kept on the device. */
interface SettingsStore {
    /** A random UUID made on first use, then the same on every read and launch. */
    suspend fun peerId(): PeerId

    /** The name the user chose; null until one is saved, or if the saved one no longer passes the rules. */
    val displayName: StateFlow<DisplayName?>

    suspend fun setDisplayName(name: DisplayName)

    /** Forgets the saved name, so the device goes back to its platform name. */
    suspend fun clearDisplayName()

    /**
     * True once the user turned Nearby on (design D9). Until then Nearby does not browse, so no
     * local-network prompt appears at launch.
     */
    val nearbyEnabled: StateFlow<Boolean>

    suspend fun setNearbyEnabled(enabled: Boolean)

    /** System, Light or Dark (theme-mode spec); System until the user picks another. */
    val themeMode: StateFlow<ThemeMode>

    suspend fun setThemeMode(mode: ThemeMode)

    /** The palette shown when the theme is light (theme-palettes spec); Paper until the user picks another. */
    val lightPalette: StateFlow<LightPalette>

    suspend fun setLightPalette(palette: LightPalette)

    /** The palette shown when the theme is dark (theme-palettes spec); Midnight until the user picks another. */
    val darkPalette: StateFlow<DarkPalette>

    suspend fun setDarkPalette(palette: DarkPalette)
}
