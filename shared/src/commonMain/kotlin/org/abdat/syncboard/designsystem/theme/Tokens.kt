package org.abdat.syncboard.designsystem.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** 4dp spacing grid plus adaptive semantic layout parameters. */
@Immutable
data class Spacing(
    val xxs: Dp = 2.dp,
    val xs: Dp = 4.dp,
    val sm: Dp = 8.dp,
    val md: Dp = 12.dp,
    val lg: Dp = 16.dp,
    val xl: Dp = 24.dp,
    val xxl: Dp = 32.dp,
    val screenHorizontal: Dp = 16.dp,
    val screenVertical: Dp = 12.dp,
    val chromeInset: Dp = 12.dp,
    val cardPadding: Dp = 12.dp,
    val dialogPadding: Dp = 24.dp,
    val sheetHorizontal: Dp = 16.dp,
    val sectionGap: Dp = 16.dp,
    val itemGap: Dp = 12.dp,
    val inlineGap: Dp = 8.dp,
    val clusterPadding: Dp = 4.dp,
    /** Gap between neighboring blocks, so their hard shadows never touch. Same on every layout. */
    val blockGap: Dp = 10.dp,
)

val CompactSpacing = Spacing()

val ExpandedSpacing = Spacing(
    screenHorizontal = 24.dp,
    screenVertical = 24.dp,
    chromeInset = 16.dp,
    cardPadding = 16.dp,
    sectionGap = 24.dp,
)

fun syncBoardSpacing(dense: Boolean): Spacing = if (dense) ExpandedSpacing else CompactSpacing

@Immutable
data class SyncBoardShapes(
    /** Chips, symbol keys. */
    val sm: Shape = RoundedCornerShape(8.dp),
    /** Buttons, inputs, tool buttons. */
    val md: Shape = RoundedCornerShape(12.dp),
    /** Floating toolbars, cards. */
    val lg: Shape = RoundedCornerShape(16.dp),
    /** Dialogs, large tiles, STEM cards. */
    val xl: Shape = RoundedCornerShape(20.dp),
    /** Bottom sheets. */
    val sheet: Shape = RoundedCornerShape(28.dp),
    val pill: Shape = CircleShape,
)

/** The "block": a 2dp ink outline and a hard offset shadow with no blur (Blocks spec §03). */
val BlockOutline = 2.dp
/** Shadow offset of a block at rest. */
val BlockShadow = 3.dp
/** Shadow offset of a selected, hovered or overlay block. */
val BlockShadowRaised = 5.dp
/** Shadow offset of dialogs and sheets. */
val DialogShadow = 6.dp

/** Three elevation levels, each drawn as a block with a growing hard shadow offset. */
enum class Elevation(val shadow: Dp) {
    Float(BlockShadow),
    Overlay(BlockShadowRaised),
    Modal(DialogShadow),
}

@Immutable
data class Motion(
    /** A block moving onto its shadow when pressed. */
    val pressMillis: Int = 90,
    val quickMillis: Int = 120,
    val standardMillis: Int = 200,
    val emphasizedMillis: Int = 300,
    val easing: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f),
    /** When the OS asks for reduced motion, non-essential animation is skipped. */
    val reduceMotion: Boolean = false,
) {
    fun duration(millis: Int) = if (reduceMotion) 0 else millis
}

/** Draws [level] as a block (outline plus hard shadow). Kept so older call sites need no edits. */
@Composable
fun Modifier.elevated(level: Elevation, shape: Shape): Modifier = block(shape, shadow = level.shadow)
