package org.abdat.syncboard.kernel

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class TextRulesTest {

    private fun reasonOf(raw: String, max: Int = 40): InvalidText.Reason {
        val error = TextRules.singleLine(raw, max).exceptionOrNull()
        assertIs<InvalidText>(error)
        return error.reason
    }

    @Test
    fun `accepts a normal name`() {
        assertEquals("Physics 2B", TextRules.singleLine("Physics 2B", 40).getOrThrow())
    }

    @Test
    fun `trims surrounding whitespace`() {
        assertEquals("Physics 2B", TextRules.singleLine("  Physics 2B  ", 40).getOrThrow())
    }

    @Test
    fun `rejects blank input`() {
        assertEquals(InvalidText.Reason.Blank, reasonOf(""))
        assertEquals(InvalidText.Reason.Blank, reasonOf("   "))
    }

    @Test
    fun `rejects a line break inside the text`() {
        assertEquals(InvalidText.Reason.BadCharacter, reasonOf("Physics\n2B"))
        assertEquals(InvalidText.Reason.BadCharacter, reasonOf("Physics 2B"))
    }

    @Test
    fun `rejects a tab inside the text`() {
        assertEquals(InvalidText.Reason.BadCharacter, reasonOf("Physics\t2B"))
    }

    @Test
    fun `rejects bidi override and isolate characters`() {
        assertEquals(InvalidText.Reason.BadCharacter, reasonOf("Physics ‮2B"))
        assertEquals(InvalidText.Reason.BadCharacter, reasonOf("Physics ⁦2B"))
    }

    @Test
    fun `accepts arabic text`() {
        assertEquals("فيزياء ٢ب", TextRules.singleLine("فيزياء ٢ب", 40).getOrThrow())
    }

    @Test
    fun `accepts text at the maximum length`() {
        assertEquals("a".repeat(40), TextRules.singleLine("a".repeat(40), 40).getOrThrow())
    }

    @Test
    fun `rejects text one character over the maximum`() {
        assertEquals(InvalidText.Reason.TooLong, reasonOf("a".repeat(41)))
    }

    @Test
    fun `rejects a 1 MiB string without throwing`() {
        assertEquals(InvalidText.Reason.TooLong, reasonOf("a".repeat(1 shl 20)))
    }

    @Test
    fun `bad characters win over length`() {
        assertEquals(InvalidText.Reason.BadCharacter, reasonOf("\u0007".repeat(100) + "a"))
    }

    @Test
    fun `board text normalises line endings`() {
        assertEquals("a\nb\nc\nd", TextRules.boardText("a\r\nb\rc\u2028d"))
    }

    @Test
    fun `board text keeps tabs and new lines and drops other control characters`() {
        assertEquals("a\tb\nc", TextRules.boardText("a\tb\u0000\n\u0007c\u001B"))
    }

    @Test
    fun `board text keeps blank text and unicode`() {
        assertEquals("", TextRules.boardText(""))
        assertEquals("  ∫ x² dx  ", TextRules.boardText("  ∫ x² dx  "))
    }
}
