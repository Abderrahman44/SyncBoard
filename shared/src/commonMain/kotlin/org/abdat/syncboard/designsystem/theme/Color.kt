package org.abdat.syncboard.designsystem.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import org.abdat.syncboard.kernel.InkColor

/**
 * Semantic color tokens (Blocks design system, spec §03). Hex values live only in this package.
 * The Paper values are mirrored name for name in the `SyncBoardColors mirror` block of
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

/** Paper: the default light palette (Blocks spec §03), mirrored in the spec HTML `:root` block. */
val PaperColors = SyncBoardColors(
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


/** Paper's ink colors, shared by every light palette. */
private val LightInks = PaperColors.ink

/**
 * Ocean: a cool blue-white light palette with navy outlines and a blue primary (add-theme-palettes D5).
 * Accents, status containers and inks are Paper's; info is a deeper blue so links stay distinct from primary.
 */
val OceanColors = PaperColors.copy(
    primary = Color(0xFF2851E0),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE0E8FF),
    onPrimaryContainer = Color(0xFF142C80),
    chrome = Color(0xFFF5F9FF),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFE9F0FB),
    onSurface = Color(0xFF0F1A2E),
    onSurfaceMuted = Color(0xFF4F5B70),
    outline = Color(0xFF0F1A2E),
    outlineVariant = Color(0xFFD7E1F0),
    shadow = Color(0xFF0F1A2E),
    inverseSurface = Color(0xFF0F1A2E),
    onInverseSurface = Color(0xFFFFFFFF),
    onInverseMuted = Color(0xFFB4BDCC),
    disabledOutline = Color(0xFFAEB9CB),
    onDisabled = Color(0xFF7D889B),
    quizAnswers = QuizAnswerFills,
    podium = persistentListOf(BlocksSun, Color(0xFFE9F0FB), BlocksCoral),
    canvas = Color(0xFFFFFFFF),
    canvasGrid = Color(0xFFE6EEF9),
    info = Color(0xFF1F47C9),
    onInfoContainer = Color(0xFF1F47C9),
    scrim = Color(0x730F1A2E),
    ink = LightInks,
)

/*
 * Dark palettes (add-theme-palettes D4) follow the dark rules that ContrastTest checks:
 * the shadow is darker than the page, the outline is muted (3:1 on the page, never the text color),
 * page, surfaces, canvas and outline share one hue, accents keep their hue but are toned down,
 * and no quiz answer or podium fill is pure white.
 */

/** Midnight: the default dark palette. Deep indigo page, muted lavender outlines, black shadows. Mirrored in the spec HTML dark block. */
val MidnightColors = SyncBoardColors(
    primary = Color(0xFFA996FF),
    onPrimary = Color(0xFF141414),
    primaryContainer = Color(0xFF2F2766),
    onPrimaryContainer = Color(0xFFDCD3FF),
    chrome = Color(0xFF15142A),
    surface = Color(0xFF1F1E3A),
    surfaceVariant = Color(0xFF2A2950),
    onSurface = Color(0xFFECEAF8),
    onSurfaceMuted = Color(0xFFABA8C9),
    outline = Color(0xFF77729F),
    outlineVariant = Color(0xFF34325A),
    shadow = Color(0xFF05050C),
    accentLive = Color(0xFFF2795E),
    accentGame = Color(0xFFF5C451),
    accentQuiz = Color(0xFF2BB5A5),
    accentAi = Color(0xFFB9C8F5),
    onAccent = BlocksInk,
    inverseSurface = Color(0xFF08081A),
    onInverseSurface = Color(0xFFFFFFFF),
    onInverseMuted = Color(0xFFA9A6C8),
    disabledOutline = Color(0xFF4A4870),
    onDisabled = Color(0xFF8784A8),
    quizAnswers = persistentListOf(Color(0xFFF2795E), Color(0xFFF5C451), Color(0xFF2BB5A5), Color(0xFFD9D5F5)),
    podium = persistentListOf(Color(0xFFF5C451), Color(0xFFCFCBE8), Color(0xFFF2795E)),
    canvas = Color(0xFF17172B),
    canvasGrid = Color(0xFF25244A),
    success = Color(0xFF6BD39B),
    warning = Color(0xFFF2C14E),
    error = Color(0xFFFF7B70),
    info = Color(0xFF8AB4FF),
    successContainer = Color(0xFF17352A),
    onSuccessContainer = Color(0xFF6BD39B),
    warningContainer = Color(0xFF3A2F14),
    onWarningContainer = Color(0xFFF2C14E),
    errorContainer = Color(0xFF41201F),
    onErrorContainer = Color(0xFFFF7B70),
    infoContainer = Color(0xFF1D2A55),
    onInfoContainer = Color(0xFF8AB4FF),
    scrim = Color(0x99000000),
    ink = InkPalette(
        // "Black" ink stays readable on a dark board; the stored value is still InkColor.Black.
        black = Color(0xFFF1F0FA),
        red = Color(0xFFFF6B66),
        blue = Color(0xFF5EA8FF),
        green = Color(0xFF5FCB72),
        purple = Color(0xFFC58AF0),
        amber = Color(0xFFFFC23D),
    ),
    presence = PresencePalette,
    isDark = true,
)

/** Chalkboard: slate-green page, muted chalk outlines, black shadows and chalk-pastel accents. */
val ChalkboardColors = SyncBoardColors(
    primary = Color(0xFFB8A6FF),
    onPrimary = Color(0xFF141414),
    primaryContainer = Color(0xFF353064),
    onPrimaryContainer = Color(0xFFE0D8FF),
    chrome = Color(0xFF18211D),
    surface = Color(0xFF212C27),
    surfaceVariant = Color(0xFF2B3832),
    onSurface = Color(0xFFEEF1E8),
    onSurfaceMuted = Color(0xFFAEB9AE),
    outline = Color(0xFF7F9187),
    outlineVariant = Color(0xFF34433C),
    shadow = Color(0xFF070B09),
    accentLive = Color(0xFFF48B72),
    accentGame = Color(0xFFF3D06A),
    accentQuiz = Color(0xFF5CC6B4),
    accentAi = Color(0xFFC3D3F2),
    onAccent = BlocksInk,
    inverseSurface = Color(0xFF0C110E),
    onInverseSurface = Color(0xFFFFFFFF),
    onInverseMuted = Color(0xFFAEB9AE),
    disabledOutline = Color(0xFF4B5A52),
    onDisabled = Color(0xFF87938A),
    quizAnswers = persistentListOf(Color(0xFFF48B72), Color(0xFFF3D06A), Color(0xFF5CC6B4), Color(0xFFE3E8DC)),
    podium = persistentListOf(Color(0xFFF3D06A), Color(0xFFD5DCCF), Color(0xFFF48B72)),
    canvas = Color(0xFF1C2622),
    canvasGrid = Color(0xFF2A3631),
    success = Color(0xFF7ED6A0),
    warning = Color(0xFFF3C95A),
    error = Color(0xFFFF7B70),
    info = Color(0xFF8DBBFF),
    successContainer = Color(0xFF173A2B),
    onSuccessContainer = Color(0xFF7ED6A0),
    warningContainer = Color(0xFF3A3216),
    onWarningContainer = Color(0xFFF3C95A),
    errorContainer = Color(0xFF42221F),
    onErrorContainer = Color(0xFFFF7B70),
    infoContainer = Color(0xFF1E2D52),
    onInfoContainer = Color(0xFF8DBBFF),
    scrim = Color(0x99000000),
    ink = InkPalette(
        black = Color(0xFFF2F4EC),
        red = Color(0xFFFF7A70),
        blue = Color(0xFF6FB2FF),
        green = Color(0xFF7ED68A),
        purple = Color(0xFFC99AF2),
        amber = Color(0xFFFFCB4D),
    ),
    presence = PresencePalette,
    isDark = true,
)
