package org.abdat.syncboard.game.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.delay
import org.abdat.syncboard.board.domain.PenKind
import org.abdat.syncboard.board.domain.StrokeWidth
import org.abdat.syncboard.board.presentation.Tool
import org.abdat.syncboard.board.presentation.ToolOptions
import org.abdat.syncboard.board.ui.BoardCanvas
import org.abdat.syncboard.board.ui.CanvasCallbacks
import org.abdat.syncboard.board.ui.FrameOverlay
import org.abdat.syncboard.board.ui.LiveInkLayer
import org.abdat.syncboard.board.ui.rememberViewportState
import org.abdat.syncboard.designsystem.adaptive.LayoutMode
import org.abdat.syncboard.designsystem.adaptive.LocalLayoutMode
import org.abdat.syncboard.designsystem.components.ButtonSize
import org.abdat.syncboard.designsystem.components.ButtonStyle
import org.abdat.syncboard.designsystem.components.ConfirmDialog
import org.abdat.syncboard.designsystem.components.CountdownBlock
import org.abdat.syncboard.designsystem.components.DockButton
import org.abdat.syncboard.designsystem.components.InkSwatch
import org.abdat.syncboard.designsystem.components.OptionLabel
import org.abdat.syncboard.designsystem.components.PopupPlacement
import org.abdat.syncboard.designsystem.components.SbButton
import org.abdat.syncboard.designsystem.components.SbIconButton
import org.abdat.syncboard.designsystem.components.SbToast
import org.abdat.syncboard.designsystem.components.SbTopBar
import org.abdat.syncboard.designsystem.components.StrokeWidthRow
import org.abdat.syncboard.designsystem.components.ToolDock
import org.abdat.syncboard.designsystem.components.ToolOptionsPopover
import org.abdat.syncboard.designsystem.icons.SbIcon
import org.abdat.syncboard.designsystem.icons.SbIcons
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme
import org.abdat.syncboard.designsystem.theme.block
import org.abdat.syncboard.game.presentation.GameAction
import org.abdat.syncboard.game.presentation.GameTool
import org.abdat.syncboard.game.presentation.GameUiState
import org.abdat.syncboard.kernel.InkColor
import org.abdat.syncboard.session.domain.GamePhase
import org.abdat.syncboard.session.domain.ObjectPicture

/**
 * Top bar during round or reveal.
 */
@Composable
internal fun GameTopBar(
    state: GameUiState,
    onAction: (GameAction) -> Unit,
    expanded: Boolean,
    modifier: Modifier = Modifier,
) {
    val sec = ((state.remainingMillis ?: 60_000L) / 1000).coerceAtLeast(0).toInt()

    SbTopBar(
        title = if (state.isDrawer) "You are drawing" else "${state.drawerName} is drawing",
        subtitle = "Round ${state.currentRound} of ${state.totalRounds}",
        onBack = { onAction(GameAction.Back) },
        modifier = modifier
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .padding(horizontal = SyncBoardTheme.spacing.screenHorizontal, vertical = SyncBoardTheme.spacing.xs),
        actions = {
            if (!expanded) {
                SbIconButton(
                    icon = SbIcons.Users,
                    contentDescription = "Scoreboard",
                    onClick = { onAction(GameAction.ToggleScoreStrip) },
                    selected = state.isScoreStripExpanded,
                )
            }
            if (state.isHost) {
                SbButton(
                    text = "Skip",
                    onClick = { onAction(GameAction.SkipRound) },
                    style = ButtonStyle.Secondary,
                    size = ButtonSize.Small,
                )
            }
            CountdownBlock(seconds = sec, urgent = sec <= 10)
        },
    )
}

/**
 * Main active round content:
 * - Drawer: Full drawing frame, sun "Your word" card, countdown, black ToolDock, correct-guess toast.
 * - Guesser: TopBar, framed canvas, spaced hint line, feed, and guess field.
 */
@Composable
internal fun RoundContent(
    state: GameUiState,
    onAction: (GameAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val layoutMode = LocalLayoutMode.current
    val isExpanded = layoutMode == LayoutMode.Expanded

    if (isExpanded) {
        ExpandedRoundLayout(state, onAction, modifier)
    } else if (state.isDrawer) {
        CompactDrawerLayout(state, onAction, modifier)
    } else {
        CompactGuesserLayout(state, onAction, modifier)
    }
}

@Composable
private fun CompactGuesserLayout(
    state: GameUiState,
    onAction: (GameAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas),
    ) {
        GameTopBar(state, onAction, expanded = false)

        AnimatedVisibility(visible = state.isScoreStripExpanded) {
            CompactScoreStrip(
                scores = state.scores,
                modifier = Modifier.padding(horizontal = spacing.screenHorizontal, vertical = spacing.xs),
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = spacing.screenHorizontal),
            verticalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            // Framed Canvas
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .block(SyncBoardTheme.shapes.lg, fill = colors.canvas),
                contentAlignment = Alignment.Center,
            ) {
                GameCanvasArea(state, onAction)
            }

            // Hint line under canvas
            state.hint?.let { hint ->
                Text(
                    text = hint,
                    style = SyncBoardTheme.typography.mono.copy(
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 4.sp,
                    ),
                    textAlign = TextAlign.Center,
                    color = colors.onSurface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = spacing.xs),
                )
            }

            // Feed area
            FeedArea(
                feed = state.feed,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            )

            // Guess input block
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                    .imePadding()
                    .padding(bottom = spacing.xs),
            ) {
                GuessInput(state, onAction)
            }
        }
    }
}

@Composable
private fun CompactDrawerLayout(
    state: GameUiState,
    onAction: (GameAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    val sec = ((state.remainingMillis ?: 60_000L) / 1000).coerceAtLeast(0).toInt()

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas),
    ) {
        // Full Canvas Area
        GameCanvasArea(state, onAction)

        // Top Row: Sun "YOUR WORD" block on left, CountdownBlock on right
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .padding(horizontal = spacing.screenHorizontal, vertical = spacing.sm),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            YourWordBlock(
                state = state,
                onToggleCollapse = { onAction(GameAction.ToggleObjectCardCollapse) },
            )
            CountdownBlock(seconds = sec, urgent = sec <= 10)
        }

        // Correct guess toast under top area
        DrawerGuessToast(
            state = state,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .padding(top = 80.dp),
        )

        // Bottom ToolDock
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                .padding(horizontal = spacing.screenHorizontal, vertical = spacing.sm),
        ) {
            DrawerDock(state, vertical = false, onAction = onAction)
        }
    }
}

@Composable
private fun ExpandedRoundLayout(
    state: GameUiState,
    onAction: (GameAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    val sec = ((state.remainingMillis ?: 60_000L) / 1000).coerceAtLeast(0).toInt()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas),
    ) {
        GameTopBar(state, onAction, expanded = true)

        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                .padding(horizontal = spacing.screenHorizontal, vertical = spacing.xs),
            horizontalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            // Left edge: Vertical ToolDock for drawer
            if (state.isDrawer) {
                Box(Modifier.fillMaxHeight(), contentAlignment = Alignment.Center) {
                    DrawerDock(state, vertical = true, onAction = onAction)
                }
            }

            // Center area: Canvas + Frame + Hint / Overlays
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(spacing.xs),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .block(SyncBoardTheme.shapes.lg, fill = colors.canvas),
                        contentAlignment = Alignment.Center,
                    ) {
                        GameCanvasArea(state, onAction)

                        if (state.isDrawer) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(spacing.md),
                            ) {
                                YourWordBlock(
                                    state = state,
                                    onToggleCollapse = { onAction(GameAction.ToggleObjectCardCollapse) },
                                )
                            }
                            DrawerGuessToast(
                                state = state,
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .padding(top = spacing.md),
                            )
                        }
                    }

                    if (!state.isDrawer) {
                        state.hint?.let { hint ->
                            Text(
                                text = hint,
                                style = SyncBoardTheme.typography.mono.copy(
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 4.sp,
                                ),
                                textAlign = TextAlign.Center,
                                color = colors.onSurface,
                                modifier = Modifier.padding(vertical = spacing.xs),
                            )
                        }
                    }
                }
            }

            // Right side: 320dp chat and scoreboard column
            Box(
                modifier = Modifier
                    .width(320.dp)
                    .fillMaxHeight(),
            ) {
                ExpandedSidePanel(state, onAction)
            }
        }
    }
}

/**
 * Sun "YOUR WORD" block for drawer (mockup 23).
 */
@Composable
private fun YourWordBlock(
    state: GameUiState,
    onToggleCollapse: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    val secret = state.secret ?: return

    Box(
        modifier = modifier
            .block(SyncBoardTheme.shapes.lg, fill = colors.accentGame)
            .clickable(role = Role.Button, onClick = onToggleCollapse)
            .padding(horizontal = spacing.md, vertical = spacing.xs),
    ) {
        if (state.isObjectCardCollapsed) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.inlineGap),
            ) {
                PictureView(secret.picture, size = 18.dp)
                Text(
                    text = secret.name.uppercase(),
                    style = SyncBoardTheme.typography.label,
                    color = colors.onAccent,
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.xxs)) {
                Text(
                    text = "YOUR WORD",
                    style = SyncBoardTheme.typography.caption.copy(
                        fontSize = 10.sp,
                        letterSpacing = 1.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = colors.onAccent,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                ) {
                    PictureView(secret.picture, size = 22.dp)
                    Text(
                        text = secret.name.uppercase(),
                        style = SyncBoardTheme.typography.title,
                        color = colors.onAccent,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

/**
 * Correct guess toast on drawer screen, fading after 3s (Task 5.4).
 */
@Composable
private fun DrawerGuessToast(state: GameUiState, modifier: Modifier = Modifier) {
    val guessedLines = state.feed.filter { it.text.contains("guessed") }
    var lastToastMessage by remember { mutableStateOf<String?>(null) }
    var visible by remember { mutableStateOf(false) }

    LaunchedEffect(guessedLines.size) {
        if (guessedLines.isNotEmpty()) {
            val last = guessedLines.last()
            val guesserName = last.text.substringBefore(" guessed")
            val totalGuessers = (state.scores.size - 1).coerceAtLeast(1)
            lastToastMessage = "$guesserName guessed it! · ${guessedLines.size} of $totalGuessers got it"
            visible = true
            delay(3_000L)
            visible = false
        }
    }

    if (visible && lastToastMessage != null) {
        SbToast(
            message = lastToastMessage!!,
            onDismiss = { visible = false },
            icon = SbIcons.Check,
            modifier = modifier,
        )
    }
}

/**
 * Black ToolDock for the drawer (Pen, Eraser, Undo, 6 Inks, Clear).
 */
@Composable
private fun DrawerDock(
    state: GameUiState,
    vertical: Boolean,
    onAction: (GameAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = SyncBoardTheme.colors
    var showWidthPopover by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }

    val inks = persistentListOf(
        InkColor.Black,
        InkColor.Red,
        InkColor.Blue,
        InkColor.Green,
        InkColor.Purple,
        InkColor.Amber,
    )

    ToolDock(vertical = vertical, modifier = modifier) {
        // Pen
        Box {
            DockButton(
                icon = SbIcons.Pen,
                label = "Pen",
                active = state.activeTool == GameTool.Pen,
                onClick = {
                    if (state.activeTool == GameTool.Pen) {
                        showWidthPopover = !showWidthPopover
                    } else {
                        onAction(GameAction.SelectTool(GameTool.Pen))
                        showWidthPopover = false
                    }
                },
                hasOptions = true,
            )
            if (showWidthPopover) {
                ToolOptionsPopover(
                    placement = if (vertical) PopupPlacement.End else PopupPlacement.Above,
                    onDismiss = { showWidthPopover = false },
                ) {
                    OptionLabel("Stroke width")
                    val widths = persistentListOf(
                        StrokeWidth.Thin.size.dp,
                        StrokeWidth.Medium.size.dp,
                        StrokeWidth.Bold.size.dp,
                    )
                    val selectedIdx = when (state.penWidth) {
                        StrokeWidth.Thin -> 0
                        StrokeWidth.Medium -> 1
                        StrokeWidth.Bold -> 2
                        else -> 0
                    }
                    StrokeWidthRow(
                        widths = widths,
                        selectedIndex = selectedIdx,
                        onSelect = { idx ->
                            val chosen = listOf(StrokeWidth.Thin, StrokeWidth.Medium, StrokeWidth.Bold)[idx]
                            onAction(GameAction.SetStrokeWidth(chosen))
                            showWidthPopover = false
                        },
                    )
                }
            }
        }

        // Eraser
        DockButton(
            icon = SbIcons.Eraser,
            label = "Eraser",
            active = state.activeTool == GameTool.Eraser,
            onClick = {
                onAction(GameAction.SelectTool(GameTool.Eraser))
                showWidthPopover = false
            },
        )

        // Undo
        DockButton(
            icon = SbIcons.Undo,
            label = "Undo",
            active = false,
            onClick = { onAction(GameAction.Undo) },
            enabled = state.canUndo,
        )

        // 6 Inks
        inks.forEach { ink ->
            InkSwatch(
                color = colors.ink[ink],
                label = ink.name,
                selected = state.penInk == ink,
                onClick = { onAction(GameAction.SetInk(ink)) },
            )
        }

        // Clear text button
        Box(
            modifier = Modifier
                .clickable(enabled = state.canClear) { showClearConfirm = true }
                .padding(horizontal = 6.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "Clear",
                style = SyncBoardTheme.typography.label,
                color = if (state.canClear) colors.onInverseSurface else colors.onDisabled,
            )
        }
    }

    if (showClearConfirm) {
        ConfirmDialog(
            title = "Clear drawing?",
            body = "This will erase your drawing for all players.",
            confirmLabel = "Clear",
            onConfirm = {
                showClearConfirm = false
                onAction(GameAction.RequestClear)
            },
            onDismiss = { showClearConfirm = false },
            danger = true,
            icon = SbIcons.Warning,
        )
    }
}

/**
 * Renders the canvas layers.
 */
@Composable
internal fun GameCanvasArea(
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

        LiveInkLayer(
            strokes = rememberUpdatedState(state.liveStrokes),
            viewport = viewport,
            modifier = Modifier.fillMaxSize(),
        )

        FrameOverlay(viewport = viewport)

        // Reveal overlay
        if (state.phase == GamePhase.Reveal) {
            RevealOverlay(state.reveal)
        }
    }
}

@Composable
internal fun PictureView(picture: ObjectPicture?, size: androidx.compose.ui.unit.Dp) {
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
