package org.abdat.syncboard.quiz.application

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.quiz.domain.QuizView
import org.abdat.syncboard.session.domain.DisplayName
import org.abdat.syncboard.session.domain.PeerProgressWire
import org.abdat.syncboard.session.domain.PublicQuizState
import org.abdat.syncboard.session.domain.QuizAnswerKeyItem
import org.abdat.syncboard.session.domain.QuizAnswerKeyWire
import org.abdat.syncboard.session.domain.QuizBankWire
import org.abdat.syncboard.session.domain.QuizPhase
import org.abdat.syncboard.session.domain.QuizQuestionWire
import org.abdat.syncboard.session.domain.QuizSettingsWire
import org.abdat.syncboard.session.domain.ScoreLine

class QuizViewReducerTest {

    private val reducer = QuizViewReducer()
    private val me = PeerId("me")
    private val other = PeerId("other")
    private val deadline = 50_000L

    private val bank = QuizBankWire(
        questions = (0 until 5).map { QuizQuestionWire(it, "Cat", "Question $it", listOf("A", "B", "C", "D")) },
    )

    private fun state(
        phase: QuizPhase = QuizPhase.Question,
        myAnswered: Int = 0,
        otherAnswered: Int = 0,
        myPoints: Int = 0,
    ) = PublicQuizState(
        phase = phase,
        settings = QuizSettingsWire(rounds = 5, seconds = 300, bankId = "b", hostPlays = true),
        deadlineEpochMillis = if (phase == QuizPhase.Question) deadline else null,
        scores = listOf(
            ScoreLine(me, DisplayName.parse("Me").getOrThrow(), myPoints, true),
            ScoreLine(other, DisplayName.parse("Other").getOrThrow(), 0, true),
        ),
        progress = listOf(
            PeerProgressWire(me, DisplayName.parse("Me").getOrThrow(), myAnswered, 5, completed = false),
            PeerProgressWire(other, DisplayName.parse("Other").getOrThrow(), otherAnswered, 5, completed = false),
        ),
    )

    private fun remote(vararg states: PublicQuizState): QuizView =
        states.fold(reducer.reduceBank(QuizView(), bank)) { v, s -> reducer.reduceState(v, s) }

    private fun sheetWith(vararg answers: Pair<Int, Int>): AnswerSheet {
        val sheet = QuizAnswerSheet()
        answers.forEach { (q, o) -> sheet.answer(deadline, q, o, total = 5) }
        return sheet.sheet.value
    }

    @Test
    fun `state broadcast does not rewind local question index`() {
        val sheet = sheetWith(0 to 1, 1 to 2)
        val before = reducer.applyLocal(remote(state()), sheet, me)
        assertEquals(2, before.questionIndex)

        // Another player answered: a fresh state arrives (host still counts 0 for me).
        val after = reducer.applyLocal(remote(state(), state(otherAnswered = 1)), sheet, me)

        assertEquals(2, after.questionIndex)
        assertEquals("Question 2", after.currentQuestion?.prompt)
        assertEquals(mapOf(0 to 1, 1 to 2), after.localAnswers)
    }

    @Test
    fun `reconnect resumes at host recorded progress`() {
        val view = reducer.applyLocal(remote(state(myAnswered = 2)), AnswerSheet(), me)

        assertEquals(2, view.questionIndex)
        assertEquals(setOf(0, 1), view.answeredIndices)
    }

    @Test
    fun `stale match answers are ignored`() {
        val staleSheet = QuizAnswerSheet().apply { answer(deadline - 1, 0, 1, total = 5) }.sheet.value

        val view = reducer.applyLocal(remote(state()), staleSheet, me)

        assertEquals(0, view.questionIndex)
        assertTrue(view.localAnswers.isEmpty())
    }

    @Test
    fun `going back shows the earlier answer selected`() {
        val sheet = QuizAnswerSheet().apply {
            answer(deadline, 0, 3, total = 5)
            answer(deadline, 1, 1, total = 5)
            goTo(deadline, 0, total = 5)
        }.sheet.value

        val view = reducer.applyLocal(remote(state()), sheet, me)

        assertEquals(0, view.questionIndex)
        assertEquals(3, view.selectedOption)
        assertFalse(view.isReviewing)
    }

    @Test
    fun `review step after the last question`() {
        val sheet = sheetWith(0 to 0, 1 to 0, 2 to 0, 3 to 0, 4 to 0)

        val view = reducer.applyLocal(remote(state()), sheet, me)

        assertTrue(view.isReviewing)
        assertNull(view.currentQuestion)
        assertEquals(5, view.answeredIndices.size)
    }

    @Test
    fun `completion review uses submitted answers and host score`() {
        val sheet = QuizAnswerSheet().apply {
            (0 until 5).forEach { answer(deadline, it, 1, total = 5) }
            finish(deadline)
        }.sheet.value
        val key = QuizAnswerKeyWire((0 until 5).map { QuizAnswerKeyItem(it, correctIndex = 1, explanation = null) })
        val remoteView = reducer.reduceKey(remote(state(myAnswered = 5, myPoints = 640)), key)

        val view = reducer.applyLocal(remoteView, sheet, me)

        assertTrue(view.isCompleted)
        assertEquals(5, view.localAnswers.size)
        assertEquals(640, view.myScore)
        assertNull(view.currentQuestion)
    }
}
