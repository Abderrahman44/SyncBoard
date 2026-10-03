package org.abdat.syncboard.session.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import org.abdat.syncboard.kernel.InvalidText

class NamesTest {

    private fun <T> reasonOf(result: Result<T>) = assertIs<InvalidText>(result.exceptionOrNull()).reason

    @Test
    fun `session name accepts 40 characters`() {
        assertEquals("a".repeat(40), SessionName.parse("a".repeat(40)).getOrThrow().value)
    }

    @Test
    fun `session name rejects 41 characters`() {
        assertEquals(InvalidText.Reason.TooLong, reasonOf(SessionName.parse("a".repeat(41))))
    }

    @Test
    fun `session name is trimmed`() {
        assertEquals("Physics 2B", SessionName.parse("  Physics 2B  ").getOrThrow().value)
    }

    @Test
    fun `display name accepts 32 characters`() {
        assertEquals("a".repeat(32), DisplayName.parse("a".repeat(32)).getOrThrow().value)
    }

    @Test
    fun `display name rejects 33 characters`() {
        assertEquals(InvalidText.Reason.TooLong, reasonOf(DisplayName.parse("a".repeat(33))))
    }

    @Test
    fun `display name toString is redacted`() {
        assertEquals("DisplayName(len=5)", DisplayName.parse("Amina").getOrThrow().toString())
    }

    @Test
    fun `a long device name is cut to 32 characters and trimmed`() {
        val raw = "Physics lab tablet number 12345 " + "x".repeat(28)
        assertEquals(60, raw.length)
        // The 32nd character is a space, which the trim removes.
        assertEquals("Physics lab tablet number 12345", DisplayName.fromDevice(raw).value)
    }

    @Test
    fun `a device name with a control character falls back`() {
        assertEquals("SyncBoard device", DisplayName.fromDevice("Lab\u0000PC").value)
    }

    @Test
    fun `a valid device name is kept`() {
        assertEquals("Sara's Pixel 8", DisplayName.fromDevice("Sara's Pixel 8").value)
    }
}
