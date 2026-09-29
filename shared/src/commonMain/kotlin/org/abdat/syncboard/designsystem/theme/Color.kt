package org.abdat.syncboard.designsystem.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import org.abdat.syncboard.kernel.InkColor

/**
 * Semantic color tokens (design-system spec). Hex values live only in this file and are mirrored
 * name for name in `design/screens/tokens.css`.
 */
@Immutable
data class SyncBoardColors(
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val chrome: Color,
    val surface: Color,
    val surfaceVariant: Color,
    val onSurface: Color,
    val onSurfaceMuted: Color,
    val outline: Color,
    val canvas: Color,
    val canvasGrid: Color,
    val success: Color,
    val warning: Color,
    val error: Color,
    val info: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val errorContainer: Color,
    val onErrorContainer: Color,
    val infoContainer: Color,
    val onInfoContainer: Color,
    val scrim: Color,
    val ink: InkPalette,
    val presence: ImmutableList<Color>,
    val isDark: Boolean,
) {
    /** Peer colors wrap around so any number of peers gets a color. */
    fun presence(slot: Int): Color = presence[slot.mod(presence.size)]
}

/** Resolves semantic [InkColor] for the current theme. */
@Immutable
data class InkPalette(
    val black: Color,
    val red: Color,
    val blue: Color,
    val green: Color,
    val purple: Color,
    val amber: Color,
) {
    operator fun get(ink: InkColor): Color = when (ink) {
        InkColor.Black -> black
        InkColor.Red -> red
        InkColor.Blue -> blue
        InkColor.Green -> green
        InkColor.Purple -> purple
        InkColor.Amber -> amber
    }
}

private val PresencePalette = persistentListOf(
    Color(0xFFE8590C), Color(0xFF1C7ED6), Color(0xFFAE3EC9), Color(0xFF0CA678),
    Color(0xFFF03E3E), Color(0xFFF59F00), Color(0xFF4263EB), Color(0xFFD6336C),
)

val LightColors = SyncBoardColors(
    primary = Color(0xFF2F6F4F),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDDEFE4),
    onPrimaryContainer = Color(0xFF12402A),
    chrome = Color(0xFFEEF1F5),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFF4F6F9),
    onSurface = Color(0xFF1F2933),
    onSurfaceMuted = Color(0xFF5B6477),
    outline = Color(0xFFD5DBE3),
    canvas = Color(0xFFFFFFFF),
    canvasGrid = Color(0xFFE3E7EC),
    success = Color(0xFF2F9E62),
    warning = Color(0xFFC27C0E),
    error = Color(0xFFD92D20),
    info = Color(0xFF1E6FD9),
    successContainer = Color(0xFFE3F5EA),
    onSuccessContainer = Color(0xFF1B5E3A),
    warningContainer = Color(0xFFFDF1DC),
    onWarningContainer = Color(0xFF7A4A00),
    errorContainer = Color(0xFFFDE7E5),
    onErrorContainer = Color(0xFFA8190F),
    infoContainer = Color(0xFFE3EEFC),
    onInfoContainer = Color(0xFF15509E),
    scrim = Color(0x5C101828),
    ink = InkPalette(
        black = Color(0xFF111827),
        red = Color(0xFFE53935),
        blue = Color(0xFF1E88E5),
        green = Color(0xFF43A047),
        purple = Color(0xFF8E24AA),
        amber = Color(0xFFF9A825),
    ),
    presence = PresencePalette,
    isDark = false,
)

val DarkColors = SyncBoardColors(
    primary = Color(0xFF7FC8A0),
    onPrimary = Color(0xFF0D2A1C),
    primaryContainer = Color(0xFF1F3D2E),
    onPrimaryContainer = Color(0xFFCDEBD9),
    chrome = Color(0xFF111418),
    surface = Color(0xFF1B1F24),
    surfaceVariant = Color(0xFF232830),
    onSurface = Color(0xFFE6E9ED),
    onSurfaceMuted = Color(0xFF9AA4B2),
    outline = Color(0xFF343B45),
    canvas = Color(0xFF16191D),
    canvasGrid = Color(0xFF262B32),
    success = Color(0xFF5CC98C),
    warning = Color(0xFFF2B84B),
    error = Color(0xFFF97066),
    info = Color(0xFF6AA8F7),
    successContainer = Color(0xFF173526),
    onSuccessContainer = Color(0xFF5CC98C),
    warningContainer = Color(0xFF3A2D12),
    onWarningContainer = Color(0xFFF2B84B),
    errorContainer = Color(0xFF3D1A17),
    onErrorContainer = Color(0xFFF97066),
    infoContainer = Color(0xFF15294A),
    onInfoContainer = Color(0xFF6AA8F7),
    scrim = Color(0x8F000000),
    ink = InkPalette(
        // "Black" ink stays readable on a dark board; the stored value is still InkColor.Black.
        black = Color(0xFFF3F4F6),
        red = Color(0xFFE53935),
        blue = Color(0xFF1E88E5),
        green = Color(0xFF43A047),
        purple = Color(0xFF8E24AA),
        amber = Color(0xFFF9A825),
    ),
    presence = PresencePalette,
    isDark = true,
)
