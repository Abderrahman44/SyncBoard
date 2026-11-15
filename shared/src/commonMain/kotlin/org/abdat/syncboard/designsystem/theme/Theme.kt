package org.abdat.syncboard.designsystem.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

val LocalSyncBoardColors = staticCompositionLocalOf { PaperColors }
val LocalSyncBoardTypography = staticCompositionLocalOf<SyncBoardTypography> { error("SyncBoardTheme is missing") }
val LocalSpacing = staticCompositionLocalOf { CompactSpacing }
val LocalSyncBoardShapes = staticCompositionLocalOf { SyncBoardShapes() }
val LocalMotion = staticCompositionLocalOf { Motion() }

/** Accessors for the current tokens: `SyncBoardTheme.colors.primary`, `SyncBoardTheme.spacing.md`, … */
object SyncBoardTheme {
    val colors: SyncBoardColors
        @Composable @ReadOnlyComposable get() = LocalSyncBoardColors.current
    val typography: SyncBoardTypography
        @Composable @ReadOnlyComposable get() = LocalSyncBoardTypography.current
    val spacing: Spacing
        @Composable @ReadOnlyComposable get() = LocalSpacing.current
    val shapes: SyncBoardShapes
        @Composable @ReadOnlyComposable get() = LocalSyncBoardShapes.current
    val motion: Motion
        @Composable @ReadOnlyComposable get() = LocalMotion.current
}

/**
 * Default palettes, for previews and tests: Paper when [darkTheme] is false, Midnight when true.
 * The app passes the user's resolved palette to the [SyncBoardColors] overload instead.
 */
@Composable
fun SyncBoardTheme(
    darkTheme: Boolean,
    dense: Boolean = false,
    reduceMotion: Boolean = false,
    content: @Composable () -> Unit,
) = SyncBoardTheme(if (darkTheme) MidnightColors else PaperColors, dense, reduceMotion, content)

/**
 * Provides the SyncBoard tokens and maps them onto Material 3, so stock components
 * (sheets, switches, text fields, tooltips) pick up the same look for free (design D1).
 *
 * @param colors The active palette (add-theme-palettes D2), usually from [resolveColors].
 * @param dense Expanded layout uses ExpandedSpacing (the type scale is the same).
 */
@Composable
fun SyncBoardTheme(
    colors: SyncBoardColors = if (isSystemInDarkTheme()) MidnightColors else PaperColors,
    dense: Boolean = false,
    reduceMotion: Boolean = false,
    content: @Composable () -> Unit,
) {
    val typography = syncBoardTypography()
    val spacing = syncBoardSpacing(dense)
    CompositionLocalProvider(
        LocalSyncBoardColors provides colors,
        LocalSyncBoardTypography provides typography,
        LocalSpacing provides spacing,
        LocalMotion provides Motion(reduceMotion = reduceMotion),
    ) {
        MaterialTheme(
            colorScheme = colors.toMaterialScheme(),
            typography = typography.toMaterial(),
            shapes = MaterialShapes,
        ) {
            CompositionLocalProvider(
                LocalContentColor provides colors.onSurface,
                LocalTextStyle provides typography.body,
                content = content,
            )
        }
    }
}

private val MaterialShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(20.dp),
)

fun SyncBoardColors.toMaterialScheme(): ColorScheme {
    val scheme = if (isDark) darkColorScheme() else lightColorScheme()
    return scheme.copy(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        secondary = primary,
        onSecondary = onPrimary,
        secondaryContainer = primaryContainer,
        onSecondaryContainer = onPrimaryContainer,
        tertiary = info,
        onTertiary = onPrimary,
        background = chrome,
        onBackground = onSurface,
        surface = surface,
        onSurface = onSurface,
        surfaceVariant = surfaceVariant,
        onSurfaceVariant = onSurfaceMuted,
        // No tonal tint: elevation is expressed with block outlines and hard shadows.
        surfaceTint = Color.Transparent,
        inverseSurface = onSurface,
        inverseOnSurface = surface,
        error = error,
        onError = onPrimary,
        errorContainer = errorContainer,
        onErrorContainer = onErrorContainer,
        outline = outline,
        outlineVariant = outlineVariant,
        scrim = scrim,
        surfaceBright = surface,
        surfaceDim = surfaceVariant,
        surfaceContainerLowest = surface,
        surfaceContainerLow = surface,
        surfaceContainer = surface,
        surfaceContainerHigh = surface,
        surfaceContainerHighest = surfaceVariant,
    )
}
