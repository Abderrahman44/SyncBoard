package org.abdat.syncboard.domain.math

import org.abdat.syncboard.domain.model.LatexIssue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class LatexValidatorTest {

    @Test
    fun `empty source is Empty`() {
        assertEquals(LatexIssue.Empty, LatexValidator.validate(""))
        assertEquals(LatexIssue.Empty, LatexValidator.validate("   "))
    }

    @Test
    fun `balanced source is valid`() {
        assertNull(LatexValidator.validate("\\int_0^1 x^2\\,dx = \\frac{1}{3}"))
    }

    @Test
    fun `unclosed group`() {
        assertEquals(LatexIssue.MissingClosingBrace(1), LatexValidator.validate("\\frac{1}{"))
    }

    @Test
    fun `stray closing brace`() {
        assertEquals(LatexIssue.UnexpectedClosingBrace(2), LatexValidator.validate("x}"))
    }

    @Test
    fun `trailing backslash`() {
        assertIs<LatexIssue.IncompleteCommand>(LatexValidator.validate("x\\"))
    }

    @Test
    fun `missing exponent`() {
        val issue = assertIs<LatexIssue.MissingScript>(LatexValidator.validate("x^"))
        assertEquals('^', issue.symbol)
    }

    @Test
    fun `escaped braces do not count`() {
        assertNull(LatexValidator.validate("\\{ x \\}"))
    }
}
