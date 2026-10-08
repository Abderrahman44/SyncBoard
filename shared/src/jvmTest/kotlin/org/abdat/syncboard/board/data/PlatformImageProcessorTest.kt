package org.abdat.syncboard.board.data

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import org.abdat.syncboard.board.domain.AssetLimits
import org.abdat.syncboard.board.domain.MediaSniffer
import org.abdat.syncboard.board.domain.MediaType
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo

class PlatformImageProcessorTest {

    private val processor = PlatformImageProcessor()

    /** Random pixels: the worst case for JPEG, so the quality and size steps are exercised. */
    private fun noise(width: Int, height: Int, alpha: Boolean, format: EncodedImageFormat, quality: Int = 95): ByteArray {
        val random = Random(7)
        val pixels = ByteArray(width * height * 4) { i -> if (i % 4 == 3) (if (alpha && i % 8 == 3) 0x40 else 0xFF).toByte() else random.nextInt(256).toByte() }
        val info = ImageInfo.makeN32(width, height, if (alpha) ColorAlphaType.UNPREMUL else ColorAlphaType.OPAQUE)
        val bitmap = Bitmap().apply { allocPixels(info); installPixels(pixels) }
        return Image.makeFromBitmap(bitmap).encodeToData(format, quality)!!.bytes
    }

    @Test
    fun `a large phone photo is brought within the size limits`() = runTest {
        val photo = noise(4032, 3024, alpha = false, EncodedImageFormat.JPEG)
        assertTrue(photo.size > AssetLimits().maxImageBytes)
        val result = assertNotNull(processor.process(photo))
        assertEquals(MediaType.Jpeg, result.type)
        assertEquals(MediaType.Jpeg, MediaSniffer.sniff(result.bytes))
        assertTrue(maxOf(result.width, result.height) <= 2048)
        assertTrue(result.bytes.size <= AssetLimits().maxImageBytes)
        // The aspect ratio survives, to the pixel.
        assertEquals(4032f / 3024f, result.width.toFloat() / result.height, 0.01f)
    }

    @Test
    fun `a transparent png stays png`() = runTest {
        val logo = noise(64, 64, alpha = true, EncodedImageFormat.PNG)
        val result = assertNotNull(processor.process(logo))
        assertEquals(MediaType.Png, result.type)
        assertEquals(64, result.width)
    }

    @Test
    fun `an opaque png becomes a jpeg`() = runTest {
        val screenshot = noise(64, 64, alpha = false, EncodedImageFormat.PNG)
        assertEquals(MediaType.Jpeg, assertNotNull(processor.process(screenshot)).type)
    }

    @Test
    fun `bytes that are not an image are refused`() = runTest {
        assertNull(processor.process("not an image".encodeToByteArray()))
        assertNull(processor.process(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)))
    }
}
