package org.abdat.syncboard.quiz.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.abdat.syncboard.designsystem.components.ButtonStyle
import org.abdat.syncboard.designsystem.components.SbButton
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme
import org.abdat.syncboard.game.domain.RankedScore
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.quiz.domain.QuizView

@Composable
fun QuizPodiumScreen(
    view: QuizView,
    isHost: Boolean,
    localPeerId: PeerId?,
    onPlayAgain: () -> Unit,
    onLeave: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = SyncBoardTheme.spacing
    var animationTriggered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        animationTriggered = true
    }

    val rankedScores = view.rankedScores
    val top3 = rankedScores.take(3)

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = spacing.screenHorizontal, vertical = spacing.screenVertical),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Trophy Header
        Text(
            text = "🏆",
            fontSize = 48.sp,
            modifier = Modifier.padding(top = spacing.sm),
        )
        Text(
            text = "Match Completed!",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = spacing.xs),
        )
        Text(
            text = "Final Leaderboard",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = spacing.lg),
        )

        // Top 3 Podium
        if (top3.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(200.dp)
                    .padding(horizontal = spacing.sm),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.Bottom,
            ) {
                // 2nd Place (Silver)
                if (top3.size > 1) {
                    PodiumStep(
                        rank = 2,
                        score = top3[1],
                        targetHeight = 110.dp,
                        animated = animationTriggered,
                        isLocal = top3[1].peer == localPeerId,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Spacer(modifier = Modifier.weight(1f))
                }

                // 1st Place (Gold)
                PodiumStep(
                    rank = 1,
                    score = top3[0],
                    targetHeight = 150.dp,
                    animated = animationTriggered,
                    isLocal = top3[0].peer == localPeerId,
                    modifier = Modifier.weight(1.1f),
                )

                // 3rd Place (Bronze)
                if (top3.size > 2) {
                    PodiumStep(
                        rank = 3,
                        score = top3[2],
                        targetHeight = 85.dp,
                        animated = animationTriggered,
                        isLocal = top3[2].peer == localPeerId,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }

        Spacer(modifier = Modifier.height(spacing.lg))

        // Full Rankings Card
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
            ),
            shape = RoundedCornerShape(16.dp),
        ) {
            Column(modifier = Modifier.padding(spacing.md)) {
                Text(
                    text = "All Participants (${rankedScores.size})",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = spacing.sm, bottom = spacing.sm),
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(spacing.xs),
                ) {
                    items(rankedScores) { item ->
                        RankedRow(
                            score = item,
                            isLocal = item.peer == localPeerId,
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(spacing.lg))

        // Action Buttons
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.itemGap, Alignment.CenterHorizontally),
        ) {
            if (isHost) {
                SbButton(
                    text = "Play Again",
                    onClick = onPlayAgain,
                    style = ButtonStyle.Primary,
                    modifier = Modifier.weight(1f),
                )
                SbButton(
                    text = "Leave Session",
                    onClick = onLeave,
                    style = ButtonStyle.Danger,
                    modifier = Modifier.weight(1f),
                )
            } else {
                SbButton(
                    text = "Leave Session",
                    onClick = onLeave,
                    style = ButtonStyle.Ghost,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun PodiumStep(
    rank: Int,
    score: RankedScore,
    targetHeight: Dp,
    animated: Boolean,
    isLocal: Boolean,
    modifier: Modifier = Modifier,
) {
    val spacing = SyncBoardTheme.spacing
    val height by animateDpAsState(
        targetValue = if (animated) targetHeight else 0.dp,
        animationSpec = tween(durationMillis = 600, delayMillis = (rank - 1) * 150),
    )

    val (badgeText, stepGradient, textColor) = when (rank) {
        1 -> Triple("🥇", Brush.verticalGradient(listOf(Color(0xFFFFE082), Color(0xFFFFB300))), Color(0xFF5D4037))
        2 -> Triple("🥈", Brush.verticalGradient(listOf(Color(0xFFEEEEEE), Color(0xFFBDBDBD))), Color(0xFF424242))
        else -> Triple("🥉", Brush.verticalGradient(listOf(Color(0xFFFFCCBC), Color(0xFFBCAAA4))), Color(0xFF3E2723))
    }

    Column(
        modifier = modifier.padding(horizontal = spacing.xs),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Bottom,
    ) {
        // Medal / Badge
        Text(text = badgeText, fontSize = 24.sp)

        // Player Name
        Text(
            text = if (isLocal) "${score.name.value} (You)" else score.name.value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = if (isLocal) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )

        // Score
        Text(
            text = "${score.points} pts",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = spacing.xs),
        )

        // Pedestal Step
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(height)
                .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
                .background(stepGradient)
                .then(
                    if (isLocal) {
                        Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
                    } else {
                        Modifier
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "$rank",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Black,
                color = textColor,
            )
        }
    }
}

@Composable
private fun RankedRow(
    score: RankedScore,
    isLocal: Boolean,
    modifier: Modifier = Modifier,
) {
    val spacing = SyncBoardTheme.spacing
    val rowBackground = if (isLocal) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)
    } else {
        Color.Transparent
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(rowBackground)
            .padding(horizontal = spacing.md, vertical = spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.inlineGap),
            modifier = Modifier.weight(1f),
        ) {
            // Rank Number
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(
                        when (score.rank) {
                            1 -> Color(0xFFFFD54F)
                            2 -> Color(0xFFE0E0E0)
                            3 -> Color(0xFFFFAB91)
                            else -> MaterialTheme.colorScheme.surfaceVariant
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "${score.rank}",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.Black,
                )
            }

            // Name
            Column {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                    Text(
                        text = score.name.value,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (isLocal) FontWeight.Bold else FontWeight.Normal,
                    )
                    if (isLocal) {
                        Text(
                            text = "(You)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
                if (!score.online) {
                    Text(
                        text = "offline",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }

        // Points
        Text(
            text = "${score.points} pts",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}
