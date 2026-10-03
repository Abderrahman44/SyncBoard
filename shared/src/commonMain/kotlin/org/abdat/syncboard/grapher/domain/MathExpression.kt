package org.abdat.syncboard.grapher.domain

import kotlin.math.E
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan
import org.abdat.syncboard.board.domain.BoardLimits

/** A compiled single-variable function y = f(x). */
fun interface MathExpression {
    fun evaluate(x: Double): Double
}

sealed interface ParseResult {
    data class Success(val expression: MathExpression) : ParseResult
    /** [position] is 1-based, pointing at the offending character. */
    data class Failure(val message: String, val position: Int) : ParseResult
}

/**
 * Recursive-descent parser for standard algebraic functions of `x` (SRS REQ-3.3.3).
 *
 * Grammar (lowest → highest precedence):
 * ```
 * sum     := product (('+' | '-') product)*
 * product := unary (('*' | '/') unary | <implicit> power)*
 * unary   := '-' unary | power
 * power   := primary ('^' unary)?
 * primary := number | 'x' | constant | function '(' sum ')' | '(' sum ')' | '|' sum '|'
 * ```
 * Implicit multiplication covers `2x`, `3(x+1)` and `x sin(x)`.
 *
 * Sources over [BoardLimits.maxExpressionLength] fail before parsing. Groups (which include a
 * function's parentheses) and signs may nest [BoardLimits.maxExpressionDepth] levels deep.
 */
object MathExpressionParser {

    private val functions: Map<String, (Double) -> Double> = mapOf(
        "sin" to ::sin, "cos" to ::cos, "tan" to ::tan,
        "sqrt" to ::sqrt, "abs" to ::abs, "ln" to ::ln, "log" to ::log10, "exp" to ::exp,
    )
    private val constants = mapOf("pi" to PI, "e" to E)
    private val knownNames = (functions.keys + constants.keys + "x").sortedByDescending { it.length }

    fun parse(source: String, limits: BoardLimits = BoardLimits()): ParseResult {
        if (source.length > limits.maxExpressionLength) return ParseResult.Failure("Expression is too long", 1)
        if (source.isBlank()) return ParseResult.Failure("Enter a function of x", 1)
        return try {
            val parser = Parser(source, limits.maxExpressionDepth)
            val expression = parser.parseSum()
            parser.expectEnd()
            ParseResult.Success(expression)
        } catch (e: SyntaxError) {
            ParseResult.Failure(e.message, e.position + 1)
        }
    }

    private class SyntaxError(override val message: String, val position: Int) : Exception(message)

    private class Parser(private val src: String, private val maxDepth: Int) {
        private var pos = 0
        private var depth = 0

        fun expectEnd() {
            skipSpaces()
            if (pos < src.length) throw unexpected()
        }

        fun parseSum(): MathExpression {
            var left = parseProduct()
            while (true) {
                skipSpaces()
                left = when (peek()) {
                    '+' -> { pos++; val l = left; val r = parseProduct(); MathExpression { l.evaluate(it) + r.evaluate(it) } }
                    '-' -> { pos++; val l = left; val r = parseProduct(); MathExpression { l.evaluate(it) - r.evaluate(it) } }
                    else -> return left
                }
            }
        }

        private fun parseProduct(): MathExpression {
            var left = parseUnary()
            while (true) {
                skipSpaces()
                val c = peek()
                left = when {
                    c == '*' -> { pos++; val l = left; val r = parseUnary(); MathExpression { l.evaluate(it) * r.evaluate(it) } }
                    c == '/' -> { pos++; val l = left; val r = parseUnary(); MathExpression { l.evaluate(it) / r.evaluate(it) } }
                    c != null && startsPrimary(c) -> { val l = left; val r = parsePower(); MathExpression { l.evaluate(it) * r.evaluate(it) } }
                    else -> return left
                }
            }
        }

        private fun parseUnary(): MathExpression {
            skipSpaces()
            if (peek() == '-') {
                pos++
                val inner = nested { parseUnary() }
                return MathExpression { -inner.evaluate(it) }
            }
            if (peek() == '+') { pos++; return nested { parseUnary() } }
            return parsePower()
        }

        private fun parsePower(): MathExpression {
            val base = parsePrimary()
            skipSpaces()
            if (peek() != '^') return base
            pos++
            val exponent = parseUnary()
            return MathExpression { base.evaluate(it).pow(exponent.evaluate(it)) }
        }

        private fun parsePrimary(): MathExpression {
            skipSpaces()
            val c = peek() ?: throw SyntaxError("Expression ends too early", pos)
            return when {
                c.isDigit() || c == '.' -> number()
                c == '(' -> group(')')
                c == '|' -> { val inner = group('|'); MathExpression { abs(inner.evaluate(it)) } }
                c.isLetter() -> identifier()
                else -> throw unexpected()
            }
        }

        private fun group(close: Char): MathExpression {
            val open = pos
            pos++
            val inner = nested { parseSum() }
            skipSpaces()
            if (peek() != close) throw SyntaxError("Missing closing “$close”", open)
            pos++
            return inner
        }

        private fun number(): MathExpression {
            val start = pos
            while (peek()?.let { it.isDigit() || it == '.' } == true) pos++
            val value = src.substring(start, pos).toDoubleOrNull()
                ?: throw SyntaxError("Invalid number", start)
            return MathExpression { value }
        }

        /**
         * Reads the longest known name at the cursor, so "xsin(x)" is x·sin(x) and "pix" is π·x.
         * A function binds to the next primary only: sin(x)^2 means (sin x)².
         */
        private fun identifier(): MathExpression {
            val start = pos
            val name = knownNames.firstOrNull { src.regionMatches(pos, it, 0, it.length, ignoreCase = true) }
            if (name == null) {
                var end = pos
                while (src.getOrNull(end)?.isLetter() == true) end++
                throw SyntaxError("Unknown name “${src.substring(start, end)}”", start)
            }
            pos += name.length
            functions[name]?.let { fn ->
                val arg = parsePrimary()
                return MathExpression { fn(arg.evaluate(it)) }
            }
            constants[name]?.let { value -> return MathExpression { value } }
            return MathExpression { it }
        }

        /** Runs [parse] one level deeper; fails instead of overflowing the stack on hostile input. */
        private inline fun <T> nested(parse: () -> T): T {
            if (depth == maxDepth) throw SyntaxError("Expression is too deeply nested", pos)
            depth++
            try {
                return parse()
            } finally {
                depth--
            }
        }

        private fun startsPrimary(c: Char) = c.isDigit() || c == '.' || c == '(' || c.isLetter()

        private fun peek(): Char? = src.getOrNull(pos)

        private fun skipSpaces() {
            while (peek()?.isWhitespace() == true) pos++
        }

        private fun unexpected() = SyntaxError("Unexpected “${src[pos]}”", pos)
    }
}
