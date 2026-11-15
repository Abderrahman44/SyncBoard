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
import syncboard.shared.generated.resources.dm_sans_bold
import syncboard.shared.generated.resources.dm_sans_medium
import syncboard.shared.generated.resources.dm_sans_regular
import syncboard.shared.generated.resources.inter_regular
import syncboard.shared.generated.resources.jetbrains_mono_regular
import syncboard.shared.generated.resources.unbounded_bold
import syncboard.shared.generated.resources.unbounded_extrabold

/**
 * The Blocks type scale (spec §03): Unbounded for display and labels, DM Sans for body text.
 * Fonts are bundled, so text never waits on the network. The scale is the same on Compact and
 * Expanded; desktop only gets denser spacing.
 */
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
    /**
     * Text items on the board. Stays on Inter so stored text bounds keep matching what is drawn
     * and old boards look the same (redesign D4). Never use it for chrome.
     */
    val boardText: TextStyle,
)

@Composable
fun syncBoardTypography(): SyncBoardTypography {
    val unbounded = FontFamily(
        Font(Res.font.unbounded_bold, FontWeight.Bold),
        Font(Res.font.unbounded_extrabold, FontWeight.ExtraBold),
    )
    val dmSans = FontFamily(
        Font(Res.font.dm_sans_regular, FontWeight.Normal),
        Font(Res.font.dm_sans_medium, FontWeight.Medium),
        Font(Res.font.dm_sans_bold, FontWeight.Bold),
    )
    val inter = FontFamily(Font(Res.font.inter_regular, FontWeight.Normal))
    val mono = FontFamily(Font(Res.font.jetbrains_mono_regular, FontWeight.Normal))
    return remember(unbounded, dmSans, inter, mono) {
        fun style(family: FontFamily, size: TextUnit, line: TextUnit, weight: FontWeight) =
            TextStyle(fontFamily = family, fontSize = size, lineHeight = line, fontWeight = weight)
        SyncBoardTypography(
            display = style(unbounded, 28.sp, 32.sp, FontWeight.ExtraBold),
            title = style(unbounded, 20.sp, 24.sp, FontWeight.Bold),
            titleSmall = style(unbounded, 16.sp, 20.sp, FontWeight.Bold),
            body = style(dmSans, 15.sp, 22.sp, FontWeight.Normal),
            bodySmall = style(dmSans, 13.sp, 18.sp, FontWeight.Medium),
            label = style(unbounded, 13.sp, 16.sp, FontWeight.Bold),
            caption = style(dmSans, 11.sp, 14.sp, FontWeight.Bold),
            mono = style(mono, 13.sp, 16.sp, FontWeight.Normal),
            boardText = style(inter, 15.sp, 22.sp, FontWeight.Normal),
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
