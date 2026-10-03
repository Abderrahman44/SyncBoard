package org.abdat.syncboard.board.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import org.abdat.syncboard.kernel.InvalidText

class BoardTitleTest {

    private fun reasonOf(raw: String) = assertIs<InvalidText>(BoardTitle.parse(raw).exceptionOrNull()).reason

    @Test
    fun `accepts a title at the maximum length`() {
        assertEquals("a".repeat(80), BoardTitle.parse("a".repeat(80)).getOrThrow().value)
    }

    @Test
    fun `rejects a title one character too long`() {
        assertEquals(InvalidText.Reason.TooLong, reasonOf("a".repeat(81)))
    }

    @Test
    fun `rejects a 1 MiB title without throwing`() {
        assertEquals(InvalidText.Reason.TooLong, reasonOf("a".repeat(1 shl 20)))
    }

    @Test
    fun `rejects blank and multi-line titles`() {
        assertEquals(InvalidText.Reason.Blank, reasonOf(" "))
        assertEquals(InvalidText.Reason.BadCharacter, reasonOf("Week 1\nWeek 2"))
    }

    @Test
    fun `untitled is a valid title`() {
        assertEquals("Untitled board", BoardTitle.UNTITLED.value)
    }

    @Test
    fun `toString is redacted`() {
        assertEquals("BoardTitle(len=10)", BoardTitle.parse("Kinematics").getOrThrow().toString())
    }
}
