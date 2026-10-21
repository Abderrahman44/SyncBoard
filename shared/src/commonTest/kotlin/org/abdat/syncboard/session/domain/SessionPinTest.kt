package org.abdat.syncboard.session.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs

class SessionPinTest {

    private fun reasonOf(raw: String) = assertIs<InvalidPin>(SessionPin.parse(raw).exceptionOrNull()).reason

    @Test
    fun `four and six digits are valid and leading zeros are kept`() {
        assertEquals("0042", SessionPin.parse("0042").getOrThrow().value)
        assertEquals("123456", SessionPin.parse("123456").getOrThrow().value)
    }

    @Test
    fun `three digits are too short`() {
        assertEquals(InvalidPin.Reason.TooShort, reasonOf("123"))
        assertEquals(InvalidPin.Reason.TooShort, reasonOf(""))
    }

    @Test
    fun `seven digits are too long`() {
        assertEquals(InvalidPin.Reason.TooLong, reasonOf("1234567"))
    }

    @Test
    fun `letters and other scripts digits are refused`() {
        assertEquals(InvalidPin.Reason.NotDigits, reasonOf("12a4"))
        assertEquals(InvalidPin.Reason.NotDigits, reasonOf("١٢٣٤"))
        assertEquals(InvalidPin.Reason.NotDigits, reasonOf(" 1234"))
    }

    @Test
    fun `toString never shows the digits`() {
        assertFalse("4821" in SessionPin.parse("4821").getOrThrow().toString())
    }
}
