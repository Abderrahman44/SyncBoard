package org.abdat.syncboard.ui.screens.stem

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.em
import org.abdat.syncboard.domain.math.MathSymbols

/**
 * A lightweight LaTeX-to-text renderer for the preview and the canvas: Greek letters and
 * operators become glyphs, `^`/`_` become super/subscripts, `\frac{a}{b}` becomes a/b.
 * It is a stand-in until a full math typesetter is chosen (design.md, open questions).
 */
fun latexToAnnotated(source: String): AnnotatedString = buildAnnotatedString {
    LatexRenderer(source, this).renderAll()
}

private class LatexRenderer(private val src: String, private val out: AnnotatedString.Builder) {
    private var i = 0

    fun renderAll() = renderUntil(stop = null)

    private fun renderUntil(stop: Char?) {
        while (i < src.length) {
            val c = src[i]
            when {
                c == stop -> { i++; return }
                c == '\\' -> command()
                c == '^' -> { i++; script(superscript = true) }
                c == '_' -> { i++; script(superscript = false) }
                c == '{' -> { i++; renderUntil('}') }
                c == '}' -> i++
                c.isLetter() -> { out.withStyle(ITALIC) { append(c) }; i++ }
                else -> { out.append(c); i++ }
            }
        }
    }

    /** Renders a `{group}`, a command or a single character. */
    private fun argument() {
        while (i < src.length && src[i] == ' ') i++
        if (i >= src.length) return
        when (src[i]) {
            '{' -> { i++; renderUntil('}') }
            '\\' -> command()
            else -> {
                val c = src[i++]
                if (c.isLetter()) out.withStyle(ITALIC) { append(c) } else out.append(c)
            }
        }
    }

    private fun script(superscript: Boolean) {
        val style = SpanStyle(
            baselineShift = if (superscript) BaselineShift.Superscript else BaselineShift.Subscript,
            fontSize = 0.7.em,
        )
        out.withStyle(style) { argument() }
    }

    private fun command() {
        i++ // backslash
        if (i >= src.length) return
        if (!src[i].isLetter()) {
            when (val c = src[i++]) {
                ',' -> out.append(' ')
                ';', ':', ' ' -> out.append(' ')
                else -> out.append(c)
            }
            return
        }
        val start = i
        while (i < src.length && src[i].isLetter()) i++
        when (val name = src.substring(start, i)) {
            "frac", "dfrac", "tfrac" -> {
                out.withStyle(SpanStyle(baselineShift = BaselineShift(0.25f), fontSize = 0.8.em)) { argument() }
                out.append('⁄')
                out.withStyle(SpanStyle(baselineShift = BaselineShift(-0.1f), fontSize = 0.8.em)) { argument() }
            }
            "sqrt" -> { out.append("√("); argument(); out.append(')') }
            "mathbb" -> {
                val letter = src.getOrNull(i + 1)
                out.append(BLACKBOARD[letter] ?: letter?.toString().orEmpty())
                skipGroup()
            }
            // Upright text: the group is copied verbatim, without math italics.
            "text", "mathrm", "operatorname" -> out.append(rawGroup())
            "left", "right" -> Unit
            else -> out.append(MathSymbols.glyphs[name] ?: "\\$name")
        }
    }

    private fun rawGroup(): String {
        val start = i
        skipGroup()
        return src.substring(start, i).trim().removePrefix("{").removeSuffix("}")
    }

    private fun skipGroup() {
        while (i < src.length && src[i] == ' ') i++
        if (i < src.length && src[i] == '{') {
            var depth = 0
            while (i < src.length) {
                if (src[i] == '{') depth++
                if (src[i] == '}') { depth--; if (depth == 0) { i++; return } }
                i++
            }
        } else if (i < src.length) i++
    }

    private companion object {
        val ITALIC = SpanStyle(fontStyle = FontStyle.Italic)
        val BLACKBOARD = mapOf('R' to "ℝ", 'N' to "ℕ", 'Z' to "ℤ", 'Q' to "ℚ", 'C' to "ℂ")
    }
}
