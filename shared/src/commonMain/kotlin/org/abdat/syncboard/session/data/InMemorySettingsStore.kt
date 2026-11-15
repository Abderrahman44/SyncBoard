package org.abdat.syncboard.session.data

import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.abdat.syncboard.kernel.DarkPalette
import org.abdat.syncboard.kernel.LightPalette
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.kernel.ThemeMode
import org.abdat.syncboard.session.application.SettingsStore
import org.abdat.syncboard.session.domain.DisplayName

/** Settings for tests and previews; forgotten when the process ends. */
class InMemorySettingsStore(
    initialName: DisplayName? = null,
    nearbyEnabled: Boolean = false,
    themeMode: ThemeMode = ThemeMode.System,
    lightPalette: LightPalette = LightPalette.Paper,
    darkPalette: DarkPalette = DarkPalette.Midnight,
) : SettingsStore {

    @OptIn(ExperimentalUuidApi::class)
    private val peerId = PeerId(Uuid.random().toString())

    private val name = MutableStateFlow(initialName)

    override suspend fun peerId(): PeerId = peerId

    override val displayName: StateFlow<DisplayName?> = name

    override suspend fun setDisplayName(name: DisplayName) {
        this.name.value = name
    }

    override suspend fun clearDisplayName() {
        name.value = null
    }

    private val nearby = MutableStateFlow(nearbyEnabled)

    override val nearbyEnabled: StateFlow<Boolean> = nearby

    override suspend fun setNearbyEnabled(enabled: Boolean) {
        nearby.value = enabled
    }

    private val theme = MutableStateFlow(themeMode)

    override val themeMode: StateFlow<ThemeMode> = theme

    override suspend fun setThemeMode(mode: ThemeMode) {
        theme.value = mode
    }

    private val light = MutableStateFlow(lightPalette)

    override val lightPalette: StateFlow<LightPalette> = light

    override suspend fun setLightPalette(palette: LightPalette) {
        light.value = palette
    }

    private val dark = MutableStateFlow(darkPalette)

    override val darkPalette: StateFlow<DarkPalette> = dark

    override suspend fun setDarkPalette(palette: DarkPalette) {
        dark.value = palette
    }
}
