package org.abdat.syncboard.home.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.toImmutableList
import org.abdat.syncboard.board.domain.BoardSummary
import org.abdat.syncboard.board.ui.BoardThumbnail
import org.abdat.syncboard.designsystem.components.BoardCard
import org.abdat.syncboard.designsystem.components.ButtonStyle
import org.abdat.syncboard.designsystem.components.SbIconButton
import org.abdat.syncboard.designsystem.components.SbTile
import org.abdat.syncboard.designsystem.icons.SbIcon
import org.abdat.syncboard.designsystem.icons.SbIcons
import org.abdat.syncboard.designsystem.theme.BlockShadow
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme
import org.abdat.syncboard.designsystem.theme.block
import org.abdat.syncboard.designsystem.theme.pressableBlock
import org.abdat.syncboard.home.presentation.HomeAction
import org.abdat.syncboard.home.presentation.HomeUiState
import org.abdat.syncboard.home.presentation.relativeTime
import org.abdat.syncboard.kernel.ThemeMode
import org.jetbrains.compose.resources.DrawableResource
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

// ── Header ──────────────────────────────────────────────────────────────────

/** The violet app mark and name (screen 01). */
@Composable
internal fun AppMark(modifier: Modifier = Modifier) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.inlineGap)) {
        Box(
            Modifier.size(40.dp).block(SyncBoardTheme.shapes.md, shadow = 0.dp, fill = colors.primary),
            contentAlignment = Alignment.Center,
        ) { SbIcon(SbIcons.Broadcast, null, tint = colors.onPrimary, size = 22.dp) }
        Text("SyncBoard", style = SyncBoardTheme.typography.title)
    }
}

/**
 * App mark on the start side; the theme block (when [onThemeModeChange] is set) and the Quick find
 * block on the end side. No destination controls (app-screens spec).
 */
@Composable
internal fun HomeHeader(
    themeMode: ThemeMode,
    onThemeModeChange: ((ThemeMode) -> Unit)?,
    onQuickFind: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = SyncBoardTheme.spacing
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.blockGap)) {
        AppMark(Modifier.weight(1f))
        if (onThemeModeChange != null) ThemeBlock(themeMode, onThemeModeChange)
        SbIconButton(SbIcons.Search, "Quick find", onQuickFind, style = ButtonStyle.Secondary)
    }
}

/** Cycles System → Light → Dark (theme-mode spec); the icon shows the current mode. */
@Composable
internal fun ThemeBlock(mode: ThemeMode, onChange: (ThemeMode) -> Unit) {
    val icon = when (mode) {
        ThemeMode.System -> SbIcons.ThemeAuto
        ThemeMode.Light -> SbIcons.Sun
        ThemeMode.Dark -> SbIcons.Moon
    }
    SbIconButton(icon, "Theme: ${themeName(mode)}. Change", { onChange(mode.next()) }, style = ButtonStyle.Secondary)
}

internal fun themeName(mode: ThemeMode) = when (mode) {
    ThemeMode.System -> "system"
    ThemeMode.Light -> "light"
    ThemeMode.Dark -> "dark"
}

internal fun themeToast(mode: ThemeMode) = when (mode) {
    ThemeMode.System -> "Theme follows the system"
    ThemeMode.Light -> "Light theme"
    ThemeMode.Dark -> "Dark theme"
}

// ── Network chip ────────────────────────────────────────────────────────────

/**
 * "ESI-Classroom · 192.168.1.24 · 3 live" (home-hub spec, design D12). Tapping it copies the
 * address through [onCopy]; with no address it is a warning chip that copies nothing.
 */
@Composable
internal fun NetworkChip(state: HomeUiState, onCopy: (String) -> Unit, modifier: Modifier = Modifier) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    val online = state.device.isOnNetwork
    val (fill, content) = if (online) colors.successContainer to colors.onSuccessContainer else colors.warningContainer to colors.onWarningContainer
    val live = state.joinableSessions.size
    val text = if (online) {
        listOfNotNull(state.networkName, state.device.address.host, "$live live".takeIf { state.nearbyEnabled }).joinToString(" · ")
    } else {
        "No Wi-Fi"
    }
    val address = state.device.address.toString()
    Row(
        modifier
            .height(32.dp)
            .clip(SyncBoardTheme.shapes.pill)
            .background(fill)
            .border(1.5.dp, content, SyncBoardTheme.shapes.pill)
            .then(if (online) Modifier.clickable(role = Role.Button, onClickLabel = "Copy address $address") { onCopy(address) } else Modifier)
            .padding(horizontal = spacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        if (online) {
            Box(Modifier.size(8.dp).clip(SyncBoardTheme.shapes.pill).background(content))
        } else {
            SbIcon(SbIcons.WifiOff, null, tint = content, size = 14.dp)
        }
        Text(text, style = SyncBoardTheme.typography.label, color = content, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// ── Tiles ───────────────────────────────────────────────────────────────────

/** One hub task, with its color job: violet hosts, coral is live, sun is Draw & Guess, teal is Quiz, sky is AI. */
internal class HubTile(val label: String, val icon: DrawableResource, val fill: Color, val status: String?, val onClick: () -> Unit)

/**
 * The tiles after Host: Join, Draw & Guess, Quiz, then Connect AI where the assistant exists, or
 * My boards where it doesn't, so the phone grid has no gap (design D2).
 */
@Composable
internal fun hubTiles(state: HomeUiState, onAction: (HomeAction) -> Unit, onConnectAi: (() -> Unit)?): List<HubTile> {
    val colors = SyncBoardTheme.colors
    val stats = state.hubStats
    val live = state.joinableSessions.size
    return buildList {
        add(HubTile("Join", SbIcons.Qr, colors.surface, if (live > 0) "$live nearby" else "QR or IP") { onAction(HomeAction.OpenJoin) })
        add(HubTile("Draw & Guess", SbIcons.Palette, colors.accentGame, stats.decks?.let { plural(it, "deck") }) { onAction(HomeAction.OpenHostGameForm) })
        add(HubTile("Quiz", SbIcons.Bolt, colors.accentQuiz, stats.banks?.let { plural(it, "bank") }) { onAction(HomeAction.OpenQuizSetup) })
        if (onConnectAi != null) {
            add(HubTile("Connect AI", SbIcons.Sparkle, colors.accentAi, stats.aiOn?.let { if (it) "On" else "Off" }, onConnectAi))
        } else {
            add(HubTile("My boards", SbIcons.Grid, colors.surface, plural(state.boards.size, "board")) { onAction(HomeAction.OpenBoards) })
        }
    }
}

private fun plural(count: Int, word: String) = "$count $word${if (count == 1) "" else "s"}"

/** Host spans two columns on phones: icon block on the start side, title and "Board, game or quiz". */
@Composable
internal fun HostTile(onAction: (HomeAction) -> Unit, modifier: Modifier = Modifier) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier
            .height(TileHeight + BlockShadow)
            .pressableBlock(interaction, SyncBoardTheme.shapes.lg, fill = colors.primary, pressedFill = colors.primary)
            .clickable(interaction, indication = null, role = Role.Button, onClickLabel = "Host a session") { onAction(HomeAction.OpenHostForm) }
            .padding(end = BlockShadow, bottom = BlockShadow)
            .padding(spacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        Box(Modifier.size(44.dp).block(SyncBoardTheme.shapes.md, shadow = 0.dp, fill = colors.surface), contentAlignment = Alignment.Center) {
            SbIcon(SbIcons.Broadcast, null, tint = colors.onSurface, size = 24.dp)
        }
        Column(Modifier.weight(1f)) {
            Text("Host a session", style = SyncBoardTheme.typography.titleSmall, color = colors.onPrimary, maxLines = 2)
            Text("Board, game or quiz", style = SyncBoardTheme.typography.bodySmall, color = colors.onPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

internal val TileHeight = 104.dp

/** Phones: Host (two columns) and Join, then three tiles (screen 01). */
@Composable
internal fun CompactTileGrid(tiles: List<HubTile>, onAction: (HomeAction) -> Unit) {
    val gap = SyncBoardTheme.spacing.blockGap
    Column(verticalArrangement = Arrangement.spacedBy(gap)) {
        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
            HostTile(onAction, Modifier.weight(2f))
            tiles.first().let { SbTile(it.label, it.icon, it.fill, it.onClick, Modifier.weight(1f), status = it.status) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
            tiles.drop(1).forEach { SbTile(it.label, it.icon, it.fill, it.onClick, Modifier.weight(1f), status = it.status) }
        }
    }
}

/** Desktop: Host and the four other tiles in one row (roadmap §3.1). */
@Composable
internal fun ExpandedTileRow(tiles: List<HubTile>, onAction: (HomeAction) -> Unit) {
    val gap = SyncBoardTheme.spacing.blockGap
    Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
        HostTile(onAction, Modifier.weight(1.6f))
        tiles.forEach { SbTile(it.label, it.icon, it.fill, it.onClick, Modifier.weight(1f), status = it.status) }
    }
}

// ── Continue ────────────────────────────────────────────────────────────────

/** "Continue" and "All N boards ›", which opens My boards. */
@Composable
internal fun ContinueHeader(boardCount: Int, onAction: (HomeAction) -> Unit) {
    val colors = SyncBoardTheme.colors
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("Continue", style = SyncBoardTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        Text(
            "All $boardCount ${if (boardCount == 1) "board" else "boards"} ›",
            style = SyncBoardTheme.typography.bodySmall,
            color = colors.onSurfaceMuted,
            modifier = Modifier
                .clip(SyncBoardTheme.shapes.sm)
                .clickable(role = Role.Button) { onAction(HomeAction.OpenBoards) }
                .padding(SyncBoardTheme.spacing.xs),
        )
    }
}

/** A recent board: a content preview, the title and "10 min ago". */
@OptIn(ExperimentalTime::class)
@Composable
internal fun ContinueCard(board: BoardSummary, onAction: (HomeAction) -> Unit, modifier: Modifier = Modifier) {
    val now = remember { Clock.System.now().toEpochMilliseconds() }
    BoardCard(
        title = board.title.value,
        subtitle = relativeTime(board.editedAtEpochMillis, now),
        live = board.isLive,
        onClick = { onAction(HomeAction.OpenBoard(board.id)) },
        modifier = modifier,
    ) {
        val preview = remember(board.preview) { board.preview.toImmutableList() }
        BoardThumbnail(preview)
    }
}

/** Phones: the 3 newest boards in a row. */
@Composable
internal fun ContinueStrip(state: HomeUiState, onAction: (HomeAction) -> Unit) {
    val spacing = SyncBoardTheme.spacing
    val recent = state.boards.sortedByDescending { it.editedAtEpochMillis }.take(ContinueCount)
    Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
        ContinueHeader(state.boards.size, onAction)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(spacing.blockGap)) {
            items(recent, key = { it.id.value }) { board ->
                ContinueCard(board, onAction, Modifier.width(ContinueCardWidth))
            }
        }
    }
}

internal const val ContinueCount = 3
internal const val ExpandedContinueCount = 6
private val ContinueCardWidth = 176.dp
