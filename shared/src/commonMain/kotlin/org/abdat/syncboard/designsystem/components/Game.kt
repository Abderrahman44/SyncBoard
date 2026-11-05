package org.abdat.syncboard.designsystem.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import org.abdat.syncboard.designsystem.adaptive.LayoutMode
import org.abdat.syncboard.designsystem.adaptive.LocalPointerKind
import org.abdat.syncboard.designsystem.adaptive.PointerKind
import org.abdat.syncboard.designsystem.icons.SbIcon
import org.abdat.syncboard.designsystem.icons.SbIcons
import org.abdat.syncboard.designsystem.preview.PreviewDims
import org.abdat.syncboard.designsystem.preview.SyncBoardPreview
import org.abdat.syncboard.designsystem.theme.BlockShadow
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme
import org.abdat.syncboard.designsystem.theme.block
import org.abdat.syncboard.designsystem.theme.pressableBlock
import org.jetbrains.compose.resources.DrawableResource

// ── PIN keypad ──────────────────────────────────────────────────────────────

/** One input to [PinKeypad]: a digit or Backspace. Anything else never becomes a [PinInput]. */
internal sealed interface PinInput {
    data class Digit(val char: Char) : PinInput
    data object Backspace : PinInput
}

/** The value after an input, and whether that input just filled the last slot. */
internal data class PinStep(val value: String, val complete: Boolean)

/** [PinInput.Digit] for an ASCII digit code point, or null for any other character. */
internal fun pinDigitOf(codePoint: Int): PinInput.Digit? =
    if (codePoint in '0'.code..'9'.code) PinInput.Digit(codePoint.toChar()) else null

/**
 * The pure input logic of [PinKeypad]. A digit is appended until [length] digits are entered
 * (further digits are ignored), Backspace removes the last digit, and [PinStep.complete] is true
 * only for the input that reaches [length], so `onComplete` fires once per fill.
 */
internal fun pinStep(value: String, input: PinInput, length: Int = PinLength): PinStep = when (input) {
    is PinInput.Digit ->
        if (value.length >= length) PinStep(value, complete = false)
        else (value + input.char).let { PinStep(it, complete = it.length == length) }
    PinInput.Backspace -> PinStep(value.dropLast(1), complete = false)
}

private const val PinLength = 4

/**
 * Four sun slots over a 3×4 keypad. Hardware digits and Backspace work too: the keypad takes
 * focus when it first appears on pointer devices. [error], when set, turns the slots red.
 */
@Composable
fun PinKeypad(
    value: String,
    onValueChange: (String) -> Unit,
    onComplete: (String) -> Unit,
    modifier: Modifier = Modifier,
    error: String? = null,
) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    val focus = remember { FocusRequester() }
    val pointer = LocalPointerKind.current.current == PointerKind.Mouse
    LaunchedEffect(Unit) { if (pointer) runCatching { focus.requestFocus() } }
    fun send(input: PinInput) {
        val step = pinStep(value, input)
        if (step.value != value) onValueChange(step.value)
        if (step.complete) onComplete(step.value)
    }
    Column(
        modifier
            .focusRequester(focus)
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val input = if (event.key == Key.Backspace) PinInput.Backspace else pinDigitOf(event.utf16CodePoint)
                input?.let { send(it); true } ?: false
            }
            .focusable(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.blockGap)) {
            repeat(PinLength) { i ->
                val digit = value.getOrNull(i)
                Box(
                    Modifier
                        .size(52.dp + BlockShadow, 60.dp + BlockShadow)
                        .block(
                            SyncBoardTheme.shapes.md,
                            fill = colors.accentGame,
                            shadowColor = if (error != null) colors.error else Color.Unspecified,
                            outlineColor = if (error != null) colors.error else Color.Unspecified,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(digit?.toString() ?: "·", style = SyncBoardTheme.typography.title, color = colors.onAccent)
                }
            }
        }
        if (error != null) FieldError(error)
        listOf("123", "456", "789", " 0<").forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.blockGap)) {
                row.forEach { key ->
                    when (key) {
                        ' ' -> Spacer(Modifier.size(64.dp + BlockShadow, 48.dp + BlockShadow))
                        '<' -> KeypadKey("⌫", "Delete") { send(PinInput.Backspace) }
                        else -> KeypadKey(key.toString(), key.toString()) { send(PinInput.Digit(key)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun KeypadKey(text: String, description: String, onClick: () -> Unit) {
    val colors = SyncBoardTheme.colors
    val interaction = remember { MutableInteractionSource() }
    Box(
        Modifier
            .size(64.dp + BlockShadow, 48.dp + BlockShadow)
            .pressableBlock(interaction, SyncBoardTheme.shapes.md, fill = colors.surface, pressedFill = colors.primaryContainer)
            .semantics { contentDescription = description }
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = SyncBoardTheme.typography.titleSmall, color = colors.onSurface)
    }
}

// ── Podium ──────────────────────────────────────────────────────────────────

@Immutable
data class PodiumEntry(val name: String, val points: Int, val avatar: AvatarData)

/**
 * The top three as flat podium steps in 2–1–3 order, with round avatars. [entries] are in rank
 * order (first place first); fewer than three just leaves out the missing steps.
 */
@Composable
fun Podium(entries: ImmutableList<PodiumEntry>, modifier: Modifier = Modifier) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    val heights = listOf(96.dp, 72.dp, 56.dp)
    val order = listOf(1, 0, 2).filter { it < entries.size }
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing.blockGap, Alignment.CenterHorizontally), verticalAlignment = Alignment.Bottom) {
        order.forEach { rank ->
            val entry = entries[rank]
            Column(Modifier.width(96.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                Avatar(entry.avatar.label, entry.avatar.color, size = 44.dp, round = true)
                Text(entry.name, style = SyncBoardTheme.typography.label, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                Text("${entry.points} pts", style = SyncBoardTheme.typography.caption, color = colors.onSurfaceMuted)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(heights[rank] + BlockShadow)
                        .block(SyncBoardTheme.shapes.sm, fill = colors.podium[rank]),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Text("${rank + 1}", style = SyncBoardTheme.typography.title, color = colors.onAccent, modifier = Modifier.padding(top = spacing.sm))
                }
            }
        }
    }
}

// ── Answer block ────────────────────────────────────────────────────────────

enum class AnswerState { Idle, Selected, Correct, Wrong, Dimmed }

/**
 * A quiz answer: fill by [index] (A–D) plus a letter and a shape icon, so color is never the only
 * clue. [Correct] gets a check and a raised block, [Wrong] a cross in red, [Dimmed] fades out and
 * [Selected] stays pressed.
 */
@Composable
fun AnswerBlock(
    index: Int,
    text: String,
    state: AnswerState,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    val slot = index.mod(4)
    val shape: DrawableResource = listOf(SbIcons.Triangle, SbIcons.Diamond, SbIcons.Circle, SbIcons.Square)[slot]
    val letter = ('A' + slot).toString()
    val answerFill = colors.quizAnswers[slot]
    val interaction = remember { MutableInteractionSource() }
    val content = when (state) {
        AnswerState.Wrong -> colors.onErrorContainer
        AnswerState.Dimmed -> colors.onDisabled
        else -> colors.onAccent
    }
    val frame = when (state) {
        AnswerState.Idle -> Modifier.pressableBlock(interaction, SyncBoardTheme.shapes.lg, enabled = onClick != null, fill = answerFill, pressedFill = colors.primaryContainer)
        AnswerState.Selected -> Modifier.block(SyncBoardTheme.shapes.lg, pressed = true, fill = answerFill)
        AnswerState.Correct -> Modifier.block(SyncBoardTheme.shapes.lg, raised = true, fill = answerFill)
        AnswerState.Wrong -> Modifier.block(SyncBoardTheme.shapes.lg, fill = colors.errorContainer, shadowColor = colors.error, outlineColor = colors.error)
        AnswerState.Dimmed -> Modifier.block(SyncBoardTheme.shapes.lg, fill = colors.surfaceVariant, shadowColor = colors.disabledOutline, outlineColor = colors.disabledOutline)
    }
    val stateLabel = when (state) {
        AnswerState.Correct -> "correct"
        AnswerState.Wrong -> "wrong"
        AnswerState.Selected -> "selected"
        else -> null
    }
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp + BlockShadow)
            .then(frame)
            .semantics(mergeDescendants = true) { contentDescription = "$letter, $text" + (stateLabel?.let { ", $it" } ?: "") }
            .then(if (onClick != null && state == AnswerState.Idle) Modifier.clickable(interaction, indication = null, role = Role.Button, onClick = onClick) else Modifier)
            .padding(horizontal = spacing.md, vertical = spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SbIcon(shape, null, tint = content, size = 22.dp)
        Text(letter, style = SyncBoardTheme.typography.title, color = content)
        Text(text, style = SyncBoardTheme.typography.body, color = content, modifier = Modifier.weight(1f), maxLines = 3, overflow = TextOverflow.Ellipsis)
        when (state) {
            AnswerState.Correct -> SbIcon(SbIcons.Check, "Correct", tint = content, size = 22.dp)
            AnswerState.Wrong -> SbIcon(SbIcons.Close, "Wrong", tint = content, size = 22.dp)
            else -> Unit
        }
    }
}

@Composable
internal fun GamePreviewContent() {
    val colors = SyncBoardTheme.colors
    var pin by remember { mutableStateOf("48") }
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(SyncBoardTheme.spacing.sectionGap)) {
        PinKeypad(pin, { pin = it }, onComplete = {}, Modifier.fillMaxWidth())
        Podium(
            persistentListOf(
                PodiumEntry("Lina", 1850, AvatarData("1", "LI", colors.presence(3))),
                PodiumEntry("Yacine", 1620, AvatarData("2", "YK", colors.presence(2))),
                PodiumEntry("Sam", 1410, AvatarData("3", "SB", colors.presence(1))),
            ),
        )
        Column(verticalArrangement = Arrangement.spacedBy(SyncBoardTheme.spacing.blockGap)) {
            AnswerBlock(0, "Velocity", AnswerState.Idle, onClick = {})
            AnswerBlock(1, "Acceleration", AnswerState.Selected)
            AnswerBlock(2, "Displacement", AnswerState.Correct)
            AnswerBlock(3, "Mass", AnswerState.Wrong)
            AnswerBlock(0, "Force", AnswerState.Dimmed)
        }
    }
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH)
@Composable
private fun GamePreviewMobileLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) { GamePreviewContent() }

@Preview(widthDp = PreviewDims.MOBILE_WIDTH)
@Composable
private fun GamePreviewMobileDark() = SyncBoardPreview(dark = true, LayoutMode.Compact) { GamePreviewContent() }

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH)
@Composable
private fun GamePreviewDesktopLight() = SyncBoardPreview(dark = false, LayoutMode.Expanded) { GamePreviewContent() }

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH)
@Composable
private fun GamePreviewDesktopDark() = SyncBoardPreview(dark = true, LayoutMode.Expanded) { GamePreviewContent() }
