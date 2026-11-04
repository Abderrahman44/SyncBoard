package org.abdat.syncboard.designsystem.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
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
    /** Sheets, dialogs, STEM cards. */
    val xl: Shape = RoundedCornerShape(24.dp),
    val pill: Shape = CircleShape,
)

/** Three elevation levels. In dark mode shadows are invisible, so a 1dp outline is added. */
enum class Elevation(val shadow: Dp) {
    Float(8.dp),
    Overlay(16.dp),
    Modal(28.dp),
}

@Immutable
data class Motion(
    val quickMillis: Int = 120,
    val standardMillis: Int = 200,
    val emphasizedMillis: Int = 300,
    val easing: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f),
    /** When the OS asks for reduced motion, non-essential animation is skipped. */
    val reduceMotion: Boolean = false,
) {
    fun duration(millis: Int) = if (reduceMotion) 0 else millis
}

/** Applies the token shadow, plus the dark-mode outline, for [level]. */
fun Modifier.elevated(level: Elevation, shape: Shape, colors: SyncBoardColors): Modifier {
    val shadowColor = if (colors.isDark) Color.Black else Color(0xFF101828)
    val withShadow = shadow(level.shadow, shape, clip = false, ambientColor = shadowColor.copy(alpha = 0.10f), spotColor = shadowColor.copy(alpha = 0.18f))
    return if (colors.isDark) withShadow.border(1.dp, colors.outline, shape) else withShadow
}
