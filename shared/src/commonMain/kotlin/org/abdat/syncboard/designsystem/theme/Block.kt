package org.abdat.syncboard.designsystem.theme

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The Blocks surface: a hard [SyncBoardColors.shadow] offset down and right, then [fill], the
 * content, and a 2dp [SyncBoardColors.outline] on top. No blur and no platform `shadow()`.
 *
 * The shadow distance is reserved as end/bottom padding, so the block's layout bounds never change
 * between rest, [raised] and [pressed]. Pressing moves the block onto its shadow over
 * `motion.pressMillis` in the draw phase only (no relayout, no recomposition per frame). Under
 * reduced motion the block stays still; callers show the press with a different [fill].
 *
 * [lift] draws the face that many dp up and toward the start while the shadow stays at rest
 * (the hover state), so the visible shadow grows without any relayout. [shadowColor] and
 * [outlineColor] override the theme colors, for ink surfaces and disabled blocks.
 *
 * Hit testing stays at the rest position, which is at most [DialogShadow] away from what is drawn.
 */
@Composable
fun Modifier.block(
    shape: Shape,
    pressed: Boolean = false,
    raised: Boolean = false,
    fill: Color = Color.Unspecified,
    shadow: Dp = if (raised) BlockShadowRaised else BlockShadow,
    lift: Dp = 0.dp,
    shadowColor: Color = Color.Unspecified,
    outlineColor: Color = Color.Unspecified,
): Modifier {
    val colors = SyncBoardTheme.colors
    val motion = SyncBoardTheme.motion
    val press by animateFloatAsState(
        targetValue = if (pressed && !motion.reduceMotion) 1f else 0f,
        animationSpec = tween(motion.duration(motion.pressMillis), easing = motion.easing),
        label = "blockPress",
    )
    val liftAmount by animateFloatAsState(
        targetValue = if (motion.reduceMotion) 0f else lift.value,
        animationSpec = tween(motion.duration(motion.pressMillis), easing = motion.easing),
        label = "blockLift",
    )
    val shadowTint = shadowColor.takeOrElse { colors.shadow }
    val outlineTint = outlineColor.takeOrElse { colors.outline }
    return drawWithCache {
        val reach = shadow.toPx()
        val liftPx = liftAmount.dp.toPx()
        val stroke = BlockOutline.toPx()
        val body = Size(size.width - reach, size.height - reach)
        val empty = body.width <= stroke || body.height <= stroke
        // Shadow uses the full body; fill and outline share one path inset by half the stroke, so
        // the stroke always covers the fill edge and is never clipped by a parent.
        val shadowShape = if (empty) null else shape.createOutline(body, layoutDirection, this)
        val face = if (empty) null else shape.createOutline(Size(body.width - stroke, body.height - stroke), layoutDirection, this)
        val outlineStyle = Stroke(stroke)
        onDrawWithContent {
            if (shadowShape == null || face == null) return@onDrawWithContent drawContent()
            val shift = reach * press
            val move = shift - liftPx
            if (shift < reach) translate(reach, reach) { drawOutline(shadowShape, shadowTint) }
            translate(move, move) {
                if (fill.isSpecified) translate(stroke / 2, stroke / 2) { drawOutline(face, fill) }
                this@onDrawWithContent.drawContent()
                translate(stroke / 2, stroke / 2) { drawOutline(face, outlineTint, style = outlineStyle) }
            }
        }
    }.padding(end = shadow, bottom = shadow)
}

/**
 * A [block] that owns every interaction state: press (moves onto its shadow), pointer hover
 * (lifts the face 2dp) and disabled (grey fill, outline and shadow, no press or hover).
 *
 * Pass the same [interaction] to `clickable` or `toggleable`, so press and hover come from one
 * source. Under reduced motion nothing moves; [pressedFill] shows the press instead.
 */
@Composable
fun Modifier.pressableBlock(
    interaction: MutableInteractionSource,
    shape: Shape,
    enabled: Boolean = true,
    fill: Color,
    pressedFill: Color = Color.Unspecified,
    shadowColor: Color = Color.Unspecified,
    outlineColor: Color = Color.Unspecified,
): Modifier {
    val colors = SyncBoardTheme.colors
    val motion = SyncBoardTheme.motion
    val pressed by interaction.collectIsPressedAsState()
    val hovered by interaction.collectIsHoveredAsState()
    val active = enabled && pressed
    val shownFill = when {
        !enabled -> colors.surfaceVariant
        active && motion.reduceMotion && pressedFill.isSpecified -> pressedFill
        else -> fill
    }
    return this
        .hoverable(interaction, enabled)
        .block(
            shape = shape,
            pressed = active,
            fill = shownFill,
            lift = if (enabled && hovered && !pressed) HoverLift else 0.dp,
            shadowColor = if (enabled) shadowColor else colors.disabledOutline,
            outlineColor = if (enabled) outlineColor else colors.disabledOutline,
        )
}

/** How far a hovered block's face rises above its resting shadow. */
val HoverLift = 2.dp
