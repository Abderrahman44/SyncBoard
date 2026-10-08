package org.abdat.syncboard.board.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The stored form of a [org.abdat.syncboard.board.domain.CanvasItem]: one JSON object per item,
 * shared by the database, `.syncboard` files and (P5) the wire protocol. Domain types never carry
 * `@Serializable`; [ItemMapper] converts and validates.
 *
 * Compatibility rule: optional fields may be added freely (old builds ignore them). Renaming or
 * retyping a field needs a `schemaVersion` bump. Enums are stored by name.
 */
@Serializable
sealed interface ItemDto {
    val id: String
}

/** Points are flattened as `[x0, y0, x1, y1, …]`, which is about half the size of point objects. */
@Serializable
@SerialName(ItemType.STROKE)
class StrokeDto(
    override val id: String,
    val points: FloatArray,
    val ink: String,
    val width: String,
    val kind: String,
) : ItemDto

@Serializable
@SerialName(ItemType.SHAPE)
data class ShapeDto(
    override val id: String,
    val kind: String,
    val x1: Float,
    val y1: Float,
    val x2: Float,
    val y2: Float,
    val ink: String,
    val width: String,
) : ItemDto

@Serializable
@SerialName(ItemType.TEXT)
data class TextDto(
    override val id: String,
    val text: String,
    val bounds: BoundsDto,
    val ink: String,
    /** Font size in world units; absent on items stored before in-place text editing. */
    val font: Float? = null,
) : ItemDto

@Serializable
@SerialName(ItemType.FORMULA)
data class FormulaDto(
    override val id: String,
    val source: String,
    val bounds: BoundsDto,
    val ink: String,
) : ItemDto

@Serializable
@SerialName(ItemType.GRAPH)
data class GraphDto(
    override val id: String,
    val curves: List<CurveDto>,
    val viewport: ViewportDto,
    val bounds: BoundsDto,
) : ItemDto

/** A picture; [asset] is the `AssetId` (64 hex). The bytes are never in the item. */
@Serializable
@SerialName(ItemType.IMAGE)
data class ImageDto(
    override val id: String,
    val asset: String,
    val bounds: BoundsDto,
) : ItemDto

@Serializable
@SerialName(ItemType.SOUND)
data class SoundDto(
    override val id: String,
    val asset: String,
    val title: String,
    val bounds: BoundsDto,
    val ink: String,
    /** Milliseconds, measured at import; absent on older cards (an optional field: no version bump). */
    val duration: Long? = null,
) : ItemDto

@Serializable
data class BoundsDto(val left: Float, val top: Float, val right: Float, val bottom: Float)

@Serializable
data class CurveDto(val source: String, val ink: String)

@Serializable
data class ViewportDto(val xMin: Double, val xMax: Double, val yMin: Double, val yMax: Double)

/** The `type` discriminator values, also stored in the `item.type` column. */
object ItemType {
    const val STROKE = "stroke"
    const val SHAPE = "shape"
    const val TEXT = "text"
    const val FORMULA = "formula"
    const val GRAPH = "graph"
    const val IMAGE = "image"
    const val SOUND = "sound"

    val all: Set<String> = setOf(STROKE, SHAPE, TEXT, FORMULA, GRAPH, IMAGE, SOUND)
}

/**
 * One JSON configuration for storage and files. Unknown keys are ignored so newer optional fields
 * (pressure in P3) don't break older builds; NaN and infinities are rejected by default.
 */
internal val StorageJson: Json = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    encodeDefaults = true
}
