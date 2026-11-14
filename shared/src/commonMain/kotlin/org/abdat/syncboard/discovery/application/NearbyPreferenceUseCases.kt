package org.abdat.syncboard.discovery.application

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.abdat.syncboard.session.application.SettingsStore

/**
 * Whether Nearby may browse (design D9). It stays off until the user asks once, so the system's
 * local-network prompt follows a tap instead of appearing at launch; the choice is remembered.
 */
class NearbyPreferenceUseCases(val enabled: StateFlow<Boolean>, private val save: suspend (Boolean) -> Unit) {

    constructor(settings: SettingsStore) : this(settings.nearbyEnabled, settings::setNearbyEnabled)

    suspend fun enable() = save(true)

    /** Stops browsing from Settings; the OS permission is left as it is. */
    suspend fun disable() = save(false)

    companion object {
        /** For tests and previews: Nearby browses from the start. */
        val AlwaysOn = NearbyPreferenceUseCases(MutableStateFlow(true)) {}
    }
}
