package org.abdat.syncboard.quiz.ui

import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.abdat.syncboard.board.ui.JoinQrCode
import org.abdat.syncboard.designsystem.components.ButtonStyle
import org.abdat.syncboard.designsystem.components.SbButton
import org.abdat.syncboard.designsystem.components.SbIconButton
import org.abdat.syncboard.designsystem.icons.SbIcon
import org.abdat.syncboard.designsystem.icons.SbIcons
import org.abdat.syncboard.designsystem.adaptive.LayoutMode
import org.abdat.syncboard.designsystem.preview.SyncBoardPreview
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme
import org.abdat.syncboard.quiz.presentation.QuizGameState
import org.abdat.syncboard.quiz.presentation.QuizGameViewModel
import org.abdat.syncboard.session.domain.ConnectionStatus
import org.abdat.syncboard.session.domain.QuizPhase
import org.abdat.syncboard.session.domain.QuizQuestionWire
import androidx.compose.ui.tooling.preview.Preview

@Composable
fun QuizGameScreen(
    viewModel: QuizGameViewModel,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsState()
    var showLeaveConfirm by remember { mutableStateOf(false) }

    if (showLeaveConfirm) {
        AlertDialog(
            onDismissRequest = { showLeaveConfirm = false },
            title = { Text("Leave Quiz Session?") },
            text = { Text("Are you sure you want to exit the match? You will leave your current score.") },
            confirmButton = {
                TextButton(onClick = {
                    showLeaveConfirm = false
                    viewModel.leave()
                }) {
                    Text("Leave", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showLeaveConfirm = false }) {
                    Text("Stay")
                }
            },
        )
    }

    val spacing = SyncBoardTheme.spacing
    // A running match asks first; the podium leaves at once.
    val requestLeave = {
        if (state.view.phase == QuizPhase.Podium || state.view.isCompleted) {
            viewModel.leave()
        } else {
            showLeaveConfirm = true
        }
    }
    NavigationBackHandler(rememberNavigationEventState(NavigationEventInfo.None), onBackCompleted = requestLeave)

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            QuizTopBar(state = state, onBack = requestLeave)
        },
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)),
        ) {
            // Reconnection Alert Banner
            if (state.connectionStatus is ConnectionStatus.Reconnecting) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.errorContainer)
                        .padding(horizontal = spacing.screenHorizontal, vertical = spacing.sm),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.inlineGap),
                    ) {
                        SbIcon(SbIcons.WifiOff, null, tint = MaterialTheme.colorScheme.onErrorContainer, size = 18.dp)
                        Text(
                            text = "Connection lost. Reconnecting to host…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }

            // Phase Content
            when (state.view.phase) {
                QuizPhase.Lobby -> {
                    QuizLobbyWaitingView(
                        state = state,
                        onStartMatch = { viewModel.startMatch() },
                    )
                }

                QuizPhase.Question -> {
                    when {
                        state.view.isCompleted -> QuizCompletionView(
                            state = state,
                            onLeave = { viewModel.leave() },
                        )
                        state.view.isReviewing -> QuizReviewStepView(
                            state = state,
                            onGoTo = viewModel::goTo,
                            onFinish = viewModel::finish,
                        )
                        else -> QuizQuestionView(
                            state = state,
                            onOptionSelected = viewModel::selectOption,
                            onPrevious = viewModel::previous,
                            onNext = viewModel::next,
                            onGoTo = viewModel::goTo,
                        )
                    }
                }

                QuizPhase.Reveal -> {
                    QuizRevealView(
                        view = state.view,
                        localPeerId = state.session?.localPeerId,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = spacing.screenHorizontal, vertical = spacing.screenVertical)
                            .verticalScroll(rememberScrollState()),
                    )
                }

                QuizPhase.Podium -> {
                    QuizPodiumScreen(
                        view = state.view,
                        isHost = state.isHost,
                        localPeerId = state.session?.localPeerId,
                        onPlayAgain = { viewModel.startMatch() },
                        onLeave = { viewModel.leave() },
                    )
                }
            }
        }
    }
}

@Composable
private fun QuizTopBar(
    state: QuizGameState,
    onBack: () -> Unit,
) {
    val spacing = SyncBoardTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .padding(horizontal = spacing.screenHorizontal, vertical = spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SbIconButton(
            icon = SbIcons.Back,
            contentDescription = "Back",
            onClick = onBack,
        )

        Spacer(modifier = Modifier.width(spacing.itemGap))

        Column(modifier = Modifier.weight(1f)) {
            val titleText = when (state.view.phase) {
                QuizPhase.Lobby -> "Quiz Lobby"
                QuizPhase.Question -> {
                    if (state.view.isCompleted) {
                        "Quiz Results"
                    } else if (state.view.isReviewing) {
                        "Review answers"
                    } else {
                        val qNum = (state.view.questionIndex ?: 0) + 1
                        val total = state.view.bank?.questions?.size ?: state.view.settings.rounds
                        "Question $qNum of $total"
                    }
                }
                QuizPhase.Reveal -> "Review"
                QuizPhase.Podium -> "Match Complete"
            }
            Text(
                text = titleText,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )

            state.view.currentQuestion?.category?.let { category ->
                Text(
                    text = category,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }

        // Participants indicator in Lobby
        if (state.view.phase == QuizPhase.Lobby) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(horizontal = spacing.sm, vertical = spacing.xs),
            ) {
                SbIcon(SbIcons.Users, null, size = 16.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    text = "${state.view.scores.size}",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun QuizLobbyWaitingView(
    state: QuizGameState,
    onStartMatch: () -> Unit,
) {
    val spacing = SyncBoardTheme.spacing
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = spacing.screenHorizontal, vertical = spacing.screenVertical),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(modifier = Modifier.height(spacing.lg))

        Text(
            text = "🎯",
            fontSize = 52.sp,
        )
        Spacer(modifier = Modifier.height(spacing.sm))
        Text(
            text = "Ready to Play!",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = if (state.isHost) {
                "Invite players to join this session via LAN, then launch the match."
            } else {
                "Waiting for host to start the quiz match…"
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = spacing.lg, vertical = spacing.xs),
        )

        // QR Code & Network Address for Host
        if (state.isHost && state.joinLink != null) {
            Spacer(modifier = Modifier.height(spacing.itemGap))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White)
                    .padding(spacing.cardPadding),
                contentAlignment = Alignment.Center,
            ) {
                JoinQrCode(
                    link = state.joinLink,
                    sessionTitle = state.session?.session?.name?.value ?: "Quiz",
                    showFirewallHint = false,
                )
            }
            Spacer(modifier = Modifier.height(spacing.sm))
            state.session?.session?.address?.let { addr ->
                Text(
                    text = "Address: ${addr.host}:${addr.port}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }

        if (!state.isHost) {
            Spacer(modifier = Modifier.height(spacing.lg))
            CircularProgressIndicator(modifier = Modifier.size(36.dp))
        }

        Spacer(modifier = Modifier.height(spacing.lg))

        // Joined players list
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
            ),
            shape = RoundedCornerShape(16.dp),
        ) {
            Column(modifier = Modifier.padding(spacing.cardPadding)) {
                Text(
                    text = "Players in Session (${state.view.scores.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(spacing.sm))

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(spacing.xs),
                ) {
                    items(state.view.scores) { line ->
                        val isMe = line.peer == state.session?.localPeerId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (isMe) MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)
                                    else Color.Transparent,
                                )
                                .padding(horizontal = spacing.md, vertical = spacing.xs),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(spacing.inlineGap),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (line.online) SyncBoardTheme.colors.success else SyncBoardTheme.colors.onSurfaceMuted,
                                        ),
                                )
                                Text(
                                    text = line.name.value,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isMe) FontWeight.Bold else FontWeight.Normal,
                                )
                                if (isMe) {
                                    Text(
                                        text = "(You)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Host launch button
        if (state.isHost) {
            Spacer(modifier = Modifier.height(spacing.lg))
            SbButton(
                text = "Start Quiz Match",
                onClick = onStartMatch,
                style = ButtonStyle.Primary,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun QuizQuestionView(
    state: QuizGameState,
    onOptionSelected: (Int) -> Unit,
    onPrevious: () -> Unit = {},
    onNext: () -> Unit = {},
    onGoTo: (Int) -> Unit = {},
) {
    val q = state.view.currentQuestion ?: return
    val spacing = SyncBoardTheme.spacing
    val totalSeconds = state.view.settings.seconds
    val remainingSeconds = state.remainingSeconds
    val progress = if (totalSeconds > 0) {
        (remainingSeconds.toFloat() / totalSeconds.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    val isUrgent = remainingSeconds <= 60
    val minutes = remainingSeconds / 60
    val seconds = remainingSeconds % 60
    val formattedTime = if (minutes > 0) {
        "${minutes}:${seconds.toString().padStart(2, '0')}"
    } else {
        "${seconds}s"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = spacing.screenHorizontal, vertical = spacing.screenVertical),
    ) {
        // Countdown Progress Bar & Time Label
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Total Match Time",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = formattedTime,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = if (isUrgent) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            )
        }

        Spacer(modifier = Modifier.height(spacing.xs))

        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp)),
            color = if (isUrgent) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
        )

        if (state.canNavigate) {
            Spacer(modifier = Modifier.height(spacing.md))
            QuestionDots(
                total = state.view.totalQuestions,
                current = state.view.questionIndex,
                answered = state.view.answeredIndices,
                onGoTo = onGoTo,
            )
        }

        Spacer(modifier = Modifier.height(spacing.lg))

        // Spectator Banner if Host is not playing
        if (state.isHost && !state.view.settings.hostPlays) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = spacing.itemGap),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                ),
                shape = RoundedCornerShape(10.dp),
            ) {
                Text(
                    text = "Spectator Mode (Host is not competing in this match)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.sm),
                )
            }
        }

        // Question Prompt Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
            ),
            shape = RoundedCornerShape(16.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(spacing.lg),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = q.prompt,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                )
            }
        }

        Spacer(modifier = Modifier.height(spacing.lg))

        // 4 Option Buttons (Flexible vertical growth, no truncation)
        Column(
            verticalArrangement = Arrangement.spacedBy(spacing.itemGap),
            modifier = Modifier.fillMaxWidth(),
        ) {
            q.options.forEachIndexed { index, optionText ->
                val isSelected = state.selectedOption == index
                val hasSelectedAny = state.selectedOption != null
                val letter = ('A' + index).toString()
                val answerColors = SyncBoardTheme.colors
                val badgeColor = answerColors.quizAnswers.getOrElse(index) { answerColors.primary }

                val optionBg = when {
                    isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                    hasSelectedAny -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f)
                    else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                }

                val fontSize = if (optionText.length > 80) 14.sp else 16.sp

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(optionBg)
                        .border(
                            width = if (isSelected) 2.dp else 1.dp,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                            shape = RoundedCornerShape(12.dp),
                        )
                        .clickable(enabled = state.canSubmitAnswer) {
                            onOptionSelected(index)
                        }
                        .padding(horizontal = spacing.cardPadding, vertical = spacing.md),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(spacing.itemGap),
                        modifier = Modifier.weight(1f),
                    ) {
                        // Letter badge
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(badgeColor)
                                .border(2.dp, answerColors.outline, RoundedCornerShape(8.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = letter,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = answerColors.onAccent,
                            )
                        }

                        // Option text
                        Text(
                            text = optionText,
                            style = MaterialTheme.typography.bodyLarge.copy(fontSize = fontSize),
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    // Selected Checkmark
                    if (isSelected) {
                        Text(
                            text = "✓ Selected",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(start = spacing.inlineGap),
                        )
                    }
                }
            }
        }

        if (state.canNavigate) {
            val idx = state.view.questionIndex ?: 0
            val isLast = idx >= state.view.totalQuestions - 1
            Spacer(modifier = Modifier.height(spacing.lg))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.itemGap),
            ) {
                SbButton(
                    text = "Previous",
                    onClick = onPrevious,
                    style = ButtonStyle.Secondary,
                    enabled = idx > 0,
                    modifier = Modifier.weight(1f),
                )
                SbButton(
                    text = if (isLast) "Review" else "Next",
                    onClick = onNext,
                    style = if (isLast) ButtonStyle.Primary else ButtonStyle.Secondary,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        Spacer(modifier = Modifier.height(spacing.xl))
    }
}

/** Numbered dots: filled = answered, ringed = shown; tap to jump to that question. */
@Composable
private fun QuestionDots(
    total: Int,
    current: Int?,
    answered: Set<Int>,
    onGoTo: (Int) -> Unit,
) {
    val spacing = SyncBoardTheme.spacing
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
    ) {
        for (i in 0 until total) {
            val isAnswered = i in answered
            val isCurrent = i == current
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(
                        if (isAnswered) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                    )
                    .border(
                        width = if (isCurrent) 2.dp else 0.dp,
                        color = if (isCurrent) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                        shape = CircleShape,
                    )
                    .clickable { onGoTo(i) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "${i + 1}",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                    color = if (isAnswered) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** The step after the last question: every answer at a glance, jump back to change, then finish. */
@Composable
private fun QuizReviewStepView(
    state: QuizGameState,
    onGoTo: (Int) -> Unit,
    onFinish: () -> Unit,
) {
    val spacing = SyncBoardTheme.spacing
    val questions = state.view.bank?.questions.orEmpty()
    val missing = state.view.totalQuestions - state.view.answeredIndices.size
    var confirmFinish by remember { mutableStateOf(false) }

    if (confirmFinish) {
        AlertDialog(
            onDismissRequest = { confirmFinish = false },
            title = { Text("Finish quiz?") },
            text = { Text("You won't be able to change your answers after finishing.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmFinish = false
                    onFinish()
                }) { Text("Finish") }
            },
            dismissButton = {
                TextButton(onClick = { confirmFinish = false }) { Text("Keep reviewing") }
            },
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = spacing.screenHorizontal, vertical = spacing.screenVertical),
    ) {
        Text(
            text = if (missing > 0) "$missing question(s) not answered yet" else "All questions answered",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = if (missing > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
        )
        Text(
            text = "Tap a question to change its answer.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(spacing.md))

        questions.forEachIndexed { qIdx, question ->
            val chosen = state.view.localAnswers[qIdx]
            val isAnswered = qIdx in state.view.answeredIndices
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = spacing.xs)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                    .clickable { onGoTo(qIdx) }
                    .padding(horizontal = spacing.cardPadding, vertical = spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.itemGap),
            ) {
                Text(
                    text = "${qIdx + 1}.",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = question.prompt,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = when {
                        chosen != null -> ('A' + chosen).toString()
                        isAnswered -> "✓"
                        else -> "Not answered"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (isAnswered) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                )
            }
        }

        Spacer(modifier = Modifier.height(spacing.lg))
        SbButton(
            text = "Finish quiz",
            onClick = { confirmFinish = true },
            style = ButtonStyle.Primary,
            enabled = state.canFinish,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(spacing.xl))
    }
}

@Composable
private fun QuizCompletionView(
    state: QuizGameState,
    onLeave: () -> Unit,
) {
    val spacing = SyncBoardTheme.spacing
    val totalQuestions = state.view.bank?.questions?.size ?: state.view.settings.rounds
    val answeredCount = state.view.localAnswers.size
    val key = state.view.answerKey

    val correctCount = key?.items?.count { item ->
        state.view.localAnswers[item.questionIndex] == item.correctIndex
    } ?: 0

    val percentage = if (totalQuestions > 0) ((correctCount.toFloat() / totalQuestions) * 100).toInt() else 0

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = spacing.screenHorizontal, vertical = spacing.screenVertical),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(modifier = Modifier.height(spacing.lg))
        Text(text = "🎉", fontSize = 52.sp)
        Spacer(modifier = Modifier.height(spacing.sm))
        Text(
            text = "Quiz Completed!",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
        )
        Spacer(modifier = Modifier.height(spacing.xs))
        Text(
            text = "You answered all $answeredCount of $totalQuestions questions.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(modifier = Modifier.height(spacing.sectionGap))

        // Summary Score Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
            ),
            shape = RoundedCornerShape(16.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(spacing.lg),
                horizontalArrangement = Arrangement.SpaceAround,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "$correctCount / $totalQuestions",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = "Correct Answers",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "$percentage%",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                    Text(
                        text = "Score Rate",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(spacing.sectionGap))

        // Live standings: finished players keep receiving updates until the podium.
        if (state.view.rankedScores.isNotEmpty()) {
            val me = state.session?.localPeerId
            val myRank = state.view.rankedScores.firstOrNull { it.peer == me }?.rank
            Text(
                text = myRank?.let { "You're #$it so far" } ?: "Standings",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(spacing.sm))
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                ),
                shape = RoundedCornerShape(12.dp),
            ) {
                Column(modifier = Modifier.padding(spacing.cardPadding), verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                    state.view.rankedScores.forEach { line ->
                        val peerProgress = state.view.progress.firstOrNull { it.peerId == line.peer }
                        val stillPlaying = peerProgress != null && !peerProgress.completed
                        val isMe = line.peer == me
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "#${line.rank}  ${line.name.value}" + if (isMe) " (You)" else "",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (isMe) FontWeight.Bold else FontWeight.Medium,
                            )
                            Text(
                                text = if (stillPlaying) {
                                    "Q ${peerProgress?.questionsAnswered ?: 0}/$totalQuestions · playing"
                                } else {
                                    "${line.points} pts"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = if (stillPlaying) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(spacing.sectionGap))
        }

        // Detailed Question-by-Question Review Section
        if (key != null && state.view.bank != null) {
            Text(
                text = "Answers Review",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(spacing.itemGap))

            state.view.bank.questions.forEachIndexed { qIdx, question ->
                val chosenOpt = state.view.localAnswers[qIdx]
                val keyItem = key.items.firstOrNull { it.questionIndex == qIdx }
                val isCorrect = (chosenOpt != null && keyItem != null && chosenOpt == keyItem.correctIndex)

                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = spacing.itemGap),
                    colors = CardDefaults.cardColors(
                        containerColor = SyncBoardTheme.colors.surface,
                    ),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Column(modifier = Modifier.padding(spacing.cardPadding)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Question ${qIdx + 1}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (isCorrect) SyncBoardTheme.colors.success else SyncBoardTheme.colors.error,
                            )
                            Text(
                                text = if (isCorrect) "✓ Correct" else "✗ Incorrect",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (isCorrect) SyncBoardTheme.colors.success else SyncBoardTheme.colors.error,
                            )
                        }

                        Spacer(modifier = Modifier.height(spacing.xs))
                        Text(text = question.prompt, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)

                        Spacer(modifier = Modifier.height(spacing.sm))
                        question.options.forEachIndexed { optIdx, optText ->
                            val isChosen = chosenOpt == optIdx
                            val isActualCorrect = keyItem?.correctIndex == optIdx

                            val optBg = when {
                                isActualCorrect -> SyncBoardTheme.colors.successContainer
                                isChosen -> SyncBoardTheme.colors.errorContainer
                                else -> Color.Transparent
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(optBg)
                                    .padding(horizontal = spacing.sm, vertical = spacing.xs),
                                verticalAlignment = Alignment.Top,
                            ) {
                                val letter = ('A' + optIdx).toString()
                                Text(
                                    text = "$letter. ",
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Text(
                                    text = optText,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f),
                                )
                                if (isActualCorrect) {
                                    Text(text = " (Correct)", color = SyncBoardTheme.colors.onSuccessContainer, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall)
                                } else if (isChosen) {
                                    Text(text = " (Your pick)", color = SyncBoardTheme.colors.onErrorContainer, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }

                        keyItem?.explanation?.takeIf { it.isNotBlank() }?.let { expl ->
                            Spacer(modifier = Modifier.height(spacing.sm))
                            Text(
                                text = "Explanation: $expl",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        } else {
            // Awaiting key
            Text(
                text = "Submitting your answers…",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Spacer(modifier = Modifier.height(spacing.lg))
        SbButton(
            text = "Exit Match",
            onClick = onLeave,
            style = ButtonStyle.Ghost,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(spacing.xl))
    }
}

private val sampleLongQuestion = QuizQuestionWire(
    id = 1,
    category = "Machine Learning Theory",
    prompt = "What is the primary distinction between model parameters and hyperparameters during deep neural network optimization and training workflows?",
    options = listOf(
        "Parameters are learned or estimated automatically from training data, while hyperparameters are configurations set outside the model to guide training.",
        "Parameters are set manually by users, while hyperparameters are learned automatically from data using gradient descent.",
        "Hyperparameters are the final coefficients calculated in linear regression models.",
        "Parameters include settings like learning rate, batch size, and the number of hidden units.",
    ),
)

@Preview
@Composable
private fun QuizQuestionLongTextPreviewMobile() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    QuizQuestionView(
        state = QuizGameState(
            view = org.abdat.syncboard.quiz.domain.QuizView(
                phase = QuizPhase.Question,
                settings = org.abdat.syncboard.session.domain.QuizSettingsWire(rounds = 10, seconds = 300, bankId = "ml", hostPlays = true),
                questionIndex = 3,
                currentQuestion = sampleLongQuestion,
            ),
            selectedOption = 0,
            remainingSeconds = 185L,
            canSubmitAnswer = true,
        ),
        onOptionSelected = {},
    )
}

@Preview
@Composable
private fun QuizQuestionLongTextPreviewExpanded() = SyncBoardPreview(dark = true, LayoutMode.Expanded) {
    QuizQuestionView(
        state = QuizGameState(
            view = org.abdat.syncboard.quiz.domain.QuizView(
                phase = QuizPhase.Question,
                settings = org.abdat.syncboard.session.domain.QuizSettingsWire(rounds = 10, seconds = 300, bankId = "ml", hostPlays = true),
                questionIndex = 3,
                currentQuestion = sampleLongQuestion,
            ),
            selectedOption = 0,
            remainingSeconds = 45L,
            canSubmitAnswer = true,
        ),
        onOptionSelected = {},
    )
}
