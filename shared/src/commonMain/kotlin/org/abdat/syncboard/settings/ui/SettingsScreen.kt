package org.abdat.syncboard.settings.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import kotlinx.coroutines.launch
import org.abdat.syncboard.designsystem.adaptive.LayoutMode
import org.abdat.syncboard.designsystem.adaptive.LocalLayoutMode
import org.abdat.syncboard.designsystem.adaptive.plainTextClipEntry
import org.abdat.syncboard.designsystem.components.ButtonSize
import org.abdat.syncboard.designsystem.components.ButtonStyle
import org.abdat.syncboard.designsystem.components.SbButton
import org.abdat.syncboard.designsystem.components.SbTextField
import org.abdat.syncboard.designsystem.components.SbToast
import org.abdat.syncboard.designsystem.components.SbTopBar
import org.abdat.syncboard.designsystem.components.SwitchRow
import org.abdat.syncboard.designsystem.icons.SbIcon
import org.abdat.syncboard.designsystem.icons.SbIcons
import org.abdat.syncboard.designsystem.preview.PreviewDims
import org.abdat.syncboard.designsystem.preview.SyncBoardPreview
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme
import org.abdat.syncboard.designsystem.theme.block
import org.abdat.syncboard.home.ui.ThemePickerContent
import org.abdat.syncboard.kernel.InvalidText
import org.abdat.syncboard.kernel.TextLimits
import org.abdat.syncboard.kernel.ThemeChoice
import org.abdat.syncboard.kernel.ThemeMode
import org.abdat.syncboard.settings.domain.AboutLink
import org.abdat.syncboard.settings.domain.AppInfo
import org.abdat.syncboard.settings.presentation.SettingsAction
import org.abdat.syncboard.settings.presentation.SettingsUiState
import org.abdat.syncboard.settings.presentation.SettingsViewModel
import org.jetbrains.compose.resources.painterResource

/**
 * Settings (settings-screen spec): You, Appearance, Nearby, AI assistant (desktop) and About.
 * Every change is saved at once; leaving commits the name first (design D3).
 */
@Composable
fun SettingsScreen(viewModel: SettingsViewModel, onBack: () -> Unit, onOpenConnectAi: (() -> Unit)?) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val leave = {
        viewModel.onAction(SettingsAction.CommitName)
        onBack()
    }
    NavigationBackHandler(rememberNavigationEventState(NavigationEventInfo.None), onBackCompleted = leave)
    SettingsScreenContent(state, viewModel::onAction, leave, onOpenConnectAi)
}

@Composable
fun SettingsScreenContent(
    state: SettingsUiState,
    onAction: (SettingsAction) -> Unit = {},
    onBack: () -> Unit = {},
    onOpenConnectAi: (() -> Unit)? = null,
) {
    val spacing = SyncBoardTheme.spacing
    val layoutMode = LocalLayoutMode.current
    val clipboard = LocalClipboard.current
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    var toast by remember { mutableStateOf<String?>(null) }
    // Opens outside the app; when nothing can open it, the address goes to the clipboard (design D9).
    val openLink: (AboutLink) -> Unit = { link ->
        if (runCatching { uriHandler.openUri(link.uri) }.isFailure) {
            scope.launch { clipboard.setClipEntry(plainTextClipEntry(link.copyText)) }
            toast = "Couldn't open ${link.label}. Address copied"
        }
    }
    Box(
        Modifier
            .fillMaxSize()
            .background(SyncBoardTheme.colors.chrome)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .imePadding(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(Modifier.widthIn(max = SettingsMaxWidth).fillMaxSize()) {
            SbTopBar("Settings", Modifier.padding(horizontal = spacing.screenHorizontal, vertical = spacing.sm), onBack = onBack)
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = spacing.screenHorizontal, vertical = spacing.screenVertical),
                verticalArrangement = Arrangement.spacedBy(spacing.xl),
            ) {
                Section("You") { NameField(state, onAction) }
                Section("Appearance") {
                    ThemePickerContent(state.theme, { onAction(SettingsAction.ThemeChanged(it)) }, showTitle = false)
                }
                Section("Nearby") {
                    SwitchRow(
                        "Find sessions on this Wi-Fi",
                        "Lists classes hosted on the same network. Joining by IP or QR code works either way.",
                        state.nearbyEnabled,
                        { onAction(SettingsAction.NearbyChanged(it)) },
                    )
                }
                if (state.aiOn != null && onOpenConnectAi != null) {
                    Section("AI assistant") { ConnectAiRow(state.aiOn, onOpenConnectAi) }
                }
                Section("About") { About(state.version, openLink) }
            }
        }
        SettingsToast(toast, { toast = null }, layoutMode)
    }
}

/** A heading, then its content on a surface block. */
@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    val spacing = SyncBoardTheme.spacing
    Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
        Text(
            title,
            style = SyncBoardTheme.typography.titleSmall,
            color = SyncBoardTheme.colors.onSurfaceMuted,
            modifier = Modifier.semantics { heading() },
        )
        Column(
            Modifier
                .fillMaxWidth()
                .block(SyncBoardTheme.shapes.lg, fill = SyncBoardTheme.colors.surface)
                .padding(spacing.lg),
            verticalArrangement = Arrangement.spacedBy(spacing.itemGap),
            content = content,
        )
    }
}

/** Saved on Done or when the field loses focus; blank goes back to the device name (design D3). */
@Composable
private fun NameField(state: SettingsUiState, onAction: (SettingsAction) -> Unit) {
    val focus = LocalFocusManager.current
    var hadFocus by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(SyncBoardTheme.spacing.xs)) {
        SbTextField(
            value = state.nameText,
            onValueChange = { onAction(SettingsAction.NameChanged(it)) },
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged {
                    if (hadFocus && !it.hasFocus) onAction(SettingsAction.CommitName)
                    hadFocus = it.hasFocus
                },
            placeholder = state.deviceName,
            label = "Display name",
            error = state.nameError?.let(::nameErrorText),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = {
                onAction(SettingsAction.CommitName)
                focus.clearFocus()
            }),
        )
        if (state.nameError == null) {
            Text(
                "Others see this name when you host or join. Changes apply to your next session.",
                style = SyncBoardTheme.typography.bodySmall,
                color = SyncBoardTheme.colors.onSurfaceMuted,
            )
        }
    }
}

internal fun nameErrorText(reason: InvalidText.Reason): String = when (reason) {
    InvalidText.Reason.Blank -> "Type a name, or leave it empty to use the device name"
    InvalidText.Reason.TooLong -> "Keep it under ${TextLimits().displayName} characters"
    InvalidText.Reason.BadCharacter -> "Use letters, numbers and punctuation only"
}

@Composable
private fun ConnectAiRow(on: Boolean, onClick: () -> Unit) {
    val colors = SyncBoardTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClickLabel = "Open Connect AI", onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SyncBoardTheme.spacing.itemGap),
    ) {
        SbIcon(SbIcons.Sparkle, null, tint = colors.onSurface, size = 20.dp)
        Text("Connect AI", style = SyncBoardTheme.typography.label.copy(fontSize = SyncBoardTheme.typography.body.fontSize), modifier = Modifier.weight(1f))
        Text(if (on) "On" else "Off", style = SyncBoardTheme.typography.bodySmall, color = colors.onSurfaceMuted)
        SbIcon(SbIcons.ExpandMore, null, Modifier.rotate(-90f), tint = colors.onSurfaceMuted, size = 20.dp)
    }
}

/** The app, then the developer and their links (settings-screen spec "About section"). */
@Composable
private fun About(version: String, onOpen: (AboutLink) -> Unit) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    val type = SyncBoardTheme.typography
    Row(horizontalArrangement = Arrangement.spacedBy(spacing.md), verticalAlignment = Alignment.Top) {
        // The C2 tile is multicolour; never tint it (app-branding spec).
        Image(painterResource(SbIcons.AppTile), null, Modifier.size(40.dp))
        Column(Modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(spacing.xxs)) {
            Text(AppInfo.APP_NAME, style = type.title)
            if (version.isNotEmpty()) Text("Version $version", style = type.bodySmall, color = colors.onSurfaceMuted)
            Text(AppInfo.TAGLINE, style = type.body)
            Text(AppInfo.MADE_FOR, style = type.bodySmall, color = colors.onSurfaceMuted)
        }
    }
    Box(Modifier.fillMaxWidth().padding(vertical = spacing.xs).heightIn(min = 1.dp).background(colors.outlineVariant))
    Text("Made by", style = type.label, color = colors.onSurfaceMuted, modifier = Modifier.semantics { heading() })
    Row(horizontalArrangement = Arrangement.spacedBy(spacing.md), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(48.dp)
                .block(SyncBoardTheme.shapes.md, fill = colors.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Text(AppInfo.DEVELOPER_INITIALS, style = type.title, color = colors.onPrimaryContainer)
        }
        Text(AppInfo.DEVELOPER_NAME, style = type.title, modifier = Modifier.weight(1f))
    }
    Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
        AppInfo.details.forEach { (label, value) -> DetailRow(label, value) }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(spacing.sm), verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
        AppInfo.links.forEach { link ->
            SbButton(link.label, { onOpen(link) }, style = ButtonStyle.Secondary, icon = SbIcons.Link, size = ButtonSize.Small)
        }
    }
}

/** "School  Higher School of …", read as one node: "School, Higher School of …". */
@Composable
private fun DetailRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(SyncBoardTheme.spacing.md)) {
        Text(label, style = SyncBoardTheme.typography.label, color = SyncBoardTheme.colors.onSurfaceMuted, modifier = Modifier.width(DetailLabelWidth))
        Text(value, style = SyncBoardTheme.typography.body, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun BoxScope.SettingsToast(message: String?, onDismiss: () -> Unit, layoutMode: LayoutMode) {
    message ?: return
    val place = if (layoutMode == LayoutMode.Compact) Alignment.TopCenter else Alignment.BottomCenter
    SbToast(message, onDismiss, Modifier.align(place).padding(SyncBoardTheme.spacing.lg).widthIn(max = 480.dp), icon = SbIcons.Copy)
}

private val SettingsMaxWidth = 640.dp
private val DetailLabelWidth = 72.dp

// ── Previews ────────────────────────────────────────────────────────────────

internal fun sampleSettingsState(
    name: String = "Ms. Haddad",
    error: InvalidText.Reason? = null,
    dark: Boolean = false,
    aiOn: Boolean? = null,
) = SettingsUiState(
    nameText = name,
    nameError = error,
    deviceName = "Pixel 7",
    theme = ThemeChoice(if (dark) ThemeMode.Dark else ThemeMode.Light),
    nearbyEnabled = true,
    aiOn = aiOn,
    version = "1.0.0",
)

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = 1600)
@Composable
private fun SettingsPreviewMobileLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    SettingsScreenContent(sampleSettingsState())
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = 1600)
@Composable
private fun SettingsPreviewMobileDark() = SyncBoardPreview(dark = true, LayoutMode.Compact) {
    SettingsScreenContent(sampleSettingsState(dark = true))
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun SettingsPreviewNoSavedName() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    SettingsScreenContent(sampleSettingsState(name = ""))
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun SettingsPreviewNameError() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    SettingsScreenContent(sampleSettingsState(name = "Ms. Haddad from the robotics club, room 12", error = InvalidText.Reason.TooLong))
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = 1600)
@Composable
private fun SettingsPreviewDesktopLight() = SyncBoardPreview(dark = false, LayoutMode.Expanded) {
    SettingsScreenContent(sampleSettingsState(aiOn = true), onOpenConnectAi = {})
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = 1600)
@Composable
private fun SettingsPreviewDesktopDark() = SyncBoardPreview(dark = true, LayoutMode.Expanded) {
    SettingsScreenContent(sampleSettingsState(dark = true, aiOn = false), onOpenConnectAi = {})
}
