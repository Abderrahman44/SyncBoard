package org.abdat.syncboard.quiz.ui

import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.abdat.syncboard.designsystem.components.ButtonSize
import org.abdat.syncboard.designsystem.components.ButtonStyle
import org.abdat.syncboard.designsystem.components.SbButton
import org.abdat.syncboard.designsystem.icons.SbIcon
import org.abdat.syncboard.designsystem.icons.SbIcons
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme
import org.abdat.syncboard.quiz.domain.QuizLimits
import org.abdat.syncboard.quiz.presentation.QuizLobbyViewModel
import org.abdat.syncboard.session.domain.Session

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QuizLobbyScreen(
    viewModel: QuizLobbyViewModel,
    onBack: () -> Unit,
    onSessionStarted: (Session) -> Unit,
) {
    val state by viewModel.state.collectAsState()
    val spacing = SyncBoardTheme.spacing
    // System back, the iOS edge swipe and Esc do what the Back button does (app-screens spec).
    NavigationBackHandler(rememberNavigationEventState(NavigationEventInfo.None), onBackCompleted = onBack)

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                    .padding(horizontal = spacing.screenHorizontal, vertical = spacing.md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    SbIcon(SbIcons.Back, contentDescription = "Back")
                }
                Spacer(modifier = Modifier.width(spacing.inlineGap))
                Text(
                    text = "Quiz Game Setup",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
            }
        },
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = spacing.screenHorizontal, vertical = spacing.sm),
        ) {
            // Section 1: Quiz Bank Selection
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Question Banks",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                SbButton(
                    text = "+ Import CSV",
                    onClick = { viewModel.openImportDialog() },
                    style = ButtonStyle.Tonal,
                )
            }

            Spacer(modifier = Modifier.height(spacing.itemGap))

            if (state.banks.isEmpty()) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    ),
                ) {
                    Column(
                        modifier = Modifier.padding(spacing.dialogPadding),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = "No quiz banks in library yet.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(spacing.itemGap))
                        SbButton(
                            text = "Import a CSV File",
                            onClick = { viewModel.openImportDialog() },
                            style = ButtonStyle.Primary,
                        )
                    }
                }
            } else {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.itemGap),
                    verticalArrangement = Arrangement.spacedBy(spacing.itemGap),
                ) {
                    state.banks.forEach { bankSummary ->
                        val isSelected = state.selectedBank?.id == bankSummary.id
                        Card(
                            modifier = Modifier
                                .clickable { viewModel.selectBank(bankSummary.id) }
                                .fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (isSelected) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                                },
                            ),
                        ) {
                            Column(modifier = Modifier.padding(spacing.cardPadding)) {
                                Text(
                                    text = bankSummary.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                )
                                Spacer(modifier = Modifier.height(spacing.xs))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.2f))
                                            .padding(horizontal = spacing.xs, vertical = spacing.xxs),
                                    ) {
                                        Text(
                                            text = bankSummary.subject,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.secondary,
                                            fontWeight = FontWeight.Medium,
                                        )
                                    }
                                    Text(
                                        text = "${bankSummary.questionCount} Qs",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Section 2: Category Filters
            if (state.selectedBank != null && state.categories.isNotEmpty()) {
                Spacer(modifier = Modifier.height(spacing.sectionGap))
                Text(
                    text = "Filter Categories (Multi-select)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "Select one or more categories, or leave all unselected to include everything.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = spacing.xxs, bottom = spacing.sm),
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(spacing.inlineGap),
                    verticalArrangement = Arrangement.spacedBy(spacing.xs),
                ) {
                    val allSelected = state.selectedCategories.isEmpty()
                    FilterChip(
                        selected = allSelected,
                        onClick = {
                            if (!allSelected) {
                                state.categories.forEach {
                                    if (it.category in state.selectedCategories) {
                                        viewModel.toggleCategory(it.category)
                                    }
                                }
                            }
                        },
                        label = { Text("All (${state.selectedBank?.questionCount ?: 0})") },
                    )

                    state.categories.forEach { cat ->
                        val selected = cat.category in state.selectedCategories
                        FilterChip(
                            selected = selected,
                            onClick = { viewModel.toggleCategory(cat.category) },
                            label = { Text("${cat.category} (${cat.questionCount})") },
                        )
                    }
                }

                // Section 3: Question Count Slider
                Spacer(modifier = Modifier.height(spacing.sectionGap))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Questions in Match",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "${state.questionCount} / ${state.maxQuestionCount}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                if (state.maxQuestionCount > 1) {
                    Slider(
                        value = state.questionCount.toFloat(),
                        onValueChange = { viewModel.setQuestionCount(it.toInt()) },
                        valueRange = 1f..state.maxQuestionCount.toFloat(),
                        steps = (state.maxQuestionCount - 2).coerceAtLeast(0),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                // Section 4: Timer & Host Plays
                Spacer(modifier = Modifier.height(spacing.sectionGap))
                Text(
                    text = "Total Match Timer",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(modifier = Modifier.height(spacing.sm))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(spacing.inlineGap),
                ) {
                    QuizLimits.ALLOWED_SECONDS.forEach { sec ->
                        val labelText = if (sec >= 60) "${sec / 60} min" else "${sec}s"
                        FilterChip(
                            selected = state.seconds == sec,
                            onClick = { viewModel.setSeconds(sec) },
                            label = { Text(labelText) },
                        )
                    }
                }

                Spacer(modifier = Modifier.height(spacing.sectionGap))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = spacing.inlineGap)) {
                        Text(
                            text = "Host Plays as Competing Player",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = "Allow session host to submit answers and earn leaderboard points",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = state.hostPlays,
                        onCheckedChange = { viewModel.setHostPlays(it) },
                    )
                }
            }

            // Section 5: Session Details & Launch
            Spacer(modifier = Modifier.height(spacing.sectionGap))
            HorizontalDivider()
            Spacer(modifier = Modifier.height(spacing.lg))

            Text(
                text = "Session Details",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(modifier = Modifier.height(spacing.itemGap))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.itemGap),
            ) {
                OutlinedTextField(
                    value = state.sessionName,
                    onValueChange = { viewModel.setSessionName(it) },
                    label = { Text("Session Name") },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                )
                OutlinedTextField(
                    value = state.sessionPin,
                    onValueChange = { viewModel.setSessionPin(it) },
                    label = { Text("PIN (Optional)") },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                )
            }

            if (state.errorMessage != null) {
                Spacer(modifier = Modifier.height(spacing.itemGap))
                Text(
                    text = state.errorMessage!!,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            Spacer(modifier = Modifier.height(spacing.sectionGap))

            SbButton(
                text = "Launch Quiz Match",
                onClick = { viewModel.startMatch(onSessionStarted) },
                enabled = state.selectedBank != null && state.questionCount >= 1 && !state.isLoading,
                loading = state.isLoading,
                size = ButtonSize.Large,
                modifier = Modifier.fillMaxWidth(),
                style = ButtonStyle.Primary,
            )

            Spacer(modifier = Modifier.height(spacing.xxl))
        }
    }

    QuizImportDialog(
        isOpen = state.isImportDialogOpen,
        preview = state.importPreview,
        isLoading = state.isLoading,
        errorMessage = state.errorMessage,
        onClose = { viewModel.closeImportDialog() },
        onCsvPicked = { name, content -> viewModel.previewCsv(name, content) },
        onTitleChanged = { viewModel.updateImportTitle(it) },
        onSubjectChanged = { viewModel.updateImportSubject(it) },
        onSave = { viewModel.saveImportedBank() },
    )
}
