package org.abdat.syncboard.quiz.domain

import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.session.domain.DisplayName
import org.abdat.syncboard.session.domain.Peer
import org.abdat.syncboard.session.domain.PeerProgressWire
import org.abdat.syncboard.session.domain.PublicQuizState
import org.abdat.syncboard.session.domain.QuizAnswerKeyItem
import org.abdat.syncboard.session.domain.QuizAnswerKeyWire
import org.abdat.syncboard.session.domain.QuizBankWire
import org.abdat.syncboard.session.domain.QuizMessage
import org.abdat.syncboard.session.domain.QuizPhase
import org.abdat.syncboard.session.domain.QuizQuestionWire
import org.abdat.syncboard.session.domain.QuizRevealInfo
import org.abdat.syncboard.session.domain.QuizSettingsWire
import org.abdat.syncboard.session.domain.ScoreLine

/**
 * Pure, deterministic referee state machine for a multiplayer self-paced quiz match.
 */
class QuizReferee(
    val hostPeer: Peer,
) {
    data class PlayerInfo(
        val peerId: PeerId,
        var name: DisplayName,
        var online: Boolean,
        val isHost: Boolean,
    )

    data class PeerQuizProgress(
        val peerId: PeerId,
        var currentQuestionIndex: Int = 0,
        val selectedAnswers: MutableMap<Int, Int> = mutableMapOf(), // questionIndex -> optionIndex
        var completed: Boolean = false,
        var completionTimestamp: Long = 0L,
        var score: Int = 0,
    )

    var phase: QuizPhase = QuizPhase.Lobby
        private set

    var settings: QuizSettings = QuizSettings()
        private set

    var currentQuestionIndex: Int = 0
        private set

    private val players = mutableMapOf<PeerId, PlayerInfo>()
    private val playerProgress = mutableMapOf<PeerId, PeerQuizProgress>()
    private val scores = mutableMapOf<PeerId, Int>()
    private var questions: List<Question> = emptyList()

    private var matchStartTime: Long = 0L
    private var matchDeadline: Long = 0L

    init {
        players[hostPeer.id] = PlayerInfo(hostPeer.id, hostPeer.name, online = true, isHost = true)
        scores[hostPeer.id] = 0
        playerProgress[hostPeer.id] = PeerQuizProgress(hostPeer.id)
    }

    /** Returns active eligible players who compete for scores. */
    fun activePlayerIds(): Set<PeerId> =
        players.values
            .filter { it.online && (settings.hostPlays || !it.isHost) }
            .map { it.peerId }
            .toSet()

    /** Configures lobby settings (Lobby phase only). */
    fun configure(newSettings: QuizSettings, now: Long): List<QuizEffect> {
        if (phase != QuizPhase.Lobby) return emptyList()
        settings = newSettings
        return listOf(QuizEffect.Broadcast(QuizMessage.State(publicState(now))))
    }

    /** Peer joined or reconnected. */
    fun join(peer: Peer, now: Long): List<QuizEffect> {
        val existing = players[peer.id]
        val isNew = existing == null
        val player = existing ?: PlayerInfo(peer.id, peer.name, online = true, isHost = (peer.id == hostPeer.id))
        player.name = peer.name
        player.online = true
        players[peer.id] = player

        if (isNew) {
            scores[peer.id] = 0
            playerProgress[peer.id] = PeerQuizProgress(peer.id)
        }

        val effects = mutableListOf<QuizEffect>()

        // Send active bank to joining/reconnecting peer if match is running or ended
        if (phase != QuizPhase.Lobby && questions.isNotEmpty()) {
            val bankWire = createBankWire()
            effects.add(QuizEffect.SendTo(peer.id, QuizMessage.Bank(bankWire)))
            effects.add(QuizEffect.SendTo(peer.id, QuizMessage.State(publicState(now))))

            // If player already completed, re-send answer key
            if (playerProgress[peer.id]?.completed == true || phase == QuizPhase.Podium) {
                effects.add(QuizEffect.SendTo(peer.id, QuizMessage.Key(createKeyWire())))
            }
        }

        effects.add(QuizEffect.Broadcast(QuizMessage.State(publicState(now))))
        return effects
    }

    /** Peer connection dropped. */
    fun leave(peerId: PeerId, now: Long): List<QuizEffect> {
        val player = players[peerId] ?: return emptyList()
        player.online = false

        val effects = mutableListOf<QuizEffect>()

        // If in Question phase and all remaining eligible online players have completed, advance to Podium
        if (phase == QuizPhase.Question) {
            val eligible = activePlayerIds()
            if (eligible.isNotEmpty() && eligible.all { playerProgress[it]?.completed == true }) {
                effects.addAll(transitionToPodium(now))
                return effects
            }
        }

        effects.add(QuizEffect.Broadcast(QuizMessage.State(publicState(now))))
        return effects
    }

    /** Starts the quiz game with selected [questionsToPlay]. */
    fun start(questionsToPlay: List<Question>, now: Long): List<QuizEffect> {
        if (phase != QuizPhase.Lobby && phase != QuizPhase.Podium) return emptyList()
        if (questionsToPlay.isEmpty()) return emptyList()

        questions = questionsToPlay
        matchStartTime = now
        matchDeadline = now + settings.seconds * 1000L
        phase = QuizPhase.Question
        currentQuestionIndex = 0

        // Reset scores and progress
        players.keys.forEach { pid ->
            scores[pid] = 0
            playerProgress[pid] = PeerQuizProgress(pid)
        }

        val effects = mutableListOf<QuizEffect>()

        // 1. Send bank upfront without correct answers
        val bankWire = createBankWire()
        effects.add(QuizEffect.Broadcast(QuizMessage.Bank(bankWire)))

        // 2. Broadcast active match state
        effects.add(QuizEffect.Broadcast(QuizMessage.State(publicState(now))))
        return effects
    }

    /** Submits a player's answer for a specific question index. */
    fun submitAnswer(from: PeerId, questionIndex: Int, optionIndex: Int, now: Long): List<QuizEffect> {
        if (phase != QuizPhase.Question) return emptyList()
        if (questionIndex !in questions.indices) return emptyList()
        if (optionIndex !in 0..3) return emptyList()
        if (from !in activePlayerIds()) return emptyList()

        val progress = playerProgress.getOrPut(from) { PeerQuizProgress(from) }
        if (progress.completed) return emptyList()
        if (questionIndex in progress.selectedAnswers) return emptyList() // locked

        progress.selectedAnswers[questionIndex] = optionIndex
        progress.currentQuestionIndex = (questionIndex + 1).coerceAtMost(questions.size)

        val effects = mutableListOf<QuizEffect>()

        // Check if player completed all questions
        if (progress.selectedAnswers.size >= questions.size) {
            progress.completed = true
            progress.completionTimestamp = now

            val correctCount = progress.selectedAnswers.count { (qIdx, opt) ->
                questions.getOrNull(qIdx)?.correctIndex == opt
            }
            val remainingMillis = (matchDeadline - now).coerceAtLeast(0L)
            val score = QuizScoring.calculateTotalQuizPoints(
                correctCount = correctCount,
                totalQuestions = questions.size,
                remainingMillis = remainingMillis,
                totalDurationMillis = settings.seconds * 1000L,
            )
            progress.score = score
            scores[from] = score

            // Deliver answer key directly to completed player
            effects.add(QuizEffect.SendTo(from, QuizMessage.Key(createKeyWire())))

            // Check if ALL active eligible players have completed
            val eligible = activePlayerIds()
            if (eligible.isNotEmpty() && eligible.all { playerProgress[it]?.completed == true }) {
                effects.addAll(transitionToPodium(now))
                return effects
            }
        }

        effects.add(QuizEffect.Broadcast(QuizMessage.State(publicState(now))))
        return effects
    }

    /** Advances timers; called periodically by host actor. */
    fun tick(now: Long): List<QuizEffect> {
        if (phase != QuizPhase.Question) return emptyList()

        if (now >= matchDeadline) {
            val effects = mutableListOf<QuizEffect>()
            val keyWire = createKeyWire()

            // Complete anyone who hasn't completed yet
            activePlayerIds().forEach { pid ->
                val prog = playerProgress.getOrPut(pid) { PeerQuizProgress(pid) }
                if (!prog.completed) {
                    prog.completed = true
                    prog.completionTimestamp = now
                    val correctCount = prog.selectedAnswers.count { (qIdx, opt) ->
                        questions.getOrNull(qIdx)?.correctIndex == opt
                    }
                    prog.score = QuizScoring.calculateTotalQuizPoints(
                        correctCount = correctCount,
                        totalQuestions = questions.size,
                        remainingMillis = 0L,
                        totalDurationMillis = settings.seconds * 1000L,
                    )
                    scores[pid] = prog.score
                    effects.add(QuizEffect.SendTo(pid, QuizMessage.Key(keyWire)))
                }
            }
            effects.addAll(transitionToPodium(now))
            return effects
        }

        return emptyList()
    }

    private fun transitionToPodium(now: Long): List<QuizEffect> {
        phase = QuizPhase.Podium
        return listOf(QuizEffect.Broadcast(QuizMessage.State(publicState(now))))
    }

    fun createBankWire(): QuizBankWire {
        val mapped = questions.mapIndexed { idx, q ->
            QuizQuestionWire(
                id = idx,
                category = q.category,
                prompt = q.prompt,
                options = q.options,
            )
        }
        return QuizBankWire(questions = mapped)
    }

    fun createKeyWire(): QuizAnswerKeyWire {
        val items = questions.mapIndexed { idx, q ->
            QuizAnswerKeyItem(
                questionIndex = idx,
                correctIndex = q.correctIndex,
                explanation = q.explanation,
            )
        }
        return QuizAnswerKeyWire(items)
    }

    fun getProgress(peerId: PeerId): PeerQuizProgress? = playerProgress[peerId]

    fun getQuestions(): List<Question> = questions

    fun getDeadline(): Long = matchDeadline

    fun publicState(now: Long): PublicQuizState {
        val remaining = when (phase) {
            QuizPhase.Lobby, QuizPhase.Podium -> null
            QuizPhase.Question -> (matchDeadline - now).coerceAtLeast(0L)
            QuizPhase.Reveal -> null
        }

        val progressList = players.values.map { p ->
            val prog = playerProgress[p.peerId]
            PeerProgressWire(
                peerId = p.peerId,
                name = p.name,
                questionsAnswered = prog?.selectedAnswers?.size ?: 0,
                totalQuestions = questions.size,
                completed = prog?.completed ?: false,
                score = scores[p.peerId] ?: 0,
            )
        }

        val scoreLines = players.values.map { p ->
            ScoreLine(
                peer = p.peerId,
                name = p.name,
                points = scores[p.peerId] ?: 0,
                online = p.online,
            )
        }.sortedByDescending { it.points }

        return PublicQuizState(
            phase = phase,
            settings = QuizSettingsWire(
                rounds = settings.rounds,
                seconds = settings.seconds,
                bankId = settings.bankId,
                hostPlays = settings.hostPlays,
            ),
            questionIndex = if (phase == QuizPhase.Question) currentQuestionIndex else null,
            remaining = remaining,
            deadlineEpochMillis = if (phase == QuizPhase.Question) matchDeadline else null,
            scores = scoreLines,
            progress = progressList,
            reveal = null,
        )
    }
}
