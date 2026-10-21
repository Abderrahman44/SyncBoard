package org.abdat.syncboard.assistant.data

import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import org.abdat.syncboard.assistant.application.ItemMeasurer
import org.abdat.syncboard.assistant.application.ItemSize
import org.abdat.syncboard.board.ui.forBoardText
import org.abdat.syncboard.latex.ui.latexToAnnotated

/**
 * Sizes board items with Compose's text layout outside any composition (design D9), the way the
 * LaTeX editor and the canvas do, at density 1 so pixels are world units. The app's bundled fonts
 * load only inside a composition, so text gets a small margin; the canvas shrinks overflowing text.
 */
class JvmItemMeasurer : ItemMeasurer {

    private val measurer = TextMeasurer(createFontFamilyResolver(), Density(1f), LayoutDirection.Ltr)

    /** As `LatexEditor` measures before inserting: 28 sp serif, plus 8 × 4 of padding. */
    @Synchronized
    override fun formula(source: String): ItemSize {
        val size = measurer.measure(latexToAnnotated(source), TextStyle(fontFamily = FontFamily.Serif, fontSize = 28.sp), softWrap = false).size
        return ItemSize(size.width + 8f, size.height + 4f)
    }

    @Synchronized
    override fun text(text: String, fontSize: Float): ItemSize {
        val size = measurer.measure(text, TextStyle().forBoardText(fontSize.sp), softWrap = false).size
        return ItemSize(size.width * TEXT_MARGIN, size.height.toFloat())
    }

    private companion object {
        const val TEXT_MARGIN = 1.1f
    }
}
