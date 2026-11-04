package org.abdat.syncboard.quiz.domain

import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.session.domain.DisplayName
import org.abdat.syncboard.session.domain.Peer
import org.abdat.syncboard.session.domain.QuizMessage
import org.abdat.syncboard.session.domain.QuizPhase
import org.abdat.syncboard.session.domain.SessionRole
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class QuizRefereeTest {

    private val hostPeer = Peer(
        id = PeerId("host-1"),
        name = DisplayName.parse("Host").getOrThrow(),
        role = SessionRole.Host,
        canDraw = true,
        presenceSlot = 0,
    )

    private val studentPeer = Peer(
        id = PeerId("student-1"),
        name = DisplayName.parse("Student").getOrThrow(),
        role = SessionRole.Student,
        canDraw = false,
        presenceSlot = 1,
    )

    private val questions = listOf(
        Question(
            position = 0,
            category = "ML",
            prompt = "What is classification?",
            options = listOf("Continuous", "Discrete", "Reinforced", "Unsupervised"),
            correctIndex = 1,
            explanation = "Discrete classes",
        ),
        Question(
            position = 1,
            category = "Math",
            prompt = "What is 2+2?",
            options = listOf("3", "4", "5", "6"),
            correctIndex = 1,
            explanation = "4",
        ),
    )

    @Test
    fun `starts match and broadcasts bank upfront without correct keys`() {
        val referee = QuizReferee(hostPeer)
        referee.join(studentPeer, now = 1000L)

        val effects = referee.start(questions, now = 2000L)
        assertEquals(2, effects.size)

        // 1. Bank broadcast
        val bankEffect = effects[0]
        assertIs<QuizEffect.Broadcast>(bankEffect)
        val bankMsg = bankEffect.message
        assertIs<QuizMessage.Bank>(bankMsg)
        assertEquals(2, bankMsg.bank.questions.size)

        // 2. Question state broadcast with deadline
        val stateEffect = effects[1]
        assertIs<QuizEffect.Broadcast>(stateEffect)
        val stateMsg = stateEffect.message
        assertIs<QuizMessage.State>(stateMsg)
        assertEquals(QuizPhase.Question, stateMsg.state.phase)
        assertNotNull(stateMsg.state.deadlineEpochMillis)
    }

    @Test
    fun `self-paced answer progression delivers key on individual completion`() {
        val referee = QuizReferee(hostPeer)
        referee.join(studentPeer, now = 1000L)
        referee.start(questions, now = 2000L)

        // Student answers Q0
        val s0Effects = referee.submitAnswer(studentPeer.id, questionIndex = 0, optionIndex = 1, now = 3000L)
        assertEquals(1, s0Effects.size)
        // Match is still in Question phase, student is on Q1
        val s0State = (s0Effects[0] as QuizEffect.Broadcast).message as QuizMessage.State
        assertEquals(QuizPhase.Question, s0State.state.phase)

        val studentProg = referee.getProgress(studentPeer.id)
        assertNotNull(studentProg)
        assertEquals(1, studentProg.selectedAnswers.size)
        assertEquals(false, studentProg.completed)

        // Student answers Q1 (last question)
        val s1Effects = referee.submitAnswer(studentPeer.id, questionIndex = 1, optionIndex = 1, now = 4000L)
        // Student should receive QuizMessage.Key!
        val keyEffect = s1Effects.filterIsInstance<QuizEffect.SendTo>().firstOrNull { it.message is QuizMessage.Key }
        assertNotNull(keyEffect)
        assertEquals(studentPeer.id, keyEffect.peer)

        // Student is marked completed
        assertTrue(studentProg.completed)
        assertTrue(studentProg.score > 0)

        // Host has not finished yet, so match is still in Question phase for remaining players
        assertEquals(QuizPhase.Question, referee.phase)

        // Now host finishes Q0 and Q1
        referee.submitAnswer(hostPeer.id, questionIndex = 0, optionIndex = 1, now = 5000L)
        val hostFinishEffects = referee.submitAnswer(hostPeer.id, questionIndex = 1, optionIndex = 1, now = 6000L)

        // Both players are done -> match transitions to Podium!
        assertEquals(QuizPhase.Podium, referee.phase)
        val podiumBroadcast = hostFinishEffects.filterIsInstance<QuizEffect.Broadcast>().firstOrNull {
            (it.message as? QuizMessage.State)?.state?.phase == QuizPhase.Podium
        }
        assertNotNull(podiumBroadcast)
    }

    @Test
    fun `total quiz deadline expiration finishes match and awards scores`() {
        val referee = QuizReferee(hostPeer)
        referee.join(studentPeer, now = 1000L)
        referee.start(questions, now = 1000L)

        // Student answered only 1 question
        referee.submitAnswer(studentPeer.id, questionIndex = 0, optionIndex = 1, now = 2000L)

        // Deadline = 1000 + 300_000 = 301_000L
        val timeoutEffects = referee.tick(now = 301_000L)
        assertTrue(timeoutEffects.isNotEmpty())

        assertEquals(QuizPhase.Podium, referee.phase)
        // Key was sent to unfinished players
        val studentKey = timeoutEffects.filterIsInstance<QuizEffect.SendTo>().firstOrNull {
            it.peer == studentPeer.id && it.message is QuizMessage.Key
        }
        assertNotNull(studentKey)
        assertTrue(referee.getProgress(studentPeer.id)?.completed == true)
    }

    @Test
    fun `reconnecting player receives bank and active state`() {
        val referee = QuizReferee(hostPeer)
        referee.start(questions, now = 1000L)

        // New student joins during Question phase
        val effects = referee.join(studentPeer, now = 5000L)
        val bankSend = effects.filterIsInstance<QuizEffect.SendTo>().firstOrNull { it.message is QuizMessage.Bank }
        assertNotNull(bankSend)
        assertEquals(studentPeer.id, bankSend.peer)
    }
}
