package org.abdat.syncboard.home.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.launch
import org.abdat.syncboard.board.domain.BoardSummary
import org.abdat.syncboard.board.domain.BoardTitle
import org.abdat.syncboard.designsystem.adaptive.LayoutMode
import org.abdat.syncboard.designsystem.adaptive.LocalLayoutMode
import org.abdat.syncboard.designsystem.adaptive.LocalPointerKind
import org.abdat.syncboard.designsystem.adaptive.PointerKind
import org.abdat.syncboard.designsystem.adaptive.plainTextClipEntry
import org.abdat.syncboard.designsystem.components.SbToast
import org.abdat.syncboard.designsystem.icons.SbIcons
import org.abdat.syncboard.designsystem.preview.PreviewDims
import org.abdat.syncboard.designsystem.preview.SyncBoardPreview
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme
import org.abdat.syncboard.home.presentation.HomeAction
import org.abdat.syncboard.home.presentation.HomeUiState
import org.abdat.syncboard.home.presentation.HomeViewModel
import org.abdat.syncboard.home.presentation.HubStats
import org.abdat.syncboard.home.presentation.JoinStatus
import org.abdat.syncboard.home.presentation.NearbySessionUi
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.HostAddress
import org.abdat.syncboard.kernel.SessionId
import org.abdat.syncboard.kernel.ThemeChoice
import org.abdat.syncboard.session.domain.DisplayName
import org.abdat.syncboard.session.domain.LocalDevice
import org.abdat.syncboard.session.domain.Session
import org.abdat.syncboard.session.domain.SessionName
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/**
 * Home, the only hub (screens 01–02, home-hub spec): the live card, one tile per task and the most
 * recent boards; or the first launch layout while there is nothing yet. No tab row, sidebar,
 * overflow menu or floating action button on any layout. Every other screen leaves with Back.
 */
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onConnectAi: (() -> Unit)? = null,
    themeChoice: ThemeChoice = ThemeChoice(),
    onThemeChange: ((ThemeChoice) -> Unit)? = null,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    HomeScreenContent(state, viewModel::onAction, onConnectAi, themeChoice, onThemeChange)
}

/**
 * [onConnectAi] is null where there is no assistant (Android, iOS), so no tile points at it.
 * [onThemeChange] is null in previews, which hides the theme block.
 */
@Composable
fun HomeScreenContent(
    state: HomeUiState,
    onAction: (HomeAction) -> Unit = {},
    onConnectAi: (() -> Unit)? = null,
    themeChoice: ThemeChoice = ThemeChoice(),
    onThemeChange: ((ThemeChoice) -> Unit)? = null,
) {
    val layoutMode = LocalLayoutMode.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboard.current
    var toast by remember { mutableStateOf<String?>(null) }
    var quickFindOpen by rememberSaveable { mutableStateOf(false) }
    var themeOpen by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val openQuickFind = { query = ""; quickFindOpen = true }
    val chrome = HubChrome(
        themeChoice = themeChoice,
        onOpenTheme = onThemeChange?.let { { themeOpen = true } },
        onQuickFind = openQuickFind,
        onCopyAddress = { address ->
            scope.launch { clipboard.setClipEntry(plainTextClipEntry(address)) }
            toast = "Address copied"
        },
    )
    // Ctrl+K / Cmd+K opens Quick find on desktop; the hub takes focus so the shortcut works at once.
    val focus = remember { FocusRequester() }
    val pointer = LocalPointerKind.current.current == PointerKind.Mouse
    LaunchedEffect(Unit) { if (pointer) runCatching { focus.requestFocus() } }
    Box(
        Modifier
            .fillMaxSize()
            .background(SyncBoardTheme.colors.chrome)
            .focusRequester(focus)
            .onPreviewKeyEvent { event ->
                val shortcut = event.type == KeyEventType.KeyDown && event.key == Key.K && (event.isCtrlPressed || event.isMetaPressed)
                if (shortcut) openQuickFind()
                shortcut
            }
            .focusable(),
    ) {
        when (layoutMode) {
            LayoutMode.Compact -> HomeCompact(state, onAction, onConnectAi, chrome)
            LayoutMode.Expanded -> HomeExpanded(state, onAction, onConnectAi, chrome)
        }
        HomeToasts(state, toast, onDismiss = { toast = null }, onAction, layoutMode)
        if (quickFindOpen) QuickFind(state, query, { query = it }, { quickFindOpen = false }, onAction, layoutMode)
    }
    HostSheet(state, layoutMode, onAction)
    if (themeOpen && onThemeChange != null) ThemePicker(themeChoice, onThemeChange, { themeOpen = false }, layoutMode)
    // The PIN prompt takes the join link's place while it is open (design D6).
    state.joinLink?.takeIf { state.pinPrompt == null }?.let { JoinLinkDialog(it, onAction) }
    state.pinPrompt?.let { PinPrompt(it, layoutMode, onAction) }
}

/** The header and chip callbacks, shared by both layouts. */
private class HubChrome(
    val themeChoice: ThemeChoice,
    val onOpenTheme: (() -> Unit)?,
    val onQuickFind: () -> Unit,
    val onCopyAddress: (String) -> Unit,
)

/** Phones: one scrolling column (screen 01), or first launch (screen 02). */
@Composable
private fun HomeCompact(state: HomeUiState, onAction: (HomeAction) -> Unit, onConnectAi: (() -> Unit)?, chrome: HubChrome) {
    val spacing = SyncBoardTheme.spacing
    Column(
        Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = spacing.screenHorizontal, vertical = spacing.screenVertical),
        verticalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        HomeHeader(chrome.themeChoice, chrome.onOpenTheme, chrome.onQuickFind)
        if (state.isFirstLaunch) {
            FirstLaunchCompact(onAction)
        } else {
            NetworkChip(state, chrome.onCopyAddress)
            LiveCard(state, onAction)
            CompactTileGrid(hubTiles(state, onAction, onConnectAi), onAction)
            if (state.boards.isNotEmpty()) ContinueStrip(state, onAction)
        }
    }
}

private val NearbyColumnWidth = 320.dp
private val HubMaxWidth = 1200.dp

/**
 * Desktop and tablets: a centered hub at most 1200dp wide (live card, a row of 5 tiles, the
 * Continue grid) and the Nearby column as content at the end edge (home-hub spec "Wide hub").
 */
@Composable
private fun HomeExpanded(state: HomeUiState, onAction: (HomeAction) -> Unit, onConnectAi: (() -> Unit)?, chrome: HubChrome) {
    val spacing = SyncBoardTheme.spacing
    Row(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.Start)),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(ContinueMinWidth),
                modifier = Modifier.widthIn(max = HubMaxWidth).fillMaxSize(),
                contentPadding = PaddingValues(horizontal = spacing.screenHorizontal, vertical = spacing.screenVertical),
                horizontalArrangement = Arrangement.spacedBy(spacing.blockGap),
                verticalArrangement = Arrangement.spacedBy(spacing.md),
            ) {
                fullWidth("header") { HomeHeader(chrome.themeChoice, chrome.onOpenTheme, chrome.onQuickFind) }
                if (state.isFirstLaunch) {
                    fullWidth("first") { FirstLaunchExpanded(onAction) }
                } else {
                    fullWidth("chip") { Row { NetworkChip(state, chrome.onCopyAddress) } }
                    fullWidth("live") { LiveCard(state, onAction) }
                    fullWidth("tiles") { ExpandedTileRow(hubTiles(state, onAction, onConnectAi), onAction) }
                    if (state.boards.isNotEmpty()) {
                        fullWidth("continue") { Box(Modifier.padding(top = spacing.sm)) { ContinueHeader(state.boards.size, onAction) } }
                        val recent = state.boards.sortedByDescending { it.editedAtEpochMillis }.take(ExpandedContinueCount)
                        items(recent, key = { it.id.value }) { board -> ContinueCard(board, onAction) }
                    }
                }
            }
        }
        if (!state.isFirstLaunch) NearbyColumn(state, onAction, Modifier.width(NearbyColumnWidth).fillMaxHeight())
    }
}

private val ContinueMinWidth = 200.dp

private fun androidx.compose.foundation.lazy.grid.LazyGridScope.fullWidth(key: String, content: @Composable () -> Unit) =
    item(key = key, span = { GridItemSpan(maxLineSpan) }) { content() }

/** Address-copied and theme toasts, and import failures (the sample board), placed per layout. */
@Composable
private fun BoxScope.HomeToasts(state: HomeUiState, toast: String?, onDismiss: () -> Unit, onAction: (HomeAction) -> Unit, layoutMode: LayoutMode) {
    val spacing = SyncBoardTheme.spacing
    val place = if (layoutMode == LayoutMode.Compact) Alignment.TopCenter else Alignment.BottomCenter
    Column(
        Modifier
            .align(place)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(spacing.lg)
            .widthIn(max = 480.dp),
        verticalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        toast?.let { SbToast(it, onDismiss, icon = if (it == "Address copied") SbIcons.Copy else null) }
        ImportErrorToast(state.importError, { onAction(HomeAction.DismissImportError) })
    }
}

// ── Sample state for previews and screenshots ───────────────────────────────

private fun sampleHomeDevice() = LocalDevice(
    name = DisplayName.parse("Amina's Device").getOrThrow(),
    address = HostAddress("192.168.1.24", 8080),
    networkName = "ESI-Classroom",
)

private fun sampleSession(id: String, name: String, host: String, people: Int, pin: Boolean = false) = NearbySessionUi(
    Session(
        id = SessionId(id),
        name = SessionName.parse(name).getOrThrow(),
        hostName = DisplayName.parse(host).getOrThrow(),
        participantCount = people,
        address = HostAddress("192.168.1.42", 8080),
        boardId = BoardId("board-$id"),
    ),
    JoinStatus.Idle,
    requiresPin = pin,
)

internal fun sampleHomeStatePopulated() = HomeUiState(
    device = sampleHomeDevice(),
    isScanning = true,
    sessions = persistentListOf(
        sampleSession("sess-1", "Physics 2B", "Ms. Haddad", 23, pin = true),
        sampleSession("sess-2", "Chem 1A", "Mr. Benali", 8),
        sampleSession("sess-3", "Robotics club", "Yacine", 5),
    ),
    boards = persistentListOf(
        BoardSummary(BoardId("b1"), BoardTitle.parse("Kinematics lab").getOrThrow(), minutesAgo(10), true, persistentListOf()),
        BoardSummary(BoardId("b2"), BoardTitle.parse("Organic chem").getOrThrow(), minutesAgo(26 * 60), false, persistentListOf()),
        BoardSummary(BoardId("b3"), BoardTitle.parse("Vectors & Planes").getOrThrow(), minutesAgo(4 * 24 * 60), false, persistentListOf()),
    ),
    hubStats = HubStats(decks = 4, banks = 2, aiOn = false),
)

/** Sample edit times relative to now, so previews read "10 min ago" rather than a date long past. */
@OptIn(ExperimentalTime::class)
private fun minutesAgo(minutes: Int): Long = Clock.System.now().toEpochMilliseconds() - minutes * 60_000L

internal fun sampleHomeStateEmpty() = HomeUiState(
    device = sampleHomeDevice(),
    isScanning = false,
    scanFoundNothing = true,
    sessions = persistentListOf(),
    boards = persistentListOf(),
)

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun HomeScreenPreviewMobilePopulatedLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    HomeScreenContent(sampleHomeStatePopulated())
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun HomeScreenPreviewMobilePopulatedDark() = SyncBoardPreview(dark = true, LayoutMode.Compact) {
    HomeScreenContent(sampleHomeStatePopulated())
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun HomeScreenPreviewDesktopPopulatedLight() = SyncBoardPreview(dark = false, LayoutMode.Expanded) {
    HomeScreenContent(sampleHomeStatePopulated(), onConnectAi = {})
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun HomeScreenPreviewDesktopPopulatedDark() = SyncBoardPreview(dark = true, LayoutMode.Expanded) {
    HomeScreenContent(sampleHomeStatePopulated(), onConnectAi = {})
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun HomeScreenPreviewMobileEmptyLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    HomeScreenContent(sampleHomeStateEmpty().copy(boards = sampleHomeStatePopulated().boards))
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun HomeScreenPreviewDesktopEmptyDark() = SyncBoardPreview(dark = true, LayoutMode.Expanded) {
    HomeScreenContent(sampleHomeStateEmpty().copy(boards = sampleHomeStatePopulated().boards))
}

/** French labels, to check that Unbounded tile labels wrap without breaking words (roadmap risk). */
@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun HomeScreenPreviewFrenchStrings() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    Column(Modifier.padding(SyncBoardTheme.spacing.screenHorizontal)) {
        CompactTileGrid(
            listOf(
                HubTile("Rejoindre", SbIcons.Qr, SyncBoardTheme.colors.surface, "QR ou IP") {},
                HubTile("Dessiner et deviner", SbIcons.Palette, SyncBoardTheme.colors.accentGame, "4 paquets") {},
                HubTile("Quiz", SbIcons.Bolt, SyncBoardTheme.colors.accentQuiz, "2 banques") {},
                HubTile("Mes tableaux", SbIcons.Grid, SyncBoardTheme.colors.surface, "12 tableaux") {},
            ),
            onAction = {},
        )
    }
}
