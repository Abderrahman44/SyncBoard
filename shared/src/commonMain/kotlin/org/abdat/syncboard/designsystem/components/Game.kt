package org.abdat.syncboard.designsystem.components

import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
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

/** [PinInput.Digit] for an ASCII digit code point, or null for any other character. */
internal fun pinDigitOf(codePoint: Int): PinInput.Digit? =
    if (codePoint in '0'.code..'9'.code) PinInput.Digit(codePoint.toChar()) else null

/** PINs are 4 to 6 digits (session-pin spec). */
const val PinMinLength = 4
const val PinMaxLength = 6

/**
 * The pure input logic of [PinKeypad]: a digit is appended until [max] digits are entered (further
 * digits are ignored) and Backspace removes the last digit. Nothing submits by itself, because the
 * student cannot know whether the PIN has 4, 5 or 6 digits (redesign-home-blocks D7).
 */
internal fun pinStep(value: String, input: PinInput, max: Int = PinMaxLength): String = when (input) {
    is PinInput.Digit -> if (value.length >= max) value else value + input.char
    PinInput.Backspace -> value.dropLast(1)
}

/** How one PIN slot is drawn. */
enum class PinSlotState {
    /** Holds a typed digit: a sun block. */
    Filled,
    /** The next digit goes here: violet outline. */
    Active,
    /** Required but not reached yet. */
    Empty,
    /** A 5th or 6th digit the student may type: dashed, no shadow. */
    Optional,
}

data class PinSlot(val digit: Char?, val state: PinSlotState)

/**
 * The slots for [value]: always [min] of them, plus one dashed optional slot after the last digit
 * once [min] digits are typed, up to [max]. `""` → 4 slots; `"4821"` → 4 filled + 1 optional;
 * six digits → 6 filled.
 */
fun pinSlotsOf(value: String, min: Int = PinMinLength, max: Int = PinMaxLength): List<PinSlot> {
    val count = if (value.length < min) min else minOf(value.length + 1, max)
    return List(count) { i ->
        when {
            i < value.length -> PinSlot(value[i], PinSlotState.Filled)
            i == value.length -> PinSlot(null, if (i < min) PinSlotState.Active else PinSlotState.Optional)
            else -> PinSlot(null, PinSlotState.Empty)
        }
    }
}

/**
 * The row of PIN slots for [value] (see [pinSlotsOf]). A newly typed digit pops; a new [error]
 * shakes the row and turns the filled slots' outline red. Both are skipped with reduced motion.
 * [masked] shows dots instead of digits.
 */
@Composable
fun PinSlots(value: String, modifier: Modifier = Modifier, error: Boolean = false, masked: Boolean = false) {
    val colors = SyncBoardTheme.colors
    val motion = SyncBoardTheme.motion
    val slots = pinSlotsOf(value)
    val shake = remember { Animatable(0f) }
    LaunchedEffect(error) {
        if (error && !motion.reduceMotion) {
            for (x in listOf(-10f, 10f, -6f, 6f, 0f)) shake.animateTo(x, tween(40))
        }
    }
    // Slots shrink a little when the 5th and 6th appear, so six still fit a 360dp phone.
    val width = if (slots.size > PinMinLength) 44.dp else 52.dp
    Row(
        modifier
            .graphicsLayer { translationX = shake.value * density }
            .semantics { contentDescription = "PIN, ${value.length} of $PinMinLength to $PinMaxLength digits entered" },
        horizontalArrangement = Arrangement.spacedBy(SyncBoardTheme.spacing.blockGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        slots.forEach { slot ->
            val pop = remember { Animatable(1f) }
            LaunchedEffect(slot.digit) {
                if (slot.digit != null && !motion.reduceMotion) {
                    pop.snapTo(1.12f)
                    pop.animateTo(1f, tween(motion.pressMillis))
                }
            }
            val shape = SyncBoardTheme.shapes.md
            val look = when (slot.state) {
                PinSlotState.Filled -> Modifier.block(
                    shape,
                    fill = colors.accentGame,
                    shadowColor = if (error) colors.error else Color.Unspecified,
                    outlineColor = if (error) colors.error else Color.Unspecified,
                )
                PinSlotState.Active -> Modifier
                    .padding(end = BlockShadow, bottom = BlockShadow)
                    .border(3.dp, colors.primary, shape)
                    .background(colors.surface, shape)
                PinSlotState.Empty -> Modifier
                    .padding(end = BlockShadow, bottom = BlockShadow)
                    .border(2.dp, if (error) colors.error else colors.outline, shape)
                    .background(colors.surface, shape)
                PinSlotState.Optional -> Modifier
                    .padding(end = BlockShadow, bottom = BlockShadow)
                    .dashedOutline(colors.onSurfaceMuted, shape)
            }
            Box(
                Modifier
                    .size(width + BlockShadow, 60.dp + BlockShadow)
                    .graphicsLayer { scaleX = pop.value; scaleY = pop.value }
                    .then(look),
                contentAlignment = Alignment.Center,
            ) {
                val text = when {
                    slot.digit == null -> ""
                    masked -> "•"
                    else -> slot.digit.toString()
                }
                Text(text, style = SyncBoardTheme.typography.title, color = colors.onAccent)
            }
        }
    }
}

/** A 2dp dashed outline for the optional PIN slots. */
private fun Modifier.dashedOutline(color: Color, shape: Shape): Modifier = drawBehind {
    val stroke = 2.dp.toPx()
    val outline = shape.createOutline(size, layoutDirection, this)
    val path = Path().apply { addOutline(outline) }
    drawPath(
        path,
        color,
        style = Stroke(width = stroke, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))),
    )
}

/**
 * The student's PIN entry (screen 06): [PinSlots] over a 3×4 keypad whose bottom row is
 * Backspace, 0 and **Join**. Join is enabled from 4 digits and calls [onSubmit]; nothing submits by
 * itself. Hardware digits, Backspace and Enter work too: the keypad takes focus when it first
 * appears on pointer devices. [error], when set, is shown under the slots.
 */
@Composable
fun PinKeypad(
    value: String,
    onValueChange: (String) -> Unit,
    onSubmit: (String) -> Unit,
    modifier: Modifier = Modifier,
    error: String? = null,
    submitting: Boolean = false,
) {
    val spacing = SyncBoardTheme.spacing
    val focus = remember { FocusRequester() }
    val pointer = LocalPointerKind.current.current == PointerKind.Mouse
    LaunchedEffect(Unit) { if (pointer) runCatching { focus.requestFocus() } }
    val canSubmit = value.length >= PinMinLength && !submitting
    fun send(input: PinInput) {
        val next = pinStep(value, input)
        if (next != value) onValueChange(next)
    }
    Column(
        modifier
            .focusRequester(focus)
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when {
                    event.key == Key.Enter || event.key == Key.NumPadEnter -> { if (canSubmit) onSubmit(value); true }
                    event.key == Key.Backspace -> { send(PinInput.Backspace); true }
                    else -> pinDigitOf(event.utf16CodePoint)?.let { send(it); true } ?: false
                }
            }
            .focusable(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        PinSlots(value, error = error != null)
        if (error != null) FieldError(error)
        listOf("123", "456", "789", "<0>").forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.blockGap)) {
                row.forEach { key ->
                    when (key) {
                        '<' -> KeypadKey("Delete", onClick = { send(PinInput.Backspace) }, ghost = true) {
                            SbIcon(SbIcons.Backspace, null, tint = SyncBoardTheme.colors.onSurface)
                        }
                        '>' -> KeypadKey("Join", onClick = { onSubmit(value) }, enabled = canSubmit, primary = true) {
                            SbIcon(SbIcons.Check, null, tint = if (canSubmit) SyncBoardTheme.colors.onPrimary else SyncBoardTheme.colors.onDisabled)
                        }
                        else -> KeypadKey(key.toString(), onClick = { send(PinInput.Digit(key)) }) {
                            Text(key.toString(), style = SyncBoardTheme.typography.titleSmall, color = SyncBoardTheme.colors.onSurface)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KeypadKey(
    description: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    primary: Boolean = false,
    ghost: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colors = SyncBoardTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val size = Modifier.size(64.dp + BlockShadow, 48.dp + BlockShadow)
    val look = when {
        ghost -> Modifier.padding(end = BlockShadow, bottom = BlockShadow)
        !enabled -> Modifier.block(
            SyncBoardTheme.shapes.md,
            fill = colors.surfaceVariant,
            shadowColor = colors.disabledOutline,
            outlineColor = colors.disabledOutline,
        )
        else -> Modifier.pressableBlock(
            interaction,
            SyncBoardTheme.shapes.md,
            fill = if (primary) colors.primary else colors.surface,
            pressedFill = if (primary) colors.primary else colors.primaryContainer,
        )
    }
    Box(
        size
            .then(look)
            .semantics { contentDescription = description }
            .clickable(interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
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

// ── Countdown, PlayerRow & InkSwatch ────────────────────────────────────────

/**
 * The round countdown block (screens 22, 23, 24, 29): a sun block at rest and an error-filled
 * block when [urgent] is true.
 */
@Composable
fun CountdownBlock(
    seconds: Int,
    urgent: Boolean = seconds <= 10,
    modifier: Modifier = Modifier,
) {
    val colors = SyncBoardTheme.colors
    val fill = if (urgent) colors.errorContainer else colors.accentGame
    val content = if (urgent) colors.onErrorContainer else colors.onAccent
    val edge = if (urgent) colors.error else Color.Unspecified
    Box(
        modifier
            .widthIn(min = 52.dp + BlockShadow)
            .height(52.dp + BlockShadow)
            .block(SyncBoardTheme.shapes.lg, fill = fill, shadowColor = edge, outlineColor = edge)
            .semantics { contentDescription = "$seconds seconds left" }
            .padding(horizontal = SyncBoardTheme.spacing.sm),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            seconds.toString(),
            style = SyncBoardTheme.typography.title,
            color = content,
            maxLines = 1,
        )
    }
}

/**
 * One player row in a lobby or waiting room (screens 21, 28): a white [Modifier.block] with an
 * [Avatar], the player's [name] in bold, an optional [subtitle], and a trailing [chip] / action slot.
 */
@Composable
fun PlayerRow(
    avatar: AvatarData,
    name: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    chip: @Composable RowScope.() -> Unit = {},
) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    val type = SyncBoardTheme.typography
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp + BlockShadow)
            .block(SyncBoardTheme.shapes.lg, fill = colors.surface)
            .padding(horizontal = spacing.md, vertical = spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(spacing.itemGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(avatar.label, avatar.color, size = 32.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(spacing.xxs)) {
            Text(
                name,
                style = type.label.copy(fontSize = type.body.fontSize),
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = type.caption,
                    color = colors.onSurfaceMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            content = chip,
        )
    }
}

/**
 * A round ink swatch for the drawer's [ToolDock] (screen 23): draws the ink circle and, when
 * [selected], a contrast ring on the dark dock surface.
 */
@Composable
fun InkSwatch(
    color: Color,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = SyncBoardTheme.colors
    val ringColor = colors.onInverseSurface
    val subtleRing = colors.onInverseMuted.copy(alpha = 0.45f)
    Box(
        modifier
            .size(34.dp)
            .semantics { contentDescription = label }
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .drawBehind {
                val r = 12.dp.toPx()
                drawCircle(color = color, radius = r)
                if (selected) {
                    drawCircle(color = ringColor, radius = r, style = Stroke(width = 2.5.dp.toPx()))
                } else {
                    drawCircle(color = subtleRing, radius = r, style = Stroke(width = 1.dp.toPx()))
                }
            },
    )
}

@Composable
internal fun GamePreviewContent() {
    val colors = SyncBoardTheme.colors
    var pin by remember { mutableStateOf("48") }
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(SyncBoardTheme.spacing.sectionGap)) {
        Row(horizontalArrangement = Arrangement.spacedBy(SyncBoardTheme.spacing.blockGap), verticalAlignment = Alignment.CenterVertically) {
            CountdownBlock(54)
            CountdownBlock(7, urgent = true)
            Row(
                Modifier
                    .background(colors.inverseSurface, CircleShape)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                InkSwatch(colors.ink.black, "Black", selected = true, onClick = {})
                InkSwatch(colors.ink.red, "Red", selected = false, onClick = {})
                InkSwatch(colors.ink.blue, "Blue", selected = false, onClick = {})
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(SyncBoardTheme.spacing.blockGap)) {
            PlayerRow(AvatarData("1", "AB", colors.presence(0)), "You") {
                StatusChip("Host", ChipTone.Pin)
            }
            PlayerRow(AvatarData("2", "SM", colors.presence(2)), "Sara") {
                StatusChip("New", ChipTone.Success)
            }
        }
        PinKeypad(pin, { pin = it }, onSubmit = {}, Modifier.fillMaxWidth())
        PinSlots("48213")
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

@Composable
private fun CountdownAndPlayerPreviewContent() {
    val colors = SyncBoardTheme.colors
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(SyncBoardTheme.spacing.blockGap)) {
        Row(horizontalArrangement = Arrangement.spacedBy(SyncBoardTheme.spacing.blockGap), verticalAlignment = Alignment.CenterVertically) {
            CountdownBlock(54)
            CountdownBlock(8, urgent = true)
        }
        PlayerRow(AvatarData("1", "AB", colors.presence(0)), "You") {
            StatusChip("Host", ChipTone.Pin)
        }
        PlayerRow(AvatarData("2", "SM", colors.presence(2)), "Sara") {
            StatusChip("New", ChipTone.Success)
        }
        Row(
            Modifier
                .block(SyncBoardTheme.shapes.lg, fill = colors.inverseSurface, shadowColor = colors.primary)
                .padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            InkSwatch(colors.ink.black, "Black", selected = true, onClick = {})
            InkSwatch(colors.ink.red, "Red", selected = false, onClick = {})
            InkSwatch(colors.ink.blue, "Blue", selected = false, onClick = {})
            InkSwatch(colors.ink.green, "Green", selected = false, onClick = {})
            InkSwatch(colors.ink.purple, "Purple", selected = false, onClick = {})
            InkSwatch(colors.ink.amber, "Amber", selected = false, onClick = {})
        }
    }
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH)
@Composable
private fun CountdownPlayerPreviewMobileLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) { CountdownAndPlayerPreviewContent() }

@Preview(widthDp = PreviewDims.MOBILE_WIDTH)
@Composable
private fun CountdownPlayerPreviewMobileDark() = SyncBoardPreview(dark = true, LayoutMode.Compact) { CountdownAndPlayerPreviewContent() }

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH)
@Composable
private fun CountdownPlayerPreviewDesktopLight() = SyncBoardPreview(dark = false, LayoutMode.Expanded) { CountdownAndPlayerPreviewContent() }

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH)
@Composable
private fun CountdownPlayerPreviewDesktopDark() = SyncBoardPreview(dark = true, LayoutMode.Expanded) { CountdownAndPlayerPreviewContent() }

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
