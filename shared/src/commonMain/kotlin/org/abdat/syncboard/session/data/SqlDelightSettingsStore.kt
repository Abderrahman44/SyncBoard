package org.abdat.syncboard.session.data

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToOneOrNull
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.abdat.syncboard.kernel.DarkPalette
import org.abdat.syncboard.kernel.LightPalette
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.kernel.ThemeMode
import org.abdat.syncboard.session.application.SettingsStore
import org.abdat.syncboard.session.domain.DisplayName
import org.abdat.syncboard.storage.SyncBoardDatabase

/** Settings in the `setting` key-value table (design D9). */
class SqlDelightSettingsStore(
    private val db: SyncBoardDatabase,
    scope: CoroutineScope,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : SettingsStore {

    private val lock = Mutex()
    private var cachedPeerId: PeerId? = null

    @OptIn(ExperimentalUuidApi::class)
    override suspend fun peerId(): PeerId = lock.withLock {
        cachedPeerId ?: withContext(io) {
            // Insert-or-ignore then read back, so two first reads (even from two processes) agree.
            db.settingQueries.insertIfAbsent(PEER_ID, Uuid.random().toString())
            PeerId(db.settingQueries.get(PEER_ID).executeAsOne())
        }.also { cachedPeerId = it }
    }

    override val displayName: StateFlow<DisplayName?> = db.settingQueries.get(DISPLAY_NAME).asFlow()
        .mapToOneOrNull(io)
        .map { raw -> raw?.let { DisplayName.parse(it).getOrNull() } }
        .stateIn(scope, SharingStarted.Eagerly, null)

    override suspend fun setDisplayName(name: DisplayName) {
        withContext(io) { db.settingQueries.put(DISPLAY_NAME, name.value) }
    }

    override suspend fun clearDisplayName() {
        withContext(io) { db.settingQueries.delete(DISPLAY_NAME) }
    }

    override val nearbyEnabled: StateFlow<Boolean> = db.settingQueries.get(NEARBY_ENABLED).asFlow()
        .mapToOneOrNull(io)
        .map { raw -> raw == "1" }
        .stateIn(scope, SharingStarted.Eagerly, false)

    override suspend fun setNearbyEnabled(enabled: Boolean) {
        withContext(io) { db.settingQueries.put(NEARBY_ENABLED, if (enabled) "1" else "0") }
    }

    override val themeMode: StateFlow<ThemeMode> = db.settingQueries.get(THEME_MODE).asFlow()
        .mapToOneOrNull(io)
        .map(ThemeMode::parse)
        .stateIn(scope, SharingStarted.Eagerly, ThemeMode.System)

    override suspend fun setThemeMode(mode: ThemeMode) {
        withContext(io) { db.settingQueries.put(THEME_MODE, mode.name) }
    }

    override val lightPalette: StateFlow<LightPalette> = db.settingQueries.get(LIGHT_PALETTE).asFlow()
        .mapToOneOrNull(io)
        .map(LightPalette::parse)
        .stateIn(scope, SharingStarted.Eagerly, LightPalette.Paper)

    override suspend fun setLightPalette(palette: LightPalette) {
        withContext(io) { db.settingQueries.put(LIGHT_PALETTE, palette.name) }
    }

    override val darkPalette: StateFlow<DarkPalette> = db.settingQueries.get(DARK_PALETTE).asFlow()
        .mapToOneOrNull(io)
        .map(DarkPalette::parse)
        .stateIn(scope, SharingStarted.Eagerly, DarkPalette.Midnight)

    override suspend fun setDarkPalette(palette: DarkPalette) {
        withContext(io) { db.settingQueries.put(DARK_PALETTE, palette.name) }
    }

    private companion object {
        const val PEER_ID = "session.peerId"
        const val DISPLAY_NAME = "session.displayName"
        const val NEARBY_ENABLED = "discovery.nearbyEnabled"
        const val THEME_MODE = "app.themeMode"
        const val LIGHT_PALETTE = "app.lightPalette"
        const val DARK_PALETTE = "app.darkPalette"
    }
}
