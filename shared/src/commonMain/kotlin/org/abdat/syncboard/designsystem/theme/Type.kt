package org.abdat.syncboard.designsystem.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import org.jetbrains.compose.resources.Font
import syncboard.shared.generated.resources.Res
import syncboard.shared.generated.resources.inter_medium
import syncboard.shared.generated.resources.inter_regular
import syncboard.shared.generated.resources.inter_semibold
import syncboard.shared.generated.resources.jetbrains_mono_regular

/** The type scale from the design-system spec. Fonts are bundled, so text never waits on the network. */
@Immutable
data class SyncBoardTypography(
    val display: TextStyle,
    val title: TextStyle,
    val titleSmall: TextStyle,
    val body: TextStyle,
    val bodySmall: TextStyle,
    val label: TextStyle,
    val caption: TextStyle,
    val mono: TextStyle,
)

/**
 * @param dense Expanded (desktop) layout steps `body` down to 14/20.
 */
@Composable
fun syncBoardTypography(dense: Boolean): SyncBoardTypography {
    val inter = FontFamily(
        Font(Res.font.inter_regular, FontWeight.Normal),
        Font(Res.font.inter_medium, FontWeight.Medium),
        Font(Res.font.inter_semibold, FontWeight.SemiBold),
    )
    val mono = FontFamily(Font(Res.font.jetbrains_mono_regular, FontWeight.Normal))
    return remember(inter, mono, dense) {
        fun style(family: FontFamily, size: TextUnit, line: TextUnit, weight: FontWeight) =
            TextStyle(fontFamily = family, fontSize = size, lineHeight = line, fontWeight = weight)
        SyncBoardTypography(
            display = style(inter, 28.sp, 34.sp, FontWeight.SemiBold),
            title = style(inter, 20.sp, 28.sp, FontWeight.SemiBold),
            titleSmall = style(inter, 16.sp, 24.sp, FontWeight.SemiBold),
            body = if (dense) style(inter, 14.sp, 20.sp, FontWeight.Normal) else style(inter, 15.sp, 22.sp, FontWeight.Normal),
            bodySmall = style(inter, 13.sp, 18.sp, FontWeight.Normal),
            label = style(inter, 13.sp, 16.sp, FontWeight.Medium),
            caption = style(inter, 11.sp, 14.sp, FontWeight.Medium),
            mono = style(mono, 15.sp, 22.sp, FontWeight.Normal),
        )
    }
}

internal fun SyncBoardTypography.toMaterial() = Typography(
    displaySmall = display,
    headlineSmall = title,
    titleLarge = title,
    titleMedium = titleSmall,
    titleSmall = label,
    bodyLarge = body,
    bodyMedium = body,
    bodySmall = bodySmall,
    labelLarge = label.copy(fontSize = 14.sp),
    labelMedium = label,
    labelSmall = caption,
)
