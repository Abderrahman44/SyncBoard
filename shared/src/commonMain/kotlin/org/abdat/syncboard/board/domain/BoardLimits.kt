package org.abdat.syncboard.board.domain

import kotlin.math.abs
import org.abdat.syncboard.board.domain.BoardError.TooLarge.Limit
import org.abdat.syncboard.kernel.Bounds
import org.abdat.syncboard.kernel.Point

/** All board limits in one place (domain_design §9.5). */
data class BoardLimits(
    val maxItems: Int = 20_000,
    val maxPointsPerStroke: Int = 20_000,
    val maxTextLength: Int = 10_000,
    val maxLatexLength: Int = 5_000,
    val maxExpressionLength: Int = 1_000,
    /** Nesting of groups and signs in a grapher expression; keeps the parser off the stack limit. */
    val maxExpressionDepth: Int = 64,
    val maxGraphCurves: Int = 6,
    /** Coordinates must be finite, with an absolute value of at most this. */
    val maxCoordinate: Float = 1e7f,
    val undoDepth: Int = 100,
    /** Characters in a sound card's title. */
    val maxSoundTitle: Int = 60,
    /** A sound card's stored duration: one hour. */
    val maxSoundMillis: Long = 3_600_000,
    /** Font size of a text item, in world units. */
    val minFontSize: Float = 4f,
    val maxFontSize: Float = 2_000f,
)

/** Size of imported files (domain_design §9.5). Defined now; used from persistence (P4). */
data class FileLimits(val maxBytes: Long = 32L shl 20)

/** Images and sounds (board-assets and asset-transfer specs, domain_design §9.5). */
data class AssetLimits(
    /** A stored image after import processing. */
    val maxImageBytes: Int = 1 shl 20,
    /** Pixels on an image's longer side after import processing. */
    val maxImageDimension: Int = 2_048,
    val maxSoundBytes: Int = 4 shl 20,
    /** Distinct assets one board references; an export with them stays under [FileLimits.maxBytes]. */
    val maxBoardAssetBytes: Long = 16L shl 20,
    val hostConcurrentRequests: Int = 8,
    val studentConcurrentFetches: Int = 2,
    val uploadsPerMinute: Int = 30,
) {
    /** The largest asset of any type, which caps every asset upload. */
    val maxAssetBytes: Int get() = maxOf(maxImageBytes, maxSoundBytes)
}

/**
 * Null when [item] fits. Checks the point count, text lengths and curve count first, then that
 * every coordinate is finite and bounded. Strokes and shapes are checked on the points the user
 * drew, since their bounds also include the pen width.
 */
fun BoardLimits.check(item: CanvasItem): BoardError.TooLarge? {
    val limit = when (item) {
        is FreehandStroke -> when {
            item.points.size > maxPointsPerStroke -> Limit.StrokePoints
            !item.points.all(::fits) -> Limit.Coordinates
            else -> null
        }
        is ShapeItem -> if (fits(item.start) && fits(item.end)) null else Limit.Coordinates
        is TextItem -> when {
            item.text.length > maxTextLength -> Limit.TextLength
            !fits(item.bounds) -> Limit.Coordinates
            item.fontSize != null && item.fontSize !in minFontSize..maxFontSize -> Limit.FontSize
            else -> null
        }
        is LatexFormula -> when {
            item.source.length > maxLatexLength -> Limit.TextLength
            !fits(item.bounds) -> Limit.Coordinates
            else -> null
        }
        is ImageItem -> if (fits(item.bounds)) null else Limit.Coordinates
        is SoundItem -> when {
            item.title.length > maxSoundTitle -> Limit.TextLength
            !fits(item.bounds) -> Limit.Coordinates
            item.durationMillis != null && item.durationMillis !in 0..maxSoundMillis -> Limit.Coordinates
            else -> null
        }
        is FunctionGraph -> when {
            item.curves.size > maxGraphCurves -> Limit.GraphCurves
            item.curves.any { it.source.length > maxExpressionLength } -> Limit.TextLength
            !fits(item.bounds) -> Limit.Coordinates
            else -> null
        }
    }
    return limit?.let { BoardError.TooLarge(it) }
}

private fun BoardLimits.fits(c: Float) = c.isFinite() && abs(c) <= maxCoordinate

private fun BoardLimits.fits(p: Point) = fits(p.x) && fits(p.y)

private fun BoardLimits.fits(b: Bounds) = fits(b.left) && fits(b.top) && fits(b.right) && fits(b.bottom)
