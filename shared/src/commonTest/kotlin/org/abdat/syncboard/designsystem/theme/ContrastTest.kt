package org.abdat.syncboard.designsystem.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import kotlin.math.max
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertTrue

/** WCAG minimums from the design-system spec: 4.5:1 for text, 3:1 for icons. */
class ContrastTest {

    private fun contrast(a: Color, b: Color): Double {
        val la = a.luminance().toDouble()
        val lb = b.luminance().toDouble()
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    private fun textPairs(c: SyncBoardColors) = accentPairs(c) + listOf(
        "onSurface/surface" to (c.onSurface to c.surface),
        "onSurface/chrome" to (c.onSurface to c.chrome),
        "onSurface/surfaceVariant" to (c.onSurface to c.surfaceVariant),
        "onSurfaceMuted/surface" to (c.onSurfaceMuted to c.surface),
        "onSurfaceMuted/chrome" to (c.onSurfaceMuted to c.chrome),
        "onSurfaceMuted/surfaceVariant" to (c.onSurfaceMuted to c.surfaceVariant),
        "onPrimary/primary" to (c.onPrimary to c.primary),
        "onPrimaryContainer/primaryContainer" to (c.onPrimaryContainer to c.primaryContainer),
        "onSuccessContainer/successContainer" to (c.onSuccessContainer to c.successContainer),
        "onWarningContainer/warningContainer" to (c.onWarningContainer to c.warningContainer),
        "onErrorContainer/errorContainer" to (c.onErrorContainer to c.errorContainer),
        "onInfoContainer/infoContainer" to (c.onInfoContainer to c.infoContainer),
        "error/surface" to (c.error to c.surface),
        "success/surface" to (c.success to c.surface),
        "warning/surface" to (c.warning to c.surface),
        "info/surface" to (c.info to c.surface),
        "onPrimary/error" to (c.onPrimary to c.error),
        "onInverseSurface/inverseSurface" to (c.onInverseSurface to c.inverseSurface),
        "onInverseMuted/inverseSurface" to (c.onInverseMuted to c.inverseSurface),
        "onAccent/accentQuiz (live chip)" to (c.onAccent to c.accentQuiz),
    )

    /** Blocks rule: text on any accent, answer or podium fill is ink, never white. */
    private fun accentPairs(c: SyncBoardColors) = listOf(
        "onAccent/accentLive" to (c.onAccent to c.accentLive),
        "onAccent/accentGame" to (c.onAccent to c.accentGame),
        "onAccent/accentQuiz" to (c.onAccent to c.accentQuiz),
        "onAccent/accentAi" to (c.onAccent to c.accentAi),
    ) + c.quizAnswers.mapIndexed { i, fill -> "onAccent/quizAnswers[$i]" to (c.onAccent to fill) } +
        c.podium.mapIndexed { i, fill -> "onAccent/podium[$i]" to (c.onAccent to fill) }

    private fun iconPairs(c: SyncBoardColors) = listOf(
        "primary/primaryContainer" to (c.primary to c.primaryContainer),
        "primary/surface" to (c.primary to c.surface),
        "warning/surface" to (c.warning to c.surface),
        "success/surface" to (c.success to c.surface),
        "outline/surface" to (c.outline to c.surface),
        "outline/chrome" to (c.outline to c.chrome),
    )

    private fun failures(theme: String, pairs: List<Pair<String, Pair<Color, Color>>>, minimum: Double) =
        pairs.mapNotNull { (name, colors) ->
            val ratio = contrast(colors.first, colors.second)
            if (ratio < minimum) "$theme $name = ${(ratio * 100).toInt() / 100.0}:1 (< $minimum)" else null
        }

    @Test
    fun `text meets 4_5 to 1 in both themes`() {
        val failed = failures("light", textPairs(LightColors), 4.5) + failures("dark", textPairs(DarkColors), 4.5)
        assertTrue(failed.isEmpty(), failed.joinToString("\n"))
    }

    @Test
    fun `icons meet 3 to 1 in both themes`() {
        val failed = failures("light", iconPairs(LightColors), 3.0) + failures("dark", iconPairs(DarkColors), 3.0)
        assertTrue(failed.isEmpty(), failed.joinToString("\n"))
    }
}
