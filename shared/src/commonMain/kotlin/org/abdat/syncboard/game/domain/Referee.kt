package org.abdat.syncboard.game.domain

import kotlin.random.Random
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.kernel.TextRules
import org.abdat.syncboard.session.domain.DisplayName
import org.abdat.syncboard.session.domain.FeedEntry
import org.abdat.syncboard.session.domain.FeedEntryKind
import org.abdat.syncboard.session.domain.GameMessage
import org.abdat.syncboard.session.domain.GamePhase
import org.abdat.syncboard.session.domain.Peer
import org.abdat.syncboard.session.domain.PublicGameState
import org.abdat.syncboard.session.domain.RevealInfo
import org.abdat.syncboard.session.domain.RoundOutcome
import org.abdat.syncboard.session.domain.ScoreLine

/**
 * Pure, deterministic referee state machine for a Draw & Guess game (design D4, SRS §3.11).
 */
class Referee(
    val hostPeer: Peer,
    private val random: Random,
    private val limits: GameLimits = GameLimits(),
) {
    data class PlayerInfo(
        val peerId: PeerId,
        var name: DisplayName,
        var online: Boolean,
        val isHost: Boolean,
    )

    var phase: GamePhase = GamePhase.Lobby
        private set

    var settings: GameSettings = GameSettings()
        private set

    var round: Int = 0
        private set

    private val players = mutableMapOf<PeerId, PlayerInfo>()
    private val scores = mutableMapOf<PeerId, Int>()
    private val drawerPicker = DrawerPicker(random)
    private val objectPool = ObjectPool(random)
    private val lastGuessTime = mutableMapOf<PeerId, Long>()
    private val feed = mutableListOf<FeedEntry>()

    var currentDrawer: PeerId? = null
        private set

    var currentObject: GameObject? = null
        private set

    private var roundStartTime: Long = 0L
    private var roundDeadline: Long = 0L
    private var selectionDeadline: Long = 0L
    private var revealDeadline: Long = 0L
    private var drawerGraceDeadline: Long = 0L
    private var currentReveal: RevealInfo? = null

    init {
        players[hostPeer.id] = PlayerInfo(hostPeer.id, hostPeer.name, online = true, isHost = true)
        scores[hostPeer.id] = 0
        drawerPicker.join(hostPeer.id)
    }

    /** The players currently eligible to participate in games. */
    fun activePlayerIds(): Set<PeerId> =
        players.values
            .filter { it.online && (settings.hostPlays || !it.isHost) }
            .map { it.peerId }
            .toSet()

    /** Configures lobby settings (Lobby phase only). */
    fun configure(newSettings: GameSettings, now: Long): List<GameEffect> {
        if (phase != GamePhase.Lobby) return emptyList()
        settings = newSettings
        return listOf(GameEffect.Broadcast(GameMessage.State(publicState(now))))
    }

    /** Peer joined or reconnected. */
    fun join(peer: Peer, now: Long): List<GameEffect> {
        val existing = players[peer.id]
        val isNew = existing == null
        val player = existing ?: PlayerInfo(peer.id, peer.name, online = true, isHost = (peer.id == hostPeer.id))
        player.name = peer.name
        player.online = true
        players[peer.id] = player

        if (isNew) {
            scores[peer.id] = 0
            drawerPicker.join(peer.id)
        }

        val effects = mutableListOf<GameEffect>()

        if ((phase == GamePhase.Round || phase == GamePhase.Choosing) && peer.id == currentDrawer) {
            drawerGraceDeadline = 0L
            val obj = currentObject
            if (obj != null) {
                effects += GameEffect.SendTo(peer.id, GameMessage.Secret(round, obj.name, obj.picture))
            }
        }

        effects += GameEffect.SendTo(peer.id, GameMessage.State(publicState(now)))
        effects += GameEffect.Broadcast(GameMessage.State(publicState(now)))
        return effects
    }

    /** Peer link closed (may reconnect). */
    fun leave(peerId: PeerId, now: Long): List<GameEffect> {
        val player = players[peerId] ?: return emptyList()
        player.online = false

        if ((phase == GamePhase.Round || phase == GamePhase.Choosing) && peerId == currentDrawer) {
            drawerGraceDeadline = now + limits.drawerGraceMillis
        }

        return listOf(GameEffect.Broadcast(GameMessage.State(publicState(now))))
    }

    /** Host removed/banned a peer. */
    fun remove(peerId: PeerId, now: Long): List<GameEffect> {
        players.remove(peerId)
        scores.remove(peerId)
        drawerPicker.remove(peerId)
        lastGuessTime.remove(peerId)

        if (phase == GamePhase.Choosing && peerId == currentDrawer) {
            return reassignDrawerOnTimeout(now)
        }
        if (phase == GamePhase.Round && peerId == currentDrawer) {
            return endRound(RoundOutcome.DrawerLeft, guesser = null, points = 0, drawerPoints = 0, now = now)
        }

        return listOf(GameEffect.Broadcast(GameMessage.State(publicState(now))))
    }

    /** Starts the game from Lobby. */
    fun start(deckObjects: List<GameObject>, now: Long): List<GameEffect> {
        if (phase != GamePhase.Lobby) return emptyList()
        if (activePlayerIds().size < limits.minPlayers) return emptyList()

        scores.keys.forEach { scores[it] = 0 }
        feed.clear()
        round = 0
        return startRound(deckObjects, now)
    }

    /** Starts the next round or finishes into Podium if done. */
    private fun startRound(deckObjects: List<GameObject>, now: Long): List<GameEffect> {
        round++
        if (round > settings.rounds) {
            return finishToPodium(now)
        }

        val eligible = activePlayerIds()
        val drawer = drawerPicker.next(eligible, currentDrawer)
        if (drawer == null) {
            return finishToPodium(now)
        }

        if (settings.customWords) {
            phase = GamePhase.Choosing
            currentDrawer = drawer
            currentObject = null
            selectionDeadline = now + limits.selectionDurationMillis
            roundDeadline = 0L
            revealDeadline = 0L
            drawerGraceDeadline = 0L
            currentReveal = null

            return listOf(
                GameEffect.ClearDrawing,
                GameEffect.SetDrawer(drawer),
                GameEffect.Broadcast(GameMessage.State(publicState(now))),
            )
        }

        val obj = objectPool.next(deckObjects)
        if (obj == null) {
            return finishToPodium(now)
        }

        phase = GamePhase.Round
        currentDrawer = drawer
        currentObject = obj
        roundStartTime = now
        val durationMillis = settings.seconds * 1000L
        roundDeadline = now + durationMillis
        drawerGraceDeadline = 0L
        revealDeadline = 0L
        currentReveal = null

        val drawingEntry = FeedEntry(kind = FeedEntryKind.Drawing, peer = drawer)
        addFeedEntry(drawingEntry)

        return listOf(
            GameEffect.ClearDrawing,
            GameEffect.SetDrawer(drawer),
            GameEffect.SendTo(drawer, GameMessage.Secret(round = round, name = obj.name, picture = obj.picture)),
            GameEffect.Broadcast(GameMessage.State(publicState(now))),
        )
    }

    /** Processes a guess from [from]. */
    fun guess(from: PeerId, text: String, now: Long): List<GameEffect> {
        if (phase != GamePhase.Round) return emptyList()
        if (from == currentDrawer) return emptyList()
        val player = players[from] ?: return emptyList()
        if (!player.online) return emptyList()
        if (player.isHost && !settings.hostPlays) return emptyList()

        val clean = TextRules.singleLine(text, limits.maxGuessLength).getOrNull() ?: return emptyList()

        // 1-per-second rate limit per player
        val last = lastGuessTime[from]
        if (last != null && now - last < limits.guessIntervalMillis) {
            return emptyList()
        }
        lastGuessTime[from] = now

        val target = currentObject ?: return emptyList()
        return when (GuessMatcher.check(clean, target)) {
            GuessResult.Correct -> {
                val remainingMillis = (roundDeadline - now).coerceAtLeast(0L)
                val guesserPts = Scoring.guesserPoints(remainingMillis, settings.seconds)
                val drawerPts = Scoring.DRAWER_POINTS
                scores[from] = (scores[from] ?: 0) + guesserPts
                currentDrawer?.let { d -> scores[d] = (scores[d] ?: 0) + drawerPts }

                val guessedEntry = FeedEntry(kind = FeedEntryKind.Guessed, peer = from)
                addFeedEntry(guessedEntry)

                endRound(
                    outcome = RoundOutcome.Guessed,
                    guesser = from,
                    points = guesserPts,
                    drawerPoints = drawerPts,
                    now = now,
                )
            }
            GuessResult.Close -> {
                listOf(GameEffect.SendTo(from, GameMessage.Close("$clean is close!")))
            }
            GuessResult.Wrong -> {
                val wrongEntry = FeedEntry(kind = FeedEntryKind.Wrong, peer = from, text = clean)
                addFeedEntry(wrongEntry)
                listOf(GameEffect.Broadcast(GameMessage.Feed(wrongEntry)))
            }
        }
    }

    /** Drawer requests board clear. */
    fun clearRequest(from: PeerId): List<GameEffect> {
        if (phase == GamePhase.Round && from == currentDrawer) {
            return listOf(GameEffect.ClearDrawing)
        }
        return emptyList()
    }

    /** Processes a custom word submission from the drawer (Choosing phase only). */
    fun chooseWord(from: PeerId, text: String, now: Long): List<GameEffect> {
        if (phase != GamePhase.Choosing) return emptyList()
        if (from != currentDrawer) return emptyList()
        val player = players[from] ?: return emptyList()
        if (!player.online) return emptyList()

        val clean = TextRules.singleLine(text, GameLimits.MAX_CUSTOM_WORD_LENGTH).getOrNull() ?: return emptyList()
        if (clean.length < GameLimits.MIN_CUSTOM_WORD_LENGTH) return emptyList()

        val obj = GameObject(name = clean, aliases = emptyList(), picture = null)
        phase = GamePhase.Round
        currentObject = obj
        roundStartTime = now
        val durationMillis = settings.seconds * 1000L
        roundDeadline = now + durationMillis
        selectionDeadline = 0L
        drawerGraceDeadline = 0L
        revealDeadline = 0L
        currentReveal = null

        val drawingEntry = FeedEntry(kind = FeedEntryKind.Drawing, peer = from)
        addFeedEntry(drawingEntry)

        return listOf(
            GameEffect.ClearDrawing,
            GameEffect.SetDrawer(from),
            GameEffect.SendTo(from, GameMessage.Secret(round = round, name = obj.name, picture = obj.picture)),
            GameEffect.Broadcast(GameMessage.State(publicState(now))),
        )
    }

    private fun reassignDrawerOnTimeout(now: Long): List<GameEffect> {
        val oldDrawer = currentDrawer
        val eligible = activePlayerIds()
        val newDrawer = drawerPicker.next(eligible, oldDrawer)

        val skippedEntry = FeedEntry(kind = FeedEntryKind.DrawerSkipped, peer = oldDrawer)
        addFeedEntry(skippedEntry)

        if (newDrawer == null) {
            return finishToPodium(now)
        }

        currentDrawer = newDrawer
        selectionDeadline = now + limits.selectionDurationMillis
        drawerGraceDeadline = 0L

        return listOf(
            GameEffect.ClearDrawing,
            GameEffect.SetDrawer(newDrawer),
            GameEffect.Broadcast(GameMessage.State(publicState(now))),
        )
    }

    /** Host skips the current round or drawer choice. */
    fun skip(now: Long): List<GameEffect> {
        if (phase == GamePhase.Choosing) {
            return reassignDrawerOnTimeout(now)
        }
        if (phase != GamePhase.Round) return emptyList()
        val skippedEntry = FeedEntry(kind = FeedEntryKind.Skipped)
        addFeedEntry(skippedEntry)
        return endRound(RoundOutcome.Skipped, guesser = null, points = null, drawerPoints = null, now = now)
    }

    /** Host ends the game into Podium. */
    fun end(now: Long): List<GameEffect> {
        if (phase == GamePhase.Lobby || phase == GamePhase.Podium) return emptyList()
        return finishToPodium(now)
    }

    /** Host restarts from Podium to Lobby. */
    fun playAgain(now: Long): List<GameEffect> {
        if (phase != GamePhase.Podium) return emptyList()
        phase = GamePhase.Lobby
        round = 0
        scores.keys.forEach { scores[it] = 0 }
        feed.clear()
        currentDrawer = null
        currentObject = null
        currentReveal = null
        roundDeadline = 0L
        revealDeadline = 0L
        drawerGraceDeadline = 0L
        return listOf(
            GameEffect.ClearDrawing,
            GameEffect.SetDrawer(null),
            GameEffect.Broadcast(GameMessage.State(publicState(now))),
        )
    }

    /** Timer tick at [now]. */
    fun timeout(now: Long, deckObjects: List<GameObject>): List<GameEffect> {
        if (phase == GamePhase.Choosing) {
            if (drawerGraceDeadline > 0L && now >= drawerGraceDeadline) {
                return reassignDrawerOnTimeout(now)
            }
            if (selectionDeadline > 0L && now >= selectionDeadline) {
                return reassignDrawerOnTimeout(now)
            }
        } else if (phase == GamePhase.Round) {
            if (drawerGraceDeadline > 0L && now >= drawerGraceDeadline) {
                val leftEntry = FeedEntry(kind = FeedEntryKind.DrawerLeft, peer = currentDrawer)
                addFeedEntry(leftEntry)
                return endRound(RoundOutcome.DrawerLeft, guesser = null, points = null, drawerPoints = null, now = now)
            }
            if (roundDeadline > 0L && now >= roundDeadline) {
                val timeoutEntry = FeedEntry(kind = FeedEntryKind.Timeout)
                addFeedEntry(timeoutEntry)
                return endRound(RoundOutcome.Timeout, guesser = null, points = null, drawerPoints = null, now = now)
            }
        } else if (phase == GamePhase.Reveal) {
            if (revealDeadline > 0L && now >= revealDeadline) {
                return startRound(deckObjects, now)
            }
        }
        return emptyList()
    }

    /** Returns timestamp of next deadline, or null if no timer is pending. */
    fun nextDeadline(): Long? = when (phase) {
        GamePhase.Choosing -> {
            if (drawerGraceDeadline > 0L) minOf(selectionDeadline, drawerGraceDeadline)
            else selectionDeadline
        }
        GamePhase.Round -> {
            if (drawerGraceDeadline > 0L) minOf(roundDeadline, drawerGraceDeadline)
            else roundDeadline
        }
        GamePhase.Reveal -> revealDeadline
        else -> null
    }

    private fun endRound(
        outcome: RoundOutcome,
        guesser: PeerId?,
        points: Int?,
        drawerPoints: Int?,
        now: Long,
    ): List<GameEffect> {
        phase = GamePhase.Reveal
        roundDeadline = 0L
        drawerGraceDeadline = 0L
        revealDeadline = now + limits.revealMillis

        val obj = currentObject
        val reveal = if (obj != null) {
            RevealInfo(
                name = obj.name,
                picture = obj.picture,
                outcome = outcome,
                guesser = guesser,
                points = points,
                drawerPoints = drawerPoints,
            )
        } else null
        currentReveal = reveal

        return listOf(
            GameEffect.SetDrawer(null),
            GameEffect.Broadcast(GameMessage.State(publicState(now))),
        )
    }

    private fun finishToPodium(now: Long): List<GameEffect> {
        phase = GamePhase.Podium
        currentDrawer = null
        currentObject = null
        currentReveal = null
        roundDeadline = 0L
        revealDeadline = 0L
        drawerGraceDeadline = 0L

        return listOf(
            GameEffect.SetDrawer(null),
            GameEffect.Broadcast(GameMessage.State(publicState(now))),
        )
    }

    private fun addFeedEntry(entry: FeedEntry) {
        feed.add(entry)
        while (feed.size > limits.maxFeedEntries) {
            feed.removeAt(0)
        }
    }

    fun publicState(now: Long): PublicGameState {
        val scoreLines = players.values
            .filter { settings.hostPlays || !it.isHost }
            .map { p ->
                ScoreLine(
                    peer = p.peerId,
                    name = p.name,
                    points = scores[p.peerId] ?: 0,
                    online = p.online,
                )
            }
            .sortedByDescending { it.points }

        return when (phase) {
            GamePhase.Lobby -> PublicGameState(
                phase = GamePhase.Lobby,
                settings = settings.toWire(),
                scores = scoreLines,
                feed = feed.toList(),
            )
            GamePhase.Choosing -> PublicGameState(
                phase = GamePhase.Choosing,
                settings = settings.toWire(),
                round = round,
                remaining = (selectionDeadline - now).coerceAtLeast(0L),
                drawer = currentDrawer,
                hint = null,
                scores = scoreLines,
                feed = feed.toList(),
            )
            GamePhase.Round -> PublicGameState(
                phase = GamePhase.Round,
                settings = settings.toWire(),
                round = round,
                remaining = (roundDeadline - now).coerceAtLeast(0L),
                drawer = currentDrawer,
                hint = currentObject?.let { Hint.of(it.name) },
                scores = scoreLines,
                feed = feed.toList(),
            )
            GamePhase.Reveal -> PublicGameState(
                phase = GamePhase.Reveal,
                settings = settings.toWire(),
                round = round,
                remaining = (revealDeadline - now).coerceAtLeast(0L),
                drawer = null,
                hint = null,
                scores = scoreLines,
                feed = feed.toList(),
                reveal = currentReveal,
            )
            GamePhase.Podium -> PublicGameState(
                phase = GamePhase.Podium,
                settings = settings.toWire(),
                scores = scoreLines,
                feed = feed.toList(),
            )
        }
    }
}
