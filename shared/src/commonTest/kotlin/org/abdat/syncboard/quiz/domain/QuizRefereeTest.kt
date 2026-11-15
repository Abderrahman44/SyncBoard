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
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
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

    private val studentTwo = Peer(
        id = PeerId("student-2"),
        name = DisplayName.parse("Second").getOrThrow(),
        role = SessionRole.Student,
        canDraw = false,
        presenceSlot = 2,
    )

    private fun List<QuizEffect>.networkStateTo(peer: PeerId): List<QuizMessage.State> =
        filterIsInstance<QuizEffect.SendTo>().filter { it.peer == peer }.map { it.message }.filterIsInstance<QuizMessage.State>() +
            filterIsInstance<QuizEffect.Broadcast>().map { it.message }.filterIsInstance<QuizMessage.State>()

    @Test
    fun `self-paced answer progression delivers key on explicit finish`() {
        val referee = QuizReferee(hostPeer)
        referee.join(studentPeer, now = 1000L)
        referee.start(questions, now = 2000L)

        // A non-final answer only updates the host's own view: nothing goes on the wire.
        val s0Effects = referee.submitAnswer(studentPeer.id, questionIndex = 0, optionIndex = 1, now = 3000L)
        assertEquals(1, s0Effects.size)
        val hostView = assertIs<QuizEffect.HostView>(s0Effects[0])
        val s0State = assertIs<QuizMessage.State>(hostView.message)
        assertEquals(QuizPhase.Question, s0State.state.phase)
        assertNull(s0State.state.questionIndex)

        val studentProg = referee.getProgress(studentPeer.id)
        assertNotNull(studentProg)
        assertEquals(1, studentProg.selectedAnswers.size)
        assertFalse(studentProg.completed)

        // Answering the last question does not finish the quiz.
        val s1Effects = referee.submitAnswer(studentPeer.id, questionIndex = 1, optionIndex = 1, now = 4000L)
        assertTrue(s1Effects.none { it is QuizEffect.SendTo || it is QuizEffect.Broadcast })
        assertFalse(studentProg.completed)

        // Explicit finish delivers the key to the student.
        val finishEffects = referee.finish(studentPeer.id, now = 4500L)
        val keyEffect = finishEffects.filterIsInstance<QuizEffect.SendTo>().firstOrNull { it.message is QuizMessage.Key }
        assertNotNull(keyEffect)
        assertEquals(studentPeer.id, keyEffect.peer)
        assertTrue(studentProg.completed)
        assertTrue(studentProg.score > 0)
        // ... followed by live standings for the now-finished student.
        assertTrue(finishEffects.networkStateTo(studentPeer.id).isNotEmpty())

        // Host has not finished yet, so match is still in Question phase for remaining players
        assertEquals(QuizPhase.Question, referee.phase)

        referee.submitAnswer(hostPeer.id, questionIndex = 0, optionIndex = 1, now = 5000L)
        referee.submitAnswer(hostPeer.id, questionIndex = 1, optionIndex = 1, now = 5500L)
        val hostFinishEffects = referee.finish(hostPeer.id, now = 6000L)

        // Both players are done -> match transitions to Podium for everyone.
        assertEquals(QuizPhase.Podium, referee.phase)
        val podiumBroadcast = hostFinishEffects.filterIsInstance<QuizEffect.Broadcast>().firstOrNull {
            (it.message as? QuizMessage.State)?.state?.phase == QuizPhase.Podium
        }
        assertNotNull(podiumBroadcast)
    }

    @Test
    fun `changing an answer before finishing replaces it without effects`() {
        val referee = QuizReferee(hostPeer)
        referee.join(studentPeer, now = 1000L)
        referee.start(questions, now = 2000L)

        referee.submitAnswer(studentPeer.id, questionIndex = 0, optionIndex = 0, now = 3000L)
        val changeEffects = referee.submitAnswer(studentPeer.id, questionIndex = 0, optionIndex = 1, now = 3500L)

        assertTrue(changeEffects.isEmpty())
        val progress = assertNotNull(referee.getProgress(studentPeer.id))
        assertEquals(mapOf(0 to 1), progress.selectedAnswers.toMap())
    }

    @Test
    fun `answers after finishing are ignored`() {
        val referee = QuizReferee(hostPeer)
        referee.join(studentPeer, now = 1000L)
        referee.join(studentTwo, now = 1000L)
        referee.start(questions, now = 2000L)

        referee.submitAnswer(studentPeer.id, questionIndex = 0, optionIndex = 1, now = 3000L)
        referee.submitAnswer(studentPeer.id, questionIndex = 1, optionIndex = 1, now = 3100L)
        referee.finish(studentPeer.id, now = 3200L)

        val late = referee.submitAnswer(studentPeer.id, questionIndex = 0, optionIndex = 3, now = 3300L)
        assertTrue(late.isEmpty())
        assertEquals(1, referee.getProgress(studentPeer.id)?.selectedAnswers?.get(0))
        assertTrue(referee.finish(studentPeer.id, now = 3400L).isEmpty())
    }

    @Test
    fun `in-progress player receives nothing while a finished player gets live standings`() {
        val referee = QuizReferee(hostPeer)
        referee.join(studentPeer, now = 1000L)
        referee.join(studentTwo, now = 1000L)
        referee.start(questions, now = 2000L)

        // Student one finishes; student two is still answering.
        referee.submitAnswer(studentPeer.id, questionIndex = 0, optionIndex = 1, now = 3000L)
        referee.submitAnswer(studentPeer.id, questionIndex = 1, optionIndex = 1, now = 3100L)
        referee.finish(studentPeer.id, now = 3200L)

        val effects = referee.submitAnswer(studentTwo.id, questionIndex = 0, optionIndex = 1, now = 4000L)

        assertTrue(effects.networkStateTo(studentTwo.id).isEmpty(), "player still answering must get no state")
        val toFinished = effects.networkStateTo(studentPeer.id)
        assertEquals(1, toFinished.size)
        val twoProgress = toFinished.single().state.progress.first { it.peerId == studentTwo.id }
        assertEquals(1, twoProgress.questionsAnswered)
        assertTrue(effects.any { it is QuizEffect.HostView })
    }

    @Test
    fun `finishing with unanswered questions counts them as wrong`() {
        val referee = QuizReferee(hostPeer)
        referee.configure(QuizSettings(hostPlays = false), now = 0L)
        referee.join(studentPeer, now = 1000L)
        referee.start(questions, now = 2000L)

        referee.finish(studentPeer.id, now = 3000L)

        assertEquals(0, referee.getProgress(studentPeer.id)?.score)
        assertEquals(QuizPhase.Podium, referee.phase)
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
        assertTrue(effects.none { it is QuizEffect.Broadcast }, "reconnect must not disturb players still answering")
    }
}
