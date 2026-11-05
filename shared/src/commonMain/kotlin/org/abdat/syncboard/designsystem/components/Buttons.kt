package org.abdat.syncboard.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import org.abdat.syncboard.designsystem.theme.BlockShadow
import org.abdat.syncboard.designsystem.theme.pressableBlock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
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
 * Game (sun), Live (coral) and Ink (black with a violet shadow) are the Blocks accent styles.
 */
enum class ButtonStyle { Primary, Secondary, Tonal, Game, Live, Ink, Danger, Ghost }

/** Face height, text size and corner radius. Small still taps like 48dp (see [SbButton]). */
enum class ButtonSize(val height: Dp, val text: TextUnit, val radius: Dp) {
    Small(34.dp, 11.sp, 11.dp),
    Medium(44.dp, 12.5.sp, 12.dp),
    Large(52.dp, 14.sp, 16.dp),
}

internal class ButtonLook(val fill: Color, val content: Color, val shadow: Color = Color.Unspecified)

@Composable
internal fun buttonLook(style: ButtonStyle): ButtonLook {
    val colors = SyncBoardTheme.colors
    return when (style) {
        ButtonStyle.Primary -> ButtonLook(colors.primary, colors.onPrimary)
        ButtonStyle.Secondary -> ButtonLook(colors.surface, colors.onSurface)
        ButtonStyle.Tonal -> ButtonLook(colors.primaryContainer, colors.onPrimaryContainer)
        ButtonStyle.Game -> ButtonLook(colors.accentGame, colors.onAccent)
        ButtonStyle.Live -> ButtonLook(colors.accentLive, colors.onAccent)
        ButtonStyle.Ink -> ButtonLook(colors.inverseSurface, colors.onInverseSurface, colors.primary)
        ButtonStyle.Danger -> ButtonLook(colors.error, colors.onPrimary)
        ButtonStyle.Ghost -> ButtonLook(Color.Transparent, colors.onSurface)
    }
}

/**
 * A block button: it presses onto its shadow, lifts on pointer hover and greys out when disabled
 * (all in [pressableBlock]). [ButtonStyle.Ghost] is flat. The face is [size] tall, but the touch
 * target is at least 48dp, so [ButtonSize.Small] draws at 34dp and still taps like 48dp.
 */
@Composable
fun SbButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: ButtonStyle = ButtonStyle.Primary,
    icon: DrawableResource? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
    size: ButtonSize = ButtonSize.Medium,
) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    val look = buttonLook(style)
    val shape = RoundedCornerShape(size.radius)
    val active = enabled && !loading
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val contentColor = if (enabled) look.content else colors.onDisabled
    val ghost = style == ButtonStyle.Ghost
    val face = if (ghost) {
        Modifier
            .hoverable(interaction, active)
            .clip(shape)
            .background(if (hovered && active) colors.surfaceVariant else Color.Transparent)
            .height(size.height)
    } else {
        Modifier
            .height(size.height + BlockShadow)
            .pressableBlock(
                interaction, shape, enabled, look.fill,
                pressedFill = colors.primaryContainer, shadowColor = look.shadow,
            )
    }
    Box(
        modifier
            .minimumInteractiveComponentSize()
            .defaultMinSize(minWidth = 64.dp)
            .then(face)
            .clickable(interaction, indication = null, enabled = active, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides contentColor) {
            Row(
                Modifier.padding(horizontal = if (size == ButtonSize.Large) spacing.xl else spacing.lg),
                horizontalArrangement = Arrangement.spacedBy(spacing.inlineGap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                when {
                    loading -> CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = contentColor)
                    icon != null -> SbIcon(icon, null, size = 18.dp, tint = contentColor)
                }
                Text(text, style = SyncBoardTheme.typography.label.copy(fontSize = size.text), color = contentColor)
            }
        }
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

/** Every style, the three sizes, disabled and loading. Shared by previews and the gallery. */
@Composable
internal fun ButtonsPreviewContent() {
    Column(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val styles = ButtonStyle.entries
        styles.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(SyncBoardTheme.spacing.blockGap)) {
                row.forEach { SbButton(it.name, onClick = {}, style = it) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(SyncBoardTheme.spacing.blockGap), verticalAlignment = Alignment.CenterVertically) {
            ButtonSize.entries.forEach { SbButton(it.name, onClick = {}, size = it) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(SyncBoardTheme.spacing.blockGap), verticalAlignment = Alignment.CenterVertically) {
            SbButton("Disabled", onClick = {}, enabled = false)
            SbButton("Loading", onClick = {}, loading = true)
            SbButton("Ink", onClick = {}, style = ButtonStyle.Ink, icon = SbIcons.Add)
        }
        SbFab("New board", SbIcons.Add, onClick = {})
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
