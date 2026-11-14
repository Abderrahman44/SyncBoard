package org.abdat.syncboard.settings.presentation

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.abdat.syncboard.discovery.application.NearbyPreferenceUseCases
import org.abdat.syncboard.kernel.DarkPalette
import org.abdat.syncboard.kernel.InvalidText
import org.abdat.syncboard.kernel.LightPalette
import org.abdat.syncboard.kernel.ThemeChoice
import org.abdat.syncboard.kernel.ThemeMode
import org.abdat.syncboard.session.application.SettingsStore
import org.abdat.syncboard.session.data.InMemorySettingsStore
import org.abdat.syncboard.session.domain.DisplayName

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {

    @BeforeTest
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    /** Counts name writes, so a commit that changes nothing can be checked. */
    private class CountingStore(private val inner: InMemorySettingsStore) : SettingsStore by inner {
        var nameWrites = 0

        override suspend fun setDisplayName(name: DisplayName) {
            nameWrites++
            inner.setDisplayName(name)
        }

        override suspend fun clearDisplayName() {
            nameWrites++
            inner.clearDisplayName()
        }
    }

    private fun name(raw: String) = DisplayName.parse(raw).getOrThrow()

    private fun TestScope.viewModel(
        store: SettingsStore,
        aiOn: MutableStateFlow<Boolean>? = null,
    ): SettingsViewModel {
        val viewModel = SettingsViewModel(
            settings = store,
            nearby = NearbyPreferenceUseCases(store),
            deviceName = "Pixel 7",
            writeScope = backgroundScope,
            aiOn = aiOn,
            version = "1.0.0",
        )
        backgroundScope.launch { viewModel.state.collect {} }
        runCurrent()
        return viewModel
    }

    @Test
    fun `the field starts with the saved name`() = runTest {
        val viewModel = viewModel(InMemorySettingsStore(initialName = name("Ms. Haddad")))
        val state = viewModel.state.value
        assertEquals("Ms. Haddad", state.nameText)
        assertEquals("Pixel 7", state.deviceName)
        assertEquals("1.0.0", state.version)
        assertNull(state.aiOn)
    }

    @Test
    fun `with no saved name the field is empty and the placeholder is the device name`() = runTest {
        val state = viewModel(InMemorySettingsStore()).state.value
        assertEquals("", state.nameText)
        assertEquals("Pixel 7", state.deviceName)
        assertNull(state.nameError)
    }

    @Test
    fun `a name that is too long shows the error and is not saved`() = runTest {
        val store = InMemorySettingsStore(initialName = name("Ms. Haddad"))
        val viewModel = viewModel(store)
        viewModel.onAction(SettingsAction.NameChanged("x".repeat(40)))
        runCurrent()
        assertEquals(InvalidText.Reason.TooLong, viewModel.state.value.nameError)
        viewModel.onAction(SettingsAction.CommitName)
        runCurrent()
        assertEquals("Ms. Haddad", store.displayName.value?.value)
    }

    @Test
    fun `a valid name is saved on commit`() = runTest {
        val store = InMemorySettingsStore()
        val viewModel = viewModel(store)
        viewModel.onAction(SettingsAction.NameChanged("  Room 12 "))
        viewModel.onAction(SettingsAction.CommitName)
        runCurrent()
        assertEquals("Room 12", store.displayName.value?.value)
    }

    @Test
    fun `a blank name clears the saved one`() = runTest {
        val store = InMemorySettingsStore(initialName = name("Ms. Haddad"))
        val viewModel = viewModel(store)
        viewModel.onAction(SettingsAction.NameChanged("   "))
        runCurrent()
        assertNull(viewModel.state.value.nameError)
        viewModel.onAction(SettingsAction.CommitName)
        runCurrent()
        assertNull(store.displayName.value)
    }

    @Test
    fun `an unchanged commit writes nothing`() = runTest {
        val store = CountingStore(InMemorySettingsStore(initialName = name("Ms. Haddad")))
        val viewModel = viewModel(store)
        viewModel.onAction(SettingsAction.CommitName)
        viewModel.onAction(SettingsAction.NameChanged("Ms. Haddad"))
        viewModel.onAction(SettingsAction.CommitName)
        runCurrent()
        assertEquals(0, store.nameWrites)
    }

    @Test
    fun `theme and nearby changes reach the store`() = runTest {
        val store = InMemorySettingsStore()
        val viewModel = viewModel(store)
        viewModel.onAction(SettingsAction.ThemeChanged(ThemeChoice(ThemeMode.Dark, LightPalette.Ocean, DarkPalette.Chalkboard)))
        viewModel.onAction(SettingsAction.NearbyChanged(true))
        runCurrent()
        assertEquals(ThemeMode.Dark, store.themeMode.value)
        assertEquals(LightPalette.Ocean, store.lightPalette.value)
        assertEquals(DarkPalette.Chalkboard, store.darkPalette.value)
        assertEquals(true, viewModel.state.value.nearbyEnabled)
        viewModel.onAction(SettingsAction.NearbyChanged(false))
        runCurrent()
        assertEquals(false, store.nearbyEnabled.value)
    }

    @Test
    fun `the ai row follows connect ai where it exists`() = runTest {
        val ai = MutableStateFlow(false)
        val viewModel = viewModel(InMemorySettingsStore(), aiOn = ai)
        assertEquals(false, viewModel.state.value.aiOn)
        ai.value = true
        runCurrent()
        assertEquals(true, viewModel.state.value.aiOn)
    }
}
