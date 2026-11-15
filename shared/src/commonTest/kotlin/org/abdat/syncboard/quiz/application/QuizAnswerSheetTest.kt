package org.abdat.syncboard.quiz.application

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class QuizAnswerSheetTest {

    private val match = 1_000L

    @Test
    fun `selecting an option never moves backwards`() {
        val sheet = QuizAnswerSheet()
        sheet.answer(match, index = 0, option = 1, total = 5)
        sheet.goTo(match, index = 2, total = 5) // skip question 2 (index 1)

        sheet.answer(match, index = 2, option = 0, total = 5)

        assertEquals(3, sheet.sheet.value.cursor, "moves to the next unanswered after 3 not back to 2")
    }

    @Test
    fun `answering the last open question opens the review step`() {
        val sheet = QuizAnswerSheet()
        sheet.answer(match, 0, 1, total = 2)
        sheet.answer(match, 1, 2, total = 2)

        assertEquals(2, sheet.sheet.value.cursor)
    }

    @Test
    fun `going back keeps answers and allows change`() {
        val sheet = QuizAnswerSheet()
        sheet.answer(match, 0, 0, total = 3)
        sheet.answer(match, 1, 1, total = 3)
        sheet.goTo(match, 0, total = 3)

        assertEquals(0, sheet.sheet.value.cursor)
        assertEquals(mapOf(0 to 0, 1 to 1), sheet.sheet.value.answers)

        sheet.answer(match, 0, 3, total = 3)
        assertEquals(mapOf(0 to 3, 1 to 1), sheet.sheet.value.answers)
        assertEquals(2, sheet.sheet.value.cursor)
    }

    @Test
    fun `finished sheet rejects changes`() {
        val sheet = QuizAnswerSheet()
        sheet.answer(match, 0, 0, total = 1)
        assertTrue(sheet.finish(match))

        assertFalse(sheet.answer(match, 0, 2, total = 1))
        assertFalse(sheet.finish(match))
        assertEquals(mapOf(0 to 0), sheet.sheet.value.answers)
    }

    @Test
    fun `a new match starts a fresh sheet`() {
        val sheet = QuizAnswerSheet()
        sheet.answer(match, 0, 0, total = 2)
        sheet.finish(match)

        sheet.answer(match + 1, 1, 2, total = 2)

        val fresh = sheet.sheet.value
        assertEquals(match + 1, fresh.matchKey)
        assertEquals(mapOf(1 to 2), fresh.answers)
        assertFalse(fresh.finished)
    }
}
