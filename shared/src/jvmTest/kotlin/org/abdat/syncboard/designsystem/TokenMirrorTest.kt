package org.abdat.syncboard.designsystem

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue
import org.abdat.syncboard.designsystem.theme.DarkColors
import org.abdat.syncboard.designsystem.theme.LightColors
import org.abdat.syncboard.designsystem.theme.SyncBoardColors

/**
 * The Blocks spec HTML and the Compose theme must agree: every token in the spec's
 * `SyncBoardColors mirror` block equals the same-named field of [LightColors], every token in the
 * `SyncBoardColors dark mirror` block equals the field of [DarkColors], and vice versa.
 */
class TokenMirrorTest {

    private val spec = File("../../srs_docs/design/blocks-design-system.html")

    /** Explicit, so a new slot without a mirror entry (or the other way round) fails the test. */
    private fun tokens(colors: SyncBoardColors): Map<String, Color> = with(colors) {
        mapOf(
            "primary" to primary, "onPrimary" to onPrimary,
            "primaryContainer" to primaryContainer, "onPrimaryContainer" to onPrimaryContainer,
            "chrome" to chrome, "surface" to surface, "surfaceVariant" to surfaceVariant,
            "onSurface" to onSurface, "onSurfaceMuted" to onSurfaceMuted,
            "outline" to outline, "outlineVariant" to outlineVariant, "shadow" to shadow,
            "accentLive" to accentLive, "accentGame" to accentGame, "accentQuiz" to accentQuiz,
            "accentAi" to accentAi, "onAccent" to onAccent,
            "inverseSurface" to inverseSurface, "onInverseSurface" to onInverseSurface,
            "onInverseMuted" to onInverseMuted, "disabledOutline" to disabledOutline,
            "onDisabled" to onDisabled,
            "canvas" to canvas, "canvasGrid" to canvasGrid,
            "success" to success, "warning" to warning, "error" to error, "info" to info,
            "successContainer" to successContainer, "onSuccessContainer" to onSuccessContainer,
            "warningContainer" to warningContainer, "onWarningContainer" to onWarningContainer,
            "errorContainer" to errorContainer, "onErrorContainer" to onErrorContainer,
            "infoContainer" to infoContainer, "onInfoContainer" to onInfoContainer,
            "scrim" to scrim,
        )
    }

    private fun mirror(name: String): Map<String, String> {
        assertTrue(spec.isFile, "spec not found at ${spec.absolutePath}")
        val html = spec.readText()
        val start = html.indexOf(name)
        val end = html.indexOf("end $name")
        assertTrue(start >= 0 && end > start, "mirror block markers missing in ${spec.name}")
        return Regex("""--([A-Za-z]+):\s*#([0-9A-Fa-f]{6}|[0-9A-Fa-f]{8});""")
            .findAll(html.substring(start, end))
            .associate { it.groupValues[1] to it.groupValues[2].uppercase() }
    }

    /** CSS order is #RRGGBB or #RRGGBBAA. */
    private fun Color.css(): String {
        val argb = toArgb()
        val rgb = (argb and 0xFFFFFF).toString(16).uppercase().padStart(6, '0')
        val alpha = (argb ushr 24) and 0xFF
        return if (alpha == 0xFF) rgb else rgb + alpha.toString(16).uppercase().padStart(2, '0')
    }

    private fun check(name: String, colors: SyncBoardColors) {
        val css = mirror(name)
        val tokens = tokens(colors)
        val problems = buildList {
            tokens.forEach { (token, color) ->
                when (val value = css[token]) {
                    null -> add("--$token is missing from the $name block (code has #${color.css()})")
                    color.css() -> Unit
                    else -> add("--$token: spec #$value but code #${color.css()}")
                }
            }
            (css.keys - tokens.keys).forEach { add("--$it is in the $name block but not in the palette") }
        }
        assertTrue(problems.isEmpty(), problems.joinToString("\n"))
    }

    @Test
    fun `spec mirror block matches LightColors`() = check("SyncBoardColors mirror", LightColors)

    @Test
    fun `spec dark mirror block matches DarkColors`() = check("SyncBoardColors dark mirror", DarkColors)
}
