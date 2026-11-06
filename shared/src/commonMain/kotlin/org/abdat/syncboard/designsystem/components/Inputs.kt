package org.abdat.syncboard.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import org.abdat.syncboard.designsystem.theme.BlockShadow
import org.abdat.syncboard.designsystem.theme.block
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import androidx.compose.ui.tooling.preview.Preview
import org.abdat.syncboard.designsystem.adaptive.LayoutMode
import org.abdat.syncboard.designsystem.icons.SbIcon
import org.abdat.syncboard.designsystem.icons.SbIcons
import org.abdat.syncboard.designsystem.preview.PreviewDims
import org.abdat.syncboard.designsystem.preview.SyncBoardPreview
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme

/** Token text field: surfaceVariant at rest, surface + primary border + focus ring when focused. */
@Composable
fun SbTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    isError: Boolean = false,
    mono: Boolean = false,
    singleLine: Boolean = true,
    /** Small uppercase caption inside the block, above the text. */
    label: String? = null,
    /** Shows the red state and this message under the field (folds in [FieldError]). */
    error: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    FieldFrame(isError || error != null, mono, modifier, label, error) { style, interaction, decorate ->
        BasicTextField(
            value, onValueChange,
            textStyle = style,
            singleLine = singleLine,
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            interactionSource = interaction,
            cursorBrush = SolidColor(SyncBoardTheme.colors.primary),
            decorationBox = { inner -> decorate(value.isEmpty(), placeholder, inner) },
        )
    }
}

/** Variant that exposes the selection, used by the LaTeX editor to insert symbols at the cursor. */
@Composable
fun SbTextField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    isError: Boolean = false,
    mono: Boolean = false,
    singleLine: Boolean = false,
    minLines: Int = 1,
    label: String? = null,
    error: String? = null,
) {
    FieldFrame(isError || error != null, mono, modifier, label, error) { style, interaction, decorate ->
        BasicTextField(
            value, onValueChange,
            textStyle = style,
            singleLine = singleLine,
            minLines = minLines,
            interactionSource = interaction,
            cursorBrush = SolidColor(SyncBoardTheme.colors.primary),
            decorationBox = { inner -> decorate(value.text.isEmpty(), placeholder, inner) },
        )
    }
}

private typealias Decorator = @Composable (isEmpty: Boolean, placeholder: String, inner: @Composable () -> Unit) -> Unit

@Composable
private fun FieldFrame(
    isError: Boolean,
    mono: Boolean,
    modifier: Modifier,
    label: String?,
    error: String?,
    field: @Composable (TextStyle, MutableInteractionSource, Decorator) -> Unit,
) {
    val colors = SyncBoardTheme.colors
    val type = SyncBoardTheme.typography
    val spacing = SyncBoardTheme.spacing
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val style = (if (mono) type.mono else type.body).copy(color = colors.onSurface)
    val shadowTint = when {
        isError -> colors.error
        focused -> colors.primary
        else -> Color.Unspecified
    }
    val decorate: Decorator = { isEmpty, placeholder, inner ->
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp + BlockShadow)
                .block(
                    SyncBoardTheme.shapes.md,
                    raised = focused || isError,
                    fill = colors.surface,
                    shadowColor = shadowTint,
                    outlineColor = if (isError) colors.error else Color.Unspecified,
                )
                .padding(horizontal = spacing.md, vertical = spacing.sm),
            verticalArrangement = Arrangement.Center,
        ) {
            if (label != null) {
                Text(label.uppercase(), style = type.caption.copy(fontSize = 9.sp, letterSpacing = 0.8.sp), color = if (isError) colors.error else colors.onSurfaceMuted, maxLines = 1)
            }
            Box(contentAlignment = Alignment.CenterStart) {
                if (isEmpty && placeholder.isNotEmpty()) Text(placeholder, style = style, color = colors.onSurfaceMuted)
                inner()
            }
        }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
        field(style, interaction, decorate)
        if (error != null) FieldError(error)
    }
}

/** Inline error under a field (never a dialog). */
@Composable
fun FieldError(message: String, modifier: Modifier = Modifier) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(spacing.xs), verticalAlignment = Alignment.CenterVertically) {
        SbIcon(SbIcons.Warning, null, tint = colors.error, size = 14.dp)
        Text(message, style = SyncBoardTheme.typography.bodySmall, color = colors.error)
    }
}

/** A block switch: teal with an ink outline when on, [SyncBoardColors.surfaceVariant] when off. */
@Composable
fun SbSwitch(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val colors = SyncBoardTheme.colors
    Switch(
        checked, onCheckedChange, modifier, enabled = enabled,
        colors = SwitchDefaults.colors(
            checkedThumbColor = colors.surface,
            checkedTrackColor = colors.accentQuiz,
            checkedBorderColor = colors.outline,
            uncheckedThumbColor = colors.outline,
            uncheckedTrackColor = colors.surfaceVariant,
            uncheckedBorderColor = colors.outline,
            disabledCheckedThumbColor = colors.surface,
            disabledCheckedTrackColor = colors.surfaceVariant,
            disabledCheckedBorderColor = colors.disabledOutline,
            disabledUncheckedThumbColor = colors.disabledOutline,
            disabledUncheckedTrackColor = colors.surfaceVariant,
            disabledUncheckedBorderColor = colors.disabledOutline,
        ),
    )
}

/** A label + switch row, e.g. "Students can draw". */
@Composable
fun SwitchRow(
    title: String,
    subtitle: String?,
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val spacing = SyncBoardTheme.spacing
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.itemGap)) {
        Column(Modifier.weight(1f)) {
            Text(title, style = SyncBoardTheme.typography.label.copy(fontSize = SyncBoardTheme.typography.body.fontSize))
            if (subtitle != null) Text(subtitle, style = SyncBoardTheme.typography.bodySmall, color = SyncBoardTheme.colors.onSurfaceMuted)
        }
        SbSwitch(checked, onCheckedChange)
    }
}

/**
 * "−", value, "+" in one block. Each end disables at the range limit. Semantics expose a progress
 * range, so a screen reader can adjust the value.
 */
@Composable
fun SbStepper(
    value: Int,
    onValueChange: (Int) -> Unit,
    range: IntRange,
    modifier: Modifier = Modifier,
    label: String? = null,
    step: Int = 1,
    valueText: String = value.toString(),
) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    val stepsCount = ((range.last - range.first) / step.coerceAtLeast(1) - 1).coerceAtLeast(0)
    Row(
        modifier.semantics(mergeDescendants = true) {
            progressBarRangeInfo = ProgressBarRangeInfo(value.toFloat(), range.first.toFloat()..range.last.toFloat(), stepsCount)
            if (label != null) contentDescription = label
            setProgress { target -> onValueChange(target.toInt().coerceIn(range)); true }
        },
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SbIconButton(SbIcons.Remove, "Decrease", { onValueChange((value - step).coerceAtLeast(range.first)) }, size = 36.dp, enabled = value > range.first, style = ButtonStyle.Secondary)
        Box(
            Modifier.widthIn(min = 48.dp).height(36.dp + BlockShadow).block(SyncBoardTheme.shapes.md, fill = colors.surface),
            contentAlignment = Alignment.Center,
        ) {
            Text(valueText, style = SyncBoardTheme.typography.label, color = colors.onSurface)
        }
        SbIconButton(SbIcons.Add, "Increase", { onValueChange((value + step).coerceAtMost(range.last)) }, size = 36.dp, enabled = value < range.last, style = ButtonStyle.Secondary)
    }
}

/**
 * An in-screen filter between two or more views of the same content. Never use it as navigation.
 * An ink-outlined track with an ink pill on the selected option.
 */
@Composable
fun <T> SegmentedTabs(
    options: ImmutableList<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: (T) -> String,
    modifier: Modifier = Modifier,
    fill: Boolean = false,
) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    Row(
        modifier
            .clip(SyncBoardTheme.shapes.md)
            .background(colors.surfaceVariant)
            .border(2.dp, colors.outline, SyncBoardTheme.shapes.md)
            .padding(spacing.xs)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(spacing.xxs),
    ) {
        options.forEach { option ->
            val isSelected = option == selected
            Box(
                Modifier
                    .then(if (fill) Modifier.weight(1f) else Modifier)
                    .heightIn(min = 32.dp)
                    .clip(SyncBoardTheme.shapes.sm)
                    .background(if (isSelected) colors.inverseSurface else Color.Transparent)
                    .selectable(isSelected, role = Role.Tab, onClick = { onSelect(option) })
                    .padding(horizontal = spacing.md, vertical = spacing.xs),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label(option),
                    style = SyncBoardTheme.typography.label,
                    color = if (isSelected) colors.onInverseSurface else colors.onSurfaceMuted,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
internal fun InputsPreviewContent() {
    Column(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        SbTextField(
            value = "",
            onValueChange = {},
            placeholder = "Enter session name…",
        )
        SbTextField(
            value = "Linear Algebra 101",
            onValueChange = {},
        )
        SbTextField(
            value = "invalid-address",
            onValueChange = {},
            label = "Address",
            error = "Use host:port, e.g. 192.168.1.42:8080",
        )
        SbStepper(value = 4, onValueChange = {}, range = 1..8, label = "Rounds")
        SbTextField(
            value = "\\int_0^1 x^2 \\, dx",
            onValueChange = {},
            mono = true,
        )
        SwitchRow(
            title = "Students can draw",
            subtitle = "When off, participants join in view-only mode",
            checked = true,
            onCheckedChange = {},
        )
        SegmentedTabs(
            options = persistentListOf("Nearby", "My boards"),
            selected = "Nearby",
            onSelect = {},
            label = { it },
            fill = true,
        )
    }
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH)
@Composable
private fun InputsPreviewMobileLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    InputsPreviewContent()
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH)
@Composable
private fun InputsPreviewMobileDark() = SyncBoardPreview(dark = true, LayoutMode.Compact) {
    InputsPreviewContent()
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH)
@Composable
private fun InputsPreviewDesktopLight() = SyncBoardPreview(dark = false, LayoutMode.Expanded) {
    InputsPreviewContent()
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH)
@Composable
private fun InputsPreviewDesktopDark() = SyncBoardPreview(dark = true, LayoutMode.Expanded) {
    InputsPreviewContent()
}
