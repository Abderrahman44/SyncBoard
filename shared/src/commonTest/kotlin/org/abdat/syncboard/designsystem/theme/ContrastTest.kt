package org.abdat.syncboard.designsystem.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import kotlin.math.max
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertTrue

/** WCAG minimums from the design-system spec: 4.5:1 for text, 3:1 for icons, checked in every palette. */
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

    private fun failures(palette: String, pairs: List<Pair<String, Pair<Color, Color>>>, minimum: Double) =
        pairs.mapNotNull { (name, colors) ->
            val ratio = contrast(colors.first, colors.second)
            if (ratio < minimum) "$palette $name = ${(ratio * 100).toInt() / 100.0}:1 (< $minimum)" else null
        }

    @Test
    fun `text meets 4_5 to 1 in every palette`() {
        val failed = AllPalettes.flatMap { (name, colors) -> failures(name, textPairs(colors), 4.5) }
        assertTrue(failed.isEmpty(), failed.joinToString("\n"))
    }

    @Test
    fun `icons meet 3 to 1 in every palette`() {
        val failed = AllPalettes.flatMap { (name, colors) -> failures(name, iconPairs(colors), 3.0) }
        assertTrue(failed.isEmpty(), failed.joinToString("\n"))
    }

    /** Dark palette design rules (theme-palettes spec, add-theme-palettes D4). */
    @Test
    fun `dark palettes follow the dark rules`() {
        val failed = AllPalettes.filter { it.second.isDark }.flatMap { (name, c) ->
            buildList {
                if (c.shadow.luminance() >= c.chrome.luminance()) add("$name shadow is not darker than chrome")
                if (c.outline == c.onSurface) add("$name outline equals onSurface")
                (c.quizAnswers + c.podium).forEachIndexed { i, fill ->
                    if (fill == Color.White) add("$name quizAnswers/podium fill $i is pure white")
                }
                val inks = with(c.ink) {
                    listOf("black" to black, "red" to red, "blue" to blue, "green" to green, "purple" to purple, "amber" to amber)
                }
                addAll(failures(name, inks.map { (ink, color) -> "ink.$ink/canvas" to (color to c.canvas) }, 3.0))
            }
        }
        assertTrue(failed.isEmpty(), failed.joinToString("\n"))
    }
}
