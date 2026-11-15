package org.abdat.syncboard.quiz.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.quiz.domain.QuizView
import org.abdat.syncboard.session.domain.ScoreLine

@Composable
fun QuizRevealView(
    view: QuizView,
    localPeerId: PeerId?,
    modifier: Modifier = Modifier,
) {
    val q = view.currentQuestion ?: return
    val reveal = view.reveal ?: return
    val spacing = SyncBoardTheme.spacing
    val colors = SyncBoardTheme.colors
    val selectedOption = view.selectedOption

    val correctIndex = reveal.correctIndex
    val playerPoints = localPeerId?.let { reveal.roundPoints[it] } ?: 0
    val isCorrect = selectedOption != null && selectedOption == correctIndex

    Column(modifier = modifier.fillMaxWidth()) {
        // Result Banner
        if (selectedOption != null) {
            Card(
                modifier = Modifier.fillMaxWidth().padding(bottom = spacing.lg),
                colors = CardDefaults.cardColors(
                    containerColor = if (isCorrect) colors.successContainer else colors.errorContainer,
                ),
                shape = RoundedCornerShape(12.dp),
            ) {
                Row(
                    modifier = Modifier.padding(spacing.cardPadding).fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(
                            text = if (isCorrect) "Correct!" else "Incorrect",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (isCorrect) colors.onSuccessContainer else colors.onErrorContainer,
                        )
                        Text(
                            text = if (isCorrect) "+$playerPoints points" else "No points this round",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (isCorrect) colors.onSuccessContainer else colors.onErrorContainer,
                        )
                    }
                    Text(
                        text = if (isCorrect) "✓" else "✕",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (isCorrect) colors.onSuccessContainer else colors.onErrorContainer,
                    )
                }
            }
        }

        // Question Prompt Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
            ),
            shape = RoundedCornerShape(16.dp),
        ) {
            Column(modifier = Modifier.padding(spacing.lg)) {
                Text(
                    text = q.prompt,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }

        Spacer(modifier = Modifier.height(spacing.lg))

        // Options with Reveal Coloring
        q.options.forEachIndexed { i, opt ->
            val isThisCorrect = (i == correctIndex)
            val isThisSelectedWrong = (i == selectedOption && !isThisCorrect)

            val backgroundColor = when {
                isThisCorrect -> colors.successContainer
                isThisSelectedWrong -> colors.errorContainer
                else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
            }

            val borderColor = when {
                isThisCorrect -> colors.success
                isThisSelectedWrong -> colors.error
                else -> Color.Transparent
            }

            val textColor = when {
                isThisCorrect -> colors.onSuccessContainer
                isThisSelectedWrong -> colors.onErrorContainer
                else -> MaterialTheme.colorScheme.onSurface
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = spacing.xs)
                    .clip(RoundedCornerShape(12.dp))
                    .background(backgroundColor)
                    .border(1.5.dp, borderColor, RoundedCornerShape(12.dp))
                    .padding(spacing.cardPadding),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val label = ('A' + i).toString()
                    Text(
                        text = "$label.",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = textColor,
                    )
                    Spacer(modifier = Modifier.width(spacing.itemGap))
                    Text(
                        text = opt,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (isThisCorrect) FontWeight.Bold else FontWeight.Normal,
                        color = textColor,
                        modifier = Modifier.weight(1f),
                    )
                    if (isThisCorrect) {
                        Text(
                            text = "✓",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = colors.onSuccessContainer,
                        )
                    } else if (isThisSelectedWrong) {
                        Text(
                            text = "✕",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = colors.onErrorContainer,
                        )
                    }
                }
            }
        }

        // Explanation text
        if (!reveal.explanation.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(spacing.itemGap))
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                ),
                shape = RoundedCornerShape(12.dp),
            ) {
                Column(modifier = Modifier.padding(spacing.cardPadding)) {
                    Text(
                        text = "Explanation",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(modifier = Modifier.height(spacing.xs))
                    Text(
                        text = reveal.explanation,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }

        // Leaderboard Preview
        Spacer(modifier = Modifier.height(spacing.sectionGap))
        Text(
            text = "Leaderboard",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
        )
        Spacer(modifier = Modifier.height(spacing.xs))

        view.rankedScores.take(5).forEach { score ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = spacing.xs),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "#${score.rank}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.width(32.dp),
                    )
                    Text(
                        text = score.name.value,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                }
                Text(
                    text = "${score.points} pts",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = spacing.xxs), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        }
    }
}
