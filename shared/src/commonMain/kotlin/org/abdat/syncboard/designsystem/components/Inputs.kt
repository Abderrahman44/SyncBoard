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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.ImmutableList
import org.abdat.syncboard.designsystem.icons.SbIcon
import org.abdat.syncboard.designsystem.icons.SbIcons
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
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    FieldFrame(isError, mono, modifier) { style, interaction, decorate ->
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
) {
    FieldFrame(isError, mono, modifier) { style, interaction, decorate ->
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
    field: @Composable (TextStyle, MutableInteractionSource, Decorator) -> Unit,
) {
    val colors = SyncBoardTheme.colors
    val type = SyncBoardTheme.typography
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val border = when {
        isError -> colors.error
        focused -> colors.primary
        else -> Color.Transparent
    }
    val style = (if (mono) type.mono else type.body).copy(color = colors.onSurface)
    val decorate: Decorator = { isEmpty, placeholder, inner ->
        Box(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                .then(if (focused && !isError) Modifier.border(4.dp, colors.primaryContainer, SyncBoardTheme.shapes.md) else Modifier)
                .clip(SyncBoardTheme.shapes.md)
                .background(if (focused) colors.surface else colors.surfaceVariant)
                .border(1.dp, border, SyncBoardTheme.shapes.md)
                .padding(horizontal = 14.dp, vertical = 11.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (isEmpty && placeholder.isNotEmpty()) Text(placeholder, style = style, color = colors.onSurfaceMuted)
            inner()
        }
    }
    Box(modifier) { field(style, interaction, decorate) }
}

/** Inline error under a field (never a dialog). */
@Composable
fun FieldError(message: String, modifier: Modifier = Modifier) {
    val colors = SyncBoardTheme.colors
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        SbIcon(SbIcons.Warning, null, tint = colors.error, size = 14.dp)
        Text(message, style = SyncBoardTheme.typography.bodySmall, color = colors.error)
    }
}

@Composable
fun SbSwitch(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val colors = SyncBoardTheme.colors
    Switch(
        checked, onCheckedChange, modifier, enabled = enabled,
        colors = SwitchDefaults.colors(
            checkedThumbColor = colors.onPrimary,
            checkedTrackColor = colors.primary,
            checkedBorderColor = colors.primary,
            uncheckedThumbColor = colors.onSurfaceMuted,
            uncheckedTrackColor = colors.surfaceVariant,
            uncheckedBorderColor = colors.outline,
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
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, style = SyncBoardTheme.typography.label.copy(fontSize = SyncBoardTheme.typography.body.fontSize))
            if (subtitle != null) Text(subtitle, style = SyncBoardTheme.typography.bodySmall, color = SyncBoardTheme.colors.onSurfaceMuted)
        }
        SbSwitch(checked, onCheckedChange)
    }
}

/** Replaces a bottom navigation bar: two or more peer views of one screen. */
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
    Row(
        modifier
            .clip(SyncBoardTheme.shapes.md)
            .background(colors.surfaceVariant)
            .padding(3.dp)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        options.forEach { option ->
            val isSelected = option == selected
            Box(
                Modifier
                    .then(if (fill) Modifier.weight(1f) else Modifier)
                    .heightIn(min = 32.dp)
                    .then(if (isSelected) Modifier.shadow(2.dp, SyncBoardTheme.shapes.sm) else Modifier)
                    .clip(SyncBoardTheme.shapes.sm)
                    .background(if (isSelected) colors.surface else Color.Transparent)
                    .selectable(isSelected, role = Role.Tab, onClick = { onSelect(option) })
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label(option),
                    style = SyncBoardTheme.typography.label,
                    color = if (isSelected) colors.onSurface else colors.onSurfaceMuted,
                    maxLines = 1,
                )
            }
        }
    }
}
