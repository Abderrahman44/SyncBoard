package org.abdat.syncboard.settings.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.abdat.syncboard.discovery.application.NearbyPreferenceUseCases
import org.abdat.syncboard.kernel.InvalidText
import org.abdat.syncboard.kernel.ThemeChoice
import org.abdat.syncboard.session.application.SettingsStore
import org.abdat.syncboard.session.domain.DisplayName

data class SettingsUiState(
    /** What the Display name field shows: the draft while editing, else the saved name, else empty. */
    val nameText: String = "",
    /** Why [nameText] cannot be saved; null while it is valid or blank (blank means "use the device name"). */
    val nameError: InvalidText.Reason? = null,
    /** The name used when none is saved; the field's placeholder. */
    val deviceName: String = "",
    val theme: ThemeChoice = ThemeChoice(),
    val nearbyEnabled: Boolean = false,
    /** Connect AI's state where it exists (desktop); null hides the AI assistant section. */
    val aiOn: Boolean? = null,
    val version: String = "",
)

sealed interface SettingsAction {
    data class NameChanged(val text: String) : SettingsAction
    /** Done/Enter, focus loss or leaving Settings (design D3). */
    data object CommitName : SettingsAction
    data class ThemeChanged(val choice: ThemeChoice) : SettingsAction
    data class NearbyChanged(val enabled: Boolean) : SettingsAction
}

/**
 * The Settings screen (settings-screen spec). Every change is saved at once; the name is saved on
 * commit, and only when valid (design D3). Writes run in [writeScope], which outlives this
 * ViewModel, so the commit made in [onCleared] still lands.
 */
class SettingsViewModel(
    private val settings: SettingsStore,
    private val nearby: NearbyPreferenceUseCases,
    deviceName: String,
    private val writeScope: CoroutineScope,
    aiOn: Flow<Boolean>? = null,
    version: String = "",
) : ViewModel() {

    private val fallbackName = DisplayName.fromDevice(deviceName).value

    /** Null until the user edits the field, so the field follows the saved name until then. */
    private val draft = MutableStateFlow<String?>(null)

    private val theme = combine(settings.themeMode, settings.lightPalette, settings.darkPalette, ::ThemeChoice)

    val state: StateFlow<SettingsUiState> = combine(
        settings.displayName,
        draft,
        theme,
        nearby.enabled,
        aiOn ?: flowOf(null),
    ) { saved, draft, theme, nearbyOn, ai ->
        val text = draft ?: saved?.value.orEmpty()
        SettingsUiState(
            nameText = text,
            nameError = errorOf(text),
            deviceName = fallbackName,
            theme = theme,
            nearbyEnabled = nearbyOn,
            aiOn = ai,
            version = version,
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        SettingsUiState(
            nameText = settings.displayName.value?.value.orEmpty(),
            deviceName = fallbackName,
            nearbyEnabled = nearby.enabled.value,
            version = version,
        ),
    )

    fun onAction(action: SettingsAction) {
        when (action) {
            is SettingsAction.NameChanged -> draft.value = action.text
            SettingsAction.CommitName -> commitName()
            is SettingsAction.ThemeChanged -> saveTheme(action.choice)
            is SettingsAction.NearbyChanged -> writeScope.launch { if (action.enabled) nearby.enable() else nearby.disable() }
        }
    }

    private fun commitName() {
        val text = draft.value ?: return
        val saved = settings.displayName.value
        if (text.isBlank()) {
            if (saved != null) writeScope.launch { settings.clearDisplayName() }
            return
        }
        val name = DisplayName.parse(text).getOrNull() ?: return
        if (name != saved) writeScope.launch { settings.setDisplayName(name) }
    }

    /** Saves only what changed. */
    private fun saveTheme(choice: ThemeChoice) {
        writeScope.launch {
            if (choice.mode != settings.themeMode.value) settings.setThemeMode(choice.mode)
            if (choice.light != settings.lightPalette.value) settings.setLightPalette(choice.light)
            if (choice.dark != settings.darkPalette.value) settings.setDarkPalette(choice.dark)
        }
    }

    override fun onCleared() {
        commitName()
    }

    private companion object {
        fun errorOf(text: String): InvalidText.Reason? =
            if (text.isBlank()) null else (DisplayName.parse(text).exceptionOrNull() as? InvalidText)?.reason
    }
}
