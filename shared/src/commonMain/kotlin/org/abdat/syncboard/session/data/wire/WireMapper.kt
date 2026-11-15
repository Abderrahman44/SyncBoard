package org.abdat.syncboard.session.data.wire

import kotlin.math.abs
import org.abdat.syncboard.board.data.ItemDto
import org.abdat.syncboard.board.data.ItemMapper
import org.abdat.syncboard.board.data.StorageError
import org.abdat.syncboard.board.domain.BoardChange
import org.abdat.syncboard.board.domain.BoardLimits
import org.abdat.syncboard.board.domain.BoardTitle
import org.abdat.syncboard.board.domain.CanvasItem
import org.abdat.syncboard.board.domain.ChangeId
import org.abdat.syncboard.board.domain.StrokeWidth
import org.abdat.syncboard.kernel.AssetId
import org.abdat.syncboard.kernel.InkColor
import org.abdat.syncboard.kernel.ItemId
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.kernel.Point
import org.abdat.syncboard.kernel.SyncBoardError
import org.abdat.syncboard.kernel.TextRules
import org.abdat.syncboard.session.domain.DisplayName
import org.abdat.syncboard.session.domain.ErrorCode
import org.abdat.syncboard.session.domain.FeedEntry
import org.abdat.syncboard.session.domain.FeedEntryKind
import org.abdat.syncboard.session.domain.GAME_MAX_SCORE
import org.abdat.syncboard.session.domain.GameMessage
import org.abdat.syncboard.session.domain.GamePhase
import org.abdat.syncboard.session.domain.GameSettingsWire
import org.abdat.syncboard.session.domain.LiveEvent
import org.abdat.syncboard.session.domain.ObjectPicture
import org.abdat.syncboard.session.domain.Peer
import org.abdat.syncboard.session.domain.PeerProgressWire
import org.abdat.syncboard.session.domain.PublicGameState
import org.abdat.syncboard.session.domain.PublicQuizState
import org.abdat.syncboard.session.domain.QuizAnswerKeyItem
import org.abdat.syncboard.session.domain.QuizAnswerKeyWire
import org.abdat.syncboard.session.domain.QuizBankWire
import org.abdat.syncboard.session.domain.QuizMessage
import org.abdat.syncboard.session.domain.QuizPhase
import org.abdat.syncboard.session.domain.QuizQuestionWire
import org.abdat.syncboard.session.domain.QuizRevealInfo
import org.abdat.syncboard.session.domain.QuizSettingsWire
import org.abdat.syncboard.session.domain.RejectReason
import org.abdat.syncboard.session.domain.RevealInfo
import org.abdat.syncboard.session.domain.RoundOutcome
import org.abdat.syncboard.session.domain.ScoreLine
import org.abdat.syncboard.session.domain.Seq
import org.abdat.syncboard.session.domain.SessionKind
import org.abdat.syncboard.session.domain.SessionLimits
import org.abdat.syncboard.session.domain.SessionRole
import org.abdat.syncboard.session.domain.SyncMessage
import org.abdat.syncboard.session.domain.SyncMessage.CatchUp
import org.abdat.syncboard.session.domain.SyncMessage.ControlAction
import org.abdat.syncboard.session.domain.TaggedLiveEvent

/** A frame broke the protocol's meaning rules; the host answers `error(code)`. Carries the code only. */
class WireError(val code: ErrorCode) : SyncBoardError()

/** A validated frame from the host. A welcome arrives in parts that `FramedSyncLink` reassembles (design D6). */
sealed interface Inbound {
    class Message(val message: SyncMessage) : Inbound

    /** A welcome without its catch-up; [count] chunks ([board]) or ops follow. */
    class WelcomeHead(val welcome: SyncMessage.Welcome, val board: Boolean, val count: Int) : Inbound

    class Chunk(val index: Int, val items: List<CanvasItem>) : Inbound

    data object Ignored : Inbound
}

/**
 * DTO ↔ domain, direction-aware (design D5). Reading is validation step 5 of domain_design §9.3:
 * items through [ItemMapper], names and titles through the text rules, ids of 1–64 characters,
 * change numbers ≥ 1, `Seq` ≥ 0, known enum names, finite bounded live points. It never throws.
 * Writing never fails, because domain values are already valid.
 */
class WireMapper(
    private val boardLimits: BoardLimits = BoardLimits(),
    private val limits: SessionLimits = SessionLimits(),
    private val items: ItemMapper = ItemMapper(boardLimits, limits),
) {

    // ---- reading ----

    /** What a student may send: `hello`, `op` without `seq`, `live` with one event, `hb`, `guess`, `clear`. */
    fun fromStudent(msg: WireMsg): Result<SyncMessage?> = attempt {
        when (msg) {
            is HelloMsg -> {
                if (msg.pin != null && msg.pin.length > limits.maxIdLength) invalid()
                SyncMessage.Hello(msg.pv, peerId(msg.peerId), name(msg.name), msg.pin, msg.lastSeq?.let(::seq))
            }
            is OpMsg -> {
                if (msg.seq != null) invalid()
                SyncMessage.Op(change(msg.change), null)
            }
            is LiveMsg -> {
                val event = msg.events.singleOrNull() ?: invalid()
                // A sender is never taken from a student: the host binds the link's own peer.
                SyncMessage.Live(liveEvent(event))
            }
            is HeartbeatMsg -> SyncMessage.Heartbeat
            is GameMsg -> when (msg.kind) {
                WireValues.GAME_GUESS -> {
                    val text = singleLine(msg.text ?: invalid(), 40)
                    SyncMessage.Game(GameMessage.Guess(text))
                }
                WireValues.GAME_CHOOSE_WORD -> {
                    val raw = msg.text ?: invalid()
                    val text = singleLine(raw, 30)
                    if (text.length < 2) invalid()
                    SyncMessage.Game(GameMessage.ChooseWord(text))
                }
                WireValues.GAME_CLEAR -> SyncMessage.Game(GameMessage.ClearRequest)
                WireValues.GAME_STATE, WireValues.GAME_FEED, WireValues.GAME_SECRET, WireValues.GAME_CLOSE -> invalid()
                else -> null
            }
            is QuizMsg -> when (msg.kind) {
                WireValues.QUIZ_ANSWER -> {
                    val qIdx = msg.questionIndex ?: invalid()
                    val optIdx = msg.optionIndex ?: invalid()
                    if (qIdx < 0 || optIdx !in 0..3) invalid()
                    SyncMessage.Quiz(QuizMessage.Answer(qIdx, optIdx))
                }
                WireValues.QUIZ_FINISH -> SyncMessage.Quiz(QuizMessage.Finish)
                WireValues.QUIZ_BANK, WireValues.QUIZ_STATE, WireValues.QUIZ_KEY -> invalid()
                else -> null
            }
            else -> invalid()
        }
    }

    /** What the host may send. A relayed or caught-up `op` carries its `seq`; a `live` event its `from`. */
    fun fromHost(msg: WireMsg): Result<Inbound> = attempt {
        when (msg) {
            is WelcomeMsg -> {
                val board = when (msg.catchUp) {
                    WireValues.CATCH_UP_BOARD -> true
                    WireValues.CATCH_UP_CHANGES -> false
                    else -> invalid()
                }
                val sessionKind = when (msg.kind) {
                    WireValues.KIND_GAME -> SessionKind.Game
                    WireValues.KIND_QUIZ -> SessionKind.Quiz
                    else -> SessionKind.Board
                }
                val welcome = SyncMessage.Welcome(
                    role = enumOf<SessionRole>(msg.role),
                    canDraw = msg.canDraw,
                    presenceSlot = slot(msg.slot),
                    peers = peers(msg.peers),
                    title = BoardTitle.parse(msg.title).getOrElse { invalid() },
                    seq = seq(msg.seq),
                    catchUp = if (board) CatchUp.FullBoard(emptyList()) else CatchUp.Changes(emptyList()),
                    assetToken = msg.assetToken.takeIf(SyncMessage.Welcome::isToken) ?: invalid(),
                    kind = sessionKind,
                    spotlight = msg.spotlight ?: false,
                )
                if (msg.count < 0) invalid()
                Inbound.WelcomeHead(welcome, board, msg.count)
            }
            is SnapshotChunkMsg -> {
                if (msg.index < 0 || msg.items.size > boardLimits.maxItems) invalid()
                Inbound.Chunk(msg.index, msg.items.map(::item))
            }
            is RejectMsg -> Inbound.Message(SyncMessage.Reject(enumOf<RejectReason>(msg.reason)))
            is OpMsg -> Inbound.Message(SyncMessage.Op(change(msg.change), seq(msg.seq ?: invalid())))
            is AckMsg -> Inbound.Message(SyncMessage.Ack(changeId(msg.id), msg.seq?.let(::seq)))
            is ErrorMsg -> Inbound.Message(
                SyncMessage.Error(
                    code = enumOf<ErrorCode>(msg.code),
                    id = msg.id?.let(::changeId),
                    itemId = msg.itemId?.let(::itemId),
                    current = msg.current?.let(::item),
                ),
            )
            is PresenceMsg -> Inbound.Message(SyncMessage.Presence(peers(msg.peers)))
            is ControlMsg -> Inbound.Message(
                SyncMessage.Control(
                    when (msg.action) {
                        WireValues.CONTROL_PERMISSION -> ControlAction.Permission(msg.canDraw ?: invalid())
                        WireValues.CONTROL_REMOVED -> ControlAction.Removed
                        WireValues.CONTROL_ENDED -> ControlAction.Ended
                        WireValues.CONTROL_SPOTLIGHT -> ControlAction.Spotlight(msg.on ?: invalid())
                        WireValues.CONTROL_POINTER -> ControlAction.Pointer(msg.on ?: invalid())
                        else -> invalid()
                    },
                ),
            )
            is LiveMsg -> Inbound.Message(
                // A kind this build does not know is skipped, not fatal (live-relay spec).
                SyncMessage.LiveBatch(
                    msg.events.mapNotNull { dto ->
                        if (dto.kind !in KNOWN_LIVE_KINDS) null else TaggedLiveEvent(peerId(dto.from ?: invalid()), liveEvent(dto))
                    },
                ),
            )
            is HeartbeatMsg -> Inbound.Message(SyncMessage.Heartbeat)
            is GameMsg -> when (msg.kind) {
                WireValues.GAME_STATE -> Inbound.Message(SyncMessage.Game(GameMessage.State(gameState(msg))))
                WireValues.GAME_FEED -> Inbound.Message(SyncMessage.Game(GameMessage.Feed(gameFeed(msg))))
                WireValues.GAME_SECRET -> Inbound.Message(SyncMessage.Game(gameSecret(msg)))
                WireValues.GAME_CLOSE -> Inbound.Message(SyncMessage.Game(GameMessage.Close(gameClose(msg))))
                WireValues.GAME_GUESS, WireValues.GAME_CHOOSE_WORD, WireValues.GAME_CLEAR -> invalid()
                else -> Inbound.Ignored
            }
            is QuizMsg -> when (msg.kind) {
                WireValues.QUIZ_BANK -> Inbound.Message(SyncMessage.Quiz(QuizMessage.Bank(quizBank(msg))))
                WireValues.QUIZ_STATE -> Inbound.Message(SyncMessage.Quiz(QuizMessage.State(quizState(msg))))
                WireValues.QUIZ_KEY -> Inbound.Message(SyncMessage.Quiz(QuizMessage.Key(quizKey(msg))))
                WireValues.QUIZ_ANSWER, WireValues.QUIZ_FINISH -> invalid()
                else -> Inbound.Ignored
            }
            is HelloMsg -> invalid()
        }
    }

    // ---- writing ----

    /**
     * The one frame that carries [message]. A [SyncMessage.Welcome] is never one frame: use
     * [welcomeHead], then [chunk] or [toWire] of each catch-up op (design D6).
     */
    fun toWire(message: SyncMessage): WireMsg = when (message) {
        is SyncMessage.Hello -> HelloMsg(message.pv, message.peerId.value, message.name.value, message.pin, message.lastSeq?.value)
        is SyncMessage.Welcome -> throw IllegalArgumentException("A welcome is split by FramedSyncLink")
        is SyncMessage.Reject -> RejectMsg(reason = message.reason.name)
        is SyncMessage.Op -> OpMsg(change = change(message.change), seq = message.seq?.value)
        is SyncMessage.Ack -> AckMsg(id = changeId(message.id), seq = message.seq?.value)
        is SyncMessage.Error -> ErrorMsg(
            code = message.code.name,
            id = message.id?.let(::changeId),
            itemId = message.itemId?.value,
            current = message.current?.let(items::toDto),
        )
        is SyncMessage.Presence -> PresenceMsg(peers = message.peers.map(::peer))
        is SyncMessage.Control -> when (val action = message.action) {
            is ControlAction.Permission -> ControlMsg(action = WireValues.CONTROL_PERMISSION, canDraw = action.canDraw)
            ControlAction.Removed -> ControlMsg(action = WireValues.CONTROL_REMOVED)
            ControlAction.Ended -> ControlMsg(action = WireValues.CONTROL_ENDED)
            is ControlAction.Spotlight -> ControlMsg(action = WireValues.CONTROL_SPOTLIGHT, on = action.on)
            is ControlAction.Pointer -> ControlMsg(action = WireValues.CONTROL_POINTER, on = action.canPoint)
        }
        is SyncMessage.Live -> LiveMsg(events = listOf(liveEvent(null, message.event)))
        is SyncMessage.LiveBatch -> LiveMsg(events = message.events.map { liveEvent(it.from.value, it.event) })
        is SyncMessage.Game -> gameToWire(message.message)
        is SyncMessage.Quiz -> quizToWire(message.message)
        SyncMessage.Heartbeat -> HeartbeatMsg()
    }

    /** A welcome header announcing [count] frames of catch-up. */
    fun welcomeHead(welcome: SyncMessage.Welcome, count: Int): WelcomeMsg = WelcomeMsg(
        role = welcome.role.name,
        canDraw = welcome.canDraw,
        slot = welcome.presenceSlot,
        peers = welcome.peers.map(::peer),
        title = welcome.title.value,
        seq = welcome.seq.value,
        catchUp = when (welcome.catchUp) {
            is CatchUp.FullBoard -> WireValues.CATCH_UP_BOARD
            is CatchUp.Changes -> WireValues.CATCH_UP_CHANGES
        },
        count = count,
        assetToken = welcome.assetToken,
        kind = when (welcome.kind) {
            SessionKind.Game -> WireValues.KIND_GAME
            SessionKind.Quiz -> WireValues.KIND_QUIZ
            SessionKind.Board -> null
        },
        spotlight = welcome.spotlight.takeIf { it },
    )

    fun item(item: CanvasItem): ItemDto = items.toDto(item)

    fun chunk(index: Int, items: List<ItemDto>): SnapshotChunkMsg = SnapshotChunkMsg(index = index, items = items)

    // ---- reading helpers: each one fails the whole frame by throwing WireError, caught in attempt ----

    private fun change(dto: WireChange): BoardChange {
        val id = changeId(dto.id)
        return when (dto) {
            is AddChange -> BoardChange.Add(id, item(dto.item), dto.index?.also { if (it < 0) invalid() })
            is UpdateChange -> BoardChange.Update(id, item(dto.item))
            is RemoveChange -> BoardChange.Remove(id, itemId(dto.itemId))
            is ReorderChange -> BoardChange.Reorder(id, itemId(dto.itemId), dto.toFront)
            is ClearChange -> BoardChange.Clear(id)
        }
    }

    private fun changeId(dto: WireChangeId): ChangeId {
        if (dto.n < 1) invalid()
        return ChangeId(peerId(dto.peer), dto.n)
    }

    private fun item(dto: ItemDto): CanvasItem = items.toItem(dto).getOrElse { error ->
        throw WireError(if (error is StorageError.TooLarge) ErrorCode.TOO_LARGE else ErrorCode.INVALID)
    }

    private fun peers(dtos: List<WirePeer>): List<Peer> {
        if (dtos.size > limits.maxSockets + 1) invalid()
        return dtos.map { Peer(peerId(it.id), name(it.name), enumOf<SessionRole>(it.role), it.canDraw, slot(it.slot)) }
    }

    private fun liveEvent(dto: WireLiveEvent): LiveEvent = when (dto.kind) {
        WireValues.LIVE_STROKE -> {
            val flat = dto.points ?: invalid()
            if (flat.size % 2 != 0) invalid()
            if (flat.size / 2 > boardLimits.maxPointsPerStroke) throw WireError(ErrorCode.TOO_LARGE)
            if (!flat.all(::fits)) invalid()
            LiveEvent.StrokeProgress(
                strokeKey = dto.key ?: invalid(),
                newPoints = List(flat.size / 2) { Point(flat[2 * it], flat[2 * it + 1]) },
                ink = enumOf<InkColor>(dto.ink ?: invalid()),
                width = enumOf<StrokeWidth>(dto.width ?: invalid()),
            )
        }
        WireValues.LIVE_CURSOR -> {
            val x = dto.x ?: invalid()
            val y = dto.y ?: invalid()
            if (!fits(x) || !fits(y)) invalid()
            LiveEvent.Cursor(Point(x, y))
        }
        WireValues.LIVE_VIEWPORT -> {
            val cx = dto.cx ?: invalid()
            val cy = dto.cy ?: invalid()
            val zoom = dto.zoom ?: invalid()
            if (!fits(cx) || !fits(cy) || !zoom.isFinite() || zoom <= 0f || zoom > MAX_VIEWPORT_ZOOM) invalid()
            LiveEvent.Viewport(Point(cx, cy), zoom)
        }
        WireValues.LIVE_LASER -> {
            val x = dto.x ?: invalid()
            val y = dto.y ?: invalid()
            if (!fits(x) || !fits(y)) invalid()
            LiveEvent.Laser(Point(x, y), dto.down ?: invalid())
        }
        else -> invalid()
    }

    private fun fits(c: Float) = c.isFinite() && abs(c) <= boardLimits.maxCoordinate

    private fun peerId(raw: String): PeerId = if (items.isValidId(raw)) PeerId(raw) else invalid()

    private fun itemId(raw: String): ItemId = if (items.isValidId(raw)) ItemId(raw) else invalid()

    private fun name(raw: String): DisplayName = DisplayName.parse(raw).getOrElse { invalid() }

    private fun seq(raw: Long): Seq = if (raw >= 0) Seq(raw) else invalid()

    private fun slot(raw: Int): Int = if (raw >= 0) raw else invalid()

    private inline fun <reified E : Enum<E>> enumOf(name: String): E = enumValues<E>().firstOrNull { it.name == name } ?: invalid()

    private fun invalid(): Nothing = throw WireError(ErrorCode.INVALID)

    private inline fun <T> attempt(block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: WireError) {
        Result.failure(e)
    } catch (_: IllegalArgumentException) {
        // A domain constructor's own check (none is expected after the rules above).
        Result.failure(WireError(ErrorCode.INVALID))
    }

    // ---- writing helpers ----

    private fun change(change: BoardChange): WireChange {
        val id = changeId(change.id)
        return when (change) {
            is BoardChange.Add -> AddChange(id, items.toDto(change.item), change.index)
            is BoardChange.Update -> UpdateChange(id, items.toDto(change.item))
            is BoardChange.Remove -> RemoveChange(id, change.itemId.value)
            is BoardChange.Reorder -> ReorderChange(id, change.itemId.value, change.toFront)
            is BoardChange.Clear -> ClearChange(id)
        }
    }

    private fun changeId(id: ChangeId) = WireChangeId(id.peer.value, id.n)

    private fun peer(peer: Peer) = WirePeer(peer.id.value, peer.name.value, peer.role.name, peer.canDraw, peer.presenceSlot)

    private fun liveEvent(from: String?, event: LiveEvent): WireLiveEvent = when (event) {
        is LiveEvent.StrokeProgress -> WireLiveEvent(
            from = from,
            kind = WireValues.LIVE_STROKE,
            key = event.strokeKey,
            points = FloatArray(event.newPoints.size * 2).also { flat ->
                event.newPoints.forEachIndexed { i, p -> flat[2 * i] = p.x; flat[2 * i + 1] = p.y }
            },
            ink = event.ink.name,
            width = event.width.name,
        )
        is LiveEvent.Cursor -> WireLiveEvent(from = from, kind = WireValues.LIVE_CURSOR, x = event.position.x, y = event.position.y)
        is LiveEvent.Viewport -> WireLiveEvent(
            from = from, kind = WireValues.LIVE_VIEWPORT, cx = event.center.x, cy = event.center.y, zoom = event.zoom,
        )
        is LiveEvent.Laser -> WireLiveEvent(
            from = from, kind = WireValues.LIVE_LASER, x = event.position.x, y = event.position.y, down = event.down,
        )
    }

    // ---- game helpers ----

    private fun singleLine(raw: String, max: Int): String =
        TextRules.singleLine(raw, max).getOrElse { invalid() }

    private fun hint(raw: String): String {
        if (raw.length > 40 || raw.any { it.isLetter() || it.isDigit() || it.isISOControl() }) invalid()
        return raw
    }

    private fun picture(emoji: String?, asset: String?): ObjectPicture? {
        if (emoji != null && asset != null) invalid()
        if (emoji != null) {
            if (emoji.length !in 1..16 || emoji.any { it.isLetter() || it.isDigit() || it.isISOControl() }) invalid()
            return ObjectPicture.Emoji(emoji)
        }
        if (asset != null) {
            val assetId = AssetId.parse(asset) ?: invalid()
            return ObjectPicture.Asset(assetId)
        }
        return null
    }

    private fun pictureToWire(picture: ObjectPicture?): Pair<String?, String?> = when (picture) {
        null -> null to null
        is ObjectPicture.Emoji -> picture.text to null
        is ObjectPicture.Asset -> null to picture.id.value
    }

    private fun feedEntry(dto: WireFeedEntry): FeedEntry {
        val kind = when (dto.kind) {
            WireValues.FEED_DRAWING -> FeedEntryKind.Drawing
            WireValues.FEED_WRONG -> FeedEntryKind.Wrong
            WireValues.FEED_GUESSED -> FeedEntryKind.Guessed
            WireValues.FEED_TIMEOUT -> FeedEntryKind.Timeout
            WireValues.FEED_SKIPPED -> FeedEntryKind.Skipped
            WireValues.FEED_DRAWER_LEFT -> FeedEntryKind.DrawerLeft
            WireValues.FEED_DRAWER_SKIPPED -> FeedEntryKind.DrawerSkipped
            else -> invalid()
        }
        val peer = dto.peer?.let(::peerId)
        val text = dto.text?.let { singleLine(it, 40) }
        return FeedEntry(kind = kind, peer = peer, text = text)
    }

    private fun feedEntryToWire(entry: FeedEntry): WireFeedEntry = WireFeedEntry(
        kind = when (entry.kind) {
            FeedEntryKind.Drawing -> WireValues.FEED_DRAWING
            FeedEntryKind.Wrong -> WireValues.FEED_WRONG
            FeedEntryKind.Guessed -> WireValues.FEED_GUESSED
            FeedEntryKind.Timeout -> WireValues.FEED_TIMEOUT
            FeedEntryKind.Skipped -> WireValues.FEED_SKIPPED
            FeedEntryKind.DrawerLeft -> WireValues.FEED_DRAWER_LEFT
            FeedEntryKind.DrawerSkipped -> WireValues.FEED_DRAWER_SKIPPED
        },
        peer = entry.peer?.value,
        text = entry.text,
    )

    private fun revealInfo(dto: WireRevealInfo): RevealInfo {
        val name = singleLine(dto.name, 40)
        val picture = picture(dto.emoji, dto.asset)
        val outcome = when (dto.outcome) {
            WireValues.OUTCOME_GUESSED -> RoundOutcome.Guessed
            WireValues.OUTCOME_TIMEOUT -> RoundOutcome.Timeout
            WireValues.OUTCOME_SKIPPED -> RoundOutcome.Skipped
            WireValues.OUTCOME_DRAWER_LEFT -> RoundOutcome.DrawerLeft
            else -> invalid()
        }
        val guesser = if (outcome == RoundOutcome.Guessed) peerId(dto.guesser ?: invalid()) else null
        val points = if (outcome == RoundOutcome.Guessed) {
            val p = dto.points ?: invalid()
            if (p !in 0..GAME_MAX_SCORE) invalid()
            p
        } else null
        val drawerPoints = if (outcome == RoundOutcome.Guessed) {
            val dp = dto.drawerPoints ?: invalid()
            if (dp !in 0..GAME_MAX_SCORE) invalid()
            dp
        } else null
        return RevealInfo(
            name = name,
            picture = picture,
            outcome = outcome,
            guesser = guesser,
            points = points,
            drawerPoints = drawerPoints,
        )
    }

    private fun revealToWire(rev: RevealInfo): WireRevealInfo {
        val (emoji, asset) = pictureToWire(rev.picture)
        return WireRevealInfo(
            name = rev.name,
            emoji = emoji,
            asset = asset,
            outcome = when (rev.outcome) {
                RoundOutcome.Guessed -> WireValues.OUTCOME_GUESSED
                RoundOutcome.Timeout -> WireValues.OUTCOME_TIMEOUT
                RoundOutcome.Skipped -> WireValues.OUTCOME_SKIPPED
                RoundOutcome.DrawerLeft -> WireValues.OUTCOME_DRAWER_LEFT
            },
            guesser = rev.guesser?.value,
            points = rev.points,
            drawerPoints = rev.drawerPoints,
        )
    }

    private fun gameState(msg: GameMsg): PublicGameState {
        val phase = when (msg.phase) {
            WireValues.PHASE_LOBBY -> GamePhase.Lobby
            WireValues.PHASE_CHOOSING -> GamePhase.Choosing
            WireValues.PHASE_ROUND -> GamePhase.Round
            WireValues.PHASE_REVEAL -> GamePhase.Reveal
            WireValues.PHASE_PODIUM -> GamePhase.Podium
            else -> invalid()
        }
        val settingsDto = msg.settings ?: invalid()
        if (settingsDto.rounds !in 1..20) invalid()
        if (settingsDto.seconds !in setOf(30, 60, 90, 120)) invalid()
        val deckName = singleLine(settingsDto.deck, 40)
        val settings = GameSettingsWire(
            rounds = settingsDto.rounds,
            seconds = settingsDto.seconds,
            deck = deckName,
            hostPlays = settingsDto.hostPlays,
            customWords = settingsDto.customWords,
        )
        val round = when (phase) {
            GamePhase.Lobby -> if (msg.round != null) invalid() else null
            GamePhase.Choosing, GamePhase.Round, GamePhase.Reveal -> {
                val r = msg.round ?: invalid()
                if (r !in 1..settings.rounds) invalid()
                r
            }
            GamePhase.Podium -> {
                msg.round?.also { if (it !in 1..settings.rounds) invalid() }
            }
        }
        val remaining = when (phase) {
            GamePhase.Lobby, GamePhase.Podium -> if (msg.remaining != null) invalid() else null
            GamePhase.Choosing, GamePhase.Round, GamePhase.Reveal -> {
                val rem = msg.remaining ?: invalid()
                if (rem !in 0L..120_000L) invalid()
                rem
            }
        }
        val drawer = if (phase == GamePhase.Round || phase == GamePhase.Choosing) {
            peerId(msg.drawer ?: invalid())
        } else {
            if (msg.drawer != null) invalid()
            null
        }
        val hint = if (phase == GamePhase.Round) {
            hint(msg.hint ?: invalid())
        } else {
            if (msg.hint != null) invalid()
            null
        }
        val scoresDto = msg.scores ?: invalid()
        if (scoresDto.size > limits.maxSockets) invalid()
        val scores = scoresDto.map { score ->
            if (score.points !in 0..GAME_MAX_SCORE) invalid()
            ScoreLine(
                peer = peerId(score.peer),
                name = name(score.name),
                points = score.points,
                online = score.online,
            )
        }
        val feedDto = msg.feed ?: invalid()
        if (feedDto.size > 20) invalid()
        val feed = feedDto.map(::feedEntry)
        val reveal = if (phase == GamePhase.Reveal) {
            revealInfo(msg.reveal ?: invalid())
        } else {
            if (msg.reveal != null) invalid()
            null
        }
        return PublicGameState(
            phase = phase,
            settings = settings,
            round = round,
            remaining = remaining,
            drawer = drawer,
            hint = hint,
            scores = scores,
            feed = feed,
            reveal = reveal,
        )
    }

    private fun gameFeed(msg: GameMsg): FeedEntry =
        feedEntry(msg.entry ?: invalid())

    private fun gameSecret(msg: GameMsg): GameMessage.Secret {
        val name = singleLine(msg.name ?: invalid(), 40)
        val picture = picture(msg.emoji, msg.asset)
        val round = msg.round ?: 0
        if (round < 0 || round > 20) invalid()
        return GameMessage.Secret(round = round, name = name, picture = picture)
    }

    private fun gameClose(msg: GameMsg): String =
        singleLine(msg.text ?: invalid(), 40)

    private fun gameToWire(message: GameMessage): GameMsg = when (message) {
        is GameMessage.State -> {
            val s = message.state
            GameMsg(
                kind = WireValues.GAME_STATE,
                phase = when (s.phase) {
                    GamePhase.Lobby -> WireValues.PHASE_LOBBY
                    GamePhase.Choosing -> WireValues.PHASE_CHOOSING
                    GamePhase.Round -> WireValues.PHASE_ROUND
                    GamePhase.Reveal -> WireValues.PHASE_REVEAL
                    GamePhase.Podium -> WireValues.PHASE_PODIUM
                },
                settings = WireGameSettings(
                    rounds = s.settings.rounds,
                    seconds = s.settings.seconds,
                    deck = s.settings.deck,
                    hostPlays = s.settings.hostPlays,
                    customWords = s.settings.customWords,
                ),
                round = s.round,
                remaining = s.remaining,
                drawer = s.drawer?.value,
                hint = s.hint,
                scores = s.scores.map { WireScoreLine(it.peer.value, it.name.value, it.points, it.online) },
                feed = s.feed.map(::feedEntryToWire),
                reveal = s.reveal?.let(::revealToWire),
            )
        }
        is GameMessage.Feed -> GameMsg(
            kind = WireValues.GAME_FEED,
            entry = feedEntryToWire(message.entry),
        )
        is GameMessage.Secret -> {
            val (emoji, asset) = pictureToWire(message.picture)
            GameMsg(
                kind = WireValues.GAME_SECRET,
                round = if (message.round > 0) message.round else null,
                name = message.name,
                emoji = emoji,
                asset = asset,
            )
        }
        is GameMessage.Close -> GameMsg(
            kind = WireValues.GAME_CLOSE,
            text = message.text,
        )
        is GameMessage.Guess -> GameMsg(
            kind = WireValues.GAME_GUESS,
            text = message.text,
        )
        is GameMessage.ChooseWord -> GameMsg(
            kind = WireValues.GAME_CHOOSE_WORD,
            text = message.word,
        )
        GameMessage.ClearRequest -> GameMsg(
            kind = WireValues.GAME_CLEAR,
        )
    }

    private fun quizBank(msg: QuizMsg): QuizBankWire {
        val questions = msg.questions ?: invalid()
        if (questions.isEmpty() || questions.size > 100) invalid()
        val mapped = questions.map { q ->
            if (q.id < 0) invalid()
            val category = singleLine(q.category, 100)
            val prompt = singleLine(q.prompt, 500)
            if (q.options.size != 4) invalid()
            val options = q.options.map { singleLine(it, 500) }
            QuizQuestionWire(id = q.id, category = category, prompt = prompt, options = options)
        }
        return QuizBankWire(questions = mapped)
    }

    private fun quizState(msg: QuizMsg): PublicQuizState {
        val phaseStr = msg.phase ?: invalid()
        val phase = when (phaseStr) {
            WireValues.PHASE_LOBBY -> QuizPhase.Lobby
            "question" -> QuizPhase.Question
            WireValues.PHASE_REVEAL -> QuizPhase.Reveal
            WireValues.PHASE_PODIUM -> QuizPhase.Podium
            else -> invalid()
        }
        val s = msg.settings ?: invalid()
        if (s.rounds !in 1..100) invalid()
        if (s.seconds !in 10..3600) invalid()
        val bankId = singleLine(s.bankId, 100)
        val settings = QuizSettingsWire(rounds = s.rounds, seconds = s.seconds, bankId = bankId, hostPlays = s.hostPlays)

        val qIdx = msg.questionIndex
        if (qIdx != null && qIdx < 0) invalid()

        val rem = msg.remaining
        if (rem != null && (rem < 0 || rem > 3_600_000L)) invalid()

        val progress = msg.progress?.map { p ->
            PeerProgressWire(
                peerId = peerId(p.peerId),
                name = name(p.name),
                questionsAnswered = p.questionsAnswered,
                totalQuestions = p.totalQuestions,
                completed = p.completed,
                score = p.score,
            )
        } ?: emptyList()

        val scores = msg.scores?.map { sl ->
            ScoreLine(
                peer = peerId(sl.peer),
                name = name(sl.name),
                points = sl.points.coerceIn(0, 100_000),
                online = sl.online,
            )
        } ?: emptyList()

        val reveal = msg.reveal?.let { r ->
            if (r.correctIndex !in 0..3) invalid()
            val explanation = r.explanation?.let { singleLine(it, 500) }
            val roundPoints = r.roundPoints.mapKeys { peerId(it.key) }
            QuizRevealInfo(correctIndex = r.correctIndex, explanation = explanation, roundPoints = roundPoints)
        }

        return PublicQuizState(
            phase = phase,
            settings = settings,
            questionIndex = qIdx,
            remaining = rem,
            deadlineEpochMillis = msg.deadline,
            scores = scores,
            progress = progress,
            reveal = reveal,
        )
    }

    private fun quizKey(msg: QuizMsg): QuizAnswerKeyWire {
        val keys = msg.keys ?: invalid()
        val mapped = keys.map { k ->
            QuizAnswerKeyItem(
                questionIndex = k.questionIndex,
                correctIndex = k.correctIndex,
                explanation = k.explanation?.let { singleLine(it, 500) },
            )
        }
        return QuizAnswerKeyWire(items = mapped)
    }

    private fun quizToWire(message: QuizMessage): QuizMsg = when (message) {
        is QuizMessage.Bank -> QuizMsg(
            kind = WireValues.QUIZ_BANK,
            questions = message.bank.questions.map { q ->
                WireQuizQuestion(
                    id = q.id,
                    category = q.category,
                    prompt = q.prompt,
                    options = q.options,
                )
            },
        )
        is QuizMessage.State -> {
            val s = message.state
            QuizMsg(
                kind = WireValues.QUIZ_STATE,
                phase = when (s.phase) {
                    QuizPhase.Lobby -> WireValues.PHASE_LOBBY
                    QuizPhase.Question -> "question"
                    QuizPhase.Reveal -> WireValues.PHASE_REVEAL
                    QuizPhase.Podium -> WireValues.PHASE_PODIUM
                },
                settings = WireQuizSettings(
                    rounds = s.settings.rounds,
                    seconds = s.settings.seconds,
                    bankId = s.settings.bankId,
                    hostPlays = s.settings.hostPlays,
                ),
                questionIndex = s.questionIndex,
                remaining = s.remaining,
                deadline = s.deadlineEpochMillis,
                progress = s.progress.map { p ->
                    WirePeerProgress(
                        peerId = p.peerId.value,
                        name = p.name.value,
                        questionsAnswered = p.questionsAnswered,
                        totalQuestions = p.totalQuestions,
                        completed = p.completed,
                        score = p.score,
                    )
                },
                scores = s.scores.map { WireScoreLine(it.peer.value, it.name.value, it.points, it.online) },
                reveal = s.reveal?.let { r ->
                    WireQuizRevealInfo(
                        correctIndex = r.correctIndex,
                        explanation = r.explanation,
                        roundPoints = r.roundPoints.mapKeys { it.key.value },
                    )
                },
            )
        }
        is QuizMessage.Key -> QuizMsg(
            kind = WireValues.QUIZ_KEY,
            keys = message.key.items.map { item ->
                WireQuizKeyItem(
                    questionIndex = item.questionIndex,
                    correctIndex = item.correctIndex,
                    explanation = item.explanation,
                )
            },
        )
        is QuizMessage.Answer -> QuizMsg(
            kind = WireValues.QUIZ_ANSWER,
            questionIndex = message.questionIndex,
            optionIndex = message.optionIndex,
        )
        QuizMessage.Finish -> QuizMsg(kind = WireValues.QUIZ_FINISH)
    }
}

private val KNOWN_LIVE_KINDS = setOf(
    WireValues.LIVE_STROKE,
    WireValues.LIVE_CURSOR,
    WireValues.LIVE_VIEWPORT,
    WireValues.LIVE_LASER,
)

/** A viewport zoom beyond this is refused as invalid (spotlight spec). */
private const val MAX_VIEWPORT_ZOOM = 1_000f
