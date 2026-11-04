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

val LocalSyncBoardColors = staticCompositionLocalOf { LightColors }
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
 * Provides the SyncBoard tokens and maps them onto Material 3, so stock components
 * (sheets, switches, text fields, tooltips) pick up the same look for free (design D1).
 *
 * @param dense Expanded layout uses the denser 14/20 body style and ExpandedSpacing.
 */
@Composable
fun SyncBoardTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dense: Boolean = false,
    reduceMotion: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colors = if (darkTheme) DarkColors else LightColors
    val typography = syncBoardTypography(dense)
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
    extraLarge = RoundedCornerShape(24.dp),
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
        // No tonal tint: elevation is expressed with shadows (and outlines in dark mode).
        surfaceTint = Color.Transparent,
        inverseSurface = onSurface,
        inverseOnSurface = surface,
        error = error,
        onError = onPrimary,
        errorContainer = errorContainer,
        onErrorContainer = onErrorContainer,
        outline = outline,
        outlineVariant = outline,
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
