package org.abdat.syncboard.board.domain

import org.abdat.syncboard.kernel.AssetId
import org.abdat.syncboard.kernel.SyncBoardError

/**
 * What a media file's bytes are, whatever its name says. Imports accept every type; assets are
 * stored only as [isStored] types, so other images are re-encoded first (media-items spec).
 */
enum class MediaType(val mime: String, val isImage: Boolean, val isStored: Boolean) {
    Png("image/png", isImage = true, isStored = true),
    Jpeg("image/jpeg", isImage = true, isStored = true),
    WebP("image/webp", isImage = true, isStored = false),
    Gif("image/gif", isImage = true, isStored = false),
    Bmp("image/bmp", isImage = true, isStored = false),
    Mpeg("audio/mpeg", isImage = false, isStored = true),
    Wav("audio/wav", isImage = false, isStored = true),
    ;

    companion object {
        fun ofMime(mime: String): MediaType? = entries.firstOrNull { it.mime == mime }
    }
}

/** Why a picked, dropped or pasted file could not become a media item (media-items spec). */
sealed class MediaError : SyncBoardError() {
    /** Neither a supported image nor MP3 or WAV, whatever its name. */
    class Unsupported : MediaError()

    /** It looks like an image but cannot be decoded, or cannot be made small enough. */
    class ImageUnreadable : MediaError()

    /** A sound over [AssetLimits.maxSoundBytes]. */
    class SoundTooLarge : MediaError()

    /** Any file over [FileLimits.maxBytes], refused before it is examined. */
    class FileTooLarge : MediaError()
}

/**
 * A stored image or sound. Its [id] is the SHA-256 of [bytes] (board-assets spec), so two assets
 * with the same id hold the same bytes and compare equal.
 */
class Asset(val id: AssetId, val type: MediaType, val bytes: ByteArray) {
    val size: Long get() = bytes.size.toLong()

    override fun equals(other: Any?): Boolean = other is Asset && other.id == id && other.type == type
    override fun hashCode(): Int = id.hashCode()
}

/** Recognises media from its first bytes ("magic numbers"). Never trusts a file extension. */
object MediaSniffer {

    fun sniff(bytes: ByteArray): MediaType? = when {
        bytes.startsWith(PNG) -> MediaType.Png
        bytes.startsWith(JPEG) -> MediaType.Jpeg
        bytes.startsWith(GIF87) || bytes.startsWith(GIF89) -> MediaType.Gif
        bytes.isRiff("WEBP") -> MediaType.WebP
        bytes.isRiff("WAVE") -> MediaType.Wav
        bytes.startsWith(ID3) || bytes.isMpegFrame() -> MediaType.Mpeg
        bytes.startsWith(BMP) && bytes.size >= BMP_HEADER -> MediaType.Bmp
        else -> null
    }

    private fun ByteArray.startsWith(prefix: ByteArray): Boolean =
        size >= prefix.size && prefix.indices.all { this[it] == prefix[it] }

    /** `RIFF`, a 4-byte length, then the form type. */
    private fun ByteArray.isRiff(form: String): Boolean =
        startsWith(RIFF) && size >= 12 && form.indices.all { this[8 + it] == form[it].code.toByte() }

    /** An MPEG audio frame header: 11 sync bits, then a valid version and layer. */
    private fun ByteArray.isMpegFrame(): Boolean {
        if (size < 2 || this[0] != 0xFF.toByte()) return false
        val b = this[1].toInt() and 0xFF
        val sync = b and 0xE0 == 0xE0
        val version = (b shr 3) and 0x03 // 01 is reserved
        val layer = (b shr 1) and 0x03 // 00 is reserved
        return sync && version != 0x01 && layer != 0x00
    }

    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }
    private fun ascii(text: String) = text.encodeToByteArray()

    private val PNG = bytes(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
    private val JPEG = bytes(0xFF, 0xD8, 0xFF)
    private val GIF87 = ascii("GIF87a")
    private val GIF89 = ascii("GIF89a")
    private val RIFF = ascii("RIFF")
    private val ID3 = ascii("ID3")
    private val BMP = ascii("BM")
    private const val BMP_HEADER = 26
}
