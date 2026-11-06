package org.abdat.syncboard.game.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.abdat.syncboard.designsystem.components.Avatar
import org.abdat.syncboard.designsystem.components.SbIconButton
import org.abdat.syncboard.designsystem.components.initialsOf
import org.abdat.syncboard.designsystem.icons.SbIcon
import org.abdat.syncboard.designsystem.icons.SbIcons
import org.abdat.syncboard.designsystem.theme.BlockShadow
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme
import org.abdat.syncboard.designsystem.theme.block
import org.abdat.syncboard.game.presentation.FeedLineUi
import org.abdat.syncboard.game.presentation.GameAction
import org.abdat.syncboard.game.presentation.GameUiState
import org.abdat.syncboard.game.presentation.ScoreLineUi

/**
 * Parses a chat line into (senderName, textBody).
 * E.g. "Sara: mammoth?" -> "Sara" to "mammoth?"
 * "Rayan Elephnt is close!" -> "Rayan" to "Elephnt · so close!"
 */
internal fun parseChatLine(text: String): Pair<String, String> {
    val colonIdx = text.indexOf(": ")
    if (colonIdx != -1) {
        return text.substring(0, colonIdx) to text.substring(colonIdx + 2)
    }
    if (text.endsWith(" is close!")) {
        val body = text.removeSuffix(" is close!")
        val spaceIdx = body.indexOf(' ')
        return if (spaceIdx != -1) {
            body.substring(0, spaceIdx) to (body.substring(spaceIdx + 1) + " · so close!")
        } else {
            "" to "$body · so close!"
        }
    }
    return "" to text
}

/**
 * Three kinds of feed lines (specs requirement 5.2):
 * 1. Normal guess: Avatar, bold name, guess text.
 * 2. Close guess: Warning tone, "<guess> · so close!", visible only to author.
 * 3. Correct guess: Success container block, checkmark icon, "<name> guessed the word".
 */
@Composable
internal fun ChatLine(line: FeedLineUi, modifier: Modifier = Modifier) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    val type = SyncBoardTheme.typography

    when {
        line.isClose -> {
            val (name, guess) = parseChatLine(line.text)
            Row(
                modifier = modifier
                    .fillMaxWidth()
                    .padding(vertical = spacing.xxs),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (name.isNotEmpty()) {
                    Avatar(
                        label = initialsOf(name),
                        color = colors.presence(name.hashCode().mod(8)),
                        size = 24.dp,
                    )
                }
                Text(
                    text = if (name.isNotEmpty()) "$name $guess" else guess,
                    style = type.bodySmall.copy(fontWeight = FontWeight.Bold),
                    color = colors.warning,
                )
            }
        }
        line.text.contains("guessed") -> {
            Row(
                modifier = modifier
                    .fillMaxWidth()
                    .block(SyncBoardTheme.shapes.sm, fill = colors.successContainer)
                    .padding(horizontal = spacing.md, vertical = spacing.xs),
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SbIcon(SbIcons.Check, null, tint = colors.onSuccessContainer, size = 16.dp)
                Text(
                    text = line.text,
                    style = type.bodySmall.copy(fontWeight = FontWeight.Bold),
                    color = colors.onSuccessContainer,
                )
            }
        }
        !line.isSystem -> {
            val (name, guess) = parseChatLine(line.text)
            Row(
                modifier = modifier
                    .fillMaxWidth()
                    .padding(vertical = spacing.xxs),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (name.isNotEmpty()) {
                    Avatar(
                        label = initialsOf(name),
                        color = colors.presence(name.hashCode().mod(8)),
                        size = 24.dp,
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f, fill = false),
                ) {
                    if (name.isNotEmpty()) {
                        Text(
                            text = name,
                            style = type.label,
                            color = colors.onSurface,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Text(
                        text = guess,
                        style = type.bodySmall,
                        color = colors.onSurface,
                    )
                }
            }
        }
        else -> {
            Text(
                text = line.text,
                style = type.caption,
                color = colors.onSurfaceMuted,
                modifier = modifier.padding(vertical = spacing.xxs),
            )
        }
    }
}

@Composable
internal fun FeedArea(feed: List<FeedLineUi>, modifier: Modifier = Modifier) {
    val spacing = SyncBoardTheme.spacing
    val listState = rememberLazyListState()

    LaunchedEffect(feed.size) {
        if (feed.isNotEmpty()) {
            listState.animateScrollToItem(feed.size - 1)
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(spacing.xs),
    ) {
        items(feed) { line ->
            ChatLine(line)
        }
    }
}

/**
 * White block with a violet send block at the end (Screen 24).
 */
@Composable
internal fun GuessInput(
    state: GameUiState,
    onAction: (GameAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state.isDrawer) return
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    val type = SyncBoardTheme.typography

    val canSend = state.isGuessFieldEnabled && state.guessText.isNotBlank()

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp + BlockShadow)
            .block(SyncBoardTheme.shapes.lg, fill = colors.surface)
            .padding(horizontal = spacing.md, vertical = spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (state.guessText.isEmpty()) {
                Text(
                    text = if (state.isGuessFieldEnabled) "Type your guess…" else "Guessing paused",
                    style = type.body,
                    color = colors.onSurfaceMuted,
                )
            }
            BasicTextField(
                value = state.guessText,
                onValueChange = { onAction(GameAction.GuessTextChanged(it)) },
                enabled = state.isGuessFieldEnabled,
                textStyle = type.body.copy(color = colors.onSurface),
                singleLine = true,
                cursorBrush = SolidColor(colors.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = {
                    if (canSend) onAction(GameAction.SendGuess)
                }),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Box(
            modifier = Modifier
                .size(38.dp + BlockShadow)
                .block(
                    SyncBoardTheme.shapes.md,
                    fill = if (canSend) colors.primary else colors.surfaceVariant,
                    shadowColor = if (canSend) colors.primary else colors.disabledOutline,
                    outlineColor = if (canSend) colors.primary else colors.disabledOutline,
                )
                .semantics { contentDescription = "Send guess" }
                .clickable(
                    enabled = canSend,
                    role = Role.Button,
                    onClick = { onAction(GameAction.SendGuess) },
                ),
            contentAlignment = Alignment.Center,
        ) {
            SbIcon(
                icon = SbIcons.Arrow,
                contentDescription = null,
                tint = if (canSend) colors.onPrimary else colors.onDisabled,
                size = 18.dp,
            )
        }
    }
}

/**
 * Scoreboard collapsible strip under the top bar on Compact (Task 5.5).
 */
@Composable
internal fun CompactScoreStrip(scores: List<ScoreLineUi>, modifier: Modifier = Modifier) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    Row(
        modifier = modifier
            .fillMaxWidth()
            .block(SyncBoardTheme.shapes.md, fill = colors.surfaceVariant)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = spacing.md, vertical = spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        scores.forEachIndexed { index, score ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
                Avatar(
                    label = initialsOf(score.name),
                    color = colors.presence(index.mod(8)),
                    size = 20.dp,
                )
                if (score.isDrawer) {
                    SbIcon(SbIcons.Pen, "Drawer", tint = colors.accentGame, size = 12.dp)
                }
                Text(
                    text = "${if (score.isLocal) "You" else score.name}: ${score.points}",
                    style = SyncBoardTheme.typography.caption.copy(
                        fontWeight = if (score.isLocal) FontWeight.Bold else FontWeight.Normal,
                    ),
                    color = if (score.isOffline) colors.onSurfaceMuted else colors.onSurface,
                )
            }
        }
    }
}

/**
 * 320dp chat column on Expanded (Scoreboard at top, Feed in middle, Guess input at bottom).
 */
@Composable
internal fun ExpandedSidePanel(
    state: GameUiState,
    onAction: (GameAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing

    Column(
        modifier = modifier
            .fillMaxSize()
            .block(SyncBoardTheme.shapes.lg, fill = colors.surface)
            .padding(spacing.md),
        verticalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        // Scoreboard header & list
        Text("Scoreboard", style = SyncBoardTheme.typography.label)
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            state.scores.forEachIndexed { index, score ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = spacing.xxs),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Avatar(
                            label = initialsOf(score.name),
                            color = colors.presence(index.mod(8)),
                            size = 24.dp,
                        )
                        if (score.isDrawer) {
                            SbIcon(SbIcons.Pen, "Drawing", tint = colors.accentGame, size = 14.dp)
                        }
                        Text(
                            text = if (score.isLocal) "You" else score.name,
                            style = SyncBoardTheme.typography.bodySmall.copy(
                                fontWeight = if (score.isLocal) FontWeight.Bold else FontWeight.Normal,
                            ),
                            color = if (score.isOffline) colors.onSurfaceMuted else colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "${score.points} pts",
                            style = SyncBoardTheme.typography.mono.copy(fontSize = 12.sp),
                            color = colors.onSurface,
                        )
                        if (score.canRemove) {
                            SbIconButton(
                                icon = SbIcons.Delete,
                                contentDescription = "Remove ${score.name}",
                                onClick = { onAction(GameAction.RequestRemovePlayer(score.peerId)) },
                                size = 28.dp,
                            )
                        }
                    }
                }
            }
        }

        // Feed
        Text("Chat & guesses", style = SyncBoardTheme.typography.label)
        FeedArea(
            feed = state.feed,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        )

        // Guess input
        if (!state.isDrawer) {
            GuessInput(state = state, onAction = onAction)
        }
    }
}
