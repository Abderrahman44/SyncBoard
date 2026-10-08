package org.abdat.syncboard.board.application

import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.abdat.syncboard.board.domain.AssetLimits
import org.abdat.syncboard.board.domain.BoardEdit
import org.abdat.syncboard.board.domain.BoardError
import org.abdat.syncboard.board.domain.BoardLimits
import org.abdat.syncboard.board.domain.FileLimits
import org.abdat.syncboard.board.domain.ImageItem
import org.abdat.syncboard.board.domain.MediaError
import org.abdat.syncboard.board.domain.MediaSniffer
import org.abdat.syncboard.board.domain.MediaType
import org.abdat.syncboard.board.domain.SoundItem
import org.abdat.syncboard.kernel.Bounds
import org.abdat.syncboard.kernel.InkColor
import org.abdat.syncboard.kernel.Point
import org.abdat.syncboard.kernel.TextRules

/** A picked, dropped or pasted file. Its size is known before a single byte is read. */
interface MediaSource {
    val name: String
    val sizeBytes: Long
    suspend fun readBytes(): ByteArray
}

/** A file already in memory, such as a pasted screenshot. */
class InMemoryMediaSource(override val name: String, private val bytes: ByteArray) : MediaSource {
    override val sizeBytes: Long get() = bytes.size.toLong()
    override suspend fun readBytes(): ByteArray = bytes
}

/** An image ready to store: re-encoded as [type] (PNG or JPEG) at [width] × [height] pixels. */
class ProcessedImage(val bytes: ByteArray, val type: MediaType, val width: Int, val height: Int)

/**
 * Turns any supported picture into one that fits [org.abdat.syncboard.board.domain.AssetLimits]
 * (media-items spec: images are processed on import). A platform adapter: decoding and encoding
 * are native.
 */
interface ImageProcessor {
    /** Null when the bytes cannot be decoded or cannot be made small enough. */
    suspend fun process(bytes: ByteArray): ProcessedImage?
}

/**
 * Turns a picked, dropped or pasted file into an image or sound item (media-items spec, design
 * D10): sniff the bytes → process the image or check the sound → store the asset → add the item.
 * Fails with [BoardError] (read-only, budget) or [MediaError].
 */
class ImportMediaUseCase(
    private val assets: AssetStore,
    private val images: ImageProcessor,
    private val addItem: AddItemUseCase,
    private val limits: AssetLimits = AssetLimits(),
    private val files: FileLimits = FileLimits(),
    private val boardLimits: BoardLimits = BoardLimits(),
    /** Measures each clip once, so its card shows its length before anyone plays it. */
    private val sounds: SoundProbe = SoundProbe.None,
    private val cpu: CoroutineDispatcher = Dispatchers.Default,
) {
    /**
     * [visible] is the board area on screen, in world units. The item is centred on [at] (a drop
     * point) or on the middle of [visible]; a picture is sized to fit half of [visible].
     */
    suspend operator fun invoke(
        context: EditContext,
        source: MediaSource,
        at: Point?,
        visible: Bounds,
        ink: InkColor,
    ): Result<BoardEdit.Added> {
        if (!context.canEdit) return Result.failure(BoardError.ReadOnly())
        if (source.sizeBytes !in 0..files.maxBytes) return Result.failure(MediaError.FileTooLarge())
        val bytes = try {
            source.readBytes()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return Result.failure(MediaError.Unsupported())
        }
        // The reported size can be wrong (a file that grew); never examine more than the limit.
        if (bytes.size > files.maxBytes) return Result.failure(MediaError.FileTooLarge())
        val type = MediaSniffer.sniff(bytes) ?: return Result.failure(MediaError.Unsupported())
        val center = at ?: visible.center
        return if (type.isImage) addImage(context, bytes, center, visible) else addSound(context, bytes, type, source.name, center, ink)
    }

    private suspend fun addImage(context: EditContext, bytes: ByteArray, center: Point, visible: Bounds): Result<BoardEdit.Added> {
        val image = images.process(bytes) ?: return Result.failure(MediaError.ImageUnreadable())
        val asset = assets.put(image.bytes, image.type)
        // One pixel is one world unit, shrunk (never grown) to half the visible board.
        val fit = minOf(1f, visible.width * FIT / image.width, visible.height * FIT / image.height)
        val bounds = Bounds.of(center, image.width * fit, image.height * fit)
        return addItem(context) { id -> ImageItem(id, asset, bounds) }
    }

    private suspend fun addSound(
        context: EditContext,
        bytes: ByteArray,
        type: MediaType,
        fileName: String,
        center: Point,
        ink: InkColor,
    ): Result<BoardEdit.Added> {
        if (bytes.size > limits.maxSoundBytes) return Result.failure(MediaError.SoundTooLarge())
        // A length the platform cannot read, or one out of range, leaves the card without one.
        val duration = withContext(cpu) { sounds.durationMillis(bytes, type) }?.takeIf { it in 0..boardLimits.maxSoundMillis }
        val asset = assets.put(bytes, type)
        val bounds = Bounds.of(center, SoundItem.DEFAULT_WIDTH, SoundItem.DEFAULT_HEIGHT)
        return addItem(context) { id -> SoundItem(id, asset, soundTitle(fileName), bounds, ink, duration) }
    }

    /** The file name without its folder and extension, as one clean line of at most the title limit. */
    private fun soundTitle(fileName: String): String {
        val stem = fileName.substringAfterLast('/').substringAfterLast('\\').substringBeforeLast('.')
        val clean = stem.filterNot { it.isISOControl() }.trim().take(boardLimits.maxSoundTitle).trim()
        return TextRules.singleLine(clean, boardLimits.maxSoundTitle).getOrDefault(DEFAULT_TITLE)
    }

    private companion object {
        const val FIT = 0.5f
        const val DEFAULT_TITLE = "Sound"
    }
}

/** Reads how long a clip lasts (media-items spec: sound cards know their length). A platform adapter. */
fun interface SoundProbe {
    /** Milliseconds, or null when the platform cannot tell. */
    suspend fun durationMillis(bytes: ByteArray, type: MediaType): Long?

    companion object {
        /** Measures nothing: previews, and tests that don't care. */
        val None = SoundProbe { _, _ -> null }
    }
}

/** A student's download of an asset it lacks (asset-transfer spec); absent once it is stored. */
enum class AssetFetchState { Fetching, Failed }

/**
 * Plays one clip at a time on this device (media-items spec: playback is local). A platform
 * adapter; call it from the main thread. [start] replaces any clip already loaded.
 */
interface SoundPlayer {
    /** Starts [bytes] (MP3 or WAV) from the beginning; [onEnded] runs when it plays to the end. False if it cannot play. */
    fun start(bytes: ByteArray, onEnded: () -> Unit): Boolean
    fun pause()
    fun resume()
    fun stop()

    /** Moves the current clip to [millis], clamped to its length; playing or paused stays as it was. */
    fun seekTo(millis: Long)

    /** How far the current clip has played. */
    val positionMillis: Long

    /** The current clip's length, or null when there is none or it is unknown. */
    val durationMillis: Long?
}
