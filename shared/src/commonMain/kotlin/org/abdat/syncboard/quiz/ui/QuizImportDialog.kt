package org.abdat.syncboard.quiz.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.dialogs.FileKitType
import io.github.vinceglb.filekit.dialogs.compose.rememberFilePickerLauncher
import io.github.vinceglb.filekit.name
import io.github.vinceglb.filekit.readBytes
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.abdat.syncboard.designsystem.adaptive.plainTextClipEntry
import org.abdat.syncboard.designsystem.components.ButtonStyle
import org.abdat.syncboard.designsystem.components.SbButton
import org.abdat.syncboard.designsystem.icons.SbIcons
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme
import org.abdat.syncboard.quiz.data.CsvQuizParser
import org.abdat.syncboard.quiz.presentation.ImportPreviewState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QuizImportDialog(
    isOpen: Boolean,
    preview: ImportPreviewState?,
    isLoading: Boolean,
    errorMessage: String?,
    onClose: () -> Unit,
    onCsvPicked: (fileName: String, content: String) -> Unit,
    onTitleChanged: (String) -> Unit,
    onSubjectChanged: (String) -> Unit,
    onSave: () -> Unit,
) {
    if (!isOpen) return

    val spacing = SyncBoardTheme.spacing
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboard.current
    var promptCopied by remember { mutableStateOf(false) }
    val copyAiPrompt: () -> Unit = {
        scope.launch {
            clipboard.setClipEntry(plainTextClipEntry(CsvQuizParser.AI_PROMPT_TEMPLATE))
            promptCopied = true
            delay(2000)
            promptCopied = false
        }
    }

    val fileLauncher = rememberFilePickerLauncher(type = FileKitType.File(listOf("csv"))) { file: PlatformFile? ->
        if (file != null) {
            scope.launch {
                val bytes = file.readBytes()
                val content = bytes.decodeToString()
                onCsvPicked(file.name, content)
            }
        }
    }

    Dialog(onDismissRequest = onClose) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .heightIn(max = 680.dp),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
        ) {
            Column(
                modifier = Modifier
                    .padding(spacing.dialogPadding)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    text = "Import Quiz Questions",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "Upload a CSV file containing questions, options A-D, and answer keys.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = spacing.xs, bottom = spacing.lg),
                )

                if (preview == null) {
                    // Empty state: instructions, AI prompt copy, & pick button
                    Card(
                        modifier = Modifier.fillMaxWidth().padding(vertical = spacing.sm),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        ),
                    ) {
                        Column(
                            modifier = Modifier.padding(spacing.lg),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = "Expected CSV Header:",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(modifier = Modifier.height(spacing.xs))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(MaterialTheme.colorScheme.surface)
                                    .padding(spacing.sm),
                            ) {
                                SelectionContainer {
                                    Text(
                                        text = CsvQuizParser.CSV_HEADER,
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(spacing.sm))
                            Text(
                                text = "Copy the AI prompt below to generate a compliant .csv file with an AI assistant, download it, and upload it here.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(modifier = Modifier.height(spacing.lg))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(spacing.itemGap, Alignment.CenterHorizontally),
                                verticalArrangement = Arrangement.spacedBy(spacing.sm),
                            ) {
                                SbButton(
                                    text = if (promptCopied) "Copied!" else "Copy AI Prompt",
                                    onClick = copyAiPrompt,
                                    style = ButtonStyle.Tonal,
                                    icon = if (promptCopied) SbIcons.Check else SbIcons.Copy,
                                )
                                SbButton(
                                    text = "Select CSV File",
                                    onClick = { fileLauncher.launch() },
                                    style = ButtonStyle.Primary,
                                )
                            }
                        }
                    }
                } else {
                    // Preview state
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(
                                text = preview.fileName,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = if (preview.isValid) "${preview.questions.size} questions parsed successfully" else "${preview.errors.size} error(s) found",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (preview.isValid) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                            )
                        }
                        SbButton(
                            text = "Change File",
                            onClick = { fileLauncher.launch() },
                            style = ButtonStyle.Secondary,
                        )
                    }

                    Spacer(modifier = Modifier.height(spacing.lg))

                    OutlinedTextField(
                        value = preview.title,
                        onValueChange = onTitleChanged,
                        label = { Text("Quiz Bank Name") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )

                    Spacer(modifier = Modifier.height(spacing.sm))

                    OutlinedTextField(
                        value = preview.subject,
                        onValueChange = onSubjectChanged,
                        label = { Text("Subject / Topic Tag (e.g. ML, Physics, Math)") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                    )

                    Spacer(modifier = Modifier.height(spacing.lg))

                    if (preview.errors.isNotEmpty()) {
                        Text(
                            text = "Parsing Errors (${preview.errors.size})",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.error,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(modifier = Modifier.height(spacing.xs))
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.4f))
                                .padding(spacing.md),
                        ) {
                            preview.errors.take(8).forEach { err ->
                                Text(
                                    text = "Line ${err.lineNumber}: ${err.message}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(vertical = spacing.xxs),
                                )
                            }
                            if (preview.errors.size > 8) {
                                Text(
                                    text = "... and ${preview.errors.size - 8} more errors",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(spacing.itemGap))
                        SbButton(
                            text = if (promptCopied) "Copied!" else "Copy AI Prompt",
                            onClick = copyAiPrompt,
                            style = ButtonStyle.Tonal,
                            icon = if (promptCopied) SbIcons.Check else SbIcons.Copy,
                        )
                    } else {
                        // Category Breakdown
                        Text(
                            text = "Categories Detected (${preview.categories.size}):",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(modifier = Modifier.height(spacing.sm))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(spacing.inlineGap),
                            verticalArrangement = Arrangement.spacedBy(spacing.xs),
                        ) {
                            preview.categories.forEach { cat ->
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(MaterialTheme.colorScheme.secondaryContainer)
                                        .padding(horizontal = spacing.sm, vertical = spacing.xs),
                                ) {
                                    Text(
                                        text = "${cat.category} (${cat.questionCount})",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(spacing.lg))

                        // Preview first question
                        val firstQ = preview.questions.firstOrNull()
                        if (firstQ != null) {
                            Text(
                                text = "Sample Question (Q1):",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = spacing.xs),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                                ),
                            ) {
                                Column(modifier = Modifier.padding(spacing.md)) {
                                    Text(
                                        text = firstQ.prompt,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                    )
                                    Spacer(modifier = Modifier.height(spacing.xs))
                                    firstQ.options.forEachIndexed { i, opt ->
                                        val optLetter = ('A' + i)
                                        val isCorrect = i == firstQ.correctIndex
                                        Text(
                                            text = "$optLetter: $opt ${if (isCorrect) "✓" else ""}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (isCorrect) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontWeight = if (isCorrect) FontWeight.Bold else FontWeight.Normal,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (errorMessage != null) {
                    Spacer(modifier = Modifier.height(spacing.itemGap))
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                Spacer(modifier = Modifier.height(spacing.dialogPadding))
                HorizontalDivider()
                Spacer(modifier = Modifier.height(spacing.lg))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SbButton(
                        text = "Cancel",
                        onClick = onClose,
                        style = ButtonStyle.Ghost,
                    )
                    Spacer(modifier = Modifier.width(spacing.itemGap))
                    SbButton(
                        text = "Save to Library",
                        onClick = onSave,
                        enabled = preview?.isValid == true && !isLoading,
                        loading = isLoading,
                        style = ButtonStyle.Primary,
                    )
                }
            }
        }
    }
}
