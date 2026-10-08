package org.abdat.syncboard.board.data

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.abdat.syncboard.board.application.ImageProcessor
import org.abdat.syncboard.board.application.ProcessedImage
import org.abdat.syncboard.board.domain.AssetLimits
import org.abdat.syncboard.board.domain.MediaType

/** A decoded picture held by the platform's image library (Skia, or Android's Bitmap). */
internal expect class PlatformImage {
    val width: Int
    val height: Int

    /** True when some pixel is not fully opaque, judged at [width] × [height]. */
    fun hasTransparency(width: Int, height: Int): Boolean

    /** The picture scaled to [width] × [height], as PNG or as JPEG at [quality]; null on failure. */
    fun encode(width: Int, height: Int, png: Boolean, quality: Int): ByteArray?

    fun close()
}

/**
 * Decodes [bytes], or returns null. [maxDimension] lets a platform decode a huge photo at a
 * reduced size straight away, never below it.
 */
internal expect fun decodeImage(bytes: ByteArray, maxDimension: Int): PlatformImage?

/**
 * [ImageProcessor] on the platform's codecs (design D8): the longer side is brought down to
 * [AssetLimits.maxImageDimension]; transparent pictures stay PNG, others become JPEG at quality
 * 85. While the result is over [AssetLimits.maxImageBytes], JPEG quality steps down to 60, then
 * the size steps down by 0.75.
 */
class PlatformImageProcessor(
    private val limits: AssetLimits = AssetLimits(),
    private val cpu: CoroutineDispatcher = Dispatchers.Default,
) : ImageProcessor {

    override suspend fun process(bytes: ByteArray): ProcessedImage? = withContext(cpu) {
        val image = decodeImage(bytes, limits.maxImageDimension) ?: return@withContext null
        try {
            fit(image)
        } finally {
            image.close()
        }
    }

    private fun fit(image: PlatformImage): ProcessedImage? {
        if (image.width <= 0 || image.height <= 0) return null
        var scale = min(1f, limits.maxImageDimension.toFloat() / max(image.width, image.height))
        var width = size(image.width, scale)
        var height = size(image.height, scale)
        val png = image.hasTransparency(width, height)
        var quality = START_QUALITY
        while (true) {
            val encoded = image.encode(width, height, png, quality) ?: return null
            if (encoded.size <= limits.maxImageBytes) {
                return ProcessedImage(encoded, if (png) MediaType.Png else MediaType.Jpeg, width, height)
            }
            if (!png && quality > MIN_QUALITY) {
                quality = max(MIN_QUALITY, quality - QUALITY_STEP)
            } else {
                if (max(width, height) <= MIN_DIMENSION) return null
                scale *= SCALE_STEP
                width = size(image.width, scale)
                height = size(image.height, scale)
            }
        }
    }

    private fun size(original: Int, scale: Float) = max(1, (original * scale).roundToInt())

    private companion object {
        const val START_QUALITY = 85
        const val MIN_QUALITY = 60
        const val QUALITY_STEP = 10
        const val SCALE_STEP = 0.75f
        const val MIN_DIMENSION = 16
    }
}
