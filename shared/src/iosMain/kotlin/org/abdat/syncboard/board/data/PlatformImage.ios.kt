package org.abdat.syncboard.board.data

import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.Surface

/** Skia, which Compose already ships on this platform. */
internal actual class PlatformImage(private val image: Image) {
    actual val width: Int get() = image.width
    actual val height: Int get() = image.height

    actual fun hasTransparency(width: Int, height: Int): Boolean {
        if (image.imageInfo.colorAlphaType == ColorAlphaType.OPAQUE) return false
        val bitmap = Bitmap()
        try {
            bitmap.allocPixels(ImageInfo.makeN32(width, height, ColorAlphaType.UNPREMUL))
            val read = withScaled(width, height) { it.readPixels(bitmap, 0, 0) }
            if (!read) return true
            val pixels = bitmap.readPixels(bitmap.imageInfo, bitmap.rowBytes, 0, 0) ?: return true
            // N32 is RGBA or BGRA: alpha is the last byte of each pixel either way.
            for (i in 3 until pixels.size step 4) if (pixels[i] != OPAQUE) return true
            return false
        } finally {
            bitmap.close()
        }
    }

    actual fun encode(width: Int, height: Int, png: Boolean, quality: Int): ByteArray? {
        val format = if (png) EncodedImageFormat.PNG else EncodedImageFormat.JPEG
        return withScaled(width, height) { it.encodeToData(format, quality)?.bytes }
    }

    actual fun close() = image.close()

    /** Runs [block] on the picture at [width] × [height], freeing the native copy afterwards. */
    private inline fun <T> withScaled(width: Int, height: Int, block: (Image) -> T): T {
        if (width == image.width && height == image.height) return block(image)
        val surface = Surface.makeRasterN32Premul(width, height)
        try {
            val source = Rect.makeWH(image.width.toFloat(), image.height.toFloat())
            val target = Rect.makeWH(width.toFloat(), height.toFloat())
            surface.canvas.drawImageRect(image, source, target, SamplingMode.MITCHELL, null, true)
            val scaled = surface.makeImageSnapshot()
            try {
                return block(scaled)
            } finally {
                scaled.close()
            }
        } finally {
            surface.close()
        }
    }

    private companion object {
        const val OPAQUE: Byte = -1
    }
}

internal actual fun decodeImage(bytes: ByteArray, maxDimension: Int): PlatformImage? =
    try {
        PlatformImage(Image.makeFromEncoded(bytes))
    } catch (_: Exception) {
        null
    }
