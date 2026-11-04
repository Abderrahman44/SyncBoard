package org.abdat.syncboard.game.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import org.abdat.syncboard.designsystem.preview.PreviewDims
import org.abdat.syncboard.designsystem.preview.SyncBoardPreview
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.kernel.SessionId
import org.abdat.syncboard.session.domain.DisplayName
import org.abdat.syncboard.session.domain.SessionRole
import org.abdat.syncboard.board.domain.PenKind
import org.abdat.syncboard.board.domain.StrokeWidth
import org.abdat.syncboard.board.presentation.Tool
import org.abdat.syncboard.board.presentation.ToolOptions
import org.abdat.syncboard.board.ui.BoardCanvas
import org.abdat.syncboard.board.ui.CanvasCallbacks
import org.abdat.syncboard.board.ui.FrameOverlay
import org.abdat.syncboard.board.ui.GAME_FRAME_BOUNDS
import org.abdat.syncboard.board.ui.JoinQrCode
import org.abdat.syncboard.board.ui.KeepScreenOn
import org.abdat.syncboard.board.ui.LiveInkLayer
import org.abdat.syncboard.board.ui.rememberViewportState
import org.abdat.syncboard.designsystem.adaptive.LayoutMode
import org.abdat.syncboard.designsystem.adaptive.LocalLayoutMode
import org.abdat.syncboard.designsystem.components.ButtonStyle
import org.abdat.syncboard.designsystem.components.FloatingSurface
import org.abdat.syncboard.designsystem.components.SbButton
import org.abdat.syncboard.designsystem.components.SbIconButton
import org.abdat.syncboard.designsystem.components.SbSwitch
import org.abdat.syncboard.designsystem.components.SbTextField
import org.abdat.syncboard.designsystem.components.SwitchRow
import org.abdat.syncboard.designsystem.icons.SbIcon
import org.abdat.syncboard.designsystem.icons.SbIcons
import org.abdat.syncboard.designsystem.theme.Elevation
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme
import org.abdat.syncboard.game.domain.GameLimits
import org.abdat.syncboard.game.domain.RankedScore
import org.abdat.syncboard.game.presentation.DeckOptionUi
import org.abdat.syncboard.game.presentation.FeedLineUi
import org.abdat.syncboard.game.presentation.GameAction
import org.abdat.syncboard.game.presentation.GameTool
import org.abdat.syncboard.game.presentation.GameUiState
import org.abdat.syncboard.game.presentation.GameViewModel
import org.abdat.syncboard.game.presentation.ScoreLineUi
import org.abdat.syncboard.kernel.InkColor
import org.abdat.syncboard.session.domain.GameMessage
import org.abdat.syncboard.session.domain.GamePhase
import org.abdat.syncboard.session.domain.ObjectPicture
import org.abdat.syncboard.session.domain.RevealInfo
import org.abdat.syncboard.session.domain.RoundOutcome

@Composable
fun GameScreen(viewModel: GameViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    KeepScreenOn(enabled = state.isHost)

    NavigationBackHandler(
        rememberNavigationEventState(NavigationEventInfo.None),
        onBackCompleted = { viewModel.onAction(GameAction.Back) },
    )

    GameScreenContent(
        state = state,
        onAction = viewModel::onAction,
        modifier = Modifier.fillMaxSize(),
    )
}

@Composable
fun GameScreenContent(
    state: GameUiState,
    onAction: (GameAction) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    val layoutMode = LocalLayoutMode.current
    val expanded = layoutMode == LayoutMode.Expanded

    // Full-screen states for students when ended or removed
    if (state.isEnded || state.isRemoved) {
        FullScreenNotice(
            title = if (state.isRemoved) "Removed from game" else "Game ended",
            body = if (state.isRemoved) "The host removed you from the game." else "The game has ended.",
            buttonText = "Back to Home",
            onClick = { onAction(GameAction.BackToHome) },
        )
        return
    }

    Column(modifier.background(colors.canvas)) {
        // Reconnecting banner
        if (state.isReconnecting) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .background(colors.warning)
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                    .padding(vertical = spacing.xs),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "Reconnecting to game…",
                    style = SyncBoardTheme.typography.caption,
                    color = colors.onPrimary,
                )
            }
        }

        // Top bar
        GameTopBar(state, onAction, expanded)

        // Collapsible score strip for Compact layout
        if (!expanded && state.phase != GamePhase.Lobby && state.phase != GamePhase.Podium) {
            AnimatedVisibility(visible = state.isScoreStripExpanded) {
                CompactScoreStrip(state.scores)
            }
        }

        // Main layout: Expanded = horizontal split (Canvas on left, 320dp side panel on right)
        // Compact = vertical stack (Canvas in center, feed & guess at bottom)
        if (expanded) {
            Row(Modifier.weight(1f).fillMaxWidth()) {
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                    GameCanvasArea(state, onAction)
                }
                Box(
                    Modifier
                        .width(320.dp)
                        .fillMaxHeight()
                        .background(colors.surface)
                        .border(1.dp, colors.outline)
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.End))
                        .imePadding()
                ) {
                    ExpandedSidePanel(state, onAction)
                }
            }
        } else {
            Column(Modifier.weight(1f).fillMaxWidth()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    GameCanvasArea(state, onAction)
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .background(colors.surface)
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                        .imePadding()
                        .height(220.dp)
                ) {
                    CompactBottomPanel(state, onAction)
                }
            }
        }
    }

    // Dialogs
    if (state.isLeaveConfirmationOpen) {
        LeaveGameDialog(onAction)
    }
    if (state.isEndGameConfirmationOpen) {
        EndGameDialog(onAction)
    }
    state.removeConfirmation?.let { player ->
        RemovePlayerDialog(player, onAction)
    }
}

// region Top Bar

@Composable
private fun GameTopBar(
    state: GameUiState,
    onAction: (GameAction) -> Unit,
    expanded: Boolean,
) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    val topSides = if (state.isReconnecting) {
        WindowInsetsSides.Horizontal
    } else {
        WindowInsetsSides.Top + WindowInsetsSides.Horizontal
    }
    Row(
        Modifier
            .fillMaxWidth()
            .background(colors.surface)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(topSides))
            .height(56.dp)
            .padding(horizontal = spacing.screenHorizontal),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.itemGap)) {
            SbIconButton(SbIcons.Back, "Back", { onAction(GameAction.Back) })
            Column {
                Text(
                    state.sessionName.ifEmpty { "Draw & Guess" },
                    style = SyncBoardTheme.typography.title,
                )
                if (state.phase != GamePhase.Lobby && state.phase != GamePhase.Podium) {
                    Text(
                        "Round ${state.currentRound} of ${state.totalRounds}",
                        style = SyncBoardTheme.typography.caption,
                        color = colors.onSurfaceMuted,
                    )
                }
            }
        }

        // Countdown & Hint / Word
        if (state.phase == GamePhase.Choosing) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.lg)) {
                state.remainingMillis?.let { ms ->
                    val sec = (ms / 1000).coerceAtLeast(0)
                    Text(
                        "${sec}s",
                        style = SyncBoardTheme.typography.mono.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold),
                        color = if (sec <= 5) colors.error else colors.primary,
                    )
                }
                Text("Choosing word…", style = SyncBoardTheme.typography.title, color = colors.onSurfaceMuted)
            }
        } else if (state.phase == GamePhase.Round) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.lg)) {
                state.remainingMillis?.let { ms ->
                    val sec = (ms / 1000).coerceAtLeast(0)
                    Text(
                        "${sec}s",
                        style = SyncBoardTheme.typography.mono.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold),
                        color = if (sec <= 10) colors.error else colors.onSurface,
                    )
                }
                if (state.isDrawer) {
                    state.secret?.let { s ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.inlineGap)) {
                            PictureView(s.picture, size = 20.dp)
                            Text(s.name, style = SyncBoardTheme.typography.title, color = colors.primary)
                        }
                    }
                } else {
                    state.hint?.let { h ->
                        Text(
                            h,
                            style = SyncBoardTheme.typography.mono.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold),
                            color = colors.onSurface,
                        )
                    }
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.inlineGap)) {
            if (!expanded && state.phase != GamePhase.Lobby && state.phase != GamePhase.Podium) {
                SbIconButton(
                    SbIcons.Users,
                    "Scoreboard",
                    { onAction(GameAction.ToggleScoreStrip) },
                )
            }
            if (state.isHost && (state.phase == GamePhase.Round || state.phase == GamePhase.Choosing)) {
                SbButton("Skip", { onAction(GameAction.SkipRound) }, style = ButtonStyle.Tonal)
            }
            if (state.isHost) {
                SbButton("End game", { onAction(GameAction.Back) }, style = ButtonStyle.Danger)
            } else {
                SbButton("Leave", { onAction(GameAction.Back) }, style = ButtonStyle.Ghost)
            }
        }
    }
}

// endregion

// region Canvas Area

@Composable
private fun GameCanvasArea(
    state: GameUiState,
    onAction: (GameAction) -> Unit,
) {
    val viewport = rememberViewportState()
    val tool = if (state.isDrawer) {
        if (state.activeTool == GameTool.Pen) Tool.Pen else Tool.Eraser
    } else {
        Tool.Select
    }
    val toolOptions = remember(state.penInk, state.penWidth) {
        ToolOptions(
            penKind = PenKind.Pen,
            ink = state.penInk,
            width = state.penWidth,
            eraserWidth = state.penWidth,
        )
    }

    Box(Modifier.fillMaxSize()) {
        // Fixed 1000x1000 board canvas
        BoardCanvas(
            items = state.items,
            viewport = viewport,
            tool = tool,
            options = toolOptions,
            canEdit = state.isDrawer && state.phase == GamePhase.Round,
            isPanOverride = { false },
            callbacks = CanvasCallbacks(
                onStroke = { onAction(GameAction.StrokeDrawn(it)) },
                onShape = { _, _ -> },
                onErase = { path, radius -> onAction(GameAction.Erase(path, radius)) },
                onTap = { _, _ -> },
                onSecondaryClick = {},
                onGestureStart = {},
                onGestureEnd = {},
                onStrokeProgress = { points, isStart -> onAction(GameAction.StrokeProgress(isStart, points)) },
            ),
            modifier = Modifier.fillMaxSize(),
            viewportLocked = true,
        )

        // Live strokes layer
        LiveInkLayer(
            strokes = rememberUpdatedState(state.liveStrokes),
            viewport = viewport,
            modifier = Modifier.fillMaxSize(),
        )

        // Fixed frame overlay (1000x1000 with muted border)
        FrameOverlay(viewport = viewport)

        // Drawer overlay (Object Card + Tools)
        if (state.phase == GamePhase.Round && state.isDrawer) {
            DrawerOverlays(state, onAction)
        }

        // Phase specific overlays
        when (state.phase) {
            GamePhase.Lobby -> LobbyOverlay(state, onAction)
            GamePhase.Choosing -> {
                if (state.canChooseWord) {
                    WordSelectionModal(
                        input = state.customWordInput,
                        remainingMillis = state.remainingMillis,
                        onInputChanged = { onAction(GameAction.CustomWordInputChanged(it)) },
                        onSubmit = { onAction(GameAction.SubmitCustomWord) },
                    )
                } else {
                    GuesserWaitingOverlay(
                        drawerName = state.drawerName,
                        remainingMillis = state.remainingMillis,
                    )
                }
            }
            GamePhase.Reveal -> RevealOverlay(state.reveal)
            GamePhase.Podium -> PodiumOverlay(state, onAction)
            else -> Unit
        }
    }
}

@Composable
private fun DrawerOverlays(
    state: GameUiState,
    onAction: (GameAction) -> Unit,
) {
    val spacing = SyncBoardTheme.spacing
    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
        // Object card at top-left
        state.secret?.let { secret ->
            FloatingSurface(
                Modifier.padding(spacing.chromeInset).align(Alignment.TopStart),
                shape = SyncBoardTheme.shapes.lg,
                level = Elevation.Overlay,
            ) {
                if (state.isObjectCardCollapsed) {
                    Row(
                        Modifier.clickable { onAction(GameAction.ToggleObjectCardCollapse) }.padding(horizontal = spacing.md, vertical = spacing.xs),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.inlineGap),
                    ) {
                        PictureView(secret.picture, size = 20.dp)
                        Text(secret.name, style = SyncBoardTheme.typography.label)
                    }
                } else {
                    Column(
                        Modifier.clickable { onAction(GameAction.ToggleObjectCardCollapse) }.padding(spacing.cardPadding),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(spacing.sm),
                    ) {
                        PictureView(secret.picture, size = 48.dp)
                        Text(secret.name, style = SyncBoardTheme.typography.title, fontWeight = FontWeight.Bold)
                        Text(
                            "Draw it — no letters or numbers",
                            style = SyncBoardTheme.typography.caption,
                            color = SyncBoardTheme.colors.onSurfaceMuted,
                        )
                    }
                }
            }
        }

        // Tools bar at bottom-center
        FloatingSurface(
            Modifier.padding(spacing.chromeInset).align(Alignment.BottomCenter),
            shape = SyncBoardTheme.shapes.pill,
            level = Elevation.Overlay,
        ) {
            Row(
                Modifier.padding(horizontal = spacing.md, vertical = spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.inlineGap),
            ) {
                // Pen button
                SbIconButton(
                    SbIcons.Pen,
                    "Pen",
                    { onAction(GameAction.SelectTool(GameTool.Pen)) },
                    selected = state.activeTool == GameTool.Pen,
                )

                // 6 Inks
                InkColor.entries.forEach { ink ->
                    InkDot(
                        ink = ink,
                        isSelected = state.penInk == ink,
                        onClick = { onAction(GameAction.SetInk(ink)) },
                    )
                }

                Spacer(Modifier.width(spacing.xs))

                // 3 Widths: Thin, Medium, Bold
                listOf(StrokeWidth.Thin, StrokeWidth.Medium, StrokeWidth.Bold).forEach { width ->
                    WidthDot(
                        width = width,
                        isSelected = state.penWidth == width,
                        onClick = { onAction(GameAction.SetStrokeWidth(width)) },
                    )
                }

                Spacer(Modifier.width(spacing.xs))

                // Eraser button
                SbIconButton(
                    SbIcons.Eraser,
                    "Eraser",
                    { onAction(GameAction.SelectTool(GameTool.Eraser)) },
                    selected = state.activeTool == GameTool.Eraser,
                )

                // Undo button
                SbIconButton(
                    SbIcons.Undo,
                    "Undo",
                    { onAction(GameAction.Undo) },
                    enabled = state.canUndo,
                )

                // Clear button
                SbButton(
                    "Clear",
                    { onAction(GameAction.RequestClear) },
                    style = ButtonStyle.Ghost,
                    enabled = state.canClear,
                )
            }
        }
    }
}

@Composable
private fun InkDot(ink: InkColor, isSelected: Boolean, onClick: () -> Unit) {
    val color = when (ink) {
        InkColor.Black -> Color.Black
        InkColor.Red -> Color(0xFFD32F2F)
        InkColor.Blue -> Color(0xFF1976D2)
        InkColor.Green -> Color(0xFF388E3C)
        InkColor.Purple -> Color(0xFF7B1FA2)
        InkColor.Amber -> Color(0xFFFFA000)
    }
    Box(
        Modifier
            .size(24.dp)
            .clip(CircleShape)
            .background(color)
            .clickable(onClick = onClick)
            .then(if (isSelected) Modifier.border(2.dp, SyncBoardTheme.colors.primary, CircleShape) else Modifier)
    )
}

@Composable
private fun WidthDot(width: StrokeWidth, isSelected: Boolean, onClick: () -> Unit) {
    val dotSize = when (width) {
        StrokeWidth.Thin -> 6.dp
        StrokeWidth.Medium -> 10.dp
        StrokeWidth.Bold -> 14.dp
        else -> 8.dp
    }
    Box(
        Modifier
            .size(24.dp)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(dotSize)
                .clip(CircleShape)
                .background(if (isSelected) SyncBoardTheme.colors.primary else SyncBoardTheme.colors.onSurfaceMuted)
        )
    }
}

@Composable
private fun PictureView(picture: ObjectPicture?, size: androidx.compose.ui.unit.Dp) {
    when (picture) {
        is ObjectPicture.Emoji -> {
            Text(picture.text, fontSize = (size.value * 0.8f).sp)
        }
        is ObjectPicture.Asset -> {
            SbIcon(SbIcons.Image, "Image", size = size)
        }
        null -> {
            SbIcon(SbIcons.Cube, "Object", size = size)
        }
    }
}

// endregion

// region Overlays (Lobby, Reveal, Podium)

@Composable
private fun LobbyOverlay(
    state: GameUiState,
    onAction: (GameAction) -> Unit,
) {
    val spacing = SyncBoardTheme.spacing
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.5f))
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
        contentAlignment = Alignment.Center,
    ) {
        FloatingSurface(
            Modifier.padding(spacing.dialogPadding).width(500.dp),
            shape = SyncBoardTheme.shapes.xl,
            level = Elevation.Overlay,
        ) {
            Column(Modifier.padding(spacing.dialogPadding), verticalArrangement = Arrangement.spacedBy(spacing.lg)) {
                Text("Draw & Guess Lobby", style = SyncBoardTheme.typography.title)

                if (state.isHost) {
                    // Host Controls: Rounds, Seconds, Deck, HostPlays
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Rounds: ${state.settingsRounds}", style = SyncBoardTheme.typography.body)
                        Row(horizontalArrangement = Arrangement.spacedBy(spacing.inlineGap)) {
                            SbButton("-", { onAction(GameAction.SetRounds((state.settingsRounds - 1).coerceAtLeast(1))) }, style = ButtonStyle.Tonal)
                            SbButton("+", { onAction(GameAction.SetRounds((state.settingsRounds + 1).coerceAtMost(GameLimits.MAX_ROUNDS))) }, style = ButtonStyle.Tonal)
                        }
                    }

                    // Time per round
                    Text("Time per round", style = SyncBoardTheme.typography.label)
                    Row(horizontalArrangement = Arrangement.spacedBy(spacing.inlineGap)) {
                        listOf(30, 60, 90, 120).forEach { s ->
                            SbButton(
                                "${s}s",
                                { onAction(GameAction.SetSeconds(s)) },
                                style = if (state.settingsSeconds == s) ButtonStyle.Primary else ButtonStyle.Tonal,
                            )
                        }
                    }

                    // Drawer's choice toggle
                    SwitchRow(
                        title = "Drawer's Choice (Custom Words)",
                        subtitle = "Active drawer types a secret word instead of choosing from a deck",
                        checked = state.settingsCustomWords,
                        onCheckedChange = { onAction(GameAction.SetCustomWords(it)) },
                    )

                    // Deck selector
                    if (!state.settingsCustomWords) {
                        Text("Deck", style = SyncBoardTheme.typography.label)
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(spacing.inlineGap),
                        ) {
                            state.availableDecks.forEach { deck ->
                                SbButton(
                                    "${deck.name} (${deck.objectCount})",
                                    { onAction(GameAction.SetDeck(deck.id)) },
                                    style = if (state.settingsDeckId == deck.id) ButtonStyle.Primary else ButtonStyle.Tonal,
                                )
                            }
                        }
                    } else {
                        Text("Deck", style = SyncBoardTheme.typography.label)
                        Text(
                            "Custom words per round (no deck used)",
                            style = SyncBoardTheme.typography.bodySmall,
                            color = SyncBoardTheme.colors.onSurfaceMuted,
                        )
                    }

                    // "I play too"
                    SwitchRow(
                        title = "I play too",
                        subtitle = "Include host in drawing and guessing turns",
                        checked = state.settingsHostPlays,
                        onCheckedChange = { onAction(GameAction.SetHostPlays(it)) },
                    )

                    // QR code / Address if available
                    state.joinLink?.let { link ->
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            JoinQrCode(link, state.sessionName, false)
                        }
                    }

                    // Start Game Button
                    Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                        SbButton(
                            "Start game",
                            { onAction(GameAction.StartGame) },
                            enabled = state.canStart,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        state.startDisabledReason?.let { reason ->
                            Text(
                                reason,
                                style = SyncBoardTheme.typography.caption,
                                color = SyncBoardTheme.colors.onSurfaceMuted,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                } else {
                    // Student read-only view
                    Text("Waiting for host to start…", style = SyncBoardTheme.typography.body)
                    val modeLabel = if (state.settingsCustomWords) "Drawer's Choice" else "Deck"
                    Text("Rounds: ${state.settingsRounds} · Time: ${state.settingsSeconds}s · Mode: $modeLabel", style = SyncBoardTheme.typography.bodySmall, color = SyncBoardTheme.colors.onSurfaceMuted)
                }

                // Players in lobby
                Text("Players (${state.scores.size})", style = SyncBoardTheme.typography.label)
                LazyColumn(Modifier.fillMaxWidth().height(120.dp), verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                    items(state.scores) { score ->
                        Row(Modifier.fillMaxWidth().padding(vertical = spacing.xs), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(score.name, style = SyncBoardTheme.typography.body)
                            if (score.isLocal) Text("(You)", style = SyncBoardTheme.typography.caption, color = SyncBoardTheme.colors.primary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WordSelectionModal(
    input: String,
    remainingMillis: Long?,
    onInputChanged: (String) -> Unit,
    onSubmit: () -> Unit,
) {
    val layoutMode = LocalLayoutMode.current
    val isExpanded = layoutMode == LayoutMode.Expanded
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    val trimmed = input.trim()
    val isValid = trimmed.length in GameLimits.MIN_CUSTOM_WORD_LENGTH..GameLimits.MAX_CUSTOM_WORD_LENGTH
    val sec = ((remainingMillis ?: 15_000L) / 1000).coerceAtLeast(0)

    val contentAlignment = if (isExpanded) Alignment.Center else Alignment.BottomCenter
    val surfaceModifier = if (isExpanded) {
        Modifier.padding(spacing.dialogPadding).width(440.dp)
    } else {
        Modifier.fillMaxWidth().padding(horizontal = spacing.screenHorizontal, vertical = spacing.dialogPadding)
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.5f))
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
            .imePadding(),
        contentAlignment = contentAlignment,
    ) {
        FloatingSurface(
            modifier = surfaceModifier,
            shape = SyncBoardTheme.shapes.xl,
            level = Elevation.Overlay,
        ) {
            Column(
                Modifier.padding(spacing.dialogPadding),
                verticalArrangement = Arrangement.spacedBy(spacing.lg),
            ) {
                // Header with title and countdown timer chip
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("You're Drawing!", style = SyncBoardTheme.typography.title, fontWeight = FontWeight.Bold)
                        Text(
                            "Choose a secret word for others to guess",
                            style = SyncBoardTheme.typography.bodySmall,
                            color = colors.onSurfaceMuted,
                        )
                    }
                    Spacer(Modifier.width(spacing.inlineGap))
                    Box(
                        Modifier
                            .clip(SyncBoardTheme.shapes.pill)
                            .background(if (sec <= 5) colors.errorContainer else colors.primaryContainer)
                            .padding(horizontal = spacing.md, vertical = spacing.xs),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "${sec}s",
                            style = SyncBoardTheme.typography.mono.copy(fontWeight = FontWeight.Bold, fontSize = 16.sp),
                            color = if (sec <= 5) colors.error else colors.primary,
                        )
                    }
                }

                // Text field
                Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                    SbTextField(
                        value = input,
                        onValueChange = {
                            if (it.length <= GameLimits.MAX_CUSTOM_WORD_LENGTH && !it.contains('\n')) {
                                onInputChanged(it)
                            }
                        },
                        placeholder = "Type secret word (2–30 letters)...",
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { if (isValid) onSubmit() }),
                    )
                    // Live character counter
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            if (input.isNotEmpty() && trimmed.length < GameLimits.MIN_CUSTOM_WORD_LENGTH) "Min 2 characters" else "",
                            style = SyncBoardTheme.typography.caption,
                            color = colors.error,
                        )
                        Text(
                            "${input.length}/${GameLimits.MAX_CUSTOM_WORD_LENGTH}",
                            style = SyncBoardTheme.typography.caption,
                            color = if (input.length > GameLimits.MAX_CUSTOM_WORD_LENGTH) colors.error else colors.onSurfaceMuted,
                        )
                    }
                }

                // Submit button
                SbButton(
                    "Start Drawing",
                    onClick = onSubmit,
                    enabled = isValid,
                    modifier = Modifier.fillMaxWidth(),
                    style = ButtonStyle.Primary,
                )
            }
        }
    }
}

@Composable
private fun GuesserWaitingOverlay(
    drawerName: String,
    remainingMillis: Long?,
) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    val sec = ((remainingMillis ?: 15_000L) / 1000).coerceAtLeast(0)

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.4f))
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
        contentAlignment = Alignment.Center,
    ) {
        FloatingSurface(
            Modifier.padding(spacing.dialogPadding).width(380.dp),
            shape = SyncBoardTheme.shapes.xl,
            level = Elevation.Overlay,
        ) {
            Column(
                Modifier.padding(spacing.dialogPadding),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(spacing.lg),
            ) {
                Box(
                    Modifier
                        .clip(SyncBoardTheme.shapes.pill)
                        .background(if (sec <= 5) colors.errorContainer else colors.primaryContainer)
                        .padding(horizontal = spacing.lg, vertical = spacing.xs),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "${sec}s",
                        style = SyncBoardTheme.typography.mono.copy(fontWeight = FontWeight.Bold, fontSize = 20.sp),
                        color = if (sec <= 5) colors.error else colors.primary,
                    )
                }

                Text(
                    "$drawerName is choosing a word…",
                    style = SyncBoardTheme.typography.title,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )

                Text(
                    "Get ready to guess as soon as they start drawing!",
                    style = SyncBoardTheme.typography.bodySmall,
                    color = colors.onSurfaceMuted,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun RevealOverlay(reveal: RevealInfo?) {
    if (reveal == null) return
    val spacing = SyncBoardTheme.spacing
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.4f))
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
        contentAlignment = Alignment.Center,
    ) {
        FloatingSurface(
            Modifier.padding(spacing.dialogPadding).width(360.dp),
            shape = SyncBoardTheme.shapes.xl,
            level = Elevation.Overlay,
        ) {
            Column(
                Modifier.padding(spacing.dialogPadding),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(spacing.itemGap),
            ) {
                Text("It was:", style = SyncBoardTheme.typography.caption, color = SyncBoardTheme.colors.onSurfaceMuted)
                PictureView(reveal.picture, size = 64.dp)
                Text(reveal.name, style = SyncBoardTheme.typography.title, fontWeight = FontWeight.Bold)

                val outcomeText = when (reveal.outcome) {
                    RoundOutcome.Guessed -> "Guessed it! +${reveal.points ?: 50} pts"
                    RoundOutcome.Timeout -> "Nobody guessed it"
                    RoundOutcome.Skipped -> "Skipped"
                    RoundOutcome.DrawerLeft -> "Drawer left"
                }
                Text(outcomeText, style = SyncBoardTheme.typography.body)
            }
        }
    }
}

@Composable
private fun PodiumOverlay(
    state: GameUiState,
    onAction: (GameAction) -> Unit,
) {
    val spacing = SyncBoardTheme.spacing
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.6f))
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
        contentAlignment = Alignment.Center,
    ) {
        FloatingSurface(
            Modifier.padding(spacing.dialogPadding).width(440.dp),
            shape = SyncBoardTheme.shapes.xl,
            level = Elevation.Overlay,
        ) {
            Column(
                Modifier.padding(spacing.dialogPadding),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(spacing.lg),
            ) {
                Text("Game Over!", style = SyncBoardTheme.typography.title, fontWeight = FontWeight.Bold)

                // Top 3 Podium Steps
                val top3 = state.podiumScores.take(3)
                Row(
                    Modifier.fillMaxWidth().height(140.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.Bottom,
                ) {
                    if (top3.size > 1) PodiumStep(rank = 2, score = top3[1], height = 100.dp)
                    if (top3.isNotEmpty()) PodiumStep(rank = 1, score = top3[0], height = 130.dp)
                    if (top3.size > 2) PodiumStep(rank = 3, score = top3[2], height = 80.dp)
                }

                // Full Rankings list
                LazyColumn(Modifier.fillMaxWidth().height(140.dp), verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                    items(state.podiumScores) { score ->
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = spacing.sm, vertical = spacing.xxs),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("${score.rank}. ${score.name.value}", style = SyncBoardTheme.typography.body)
                            Text("${score.points} pts", style = SyncBoardTheme.typography.mono)
                        }
                    }
                }

                // Controls
                Row(horizontalArrangement = Arrangement.spacedBy(spacing.itemGap)) {
                    if (state.isHost) {
                        SbButton("Play again", { onAction(GameAction.PlayAgain) }, style = ButtonStyle.Primary)
                        SbButton("End game", { onAction(GameAction.Back) }, style = ButtonStyle.Danger)
                    } else {
                        SbButton("Leave", { onAction(GameAction.Back) }, style = ButtonStyle.Ghost)
                    }
                }
            }
        }
    }
}

@Composable
private fun PodiumStep(rank: Int, score: RankedScore, height: androidx.compose.ui.unit.Dp) {
    val colors = SyncBoardTheme.colors
    val stepColor = when (rank) {
        1 -> Color(0xFFFFD700)
        2 -> Color(0xFFC0C0C0)
        else -> Color(0xFFCD7F32)
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(score.name.value, style = SyncBoardTheme.typography.caption, fontWeight = FontWeight.Bold)
        Text("${score.points}p", style = SyncBoardTheme.typography.caption)
        Box(
            Modifier
                .width(80.dp)
                .height(height)
                .clip(SyncBoardTheme.shapes.md)
                .background(stepColor),
            contentAlignment = Alignment.Center,
        ) {
            Text("$rank", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color.Black)
        }
    }
}

// endregion

// region Panels (Scoreboard, Feed, Guess Field)

@Composable
private fun ExpandedSidePanel(
    state: GameUiState,
    onAction: (GameAction) -> Unit,
) {
    val spacing = SyncBoardTheme.spacing
    Column(Modifier.fillMaxSize()) {
        // Scoreboard at top
        Text(
            "Scoreboard",
            style = SyncBoardTheme.typography.label,
            modifier = Modifier.padding(spacing.md),
        )
        LazyColumn(Modifier.fillMaxWidth().weight(1f).padding(horizontal = spacing.md), verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            items(state.scores) { score ->
                ScoreRow(score, onAction)
            }
        }

        // Feed in middle
        Text(
            "Chat & Guesses",
            style = SyncBoardTheme.typography.label,
            modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.xs),
        )
        FeedArea(state.feed, Modifier.fillMaxWidth().weight(1.5f).padding(horizontal = spacing.md))

        // Guess input at bottom
        GuessInput(state, onAction, Modifier.fillMaxWidth().padding(spacing.md))
    }
}

@Composable
private fun CompactBottomPanel(
    state: GameUiState,
    onAction: (GameAction) -> Unit,
) {
    val spacing = SyncBoardTheme.spacing
    Column(Modifier.fillMaxSize().padding(spacing.sm)) {
        FeedArea(state.feed, Modifier.weight(1f).fillMaxWidth())
        GuessInput(state, onAction, Modifier.fillMaxWidth().padding(top = spacing.sm))
    }
}

@Composable
private fun CompactScoreStrip(scores: List<ScoreLineUi>) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    Row(
        Modifier
            .fillMaxWidth()
            .background(colors.surfaceVariant)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
            .padding(horizontal = spacing.md, vertical = spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        scores.forEach { score ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                if (score.isDrawer) SbIcon(SbIcons.Pen, "Drawer", size = 12.dp)
                Text(
                    "${score.name}: ${score.points}",
                    style = SyncBoardTheme.typography.caption.copy(fontWeight = if (score.isLocal) FontWeight.Bold else FontWeight.Normal),
                    color = if (score.isOffline) colors.onSurfaceMuted.copy(alpha = 0.5f) else colors.onSurface,
                )
            }
        }
    }
}

@Composable
private fun ScoreRow(score: ScoreLineUi, onAction: (GameAction) -> Unit) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    Row(
        Modifier
            .fillMaxWidth()
            .clip(SyncBoardTheme.shapes.sm)
            .background(if (score.isLocal) colors.primaryContainer.copy(alpha = 0.3f) else Color.Transparent)
            .padding(horizontal = spacing.sm, vertical = spacing.xs),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.inlineGap)) {
            if (score.isDrawer) {
                SbIcon(SbIcons.Pen, "Drawing", tint = colors.primary, size = 14.dp)
            }
            Text(
                score.name,
                style = SyncBoardTheme.typography.bodySmall.copy(fontWeight = if (score.isLocal) FontWeight.Bold else FontWeight.Normal),
                color = if (score.isOffline) colors.onSurfaceMuted.copy(alpha = 0.5f) else colors.onSurface,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.inlineGap)) {
            Text("${score.points} pts", style = SyncBoardTheme.typography.mono)
            if (score.canRemove) {
                SbIconButton(SbIcons.Delete, "Remove", { onAction(GameAction.RequestRemovePlayer(score.peerId)) }, size = 16.dp)
            }
        }
    }
}

@Composable
private fun FeedArea(feed: List<FeedLineUi>, modifier: Modifier = Modifier) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    LazyColumn(modifier, verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
        items(feed) { line ->
            val textColor = when {
                line.isClose -> colors.warning
                line.isSystem -> colors.onSurfaceMuted
                else -> colors.onSurface
            }
            Text(
                line.text,
                style = SyncBoardTheme.typography.bodySmall.copy(
                    fontWeight = if (line.isClose) FontWeight.Bold else FontWeight.Normal,
                ),
                color = textColor,
            )
        }
    }
}

@Composable
private fun GuessInput(
    state: GameUiState,
    onAction: (GameAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state.isDrawer) return
    val spacing = SyncBoardTheme.spacing

    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.inlineGap)) {
        SbTextField(
            value = state.guessText,
            onValueChange = { onAction(GameAction.GuessTextChanged(it)) },
            placeholder = if (state.isGuessFieldEnabled) "Type your guess…" else "Guessing paused",
            singleLine = true,
            modifier = Modifier.weight(1f),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { onAction(GameAction.SendGuess) }),
        )
        SbButton(
            "Send",
            { onAction(GameAction.SendGuess) },
            enabled = state.isGuessFieldEnabled && state.guessText.isNotBlank(),
        )
    }
}

// endregion

// region Dialogs & Full-Screen Notices

@Composable
private fun FullScreenNotice(
    title: String,
    body: String,
    buttonText: String,
    onClick: () -> Unit,
) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    Box(
        Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(spacing.dialogPadding),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(spacing.lg)) {
            Text(title, style = SyncBoardTheme.typography.title, fontWeight = FontWeight.Bold)
            Text(body, style = SyncBoardTheme.typography.body, color = colors.onSurfaceMuted, textAlign = TextAlign.Center)
            SbButton(buttonText, onClick, style = ButtonStyle.Primary)
        }
    }
}

@Composable
private fun LeaveGameDialog(onAction: (GameAction) -> Unit) {
    AlertDialog(
        onDismissRequest = { onAction(GameAction.DismissLeaveConfirmation) },
        title = { Text("Leave game?", style = SyncBoardTheme.typography.title) },
        text = { Text("You will leave the ongoing game.", style = SyncBoardTheme.typography.body) },
        confirmButton = { SbButton("Leave", { onAction(GameAction.ConfirmLeave) }, style = ButtonStyle.Danger) },
        dismissButton = { SbButton("Cancel", { onAction(GameAction.DismissLeaveConfirmation) }, style = ButtonStyle.Ghost) },
        containerColor = SyncBoardTheme.colors.surface,
        shape = SyncBoardTheme.shapes.xl,
    )
}

@Composable
private fun EndGameDialog(onAction: (GameAction) -> Unit) {
    AlertDialog(
        onDismissRequest = { onAction(GameAction.DismissEndGameConfirmation) },
        title = { Text("End game?", style = SyncBoardTheme.typography.title) },
        text = { Text("The game session will end for all connected players.", style = SyncBoardTheme.typography.body) },
        confirmButton = { SbButton("End game", { onAction(GameAction.ConfirmEndGame) }, style = ButtonStyle.Danger) },
        dismissButton = { SbButton("Cancel", { onAction(GameAction.DismissEndGameConfirmation) }, style = ButtonStyle.Ghost) },
        containerColor = SyncBoardTheme.colors.surface,
        shape = SyncBoardTheme.shapes.xl,
    )
}

@Composable
private fun RemovePlayerDialog(player: ScoreLineUi, onAction: (GameAction) -> Unit) {
    AlertDialog(
        onDismissRequest = { onAction(GameAction.DismissRemoveConfirmation) },
        title = { Text("Remove ${player.name}?", style = SyncBoardTheme.typography.title) },
        text = { Text("They will be disconnected from the game session.", style = SyncBoardTheme.typography.body) },
        confirmButton = { SbButton("Remove", { onAction(GameAction.ConfirmRemovePlayer) }, style = ButtonStyle.Danger) },
        dismissButton = { SbButton("Cancel", { onAction(GameAction.DismissRemoveConfirmation) }, style = ButtonStyle.Ghost) },
        containerColor = SyncBoardTheme.colors.surface,
        shape = SyncBoardTheme.shapes.xl,
    )
}

// endregion

// region Previews

private fun sampleHostLobbyState() = GameUiState(
    sessionId = SessionId("game-1"),
    boardId = BoardId("board-1"),
    sessionName = "Draw & Guess Party",
    phase = GamePhase.Lobby,
    role = SessionRole.Host,
    isHost = true,
    availableDecks = persistentListOf(
        DeckOptionUi("builtin-fr", "French Common", 100, true),
        DeckOptionUi("builtin-en", "English Common", 100, true),
    ),
    settingsRounds = 5,
    settingsSeconds = 60,
    settingsDeckId = "builtin-fr",
    settingsHostPlays = true,
    canStart = true,
    scores = persistentListOf(
        ScoreLineUi(PeerId("host"), "Marie (Host)", 0, isLocal = true),
        ScoreLineUi(PeerId("p1"), "Karim", 0),
    ),
    joinLink = "syncboard://join?host=192.168.1.42&port=8080",
)

private fun sampleStudentLobbyState() = GameUiState(
    sessionId = SessionId("game-1"),
    boardId = BoardId("board-1"),
    sessionName = "Draw & Guess Party",
    phase = GamePhase.Lobby,
    role = SessionRole.Student,
    isHost = false,
    settingsRounds = 5,
    settingsSeconds = 60,
    settingsDeckId = "builtin-fr",
    scores = persistentListOf(
        ScoreLineUi(PeerId("host"), "Marie (Host)", 0),
        ScoreLineUi(PeerId("p1"), "Karim", 0, isLocal = true),
    ),
)

private fun sampleDrawerRoundState() = GameUiState(
    sessionId = SessionId("game-1"),
    boardId = BoardId("board-1"),
    sessionName = "Draw & Guess Party",
    phase = GamePhase.Round,
    role = SessionRole.Student,
    isDrawer = true,
    secret = GameMessage.Secret(1, "Elephant", ObjectPicture.Emoji("🐘")),
    currentRound = 2,
    totalRounds = 5,
    remainingMillis = 42_000L,
    scores = persistentListOf(
        ScoreLineUi(PeerId("p1"), "Karim", 120, isDrawer = true, isLocal = true),
        ScoreLineUi(PeerId("host"), "Marie", 80),
        ScoreLineUi(PeerId("p2"), "Sara", 50),
    ),
    feed = persistentListOf(
        FeedLineUi("Sara is guessing…", isClose = false, isSystem = true),
    ),
)

private fun sampleGuesserRoundState() = GameUiState(
    sessionId = SessionId("game-1"),
    boardId = BoardId("board-1"),
    sessionName = "Draw & Guess Party",
    phase = GamePhase.Round,
    role = SessionRole.Student,
    isDrawer = false,
    hint = "E _ _ _ _ _ _ _",
    currentRound = 2,
    totalRounds = 5,
    remainingMillis = 35_000L,
    guessText = "Elephnt",
    isGuessFieldEnabled = true,
    scores = persistentListOf(
        ScoreLineUi(PeerId("p1"), "Karim", 120, isDrawer = true),
        ScoreLineUi(PeerId("host"), "Marie", 80),
        ScoreLineUi(PeerId("p2"), "Sara", 50, isLocal = true),
    ),
    feed = persistentListOf(
        FeedLineUi("Sara: Elephnt", isClose = false, isSystem = false),
        FeedLineUi("Elephnt is close!", isClose = true, isSystem = false),
    ),
)

private fun sampleRevealState() = GameUiState(
    sessionId = SessionId("game-1"),
    boardId = BoardId("board-1"),
    sessionName = "Draw & Guess Party",
    phase = GamePhase.Reveal,
    role = SessionRole.Student,
    currentRound = 2,
    totalRounds = 5,
    reveal = RevealInfo(
        name = "elephant",
        picture = ObjectPicture.Emoji("🐘"),
        outcome = RoundOutcome.Guessed,
        guesser = PeerId("p2"),
        points = 88,
        drawerPoints = 50,
    ),
    scores = persistentListOf(
        ScoreLineUi(PeerId("p1"), "Karim", 170),
        ScoreLineUi(PeerId("p2"), "Sara", 150, isLocal = true),
        ScoreLineUi(PeerId("host"), "Marie", 80),
    ),
    feed = persistentListOf(
        FeedLineUi("Sara guessed it!", isClose = false, isSystem = true),
    ),
)

private fun samplePodiumState() = GameUiState(
    sessionId = SessionId("game-1"),
    boardId = BoardId("board-1"),
    sessionName = "Draw & Guess Party",
    phase = GamePhase.Podium,
    role = SessionRole.Student,
    currentRound = 5,
    totalRounds = 5,
    podiumScores = persistentListOf(
        RankedScore(1, PeerId("p1"), DisplayName.parse("Karim").getOrThrow(), 420, true),
        RankedScore(2, PeerId("p2"), DisplayName.parse("Sara").getOrThrow(), 380, true),
        RankedScore(3, PeerId("host"), DisplayName.parse("Marie").getOrThrow(), 250, true),
    ),
    scores = persistentListOf(
        ScoreLineUi(PeerId("p1"), "Karim", 420),
        ScoreLineUi(PeerId("p2"), "Sara", 380, isLocal = true),
        ScoreLineUi(PeerId("host"), "Marie", 250),
    ),
)

private fun sampleHostCustomWordsLobbyState() = sampleHostLobbyState().copy(
    settingsCustomWords = true,
)

private fun sampleDrawerChoosingState() = GameUiState(
    sessionId = SessionId("game-1"),
    boardId = BoardId("board-1"),
    sessionName = "Draw & Guess Party",
    phase = GamePhase.Choosing,
    role = SessionRole.Student,
    isDrawer = true,
    isChoosing = true,
    canChooseWord = true,
    drawerName = "Karim",
    customWordInput = "Rocket",
    remainingMillis = 12_000L,
    currentRound = 2,
    totalRounds = 5,
    scores = persistentListOf(
        ScoreLineUi(PeerId("p1"), "Karim", 120, isDrawer = true, isLocal = true),
        ScoreLineUi(PeerId("host"), "Marie", 80),
        ScoreLineUi(PeerId("p2"), "Sara", 50),
    ),
)

private fun sampleGuesserWaitingState() = GameUiState(
    sessionId = SessionId("game-1"),
    boardId = BoardId("board-1"),
    sessionName = "Draw & Guess Party",
    phase = GamePhase.Choosing,
    role = SessionRole.Student,
    isDrawer = false,
    isChoosing = true,
    canChooseWord = false,
    drawerName = "Karim",
    remainingMillis = 11_000L,
    currentRound = 2,
    totalRounds = 5,
    scores = persistentListOf(
        ScoreLineUi(PeerId("p1"), "Karim", 120, isDrawer = true),
        ScoreLineUi(PeerId("host"), "Marie", 80),
        ScoreLineUi(PeerId("p2"), "Sara", 50, isLocal = true),
    ),
)

// 1. Host Lobby
@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun GameHostLobbyPreviewCompactLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    GameScreenContent(sampleHostLobbyState())
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun GameHostLobbyPreviewCompactDark() = SyncBoardPreview(dark = true, LayoutMode.Compact) {
    GameScreenContent(sampleHostLobbyState())
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun GameHostLobbyPreviewExpandedLight() = SyncBoardPreview(dark = false, LayoutMode.Expanded) {
    GameScreenContent(sampleHostLobbyState())
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun GameHostLobbyPreviewExpandedDark() = SyncBoardPreview(dark = true, LayoutMode.Expanded) {
    GameScreenContent(sampleHostLobbyState())
}

// 2. Student Lobby
@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun GameStudentLobbyPreviewCompactLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    GameScreenContent(sampleStudentLobbyState())
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun GameStudentLobbyPreviewCompactDark() = SyncBoardPreview(dark = true, LayoutMode.Compact) {
    GameScreenContent(sampleStudentLobbyState())
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun GameStudentLobbyPreviewExpandedLight() = SyncBoardPreview(dark = false, LayoutMode.Expanded) {
    GameScreenContent(sampleStudentLobbyState())
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun GameStudentLobbyPreviewExpandedDark() = SyncBoardPreview(dark = true, LayoutMode.Expanded) {
    GameScreenContent(sampleStudentLobbyState())
}

// 3. Drawer in Round
@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun GameDrawerRoundPreviewCompactLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    GameScreenContent(sampleDrawerRoundState())
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun GameDrawerRoundPreviewCompactDark() = SyncBoardPreview(dark = true, LayoutMode.Compact) {
    GameScreenContent(sampleDrawerRoundState())
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun GameDrawerRoundPreviewExpandedLight() = SyncBoardPreview(dark = false, LayoutMode.Expanded) {
    GameScreenContent(sampleDrawerRoundState())
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun GameDrawerRoundPreviewExpandedDark() = SyncBoardPreview(dark = true, LayoutMode.Expanded) {
    GameScreenContent(sampleDrawerRoundState())
}

// 4. Guesser in Round with Close Guess
@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun GameGuesserRoundPreviewCompactLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    GameScreenContent(sampleGuesserRoundState())
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun GameGuesserRoundPreviewCompactDark() = SyncBoardPreview(dark = true, LayoutMode.Compact) {
    GameScreenContent(sampleGuesserRoundState())
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun GameGuesserRoundPreviewExpandedLight() = SyncBoardPreview(dark = false, LayoutMode.Expanded) {
    GameScreenContent(sampleGuesserRoundState())
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun GameGuesserRoundPreviewExpandedDark() = SyncBoardPreview(dark = true, LayoutMode.Expanded) {
    GameScreenContent(sampleGuesserRoundState())
}

// 5. Reveal
@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun GameRevealPreviewCompactLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    GameScreenContent(sampleRevealState())
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun GameRevealPreviewCompactDark() = SyncBoardPreview(dark = true, LayoutMode.Compact) {
    GameScreenContent(sampleRevealState())
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun GameRevealPreviewExpandedLight() = SyncBoardPreview(dark = false, LayoutMode.Expanded) {
    GameScreenContent(sampleRevealState())
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun GameRevealPreviewExpandedDark() = SyncBoardPreview(dark = true, LayoutMode.Expanded) {
    GameScreenContent(sampleRevealState())
}

// 6. Podium
@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun GamePodiumPreviewCompactLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    GameScreenContent(samplePodiumState())
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun GamePodiumPreviewCompactDark() = SyncBoardPreview(dark = true, LayoutMode.Compact) {
    GameScreenContent(samplePodiumState())
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun GamePodiumPreviewExpandedLight() = SyncBoardPreview(dark = false, LayoutMode.Expanded) {
    GameScreenContent(samplePodiumState())
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun GamePodiumPreviewExpandedDark() = SyncBoardPreview(dark = true, LayoutMode.Expanded) {
    GameScreenContent(samplePodiumState())
}

// 7. Drawer Choosing Word
@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun GameDrawerChoosingPreviewCompactLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    GameScreenContent(sampleDrawerChoosingState())
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun GameDrawerChoosingPreviewExpandedLight() = SyncBoardPreview(dark = false, LayoutMode.Expanded) {
    GameScreenContent(sampleDrawerChoosingState())
}

// 8. Guesser Waiting for Word
@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun GameGuesserWaitingPreviewCompactLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    GameScreenContent(sampleGuesserWaitingState())
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun GameGuesserWaitingPreviewExpandedLight() = SyncBoardPreview(dark = false, LayoutMode.Expanded) {
    GameScreenContent(sampleGuesserWaitingState())
}

// 9. Host Lobby with Custom Words
@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun GameHostCustomWordsLobbyPreviewExpandedLight() = SyncBoardPreview(dark = false, LayoutMode.Expanded) {
    GameScreenContent(sampleHostCustomWordsLobbyState())
}

// endregion
