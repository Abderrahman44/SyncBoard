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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.abdat.syncboard.designsystem.adaptive.LayoutMode
import org.abdat.syncboard.designsystem.adaptive.LocalLayoutMode
import org.abdat.syncboard.designsystem.components.ButtonSize
import org.abdat.syncboard.designsystem.components.ButtonStyle
import org.abdat.syncboard.designsystem.components.ChipTone
import org.abdat.syncboard.designsystem.components.CountdownBlock
import org.abdat.syncboard.designsystem.components.SbButton
import org.abdat.syncboard.designsystem.components.SbTextField
import org.abdat.syncboard.designsystem.components.StatusChip
import org.abdat.syncboard.designsystem.theme.DialogShadow
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme
import org.abdat.syncboard.designsystem.theme.block
import org.abdat.syncboard.game.domain.GameLimits
import org.abdat.syncboard.game.presentation.GameAction
import org.abdat.syncboard.game.presentation.GameUiState

/**
 * Choosing phase (Screen 22):
 * - Drawer: Full-sun screen on Compact or centered 480dp dialog on sun backdrop on Expanded.
 *   Shows round chip, countdown, heading, line, word field with counter and "Start drawing".
 * - Guesser: Same sun screen with "<name> is choosing a word…" and countdown, no input.
 */
@Composable
internal fun ChoosingContent(
    state: GameUiState,
    onAction: (GameAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    val isExpanded = LocalLayoutMode.current == LayoutMode.Expanded
    val sec = ((state.remainingMillis ?: 15_000L) / 1000).coerceAtLeast(0).toInt()

    val isDrawer = state.isDrawer && state.canChooseWord
    val trimmed = state.customWordInput.trim()
    val isValid = trimmed.length in GameLimits.MIN_CUSTOM_WORD_LENGTH..GameLimits.MAX_CUSTOM_WORD_LENGTH

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.accentGame)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .imePadding(),
        contentAlignment = if (isExpanded) Alignment.Center else Alignment.TopCenter,
    ) {
        if (isExpanded) {
            Box(
                modifier = Modifier
                    .widthIn(max = 480.dp)
                    .fillMaxWidth()
                    .block(SyncBoardTheme.shapes.xl, shadow = DialogShadow, fill = colors.chrome)
                    .padding(spacing.dialogPadding),
            ) {
                ChoosingBody(
                    state = state,
                    sec = sec,
                    isDrawer = isDrawer,
                    isValid = isValid,
                    onAction = onAction,
                    onAccent = false,
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = spacing.screenHorizontal, vertical = spacing.lg),
            ) {
                ChoosingBody(
                    state = state,
                    sec = sec,
                    isDrawer = isDrawer,
                    isValid = isValid,
                    onAction = onAction,
                    onAccent = true,
                )
            }
        }
    }
}

@Composable
private fun ChoosingBody(
    state: GameUiState,
    sec: Int,
    isDrawer: Boolean,
    isValid: Boolean,
    onAction: (GameAction) -> Unit,
    onAccent: Boolean,
) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    val type = SyncBoardTheme.typography
    val contentColor = if (onAccent) colors.onAccent else colors.onSurface

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.xl),
    ) {
        // Top row: Round chip on left, CountdownBlock on right
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatusChip(
                text = "ROUND ${state.currentRound} / ${state.totalRounds}",
                tone = ChipTone.Dark,
            )
            CountdownBlock(seconds = sec)
        }

        // Heading & subtitle
        Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Text(
                text = if (isDrawer) "You're drawing! Pick a word." else "${state.drawerName} is choosing a word…",
                style = type.title.copy(fontSize = 28.sp, lineHeight = 34.sp),
                fontWeight = FontWeight.Bold,
                color = contentColor,
            )
            Text(
                text = if (isDrawer) {
                    "The others try to guess it from your drawing."
                } else {
                    "Get ready to guess as soon as they start drawing!"
                },
                style = type.body,
                color = if (onAccent) contentColor.copy(alpha = 0.85f) else colors.onSurfaceMuted,
            )
        }

        if (isDrawer) {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
                SbTextField(
                    value = state.customWordInput,
                    onValueChange = { text ->
                        if (text.length <= GameLimits.MAX_CUSTOM_WORD_LENGTH && !text.contains('\n')) {
                            onAction(GameAction.CustomWordInputChanged(text))
                        }
                    },
                    placeholder = "Type secret word (2–30 letters)…",
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = {
                        if (isValid) onAction(GameAction.SubmitCustomWord)
                    }),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = if (state.customWordInput.isNotEmpty() && state.customWordInput.trim().length < GameLimits.MIN_CUSTOM_WORD_LENGTH) {
                            "Min 2 characters"
                        } else "",
                        style = type.caption,
                        color = colors.error,
                    )
                    Text(
                        text = "${state.customWordInput.length}/${GameLimits.MAX_CUSTOM_WORD_LENGTH}",
                        style = type.caption,
                        color = if (state.customWordInput.length > GameLimits.MAX_CUSTOM_WORD_LENGTH) {
                            colors.error
                        } else if (onAccent) {
                            contentColor.copy(alpha = 0.8f)
                        } else {
                            colors.onSurfaceMuted
                        },
                    )
                }

                Spacer(Modifier.height(spacing.sm))

                SbButton(
                    text = "Start drawing",
                    onClick = { onAction(GameAction.SubmitCustomWord) },
                    enabled = isValid,
                    style = ButtonStyle.Primary,
                    size = ButtonSize.Large,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
internal fun WordSelectionModal(
    input: String,
    remainingMillis: Long?,
    onInputChanged: (String) -> Unit,
    onSubmit: () -> Unit,
) {
    // Legacy stub - superseded by ChoosingContent
}

@Composable
internal fun GuesserWaitingOverlay(
    drawerName: String,
    remainingMillis: Long?,
) {
    // Legacy stub - superseded by ChoosingContent
}
