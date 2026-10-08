package org.abdat.syncboard.board.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream

/** Android's own codecs. */
internal actual class PlatformImage(private val bitmap: Bitmap) {
    actual val width: Int get() = bitmap.width
    actual val height: Int get() = bitmap.height

    actual fun hasTransparency(width: Int, height: Int): Boolean {
        if (!bitmap.hasAlpha()) return false
        return withScaled(width, height) { scaled ->
            val pixels = IntArray(width * height)
            scaled.getPixels(pixels, 0, width, 0, 0, width, height)
            pixels.any { (it ushr 24) != 0xFF }
        }
    }

    actual fun encode(width: Int, height: Int, png: Boolean, quality: Int): ByteArray? =
        withScaled(width, height) { scaled ->
            val out = ByteArrayOutputStream()
            val format = if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
            if (scaled.compress(format, quality, out)) out.toByteArray() else null
        }

    actual fun close() = bitmap.recycle()

    private inline fun <T> withScaled(width: Int, height: Int, block: (Bitmap) -> T): T {
        if (width == bitmap.width && height == bitmap.height) return block(bitmap)
        val scaled = Bitmap.createScaledBitmap(bitmap, width, height, true)
        try {
            return block(scaled)
        } finally {
            if (scaled !== bitmap) scaled.recycle()
        }
    }
}

/** Decodes a phone photo at a power-of-two reduction that still keeps [maxDimension] pixels. */
internal actual fun decodeImage(bytes: ByteArray, maxDimension: Int): PlatformImage? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxDimension) sample *= 2
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.let(::PlatformImage)
}
