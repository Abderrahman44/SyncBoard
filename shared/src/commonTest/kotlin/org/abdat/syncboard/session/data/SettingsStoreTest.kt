package org.abdat.syncboard.session.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.test.runTest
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
    fun `the device uses the saved name and falls back to the platform name`() = runTest {
        val settings = InMemorySettingsStore()
        val devices = FakeDeviceRepository("Lab PC", settings)
        assertEquals("Lab PC", devices.localDevice().name.value)
        settings.setDisplayName(DisplayName.parse("Ms. Haddad").getOrThrow())
        assertEquals("Ms. Haddad", devices.localDevice().name.value)
    }
}
