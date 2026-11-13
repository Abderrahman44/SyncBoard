package org.abdat.syncboard.game.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.abdat.syncboard.board.ui.JoinQrImage
import org.abdat.syncboard.designsystem.adaptive.LayoutMode
import org.abdat.syncboard.designsystem.adaptive.LocalLayoutMode
import org.abdat.syncboard.designsystem.components.AvatarData
import org.abdat.syncboard.designsystem.components.ButtonSize
import org.abdat.syncboard.designsystem.components.ButtonStyle
import org.abdat.syncboard.designsystem.components.ChipTone
import org.abdat.syncboard.designsystem.components.PlayerRow
import org.abdat.syncboard.designsystem.components.SbBanner
import org.abdat.syncboard.designsystem.components.SbButton
import org.abdat.syncboard.designsystem.components.SbStepper
import org.abdat.syncboard.designsystem.components.SbTile
import org.abdat.syncboard.designsystem.components.SbTopBar
import org.abdat.syncboard.designsystem.components.StatusChip
import org.abdat.syncboard.designsystem.components.SwitchRow
import org.abdat.syncboard.designsystem.components.initialsOf
import org.abdat.syncboard.designsystem.icons.SbIcons
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme
import org.abdat.syncboard.designsystem.theme.block
import org.abdat.syncboard.game.domain.GameLimits
import org.abdat.syncboard.game.presentation.GameAction
import org.abdat.syncboard.game.presentation.GameUiState
import org.abdat.syncboard.kernel.PeerId

/**
 * Pure helper tracking players seen by the host. A newly joined player is considered "New"
 * until the host's next interaction with the screen (design D4).
 */
internal class SeenPlayersTracker(initialPlayerIds: Set<PeerId> = emptySet()) {
    var seenIds: Set<PeerId> = initialPlayerIds
        private set

    fun isNew(peerId: PeerId): Boolean = peerId !in seenIds

    fun newPlayerIds(current: Collection<PeerId>): Set<PeerId> =
        current.filter { it !in seenIds }.toSet()

    fun markAllSeen(current: Collection<PeerId>) {
        seenIds = current.toSet()
    }
}

private data class DeckTileItem(
    val id: String,
    val name: String,
    val status: String,
    val isSelected: Boolean,
    val onSelect: () -> Unit,
)

private const val MaxLobbyPlayers = 12

/**
 * Lobby phase for Draw & Guess (screens 20–21 on Compact, 2-column on Expanded).
 */
@Composable
internal fun LobbyContent(
    state: GameUiState,
    onAction: (GameAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    val isExpanded = LocalLayoutMode.current == LayoutMode.Expanded

    val tracker = remember {
        SeenPlayersTracker(
            initialPlayerIds = if (state.scores.size > 1) {
                state.scores.dropLast(1).map { it.peerId }.toSet()
            } else {
                state.scores.map { it.peerId }.toSet()
            }
        )
    }
    var actionCounter by remember { mutableStateOf(0) }

    val handleAction: (GameAction) -> Unit = { action ->
        tracker.markAllSeen(state.scores.map { it.peerId })
        actionCounter++
        onAction(action)
    }

    val selectedDeck = state.availableDecks.firstOrNull { it.id == state.settingsDeckId }
    val selectedDeckName = if (state.settingsCustomWords) {
        "Drawer's choice"
    } else if (selectedDeck != null) {
        if (selectedDeck.language != null) "${selectedDeck.language} · ${selectedDeck.name}" else selectedDeck.name
    } else {
        "English · Everyday things"
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas),
    ) {
        SbTopBar(
            title = "Lobby",
            subtitle = "Draw & Guess · $selectedDeckName",
            onBack = { handleAction(GameAction.Back) },
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .padding(horizontal = spacing.screenHorizontal, vertical = spacing.sm),
        )

        if (state.isReconnecting) {
            SbBanner(
                title = "Offline — reconnecting to game…",
                icon = SbIcons.WifiOff,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.screenHorizontal, vertical = spacing.xs),
            )
        }

        if (isExpanded) {
            ExpandedLobbyLayout(
                state = state,
                isNew = { peerId -> actionCounter.let { tracker.isNew(peerId) } },
                onAction = handleAction,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                    .padding(horizontal = spacing.screenHorizontal, vertical = spacing.sm),
            )
        } else {
            CompactLobbyLayout(
                state = state,
                isNew = { peerId -> actionCounter.let { tracker.isNew(peerId) } },
                onAction = handleAction,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun CompactLobbyLayout(
    state: GameUiState,
    isNew: (PeerId) -> Boolean,
    onAction: (GameAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = SyncBoardTheme.spacing

    Column(modifier = modifier) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = spacing.screenHorizontal),
            verticalArrangement = Arrangement.spacedBy(spacing.lg),
        ) {
            ScanToPlayCard(state)

            if (state.isHost) {
                HostSettings(state, onAction)
            } else {
                StudentSettings(state)
            }

            PlayersSection(state, isNew = isNew)

            Spacer(Modifier.height(spacing.sm))
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                .padding(horizontal = spacing.screenHorizontal, vertical = spacing.sm),
        ) {
            if (state.isHost) {
                HostStartFooter(state, onStart = { onAction(GameAction.StartGame) })
            } else {
                val hostName = state.scores.firstOrNull { it.canRemove || it.isLocal }?.name
                StudentWaitingBlock(hostName)
            }
        }
    }
}

@Composable
private fun ExpandedLobbyLayout(
    state: GameUiState,
    isNew: (PeerId) -> Boolean,
    onAction: (GameAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = SyncBoardTheme.spacing

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(spacing.sectionGap),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(spacing.lg),
        ) {
            ScanToPlayCard(state)
            if (state.isHost) {
                HostSettings(state, onAction)
            } else {
                StudentSettings(state)
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(spacing.lg),
            ) {
                PlayersSection(state, isNew = isNew)
            }

            Box(Modifier.padding(top = spacing.md)) {
                if (state.isHost) {
                    HostStartFooter(state, onStart = { onAction(GameAction.StartGame) })
                } else {
                    val hostName = state.scores.firstOrNull { it.canRemove || it.isLocal }?.name
                    StudentWaitingBlock(hostName)
                }
            }
        }
    }
}

@Composable
private fun ScanToPlayCard(state: GameUiState, modifier: Modifier = Modifier) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    val link = state.joinLink ?: state.sessionAddress?.let { "syncboard://join?host=${it.host}&port=${it.port}" } ?: "syncboard://join"

    Box(
        modifier = modifier
            .fillMaxWidth()
            .block(SyncBoardTheme.shapes.xl, fill = colors.accentGame)
            .padding(spacing.md),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            JoinQrImage(link = link, sessionTitle = state.sessionName, size = 84.dp)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(spacing.xxs),
            ) {
                Text(
                    "Scan to play",
                    style = SyncBoardTheme.typography.title,
                    color = colors.onAccent,
                )
                state.sessionAddress?.let { addr ->
                    Text(
                        addr.toString(),
                        style = SyncBoardTheme.typography.mono.copy(fontSize = 13.sp),
                        color = colors.onAccent,
                        maxLines = 1,
                    )
                }
                Text(
                    "${state.settingsRounds} rounds · ${state.settingsSeconds}s each",
                    style = SyncBoardTheme.typography.caption,
                    color = colors.onAccent,
                )
            }
        }
    }
}

@Composable
private fun HostSettings(
    state: GameUiState,
    onAction: (GameAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(spacing.md)) {
        Text("Deck", style = SyncBoardTheme.typography.label)

        val allTiles = state.availableDecks.map { deck ->
            val statusText = if (deck.language != null) {
                "${deck.language} · ${deck.objectCount} words"
            } else {
                "${deck.objectCount} words"
            }
            DeckTileItem(
                id = deck.id,
                name = deck.name,
                status = statusText,
                isSelected = !state.settingsCustomWords && state.settingsDeckId == deck.id,
                onSelect = {
                    onAction(GameAction.SetCustomWords(false))
                    onAction(GameAction.SetDeck(deck.id))
                },
            )
        } + DeckTileItem(
            id = "custom",
            name = "Drawer's choice",
            status = "Custom words",
            isSelected = state.settingsCustomWords,
            onSelect = {
                onAction(GameAction.SetCustomWords(true))
            },
        )

        allTiles.chunked(2).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.blockGap),
            ) {
                row.forEach { tile ->
                    Box(Modifier.weight(1f)) {
                        SbTile(
                            label = tile.name,
                            icon = if (tile.id == "custom") SbIcons.Text else SbIcons.Pen,
                            fill = if (tile.isSelected) colors.accentGame else colors.surface,
                            onClick = tile.onSelect,
                            status = tile.status,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                if (row.size == 1) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Rounds", style = SyncBoardTheme.typography.label)
            SbStepper(
                value = state.settingsRounds,
                onValueChange = { onAction(GameAction.SetRounds(it)) },
                range = 1..GameLimits.MAX_ROUNDS,
                label = "Rounds",
            )
        }

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Time to draw", style = SyncBoardTheme.typography.label)
            SbStepper(
                value = state.settingsSeconds,
                onValueChange = { onAction(GameAction.SetSeconds(it)) },
                range = 30..120,
                step = 30,
                valueText = "${state.settingsSeconds}s",
                label = "Time to draw",
            )
        }

        SwitchRow(
            title = "I play too",
            subtitle = "Include host in drawing and guessing turns",
            checked = state.settingsHostPlays,
            onCheckedChange = { onAction(GameAction.SetHostPlays(it)) },
        )
    }
}

@Composable
private fun StudentSettings(
    state: GameUiState,
    modifier: Modifier = Modifier,
) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    val selectedDeck = state.availableDecks.firstOrNull { it.id == state.settingsDeckId }
    val selectedDeckName = if (state.settingsCustomWords) {
        "Drawer's choice (Custom words)"
    } else if (selectedDeck != null) {
        if (selectedDeck.language != null) "${selectedDeck.language} · ${selectedDeck.name}" else selectedDeck.name
    } else {
        "English · Everyday things"
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .block(SyncBoardTheme.shapes.lg, fill = colors.surface)
            .padding(spacing.md),
        verticalArrangement = Arrangement.spacedBy(spacing.xs),
    ) {
        Text("Game settings", style = SyncBoardTheme.typography.label)
        Text(
            "Deck: $selectedDeckName",
            style = SyncBoardTheme.typography.bodySmall,
            color = colors.onSurfaceMuted,
        )
        Text(
            "Rounds: ${state.settingsRounds} · Time: ${state.settingsSeconds}s",
            style = SyncBoardTheme.typography.bodySmall,
            color = colors.onSurfaceMuted,
        )
        Text(
            "Host plays: ${if (state.settingsHostPlays) "Yes" else "No"}",
            style = SyncBoardTheme.typography.bodySmall,
            color = colors.onSurfaceMuted,
        )
    }
}

@Composable
private fun StudentWaitingBlock(hostName: String?, modifier: Modifier = Modifier) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    val label = if (!hostName.isNullOrBlank()) "Waiting for $hostName to start…" else "Waiting for host to start…"

    Box(
        modifier = modifier
            .fillMaxWidth()
            .block(SyncBoardTheme.shapes.lg, fill = colors.surfaceVariant)
            .padding(spacing.md),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = SyncBoardTheme.typography.body,
            color = colors.onSurfaceMuted,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun HostStartFooter(
    state: GameUiState,
    onStart: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
        SbButton(
            text = "Start game",
            onClick = onStart,
            modifier = Modifier.fillMaxWidth(),
            style = ButtonStyle.Game,
            size = ButtonSize.Large,
            icon = SbIcons.Play,
            enabled = state.canStart,
        )
        if (!state.canStart && state.startDisabledReason != null) {
            Text(
                text = state.startDisabledReason,
                style = SyncBoardTheme.typography.caption,
                color = colors.onSurfaceMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun PlayersSection(
    state: GameUiState,
    isNew: (PeerId) -> Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Players", style = SyncBoardTheme.typography.titleSmall)
            Text(
                "${state.scores.size} of $MaxLobbyPlayers",
                style = SyncBoardTheme.typography.caption,
                color = colors.onSurfaceMuted,
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(spacing.blockGap)) {
            state.scores.forEachIndexed { index, score ->
                val isHostPlayer = if (state.isHost) score.isLocal else (index == 0)
                val showNewChip = state.isHost && isNew(score.peerId) && !isHostPlayer
                PlayerRow(
                    avatar = AvatarData(
                        key = score.peerId.value,
                        label = initialsOf(score.name),
                        color = colors.presence(index.mod(8)),
                    ),
                    name = if (score.isLocal) "You" else score.name,
                    subtitle = if (score.isOffline) "Offline" else null,
                ) {
                    if (isHostPlayer) {
                        StatusChip("Host", ChipTone.Pin)
                    } else if (showNewChip) {
                        StatusChip("New", ChipTone.Success)
                    }
                }
            }
        }
    }
}
