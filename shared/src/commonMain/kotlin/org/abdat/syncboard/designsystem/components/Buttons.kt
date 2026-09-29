package org.abdat.syncboard.designsystem.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.abdat.syncboard.designsystem.icons.SbIcon
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme
import org.jetbrains.compose.resources.DrawableResource

/**
 * One primary action per screen (simplicity principle 4): Primary is used once;
 * Tonal for secondary positive actions; Danger for leaving or ending a session.
 */
enum class ButtonStyle { Primary, Secondary, Tonal, Ghost, Danger }

@Composable
fun SbButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: ButtonStyle = ButtonStyle.Primary,
    icon: DrawableResource? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
    large: Boolean = false,
) {
    val colors = SyncBoardTheme.colors
    val shape = SyncBoardTheme.shapes.md
    val height = if (large) 48.dp else 40.dp
    val padding = PaddingValues(horizontal = if (large) 22.dp else 16.dp)
    val sized = modifier.height(height).defaultMinSize(minWidth = 64.dp)
    val label: @Composable () -> Unit = {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            when {
                loading -> CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = LocalContentColor.current)
                icon != null -> SbIcon(icon, null, size = 18.dp)
            }
            Text(text, style = SyncBoardTheme.typography.label.copy(fontSize = if (large) SyncBoardTheme.typography.body.fontSize else SyncBoardTheme.typography.label.fontSize))
        }
    }
    val active = enabled && !loading
    when (style) {
        ButtonStyle.Primary -> Button(
            onClick, sized, active, shape,
            ButtonDefaults.buttonColors(colors.primary, colors.onPrimary, colors.primary.copy(alpha = 0.4f), colors.onPrimary.copy(alpha = 0.8f)),
            contentPadding = padding,
        ) { label() }
        ButtonStyle.Tonal -> Button(
            onClick, sized, active, shape,
            ButtonDefaults.buttonColors(colors.primaryContainer, colors.onPrimaryContainer, colors.surfaceVariant, colors.onSurfaceMuted),
            contentPadding = padding,
        ) { label() }
        ButtonStyle.Danger -> Button(
            onClick, sized, active, shape,
            ButtonDefaults.buttonColors(colors.errorContainer, colors.onErrorContainer, colors.surfaceVariant, colors.onSurfaceMuted),
            contentPadding = padding,
        ) { label() }
        ButtonStyle.Secondary -> OutlinedButton(
            onClick, sized, active, shape,
            ButtonDefaults.outlinedButtonColors(colors.surface, colors.onSurface, colors.surface, colors.onSurfaceMuted),
            border = BorderStroke(1.dp, colors.outline),
            contentPadding = padding,
        ) { label() }
        ButtonStyle.Ghost -> TextButton(
            onClick, sized, active, shape,
            ButtonDefaults.textButtonColors(contentColor = colors.onSurface, disabledContentColor = colors.onSurfaceMuted),
            contentPadding = padding,
        ) { label() }
    }
}

/** The Compact home's single primary action. */
@Composable
fun SbFab(text: String, icon: DrawableResource, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = SyncBoardTheme.colors
    ExtendedFloatingActionButton(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        containerColor = colors.primary,
        contentColor = colors.onPrimary,
        icon = { SbIcon(icon, null) },
        text = { Text(text, style = SyncBoardTheme.typography.titleSmall) },
    )
}
