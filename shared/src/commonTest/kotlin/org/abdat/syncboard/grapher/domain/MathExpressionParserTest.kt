package org.abdat.syncboard.grapher.domain

import kotlin.math.E
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.test.fail

class MathExpressionParserTest {

    private fun eval(source: String, x: Double): Double =
        when (val result = MathExpressionParser.parse(source)) {
            is ParseResult.Success -> result.expression.evaluate(x)
            is ParseResult.Failure -> fail("\"$source\" failed: ${result.message}")
        }

    private fun assertClose(expected: Double, actual: Double) =
        assertTrue(abs(expected - actual) < 1e-9, "expected $expected but was $actual")

    @Test
    fun `evaluates polynomials`() {
        assertClose(10.0, eval("x^2 + 1", 3.0))
        assertClose(3.0, eval("2x - 1", 2.0))
    }

    @Test
    fun `supports implicit multiplication`() {
        assertClose(6.0, eval("2x", 3.0))
        assertClose(12.0, eval("3(x+1)", 3.0))
        assertClose(2.0 * sin(2.0), eval("xsin(x)", 2.0))
        assertClose(PI * 2.0, eval("pix", 2.0))
    }

    @Test
    fun `power is right associative`() {
        assertClose(512.0, eval("2^3^2", 0.0))
    }

    @Test
    fun `unary minus binds looser than power`() {
        assertClose(-4.0, eval("-x^2", 2.0))
    }

    @Test
    fun `a function binds to its argument before the power`() {
        assertClose(sin(1.0) * sin(1.0), eval("sin(x)^2", 1.0))
    }

    @Test
    fun `absolute value bars`() {
        assertClose(3.0, eval("|x|", -3.0))
    }

    @Test
    fun `constants`() {
        assertClose(PI, eval("pi", 0.0))
        assertClose(E, eval("e", 0.0))
    }

    @Test
    fun `blank input fails`() {
        assertIs<ParseResult.Failure>(MathExpressionParser.parse("  "))
    }

    @Test
    fun `double caret reports the position`() {
        val failure = assertIs<ParseResult.Failure>(MathExpressionParser.parse("x^^2"))
        assertTrue("Unexpected" in failure.message)
        assertEquals(3, failure.position)
    }

    @Test
    fun `missing closing parenthesis fails`() {
        val failure = assertIs<ParseResult.Failure>(MathExpressionParser.parse("(x+1"))
        assertTrue("Missing closing" in failure.message)
    }

    @Test
    fun `unknown names fail`() {
        val failure = assertIs<ParseResult.Failure>(MathExpressionParser.parse("y + 1"))
        assertTrue("Unknown name" in failure.message)
        assertEquals(1, failure.position)
    }

    @Test
    fun `a source at the length limit parses`() {
        val source = "x" + "+x".repeat(499) + " "
        assertEquals(1_000, source.length)
        assertClose(500.0, eval(source, 1.0))
    }

    @Test
    fun `a source over the length limit fails before parsing`() {
        val source = "x" + "+x".repeat(499) + "  "
        assertEquals(1_001, source.length)
        val failure = assertIs<ParseResult.Failure>(MathExpressionParser.parse(source))
        assertTrue("too long" in failure.message)
        assertEquals(1, failure.position)
    }

    @Test
    fun `64 nested parentheses parse and 65 fail`() {
        assertClose(2.0, eval("(".repeat(64) + "x" + ")".repeat(64), 2.0))
        val failure = assertIs<ParseResult.Failure>(MathExpressionParser.parse("(".repeat(65) + "x" + ")".repeat(65)))
        assertTrue("too deeply nested" in failure.message)
    }

    @Test
    fun `64 nested function calls parse and 65 fail`() {
        assertClose(2.0, eval("abs(".repeat(64) + "x" + ")".repeat(64), -2.0))
        val failure = assertIs<ParseResult.Failure>(MathExpressionParser.parse("sin(".repeat(65) + "x" + ")".repeat(65)))
        assertTrue("too deeply nested" in failure.message)
    }

    @Test
    fun `64 nested signs parse and 65 fail`() {
        assertClose(2.0, eval("-".repeat(64) + "x", 2.0))
        assertIs<ParseResult.Failure>(MathExpressionParser.parse("-".repeat(65) + "x"))
    }

    @Test
    fun `hostile nesting fails without throwing`() {
        assertIs<ParseResult.Failure>(MathExpressionParser.parse("(".repeat(1_000)))
        assertIs<ParseResult.Failure>(MathExpressionParser.parse("|".repeat(1_000)))
        // A long power tower is not nesting by groups; the length limit keeps it stack-safe.
        assertIs<ParseResult.Success>(MathExpressionParser.parse("x^".repeat(499) + "x"))
    }
}
