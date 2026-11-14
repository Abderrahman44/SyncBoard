package org.abdat.syncboard.session.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.test.runTest
import org.abdat.syncboard.discovery.application.NearbyPreferenceUseCases
import org.abdat.syncboard.kernel.DarkPalette
import org.abdat.syncboard.kernel.LightPalette
import org.abdat.syncboard.kernel.ThemeMode
import org.abdat.syncboard.session.domain.DisplayName
import org.abdat.syncboard.storage.createDatabase
import org.abdat.syncboard.storage.inMemoryDriver

class SettingsStoreTest {

    private val db = createDatabase(inMemoryDriver())
    private val uuid = Regex("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$")

    @Test
    fun `the peer id is a uuid that survives a new store`() = runTest {
        val first = SqlDelightSettingsStore(db, backgroundScope).peerId()
        assertTrue(uuid.matches(first.value))
        assertEquals(first, SqlDelightSettingsStore(db, backgroundScope).peerId())
    }

    @Test
    fun `concurrent first reads agree`() = runTest {
        val a = SqlDelightSettingsStore(db, backgroundScope)
        val b = SqlDelightSettingsStore(db, backgroundScope)
        val ids = listOf(async { a.peerId() }, async { b.peerId() }).map { it.await() }
        assertEquals(1, ids.toSet().size)
    }

    @Test
    fun `a saved display name survives a new store`() = runTest {
        val name = DisplayName.parse("Ms. Haddad").getOrThrow()
        SqlDelightSettingsStore(db, backgroundScope).setDisplayName(name)
        assertEquals(name, SqlDelightSettingsStore(db, backgroundScope).displayName.filterNotNull().first())
    }

    @Test
    fun `a cleared display name reads as unset in a new store`() = runTest {
        val store = SqlDelightSettingsStore(db, backgroundScope)
        store.setDisplayName(DisplayName.parse("Ms. Haddad").getOrThrow())
        store.clearDisplayName()
        assertNull(store.displayName.first { it == null })
        assertNull(SqlDelightSettingsStore(db, backgroundScope).displayName.first())
        assertNull(db.settingQueries.get("session.displayName").executeAsOneOrNull())
    }

    @Test
    fun `a saved display name is observed without a new store`() = runTest {
        val store = SqlDelightSettingsStore(db, backgroundScope)
        store.setDisplayName(DisplayName.parse("Room 12").getOrThrow())
        assertEquals("Room 12", store.displayName.filterNotNull().first().value)
    }

    @Test
    fun `nearby turned off stays off in a new store`() = runTest {
        val store = SqlDelightSettingsStore(db, backgroundScope)
        val nearby = NearbyPreferenceUseCases(store)
        nearby.enable()
        store.nearbyEnabled.first { it }
        nearby.disable()
        store.nearbyEnabled.first { !it }
        val again = SqlDelightSettingsStore(db, backgroundScope)
        assertEquals(false, NearbyPreferenceUseCases(again).enabled.first())
        assertEquals("0", db.settingQueries.get("discovery.nearbyEnabled").executeAsOne())
    }

    @Test
    fun `nearby is off until turned on and stays on in a new store`() = runTest {
        val first = SqlDelightSettingsStore(db, backgroundScope)
        assertEquals(false, first.nearbyEnabled.value)
        first.setNearbyEnabled(true)
        assertEquals(true, SqlDelightSettingsStore(db, backgroundScope).nearbyEnabled.first { it })
    }

    @Test
    fun `an invalid stored name reads as unset`() = runTest {
        db.settingQueries.put("session.displayName", "line\nbreak")
        val store = SqlDelightSettingsStore(db, backgroundScope)
        assertNull(store.displayName.first())
    }

    @Test
    fun `the theme mode is system until a mode is saved and survives a new store`() = runTest {
        val first = SqlDelightSettingsStore(db, backgroundScope)
        assertEquals(ThemeMode.System, first.themeMode.value)
        first.setThemeMode(ThemeMode.Dark)
        assertEquals(ThemeMode.Dark, SqlDelightSettingsStore(db, backgroundScope).themeMode.first { it == ThemeMode.Dark })
    }

    @Test
    fun `an unknown stored theme mode reads as system`() = runTest {
        db.settingQueries.put("app.themeMode", "Sepia")
        assertEquals(ThemeMode.System, ThemeMode.parse("Sepia"))
        assertEquals(ThemeMode.System, ThemeMode.parse(null))
        assertEquals(ThemeMode.System, SqlDelightSettingsStore(db, backgroundScope).themeMode.first())
    }

    @Test
    fun `the palettes are paper and midnight until saved and survive a new store`() = runTest {
        val first = SqlDelightSettingsStore(db, backgroundScope)
        assertEquals(LightPalette.Paper, first.lightPalette.value)
        assertEquals(DarkPalette.Midnight, first.darkPalette.value)
        first.setLightPalette(LightPalette.Ocean)
        first.setDarkPalette(DarkPalette.Chalkboard)
        val second = SqlDelightSettingsStore(db, backgroundScope)
        assertEquals(LightPalette.Ocean, second.lightPalette.first { it == LightPalette.Ocean })
        assertEquals(DarkPalette.Chalkboard, second.darkPalette.first { it == DarkPalette.Chalkboard })
    }

    @Test
    fun `unknown stored palettes read as the defaults`() = runTest {
        db.settingQueries.put("app.lightPalette", "Graphite")
        db.settingQueries.put("app.darkPalette", "Graphite")
        val store = SqlDelightSettingsStore(db, backgroundScope)
        assertEquals(LightPalette.Paper, store.lightPalette.first())
        assertEquals(DarkPalette.Midnight, store.darkPalette.first())
    }

    @Test
    fun `the device uses the saved name and falls back to the platform name`() = runTest {
        val settings = InMemorySettingsStore()
        val devices = FakeDeviceRepository("Lab PC", settings)
        assertEquals("Lab PC", devices.localDevice().name.value)
        settings.setDisplayName(DisplayName.parse("Ms. Haddad").getOrThrow())
        assertEquals("Ms. Haddad", devices.localDevice().name.value)
    }
}
