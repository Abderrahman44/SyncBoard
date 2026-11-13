package org.abdat.syncboard.session.data.wire

import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.session.application.RawFrame
import org.abdat.syncboard.session.domain.DisplayName
import org.abdat.syncboard.session.domain.ErrorCode
import org.abdat.syncboard.session.domain.PublicQuizState
import org.abdat.syncboard.session.domain.QuizBankWire
import org.abdat.syncboard.session.domain.QuizMessage
import org.abdat.syncboard.session.domain.QuizPhase
import org.abdat.syncboard.session.domain.QuizQuestionWire
import org.abdat.syncboard.session.domain.QuizRevealInfo
import org.abdat.syncboard.session.domain.QuizSettingsWire
import org.abdat.syncboard.session.domain.ScoreLine
import org.abdat.syncboard.session.domain.SessionKind
import org.abdat.syncboard.session.domain.SyncMessage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class QuizWireProtocolTest {

    private val codec = ProtocolCodec()
    private val mapper = WireMapper()
    private val gate = InboundGate()

    private fun frame(text: String) = RawFrame.Text(text, text.encodeToByteArray().size)

    private fun encode(message: SyncMessage) = codec.encode(mapper.toWire(message))

    private fun hostReads(text: String) = gate.screen(frame(text), LinkSide.Host)

    private fun studentReads(text: String) = gate.screen(frame(text), LinkSide.Student)

    private fun GateResult.message(): SyncMessage = ((this as GateResult.Pass).inbound as Inbound.Message).message

    private fun sampleBank() = QuizBankWire(
        questions = listOf(
            QuizQuestionWire(
                id = 0,
                category = "ML",
                prompt = "What is overfitting?",
                options = listOf("Low train, high test", "High train, low test", "Low train, low test", "High train, high test"),
            ),
            QuizQuestionWire(
                id = 1,
                category = "Math",
                prompt = "What is 2+2?",
                options = listOf("3", "4", "5", "6"),
            ),
        ),
    )

    @Test
    fun `encodes quiz bank frame without answers or explanations`() {
        val bankMsg = SyncMessage.Quiz(QuizMessage.Bank(sampleBank()))
        val json = encode(bankMsg)

        assertTrue(json.contains(""""type":"quiz""""))
        assertTrue(json.contains(""""kind":"bank""""))
        assertTrue(json.contains("What is overfitting?"))
        assertFalse(json.contains("correctIndex"))
        assertFalse(json.contains("explanation"))

        // Round-trip
        val decoded = studentReads(json).message()
        assertEquals(bankMsg, decoded)
    }

    @Test
    fun `encodes and decodes student answer submission`() {
        val answerMsg = SyncMessage.Quiz(QuizMessage.Answer(questionIndex = 2, optionIndex = 1))
        val json = encode(answerMsg)

        assertTrue(json.contains(""""type":"quiz""""))
        assertTrue(json.contains(""""kind":"answer""""))
        assertTrue(json.contains(""""questionIndex":2"""))
        assertTrue(json.contains(""""optionIndex":1"""))

        // Host reads answer
        val decoded = hostReads(json).message()
        assertEquals(answerMsg, decoded)
    }

    @Test
    fun `encodes finish request and host decodes it`() {
        val json = encode(SyncMessage.Quiz(QuizMessage.Finish))

        assertTrue(json.contains(""""type":"quiz""""))
        assertTrue(json.contains(""""kind":"finish""""))
        assertFalse(json.contains("questionIndex"))
        assertEquals(SyncMessage.Quiz(QuizMessage.Finish), hostReads(json).message())
    }

    @Test
    fun `student refuses a finish frame`() {
        val res = studentReads(encode(SyncMessage.Quiz(QuizMessage.Finish)))
        assertIs<GateResult.Reply>(res)
        assertEquals(ErrorCode.INVALID, res.code)
    }

    @Test
    fun `student cannot send bank or state frames`() {
        val bankJson = encode(SyncMessage.Quiz(QuizMessage.Bank(sampleBank())))
        val res = hostReads(bankJson)
        assertIs<GateResult.Reply>(res)
        assertEquals(ErrorCode.INVALID, res.code)
    }

    @Test
    fun `host cannot send answer frame`() {
        val answerJson = encode(SyncMessage.Quiz(QuizMessage.Answer(0, 1)))
        val res = studentReads(answerJson)
        assertIs<GateResult.Reply>(res)
        assertEquals(ErrorCode.INVALID, res.code)
    }

    @Test
    fun `round trips quiz state across all phases`() {
        val settings = QuizSettingsWire(rounds = 5, seconds = 30, bankId = "b1", hostPlays = true)
        val scores = listOf(
            ScoreLine(PeerId("p1"), DisplayName.parse("Alice").getOrThrow(), 1000, true),
            ScoreLine(PeerId("p2"), DisplayName.parse("Bob").getOrThrow(), 800, false),
        )

        // Lobby
        val stateLobby = SyncMessage.Quiz(
            QuizMessage.State(
                PublicQuizState(
                    phase = QuizPhase.Lobby,
                    settings = settings,
                    scores = scores,
                )
            )
        )
        assertEquals(stateLobby, studentReads(encode(stateLobby)).message())

        // Question
        val stateQuestion = SyncMessage.Quiz(
            QuizMessage.State(
                PublicQuizState(
                    phase = QuizPhase.Question,
                    settings = settings,
                    questionIndex = 0,
                    remaining = 25000L,
                    scores = scores,
                    deadlineEpochMillis = 1700000000000L,
                    progress = listOf(
                        org.abdat.syncboard.session.domain.PeerProgressWire(
                            peerId = PeerId("p1"),
                            name = DisplayName.parse("Alice").getOrThrow(),
                            questionsAnswered = 2,
                            totalQuestions = 5,
                            completed = false,
                            score = 500,
                        ),
                        org.abdat.syncboard.session.domain.PeerProgressWire(
                            peerId = PeerId("p2"),
                            name = DisplayName.parse("Bob").getOrThrow(),
                            questionsAnswered = 5,
                            totalQuestions = 5,
                            completed = true,
                            score = 1000,
                        ),
                    ),
                )
            )
        )
        val decodedQuestion = studentReads(encode(stateQuestion)).message()
        assertEquals(stateQuestion, decodedQuestion)

        // Reveal
        val stateReveal = SyncMessage.Quiz(
            QuizMessage.State(
                PublicQuizState(
                    phase = QuizPhase.Reveal,
                    settings = settings,
                    questionIndex = 0,
                    remaining = 4000L,
                    scores = scores,
                    reveal = QuizRevealInfo(
                        correctIndex = 1,
                        explanation = "4 is correct",
                        roundPoints = mapOf(PeerId("p1") to 1000),
                    ),
                )
            )
        )
        assertEquals(stateReveal, studentReads(encode(stateReveal)).message())

        // Podium
        val statePodium = SyncMessage.Quiz(
            QuizMessage.State(
                PublicQuizState(
                    phase = QuizPhase.Podium,
                    settings = settings,
                    scores = scores,
                )
            )
        )
        assertEquals(statePodium, studentReads(encode(statePodium)).message())
    }

    @Test
    fun `welcome with kind quiz resolves to SessionKind Quiz`() {
        val welcomeJson = """{"type":"welcome","pv":3,"role":"Student","canDraw":false,"slot":1,"peers":[],"title":"Quiz Board","seq":0,"catchUp":"board","count":0,"assetToken":"0123456789abcdef0123456789abcdef","kind":"quiz"}"""
        val res = studentReads(welcomeJson)
        assertIs<GateResult.Pass>(res)
        val inbound = res.inbound
        assertIs<Inbound.WelcomeHead>(inbound)
        assertEquals(SessionKind.Quiz, inbound.welcome.kind)
    }

    @Test
    fun `refuses invalid optionIndex outside 0 to 3`() {
        val badOption = """{"type":"quiz","pv":3,"kind":"answer","questionIndex":0,"optionIndex":4}"""
        val res = hostReads(badOption)
        assertIs<GateResult.Reply>(res)
        assertEquals(ErrorCode.INVALID, res.code)
    }

    @Test
    fun `round trips quiz answer key message`() {
        val keyMsg = SyncMessage.Quiz(
            QuizMessage.Key(
                org.abdat.syncboard.session.domain.QuizAnswerKeyWire(
                    listOf(
                        org.abdat.syncboard.session.domain.QuizAnswerKeyItem(0, 1, "Explanation 1"),
                        org.abdat.syncboard.session.domain.QuizAnswerKeyItem(1, 2, "Explanation 2"),
                    )
                )
            )
        )
        val json = encode(keyMsg)
        assertTrue(json.contains(""""kind":"key""""))
        assertTrue(json.contains("Explanation 1"))

        val decoded = studentReads(json).message()
        assertEquals(keyMsg, decoded)
    }
}
