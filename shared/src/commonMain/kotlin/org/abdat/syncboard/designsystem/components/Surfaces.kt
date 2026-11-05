package org.abdat.syncboard.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.abdat.syncboard.designsystem.icons.SbIcon
import org.abdat.syncboard.designsystem.theme.BlockShadow
import org.abdat.syncboard.designsystem.theme.Elevation
import org.abdat.syncboard.designsystem.theme.pressableBlock
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme
import org.abdat.syncboard.designsystem.theme.elevated
import org.jetbrains.compose.resources.DrawableResource

/** `surface` color + token shape + token elevation. The only styling floating UI may use. */
@Composable
fun FloatingSurface(
    modifier: Modifier = Modifier,
    shape: Shape = SyncBoardTheme.shapes.lg,
    level: Elevation = Elevation.Float,
    color: Color = SyncBoardTheme.colors.surface,
    content: @Composable () -> Unit,
) {
    val colors = SyncBoardTheme.colors
    Box(
        modifier
            .elevated(level, shape)
            .clip(shape)
            .background(color, shape)
            .blockPointerInput(),
        propagateMinConstraints = true,
    ) {
        CompositionLocalProvider(LocalContentColor provides colors.onSurface, content = content)
    }
}

/**
 * Makes this area a hit target so taps between buttons never fall through to the canvas.
 * Children still receive events first; nothing is consumed here.
 */
fun Modifier.blockPointerInput(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) awaitPointerEvent()
    }
}

/** Groups related actions on one floating surface (top clusters, zoom control). */
@Composable
fun FloatingCluster(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    val spacing = SyncBoardTheme.spacing
    FloatingSurface(modifier) {
        Row(
            Modifier.padding(spacing.clusterPadding),
            horizontalArrangement = Arrangement.spacedBy(spacing.xxs),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

/** Compact tool container: floats bottom-center and scrolls sideways when it overflows. */
@Composable
fun ToolPill(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    val spacing = SyncBoardTheme.spacing
    FloatingSurface(modifier, shape = RoundedCornerShape(22.dp)) {
        Row(
            Modifier
                .horizontalScroll(rememberScrollState())
                .padding(spacing.xs),
            horizontalArrangement = Arrangement.spacedBy(spacing.xxs),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

/** Expanded tool container: docked on the left edge, vertically centred. */
@Composable
fun ToolRail(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val spacing = SyncBoardTheme.spacing
    FloatingSurface(modifier) {
        Column(
            Modifier.padding(spacing.xs),
            verticalArrangement = Arrangement.spacedBy(spacing.xxs),
            horizontalAlignment = Alignment.CenterHorizontally,
            content = content,
        )
    }
}

@Composable
fun ToolDivider(vertical: Boolean, modifier: Modifier = Modifier) {
    val color = SyncBoardTheme.colors.outlineVariant
    val spacing = SyncBoardTheme.spacing
    Box(
        modifier
            .then(
                if (vertical) Modifier.padding(vertical = spacing.sm, horizontal = spacing.xs).width(1.dp).height(28.dp)
                else Modifier.padding(spacing.xs).height(1.dp).width(32.dp),
            )
            .background(color),
    )
}

/**
 * Square icon button, 44dp by default (32–36dp in dense bars). [ButtonStyle.Ghost] stays flat,
 * which is how the board chrome uses it; every other style is a square [pressableBlock].
 */
@Composable
fun SbIconButton(
    icon: DrawableResource,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    enabled: Boolean = true,
    tint: Color = LocalContentColor.current,
    selected: Boolean = false,
    style: ButtonStyle = ButtonStyle.Ghost,
) {
    val colors = SyncBoardTheme.colors
    val interaction = remember { MutableInteractionSource() }
    val iconSize = if (size < 36.dp) 18.dp else 22.dp
    if (style == ButtonStyle.Ghost) {
        val hovered by interaction.collectIsHoveredAsState()
        val background = when {
            selected -> colors.primaryContainer
            hovered && enabled -> colors.surfaceVariant
            else -> Color.Transparent
        }
        Box(
            modifier
                .size(size)
                .clip(SyncBoardTheme.shapes.md)
                .background(background)
                .hoverable(interaction)
                .then(
                    if (selected) Modifier.selectable(selected = true, interactionSource = interaction, indication = ripple(), enabled = enabled, role = Role.Button, onClick = onClick)
                    else Modifier.clickable(interaction, ripple(), enabled, onClickLabel = contentDescription, role = Role.Button, onClick = onClick),
                )
                .alpha(if (enabled) 1f else 0.38f),
            contentAlignment = Alignment.Center,
        ) {
            SbIcon(icon, contentDescription, tint = if (selected) colors.primary else tint, size = iconSize)
        }
    } else {
        val look = buttonLook(style)
        val content = if (enabled) look.content else colors.onDisabled
        Box(
            modifier
                .size(size + BlockShadow)
                .pressableBlock(interaction, SyncBoardTheme.shapes.md, enabled, look.fill, pressedFill = colors.primaryContainer, shadowColor = look.shadow)
                .clickable(interaction, indication = null, enabled = enabled, onClickLabel = contentDescription, role = Role.Button, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            SbIcon(icon, contentDescription, tint = content, size = iconSize)
        }
    }
}
