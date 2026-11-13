@file:OptIn(ExperimentalSerializationApi::class)

package org.abdat.syncboard.session.data.wire

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonClassDiscriminator
import org.abdat.syncboard.board.data.ItemDto

/**
 * SyncBoard protocol v3 (SRS §4.4) as JSON DTOs (design D2). DTOs only: no logic and no domain
 * types; [WireMapper] converts and validates. Every message carries `pv` and a `type`. v2 added
 * the `image` and `sound` items and `welcome.assetToken`; v3 added the
 * `viewport` and `laser` live events and the `spotlight` and `pointer` controls.
 *
 * Compatibility rule: optional fields and new message types may be added within a `pv` (old
 * builds ignore them). Renaming or retyping a field, renaming an enum constant (enums travel by
 * name), or a new item type (old builds refuse the frame), needs a `pv` bump.
 */
@Serializable
sealed interface WireMsg {
    val pv: Int
}

@Serializable
@SerialName(WireType.HELLO)
class HelloMsg(
    override val pv: Int = WIRE_PV,
    val peerId: String,
    val name: String,
    val pin: String? = null,
    val lastSeq: Long? = null,
) : WireMsg

/** The header of an admission: [count] `snapshot_chunk` frames (board) or `op` frames (changes) follow (design D6). */
@Serializable
@SerialName(WireType.WELCOME)
class WelcomeMsg(
    override val pv: Int = WIRE_PV,
    val role: String,
    val canDraw: Boolean,
    val slot: Int,
    val peers: List<WirePeer>,
    val title: String,
    val seq: Long,
    val catchUp: String,
    val count: Int,
    val assetToken: String,
    val kind: String? = null,
    val spotlight: Boolean? = null,
) : WireMsg

@Serializable
@SerialName(WireType.SNAPSHOT_CHUNK)
class SnapshotChunkMsg(
    override val pv: Int = WIRE_PV,
    val index: Int,
    val items: List<ItemDto>,
) : WireMsg

@Serializable
@SerialName(WireType.REJECT)
class RejectMsg(override val pv: Int = WIRE_PV, val reason: String) : WireMsg

@Serializable
@SerialName(WireType.OP)
class OpMsg(override val pv: Int = WIRE_PV, val change: WireChange, val seq: Long? = null) : WireMsg

@Serializable
@SerialName(WireType.ACK)
class AckMsg(override val pv: Int = WIRE_PV, val id: WireChangeId, val seq: Long? = null) : WireMsg

@Serializable
@SerialName(WireType.ERROR)
class ErrorMsg(
    override val pv: Int = WIRE_PV,
    val code: String,
    val id: WireChangeId? = null,
    val itemId: String? = null,
    val current: ItemDto? = null,
) : WireMsg

@Serializable
@SerialName(WireType.PRESENCE)
class PresenceMsg(override val pv: Int = WIRE_PV, val peers: List<WirePeer>) : WireMsg

@Serializable
@SerialName(WireType.CONTROL)
class ControlMsg(
    override val pv: Int = WIRE_PV,
    val action: String,
    val canDraw: Boolean? = null,
    val on: Boolean? = null,
) : WireMsg

/** A student sends one event without `from`; the host sends a batch, each event with its `from`. */
@Serializable
@SerialName(WireType.LIVE)
class LiveMsg(override val pv: Int = WIRE_PV, val events: List<WireLiveEvent>) : WireMsg

@Serializable
@SerialName(WireType.HEARTBEAT)
class HeartbeatMsg(override val pv: Int = WIRE_PV) : WireMsg

/** A game frame: carries a `kind` discriminator for the specific game message. */
@Serializable
@SerialName(WireType.GAME)
class GameMsg(
    override val pv: Int = WIRE_PV,
    val kind: String,
    // state kind
    val phase: String? = null,
    val settings: WireGameSettings? = null,
    val round: Int? = null,
    val remaining: Long? = null,
    val drawer: String? = null,
    val hint: String? = null,
    val scores: List<WireScoreLine>? = null,
    val feed: List<WireFeedEntry>? = null,
    val reveal: WireRevealInfo? = null,
    // feed kind
    val entry: WireFeedEntry? = null,
    // secret kind
    val name: String? = null,
    val emoji: String? = null,
    val asset: String? = null,
    // close kind
    val text: String? = null,
    // guess kind (text reused above)
) : WireMsg

@Serializable
class WireGameSettings(
    val rounds: Int,
    val seconds: Int,
    val deck: String,
    val hostPlays: Boolean,
    val customWords: Boolean = false,
)

@Serializable
class WireScoreLine(
    val peer: String,
    val name: String,
    val points: Int,
    val online: Boolean,
)

@Serializable
class WireFeedEntry(
    val kind: String,
    val peer: String? = null,
    val text: String? = null,
)

@Serializable
class WireRevealInfo(
    val name: String,
    val emoji: String? = null,
    val asset: String? = null,
    val outcome: String,
    val guesser: String? = null,
    val points: Int? = null,
    val drawerPoints: Int? = null,
)

/** A quiz frame: carries a `kind` discriminator for the specific quiz message. */
@Serializable
@SerialName(WireType.QUIZ)
class QuizMsg(
    override val pv: Int = WIRE_PV,
    val kind: String,
    // bank kind
    val questions: List<WireQuizQuestion>? = null,
    // state kind
    val phase: String? = null,
    val settings: WireQuizSettings? = null,
    val questionIndex: Int? = null,
    val remaining: Long? = null,
    val deadline: Long? = null,
    val scores: List<WireScoreLine>? = null,
    val progress: List<WirePeerProgress>? = null,
    val reveal: WireQuizRevealInfo? = null,
    // answer kind
    val optionIndex: Int? = null,
    // key kind
    val keys: List<WireQuizKeyItem>? = null,
) : WireMsg

@Serializable
class WireQuizKeyItem(
    val questionIndex: Int,
    val correctIndex: Int,
    val explanation: String? = null,
)

@Serializable
class WirePeerProgress(
    val peerId: String,
    val name: String,
    val questionsAnswered: Int,
    val totalQuestions: Int,
    val completed: Boolean,
    val score: Int = 0,
)

@Serializable
class WireQuizQuestion(
    val id: Int,
    val category: String,
    val prompt: String,
    val options: List<String>,
)

@Serializable
class WireQuizSettings(
    val rounds: Int,
    val seconds: Int,
    val bankId: String,
    val hostPlays: Boolean,
)

@Serializable
class WireQuizRevealInfo(
    val correctIndex: Int,
    val explanation: String? = null,
    val roundPoints: Map<String, Int> = emptyMap(),
)

/** A board change. Its discriminator is `kind`, because items already use `type`. */
@Serializable
@JsonClassDiscriminator("kind")
sealed interface WireChange {
    val id: WireChangeId
}

@Serializable
@SerialName("add")
class AddChange(override val id: WireChangeId, val item: ItemDto, val index: Int? = null) : WireChange

@Serializable
@SerialName("update")
class UpdateChange(override val id: WireChangeId, val item: ItemDto) : WireChange

@Serializable
@SerialName("remove")
class RemoveChange(override val id: WireChangeId, val itemId: String) : WireChange

@Serializable
@SerialName("reorder")
class ReorderChange(override val id: WireChangeId, val itemId: String, val toFront: Boolean) : WireChange

@Serializable
@SerialName("clear")
class ClearChange(override val id: WireChangeId) : WireChange

@Serializable
class WireChangeId(val peer: String, val n: Long)

@Serializable
class WirePeer(val id: String, val name: String, val role: String, val canDraw: Boolean, val slot: Int)

/**
 * `kind` is `stroke` (with `key`, flat `points`, `ink`, `width`), `cursor` (with `x`, `y`),
 * `viewport` (with `cx`, `cy`, `zoom`) or `laser` (with `x`, `y`, `down`).
 */
@Serializable
class WireLiveEvent(
    val from: String? = null,
    val kind: String,
    val key: Int? = null,
    val points: FloatArray? = null,
    val ink: String? = null,
    val width: String? = null,
    val x: Float? = null,
    val y: Float? = null,
    val cx: Float? = null,
    val cy: Float? = null,
    val zoom: Float? = null,
    val down: Boolean? = null,
)

/** The protocol version of the DTOs; equals `PROTOCOL_VERSION`, kept here so DTOs stay free of domain imports. */
const val WIRE_PV: Int = 3

/** The `type` values of every message this build knows. Anything else decodes as `UnknownType`. */
object WireType {
    const val HELLO = "hello"
    const val WELCOME = "welcome"
    const val SNAPSHOT_CHUNK = "snapshot_chunk"
    const val REJECT = "reject"
    const val OP = "op"
    const val ACK = "ack"
    const val ERROR = "error"
    const val PRESENCE = "presence"
    const val CONTROL = "control"
    const val LIVE = "live"
    const val HEARTBEAT = "hb"
    const val GAME = "game"
    const val QUIZ = "quiz"

    val all: Set<String> = setOf(HELLO, WELCOME, SNAPSHOT_CHUNK, REJECT, OP, ACK, ERROR, PRESENCE, CONTROL, LIVE, HEARTBEAT, GAME, QUIZ)
}

/** Wire values of the string fields that are not domain enum names. */
object WireValues {
    const val CATCH_UP_CHANGES = "changes"
    const val CATCH_UP_BOARD = "board"
    const val CONTROL_PERMISSION = "permission"
    const val CONTROL_REMOVED = "removed"
    const val CONTROL_ENDED = "ended"
    const val CONTROL_SPOTLIGHT = "spotlight"
    const val CONTROL_POINTER = "pointer"
    const val LIVE_STROKE = "stroke"
    const val LIVE_CURSOR = "cursor"
    const val LIVE_VIEWPORT = "viewport"
    const val LIVE_LASER = "laser"

    // Game message kinds (host → student)
    const val GAME_STATE = "state"
    const val GAME_FEED = "feed"
    const val GAME_SECRET = "secret"
    const val GAME_CLOSE = "close"
    // Game message kinds (student → host)
    const val GAME_GUESS = "guess"
    const val GAME_CHOOSE_WORD = "choose_word"
    const val GAME_CLEAR = "clear"

    // Quiz message kinds
    const val QUIZ_BANK = "bank"
    const val QUIZ_STATE = "state"
    const val QUIZ_ANSWER = "answer"
    const val QUIZ_KEY = "key"
    const val QUIZ_FINISH = "finish"

    // Game phases
    const val PHASE_LOBBY = "lobby"
    const val PHASE_CHOOSING = "choosing"
    const val PHASE_ROUND = "round"
    const val PHASE_REVEAL = "reveal"
    const val PHASE_PODIUM = "podium"

    // Feed entry kinds
    const val FEED_DRAWING = "drawing"
    const val FEED_WRONG = "wrong"
    const val FEED_GUESSED = "guessed"
    const val FEED_TIMEOUT = "timeout"
    const val FEED_SKIPPED = "skipped"
    const val FEED_DRAWER_LEFT = "drawerLeft"
    const val FEED_DRAWER_SKIPPED = "drawerSkipped"

    // Round outcomes
    const val OUTCOME_GUESSED = "guessed"
    const val OUTCOME_TIMEOUT = "timeout"
    const val OUTCOME_SKIPPED = "skipped"
    const val OUTCOME_DRAWER_LEFT = "drawerLeft"

    // Welcome kinds
    const val KIND_GAME = "game"
    const val KIND_QUIZ = "quiz"
}

/**
 * The one JSON configuration of the protocol (design D2). Unknown keys are ignored (additive
 * fields), nulls are omitted, `pv` is always written, and NaN and infinities stay forbidden.
 */
val WireJson: Json = Json {
    classDiscriminator = "type"
    ignoreUnknownKeys = true
    explicitNulls = false
    encodeDefaults = true
}
