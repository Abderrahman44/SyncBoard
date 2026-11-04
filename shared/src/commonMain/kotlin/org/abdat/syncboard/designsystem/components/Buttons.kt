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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.tooling.preview.Preview
import org.abdat.syncboard.designsystem.adaptive.LayoutMode
import org.abdat.syncboard.designsystem.icons.SbIcon
import org.abdat.syncboard.designsystem.icons.SbIcons
import org.abdat.syncboard.designsystem.preview.PreviewDims
import org.abdat.syncboard.designsystem.preview.SyncBoardPreview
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
    val spacing = SyncBoardTheme.spacing
    val shape = SyncBoardTheme.shapes.md
    val height = if (large) 48.dp else 40.dp
    val padding = PaddingValues(horizontal = if (large) spacing.xl else spacing.lg)
    val sized = modifier.height(height).defaultMinSize(minWidth = 64.dp)
    val label: @Composable () -> Unit = {
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.inlineGap), verticalAlignment = Alignment.CenterVertically) {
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

@Composable
private fun ButtonsPreviewContent() {
    Column(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SbButton("Primary", onClick = {})
            SbButton("Secondary", onClick = {}, style = ButtonStyle.Secondary)
            SbButton("Tonal", onClick = {}, style = ButtonStyle.Tonal)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SbButton("Ghost", onClick = {}, style = ButtonStyle.Ghost)
            SbButton("Danger", onClick = {}, style = ButtonStyle.Danger)
            SbButton("Disabled", onClick = {}, enabled = false)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            SbButton("Loading", onClick = {}, loading = true)
            SbFab("New board", SbIcons.Add, onClick = {})
        }
    }
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH)
@Composable
private fun ButtonsPreviewMobileLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    ButtonsPreviewContent()
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH)
@Composable
private fun ButtonsPreviewMobileDark() = SyncBoardPreview(dark = true, LayoutMode.Compact) {
    ButtonsPreviewContent()
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH)
@Composable
private fun ButtonsPreviewDesktopLight() = SyncBoardPreview(dark = false, LayoutMode.Expanded) {
    ButtonsPreviewContent()
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH)
@Composable
private fun ButtonsPreviewDesktopDark() = SyncBoardPreview(dark = true, LayoutMode.Expanded) {
    ButtonsPreviewContent()
}
