@file:OptIn(ExperimentalSerializationApi::class)

package org.abdat.syncboard.session.data.wire

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonClassDiscriminator
import org.abdat.syncboard.board.data.ItemDto

/**
 * SyncBoard protocol v2 (SRS §4.4) as JSON DTOs (design D2). DTOs only: no logic and no domain
 * types; [WireMapper] converts and validates. Every message carries `pv` and a `type`. v2 added
 * the `image` and `sound` items and `welcome.assetToken`.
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
class ControlMsg(override val pv: Int = WIRE_PV, val action: String, val canDraw: Boolean? = null) : WireMsg

/** A student sends one event without `from`; the host sends a batch, each event with its `from`. */
@Serializable
@SerialName(WireType.LIVE)
class LiveMsg(override val pv: Int = WIRE_PV, val events: List<WireLiveEvent>) : WireMsg

@Serializable
@SerialName(WireType.HEARTBEAT)
class HeartbeatMsg(override val pv: Int = WIRE_PV) : WireMsg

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

/** `kind` is `stroke` (with `key`, flat `points`, `ink`, `width`) or `cursor` (with `x`, `y`). */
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
)

/** The protocol version of the DTOs; equals `PROTOCOL_VERSION`, kept here so DTOs stay free of domain imports. */
const val WIRE_PV: Int = 2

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

    val all: Set<String> = setOf(HELLO, WELCOME, SNAPSHOT_CHUNK, REJECT, OP, ACK, ERROR, PRESENCE, CONTROL, LIVE, HEARTBEAT)
}

/** Wire values of the string fields that are not domain enum names. */
object WireValues {
    const val CATCH_UP_CHANGES = "changes"
    const val CATCH_UP_BOARD = "board"
    const val CONTROL_PERMISSION = "permission"
    const val CONTROL_REMOVED = "removed"
    const val CONTROL_ENDED = "ended"
    const val LIVE_STROKE = "stroke"
    const val LIVE_CURSOR = "cursor"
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
