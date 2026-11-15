package org.abdat.syncboard.game.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.collections.immutable.toImmutableList
import org.abdat.syncboard.designsystem.components.Avatar
import org.abdat.syncboard.designsystem.components.AvatarData
import org.abdat.syncboard.designsystem.components.ButtonStyle
import org.abdat.syncboard.designsystem.components.ConfirmDialog
import org.abdat.syncboard.designsystem.components.Podium
import org.abdat.syncboard.designsystem.components.PodiumEntry
import org.abdat.syncboard.designsystem.components.SbButton
import org.abdat.syncboard.designsystem.components.initialsOf
import org.abdat.syncboard.designsystem.icons.SbIcon
import org.abdat.syncboard.designsystem.icons.SbIcons
import org.abdat.syncboard.designsystem.theme.BlockShadow
import org.abdat.syncboard.designsystem.theme.DialogShadow
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme
import org.abdat.syncboard.designsystem.theme.block
import org.abdat.syncboard.game.presentation.GameAction
import org.abdat.syncboard.game.presentation.GameUiState
import org.abdat.syncboard.game.presentation.ScoreLineUi
import org.abdat.syncboard.session.domain.RevealInfo
import org.abdat.syncboard.session.domain.RoundOutcome

/**
 * 5-second reveal card over the drawing frame (Screen 25 / round end).
 */
@Composable
internal fun RevealOverlay(reveal: RevealInfo?) {
    if (reveal == null) return
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.scrim)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 380.dp)
                .fillMaxWidth()
                .padding(spacing.dialogPadding)
                .block(SyncBoardTheme.shapes.xl, shadow = DialogShadow, fill = colors.chrome)
                .padding(spacing.dialogPadding),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                Text("It was:", style = SyncBoardTheme.typography.caption, color = colors.onSurfaceMuted)
                PictureView(reveal.picture, size = 60.dp)
                Text(
                    text = reveal.name.uppercase(),
                    style = SyncBoardTheme.typography.title,
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface,
                )

                val outcomeText = when (reveal.outcome) {
                    RoundOutcome.Guessed -> "Guessed it! +${reveal.points ?: 50} pts"
                    RoundOutcome.Timeout -> "Nobody guessed it"
                    RoundOutcome.Skipped -> "Round skipped"
                    RoundOutcome.DrawerLeft -> "Drawer left"
                }
                Text(
                    text = outcomeText,
                    style = SyncBoardTheme.typography.body,
                    color = colors.onSurface,
                )
            }
        }
    }
}

/**
 * Podium screen for Draw & Guess (Screen 25).
 * Max width 520dp on Expanded, centered on chrome.
 */
@Composable
internal fun PodiumContent(
    state: GameUiState,
    onAction: (GameAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing

    val top3 = state.podiumScores.take(3)
    val entries = top3.mapIndexed { idx, score ->
        PodiumEntry(
            name = score.name.value,
            points = score.points,
            avatar = AvatarData(
                key = score.peer.value,
                label = initialsOf(score.name.value),
                color = colors.presence(idx),
            ),
        )
    }.toImmutableList()

    val isTie = top3.size >= 2 && top3[0].points == top3[1].points
    val winnerName = top3.firstOrNull()?.name?.value ?: "Winner"
    val heading = if (isTie) "It's a tie!" else "$winnerName wins!"

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.chrome)
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = spacing.screenHorizontal, vertical = spacing.lg),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(spacing.md),
                modifier = Modifier.fillMaxWidth(),
            ) {
                // Trophy icon block
                Box(
                    modifier = Modifier
                        .size(64.dp + BlockShadow)
                        .block(SyncBoardTheme.shapes.lg, fill = colors.accentGame),
                    contentAlignment = Alignment.Center,
                ) {
                    SbIcon(SbIcons.Bolt, contentDescription = "Trophy", tint = colors.onAccent, size = 32.dp)
                }

                // Heading
                Text(
                    text = heading,
                    style = SyncBoardTheme.typography.title.copy(fontSize = 32.sp, lineHeight = 38.sp),
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    color = colors.onSurface,
                )

                // Summary line
                Text(
                    text = "${state.totalRounds} rounds",
                    style = SyncBoardTheme.typography.body,
                    color = colors.onSurfaceMuted,
                )

                Spacer(Modifier.height(spacing.sm))

                // Shared Podium component for top 3
                if (entries.isNotEmpty()) {
                    Podium(entries = entries, modifier = Modifier.fillMaxWidth())
                }

                // 4th+ ranked rows
                val remaining = state.podiumScores.drop(3)
                if (remaining.isNotEmpty()) {
                    Spacer(Modifier.height(spacing.sm))
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(spacing.blockGap),
                    ) {
                        remaining.forEach { score ->
                            val localScoreLine = state.scores.firstOrNull { it.peerId == score.peer }
                            val isLocalPlayer = localScoreLine?.isLocal == true

                            val fill = if (isLocalPlayer) colors.accentGame else colors.surface
                            val textColor = if (isLocalPlayer) colors.onAccent else colors.onSurface

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp + BlockShadow)
                                    .block(SyncBoardTheme.shapes.md, fill = fill)
                                    .padding(horizontal = spacing.md),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(spacing.md),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "${score.rank}",
                                        style = SyncBoardTheme.typography.label,
                                        fontWeight = FontWeight.Bold,
                                        color = textColor,
                                    )
                                    Text(
                                        text = if (isLocalPlayer) "You" else score.name.value,
                                        style = SyncBoardTheme.typography.body,
                                        fontWeight = if (isLocalPlayer) FontWeight.Bold else FontWeight.Normal,
                                        color = textColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Text(
                                    text = "${score.points} pts",
                                    style = SyncBoardTheme.typography.mono.copy(fontSize = 13.sp),
                                    color = textColor,
                                )
                            }
                        }
                    }
                }
            }

            // Bottom Buttons
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = spacing.lg),
            ) {
                if (state.isHost) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.blockGap),
                    ) {
                        SbButton(
                            text = "Back to Home",
                            onClick = { onAction(GameAction.BackToHome) },
                            style = ButtonStyle.Secondary,
                            modifier = Modifier.weight(1f),
                        )
                        SbButton(
                            text = "Play again",
                            onClick = { onAction(GameAction.PlayAgain) },
                            style = ButtonStyle.Game,
                            modifier = Modifier.weight(1f),
                        )
                    }
                } else {
                    SbButton(
                        text = "Leave",
                        onClick = { onAction(GameAction.BackToHome) },
                        style = ButtonStyle.Secondary,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

/**
 * Full-screen notice in a sun block (Task 6.3).
 */
@Composable
internal fun FullScreenNotice(
    title: String,
    body: String,
    buttonText: String,
    onClick: () -> Unit,
) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.chrome)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(spacing.dialogPadding),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 440.dp)
                .fillMaxWidth()
                .block(SyncBoardTheme.shapes.xl, shadow = DialogShadow, fill = colors.accentGame)
                .padding(spacing.dialogPadding),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(spacing.md),
            ) {
                Text(
                    text = title,
                    style = SyncBoardTheme.typography.title,
                    fontWeight = FontWeight.Bold,
                    color = colors.onAccent,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = body,
                    style = SyncBoardTheme.typography.body,
                    color = colors.onAccent,
                    textAlign = TextAlign.Center,
                )
                SbButton(
                    text = buttonText,
                    onClick = onClick,
                    style = ButtonStyle.Ink,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
internal fun LeaveGameDialog(onAction: (GameAction) -> Unit) {
    ConfirmDialog(
        title = "Leave game?",
        body = "You will leave the ongoing game.",
        confirmLabel = "Leave",
        onConfirm = { onAction(GameAction.ConfirmLeave) },
        onDismiss = { onAction(GameAction.DismissLeaveConfirmation) },
        danger = true,
        icon = SbIcons.Warning,
        cancelLabel = "Cancel",
    )
}

@Composable
internal fun EndGameDialog(onAction: (GameAction) -> Unit) {
    ConfirmDialog(
        title = "End game?",
        body = "The game session will end for all connected players.",
        confirmLabel = "End game",
        onConfirm = { onAction(GameAction.ConfirmEndGame) },
        onDismiss = { onAction(GameAction.DismissEndGameConfirmation) },
        danger = true,
        icon = SbIcons.Warning,
        cancelLabel = "Cancel",
    )
}

@Composable
internal fun RemovePlayerDialog(player: ScoreLineUi, onAction: (GameAction) -> Unit) {
    ConfirmDialog(
        title = "Remove ${player.name}?",
        body = "They will be disconnected from the game session.",
        confirmLabel = "Remove",
        onConfirm = { onAction(GameAction.ConfirmRemovePlayer) },
        onDismiss = { onAction(GameAction.DismissRemoveConfirmation) },
        danger = true,
        icon = SbIcons.Warning,
        cancelLabel = "Cancel",
    )
}
