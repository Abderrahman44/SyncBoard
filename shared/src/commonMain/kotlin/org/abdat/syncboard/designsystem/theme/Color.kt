package org.abdat.syncboard.designsystem.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import org.abdat.syncboard.kernel.InkColor

/**
 * Semantic color tokens (Blocks design system, spec §03). Hex values live only in this package.
 * The light values are mirrored name for name in the `SyncBoardColors mirror` block of
 * `srs_docs/design/blocks-design-system.html`; `TokenMirrorTest` keeps the two identical.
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
    /** Block outlines: always the ink color in Blocks. */
    val outline: Color,
    /** Hairline dividers inside a block. */
    val outlineVariant: Color,
    /** Hard offset block shadows. */
    val shadow: Color,
    /** Coral: live sessions and join actions. */
    val accentLive: Color,
    /** Sun: Draw & Guess, the active tool and PIN slots. */
    val accentGame: Color,
    /** Teal: Quiz, the live chip and switches that are on. */
    val accentQuiz: Color,
    /** Sky: the AI panel and AI edits. */
    val accentAi: Color,
    /** Text and icons on any accent, answer or podium fill. Always ink. */
    val onAccent: Color,
    /** Ink surfaces: the tool dock, toasts and ink buttons. */
    val inverseSurface: Color,
    val onInverseSurface: Color,
    /** Inactive icons on [inverseSurface], such as the dock. */
    val onInverseMuted: Color,
    /** Outline and shadow of a disabled block. Deliberately not contrast-checked. */
    val disabledOutline: Color,
    val onDisabled: Color,
    /** The four quiz answer fills (A–D). Always shown with a shape or letter, never color alone. */
    val quizAnswers: ImmutableList<Color>,
    /** 1st, 2nd and 3rd place fills. */
    val podium: ImmutableList<Color>,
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

// Accent fills are bright enough to keep ink text in both themes, so they are shared.
private val BlocksInk = Color(0xFF141414)
private val BlocksCoral = Color(0xFFFF6B4A)
private val BlocksSun = Color(0xFFFFC93C)
private val BlocksTeal = Color(0xFF14B8A6)
private val BlocksSky = Color(0xFFDDE7FF)
private val QuizAnswerFills = persistentListOf(BlocksCoral, BlocksSun, BlocksTeal, Color(0xFFFFFFFF))

val LightColors = SyncBoardColors(
    primary = Color(0xFF6C4CF5),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFEDE8FF),
    onPrimaryContainer = Color(0xFF2A1A80),
    chrome = Color(0xFFFFFDF8),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFF4F1EA),
    onSurface = Color(0xFF141414),
    onSurfaceMuted = Color(0xFF5B5B5B),
    outline = Color(0xFF141414),
    outlineVariant = Color(0xFFE7E2D6),
    shadow = Color(0xFF141414),
    accentLive = BlocksCoral,
    accentGame = BlocksSun,
    accentQuiz = BlocksTeal,
    accentAi = BlocksSky,
    onAccent = BlocksInk,
    inverseSurface = BlocksInk,
    onInverseSurface = Color(0xFFFFFFFF),
    onInverseMuted = Color(0xFFB9B9B9),
    disabledOutline = Color(0xFFB8B2A4),
    onDisabled = Color(0xFF8A8579),
    quizAnswers = QuizAnswerFills,
    podium = persistentListOf(BlocksSun, Color(0xFFF4F1EA), BlocksCoral),
    canvas = Color(0xFFFFFFFF),
    canvasGrid = Color(0xFFEFEDF7),
    success = Color(0xFF0E6B4C),
    warning = Color(0xFF8A5A00),
    error = Color(0xFFC8261A),
    info = Color(0xFF2A4FD6),
    successContainer = Color(0xFFDDF6EC),
    onSuccessContainer = Color(0xFF0E6B4C),
    warningContainer = Color(0xFFFFF1C7),
    onWarningContainer = Color(0xFF8A5A00),
    errorContainer = Color(0xFFFFE3DE),
    onErrorContainer = Color(0xFFC8261A),
    infoContainer = Color(0xFFE3EAFF),
    onInfoContainer = Color(0xFF2A4FD6),
    scrim = Color(0x73141414),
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

/**
 * Dark Blocks palette (redesign-home-blocks D3): a near-black page, light outlines and a solid warm grey
 * offset shadow, so blocks keep their depth on a dark page. Accent and primary fills are bright with ink text.
 * Canvas, grid, ink and presence keep their earlier dark values (the board look is unchanged).
 * Mirrored in the spec HTML's `SyncBoardColors dark mirror` block.
 */
val DarkColors = SyncBoardColors(
    // A lighter violet with ink text: it must work as a fill (ink 6.4:1) and as an icon color on dark (5.8:1).
    primary = Color(0xFF9D87FF),
    onPrimary = Color(0xFF141414),
    primaryContainer = Color(0xFF2B2260),
    onPrimaryContainer = Color(0xFFD6CCFF),
    chrome = Color(0xFF121212),
    surface = Color(0xFF1E1E1E),
    surfaceVariant = Color(0xFF2A2A2A),
    onSurface = Color(0xFFF4F1EA),
    onSurfaceMuted = Color(0xFFB5B0A6),
    outline = Color(0xFFF4F1EA),
    outlineVariant = Color(0xFF3A3A3A),
    shadow = Color(0xFF57534B),
    accentLive = BlocksCoral,
    accentGame = BlocksSun,
    accentQuiz = BlocksTeal,
    accentAi = BlocksSky,
    onAccent = BlocksInk,
    inverseSurface = Color(0xFF0B0B0B),
    onInverseSurface = Color(0xFFFFFFFF),
    onInverseMuted = Color(0xFFB9B9B9),
    disabledOutline = Color(0xFF5E5A52),
    onDisabled = Color(0xFF8A8579),
    quizAnswers = QuizAnswerFills,
    podium = persistentListOf(BlocksSun, Color(0xFFF4F1EA), BlocksCoral),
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
    scrim = Color(0x99000000),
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
