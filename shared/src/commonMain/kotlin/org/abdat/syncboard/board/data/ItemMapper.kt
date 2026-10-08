package org.abdat.syncboard.board.data

import kotlinx.serialization.SerializationException
import org.abdat.syncboard.board.domain.BoardError
import org.abdat.syncboard.board.domain.BoardLimits
import org.abdat.syncboard.board.domain.CanvasItem
import org.abdat.syncboard.board.domain.FreehandStroke
import org.abdat.syncboard.board.domain.FunctionGraph
import org.abdat.syncboard.board.domain.GraphCurve
import org.abdat.syncboard.board.domain.GraphViewport
import org.abdat.syncboard.board.domain.ImageItem
import org.abdat.syncboard.board.domain.LatexFormula
import org.abdat.syncboard.board.domain.PenKind
import org.abdat.syncboard.board.domain.ShapeItem
import org.abdat.syncboard.board.domain.ShapeKind
import org.abdat.syncboard.board.domain.SoundItem
import org.abdat.syncboard.board.domain.StrokeWidth
import org.abdat.syncboard.board.domain.TextItem
import org.abdat.syncboard.board.domain.check
import org.abdat.syncboard.kernel.AssetId
import org.abdat.syncboard.kernel.Bounds
import org.abdat.syncboard.kernel.InkColor
import org.abdat.syncboard.kernel.ItemId
import org.abdat.syncboard.kernel.Point
import org.abdat.syncboard.kernel.SyncBoardError
import org.abdat.syncboard.kernel.TextRules
import org.abdat.syncboard.session.domain.SessionLimits

/** Why a stored or imported item was refused. Carries codes only, never content (logging policy). */
sealed class StorageError : SyncBoardError() {
    /** The row itself is over [ItemMapper.maxRowBytes], or the item breaks a [BoardLimits] value. */
    class TooLarge(val limit: BoardError.TooLarge.Limit?) : StorageError()

    class Corrupt(val reason: Reason) : StorageError() {
        enum class Reason { Syntax, Type, Id, Enum, Geometry, Asset, Text }
    }
}

/** An item ready for the `item` table: its discriminator and its JSON. */
class EncodedItem(val type: String, val json: String)

/**
 * The one mapping between [CanvasItem] and [ItemDto]. Reading runs the trust-boundary checks in
 * order (domain_design §9.3): size → syntax → id → names → geometry → [BoardLimits]. It never
 * throws; every failure is a [StorageError].
 */
class ItemMapper(
    private val limits: BoardLimits = BoardLimits(),
    sessionLimits: SessionLimits = SessionLimits(),
) {
    val maxRowBytes: Int = sessionLimits.maxMessageBytes
    private val maxIdLength: Int = sessionLimits.maxIdLength

    fun toDto(item: CanvasItem): ItemDto = when (item) {
        is FreehandStroke -> StrokeDto(
            id = item.id.value,
            points = FloatArray(item.points.size * 2).also { flat ->
                item.points.forEachIndexed { i, p -> flat[2 * i] = p.x; flat[2 * i + 1] = p.y }
            },
            ink = item.ink.name,
            width = item.width.name,
            kind = item.kind.name,
        )
        is ShapeItem -> ShapeDto(item.id.value, item.kind.name, item.start.x, item.start.y, item.end.x, item.end.y, item.ink.name, item.width.name)
        is TextItem -> TextDto(item.id.value, item.text, item.bounds.toDto(), item.ink.name, item.fontSize)
        is LatexFormula -> FormulaDto(item.id.value, item.source, item.bounds.toDto(), item.ink.name)
        is FunctionGraph -> GraphDto(
            id = item.id.value,
            curves = item.curves.map { CurveDto(it.source, it.ink.name) },
            viewport = item.viewport.let { ViewportDto(it.xMin, it.xMax, it.yMin, it.yMax) },
            bounds = item.bounds.toDto(),
        )
        is ImageItem -> ImageDto(item.id.value, item.asset.value, item.bounds.toDto())
        is SoundItem -> SoundDto(item.id.value, item.asset.value, item.title, item.bounds.toDto(), item.ink.name, item.durationMillis)
    }

    fun encode(item: CanvasItem): EncodedItem {
        val dto = toDto(item)
        return EncodedItem(typeOf(dto), StorageJson.encodeToString(ItemDto.serializer(), dto))
    }

    /** Decodes one stored row. [type] is the `item.type` column and must match the JSON. */
    fun decode(type: String, json: String): Result<CanvasItem> {
        if (utf8Size(json) > maxRowBytes) return fail(StorageError.TooLarge(null))
        if (type !in ItemType.all) return corrupt(StorageError.Corrupt.Reason.Type)
        val dto = try {
            StorageJson.decodeFromString(ItemDto.serializer(), json)
        } catch (_: SerializationException) {
            return corrupt(StorageError.Corrupt.Reason.Syntax)
        } catch (_: IllegalArgumentException) {
            return corrupt(StorageError.Corrupt.Reason.Syntax)
        }
        if (typeOf(dto) != type) return corrupt(StorageError.Corrupt.Reason.Type)
        return toItem(dto)
    }

    /** Validates a decoded DTO and builds the domain item. */
    fun toItem(dto: ItemDto): Result<CanvasItem> {
        if (!isValidId(dto.id)) return corrupt(StorageError.Corrupt.Reason.Id)
        val item = build(dto).getOrElse { return Result.failure(it) }
        limits.check(item)?.let { return fail(StorageError.TooLarge(it.limit)) }
        return Result.success(item)
    }

    private fun build(dto: ItemDto): Result<CanvasItem> {
        val id = ItemId(dto.id)
        return when (dto) {
            is StrokeDto -> {
                val ink = enumOf<InkColor>(dto.ink) ?: return corrupt(StorageError.Corrupt.Reason.Enum)
                val width = enumOf<StrokeWidth>(dto.width) ?: return corrupt(StorageError.Corrupt.Reason.Enum)
                val kind = enumOf<PenKind>(dto.kind) ?: return corrupt(StorageError.Corrupt.Reason.Enum)
                // Check the count before allocating points, so a huge stroke costs nothing more.
                if (dto.points.size / 2 > limits.maxPointsPerStroke) return fail(StorageError.TooLarge(BoardError.TooLarge.Limit.StrokePoints))
                if (dto.points.isEmpty() || dto.points.size % 2 != 0) return corrupt(StorageError.Corrupt.Reason.Geometry)
                val points = List(dto.points.size / 2) { Point(dto.points[2 * it], dto.points[2 * it + 1]) }
                Result.success(FreehandStroke(id, points, ink, width, kind))
            }
            is ShapeDto -> {
                val kind = enumOf<ShapeKind>(dto.kind) ?: return corrupt(StorageError.Corrupt.Reason.Enum)
                val ink = enumOf<InkColor>(dto.ink) ?: return corrupt(StorageError.Corrupt.Reason.Enum)
                val width = enumOf<StrokeWidth>(dto.width) ?: return corrupt(StorageError.Corrupt.Reason.Enum)
                Result.success(ShapeItem(id, kind, Point(dto.x1, dto.y1), Point(dto.x2, dto.y2), ink, width))
            }
            is TextDto -> {
                val ink = enumOf<InkColor>(dto.ink) ?: return corrupt(StorageError.Corrupt.Reason.Enum)
                val bounds = dto.bounds.toBounds() ?: return corrupt(StorageError.Corrupt.Reason.Geometry)
                if (dto.font != null && !dto.font.isFinite()) return corrupt(StorageError.Corrupt.Reason.Geometry)
                Result.success(TextItem(id, dto.text, bounds, ink, dto.font))
            }
            is FormulaDto -> {
                val ink = enumOf<InkColor>(dto.ink) ?: return corrupt(StorageError.Corrupt.Reason.Enum)
                val bounds = dto.bounds.toBounds() ?: return corrupt(StorageError.Corrupt.Reason.Geometry)
                Result.success(LatexFormula(id, dto.source, bounds, ink))
            }
            is GraphDto -> {
                val curves = dto.curves.map { curve ->
                    GraphCurve(curve.source, enumOf<InkColor>(curve.ink) ?: return corrupt(StorageError.Corrupt.Reason.Enum))
                }
                val viewport = dto.viewport.toViewport() ?: return corrupt(StorageError.Corrupt.Reason.Geometry)
                val bounds = dto.bounds.toBounds() ?: return corrupt(StorageError.Corrupt.Reason.Geometry)
                Result.success(FunctionGraph(id, curves, viewport, bounds))
            }
            is ImageDto -> {
                val asset = AssetId.parse(dto.asset) ?: return corrupt(StorageError.Corrupt.Reason.Asset)
                val bounds = dto.bounds.toBounds() ?: return corrupt(StorageError.Corrupt.Reason.Geometry)
                Result.success(ImageItem(id, asset, bounds))
            }
            is SoundDto -> {
                val asset = AssetId.parse(dto.asset) ?: return corrupt(StorageError.Corrupt.Reason.Asset)
                val ink = enumOf<InkColor>(dto.ink) ?: return corrupt(StorageError.Corrupt.Reason.Enum)
                val bounds = dto.bounds.toBounds() ?: return corrupt(StorageError.Corrupt.Reason.Geometry)
                // A title is one clean line; its length is a BoardLimits check below.
                if (TextRules.singleLine(dto.title, Int.MAX_VALUE).getOrNull() != dto.title) return corrupt(StorageError.Corrupt.Reason.Text)
                Result.success(SoundItem(id, asset, dto.title, bounds, ink, dto.duration))
            }
        }
    }

    /** 1…64 characters from `A–Z a–z 0–9 _ -`: UUIDs and the demo ids (`calculus-3`) both fit. */
    fun isValidId(id: String): Boolean =
        id.length in 1..maxIdLength && id.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '-' || it == '_' }

    private fun typeOf(dto: ItemDto): String = when (dto) {
        is StrokeDto -> ItemType.STROKE
        is ShapeDto -> ItemType.SHAPE
        is TextDto -> ItemType.TEXT
        is FormulaDto -> ItemType.FORMULA
        is GraphDto -> ItemType.GRAPH
        is ImageDto -> ItemType.IMAGE
        is SoundDto -> ItemType.SOUND
    }

    private fun Bounds.toDto() = BoundsDto(left, top, right, bottom)

    /** Null unless the rectangle is well-formed; finiteness and range are checked by [BoardLimits]. */
    private fun BoundsDto.toBounds(): Bounds? =
        if (left <= right && top <= bottom) Bounds(left, top, right, bottom) else null

    private fun ViewportDto.toViewport(): GraphViewport? {
        val ok = listOf(xMin, xMax, yMin, yMax).all { it.isFinite() } && xMin < xMax && yMin < yMax
        return if (ok) GraphViewport(xMin, xMax, yMin, yMax) else null
    }

    private inline fun <reified E : Enum<E>> enumOf(name: String): E? = enumValues<E>().firstOrNull { it.name == name }

    private fun <T> fail(error: StorageError): Result<T> = Result.failure(error)

    private fun <T> corrupt(reason: StorageError.Corrupt.Reason): Result<T> = fail(StorageError.Corrupt(reason))
}

/** The UTF-8 size of [s], counted without allocating; stops early once it passes [Int.MAX_VALUE]. */
internal fun utf8Size(s: String): Int {
    var bytes = 0L
    var i = 0
    while (i < s.length) {
        val c = s[i]
        bytes += when {
            c.code < 0x80 -> 1
            c.code < 0x800 -> 2
            c.isHighSurrogate() && i + 1 < s.length && s[i + 1].isLowSurrogate() -> { i++; 4 }
            else -> 3
        }
        if (bytes > Int.MAX_VALUE) return Int.MAX_VALUE
        i++
    }
    return bytes.toInt()
}
