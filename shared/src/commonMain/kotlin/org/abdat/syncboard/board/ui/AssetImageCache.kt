package org.abdat.syncboard.board.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.ImageBitmap
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.abdat.syncboard.board.application.AssetFetchState
import org.abdat.syncboard.kernel.AssetId
import org.abdat.syncboard.kernel.ItemId
import org.jetbrains.compose.resources.decodeToImageBitmap

/**
 * Decoded pictures for the canvas (media-items spec, design D8): an LRU bounded by decoded pixel
 * bytes, keyed by asset, so items sharing a picture share one bitmap. A miss starts a background
 * load and decode; the result lands in snapshot state, which redraws the canvas without
 * recomposing it. A frame never waits for a decode.
 */
@Stable
class AssetImageCache(
    private val scope: CoroutineScope,
    private val load: suspend (AssetId) -> ByteArray?,
    private val maxBytes: Long = MAX_DECODED_BYTES,
) {
    /** Snapshot state: the draw phase reads it, so an arrival redraws. */
    private val images = mutableStateMapOf<AssetId, ImageBitmap>()
    private val missing = mutableStateMapOf<AssetId, Boolean>()

    // Bookkeeping only; never read while drawing.
    private val order = LinkedHashMap<AssetId, Long>()
    private val pending = HashSet<AssetId>()
    private var decodedBytes = 0L

    fun image(id: AssetId): ImageBitmap? {
        val image = images[id]
        if (image != null) {
            order.remove(id)?.let { order[id] = it }
        } else if (id !in pending && missing[id] != true) {
            request(id)
        }
        return image
    }

    /** True once a load found no asset; cleared by [retry] when the asset may have arrived. */
    fun isMissing(id: AssetId): Boolean = missing[id] == true

    /** Forgets that these assets were missing, so the next draw loads them again. */
    fun retry(ids: Collection<AssetId>) = ids.forEach { missing.remove(it) }

    private fun request(id: AssetId) {
        pending += id
        scope.launch {
            val image = try {
                withContext(Dispatchers.Default) { load(id)?.decodeToImageBitmap() }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            pending -= id
            if (image == null) {
                missing[id] = true
                return@launch
            }
            put(id, image)
        }
    }

    private fun put(id: AssetId, image: ImageBitmap) {
        val size = image.width.toLong() * image.height * BYTES_PER_PIXEL
        images[id] = image
        order[id] = size
        decodedBytes += size
        // Evict the least recently drawn, but always keep the one just decoded.
        while (decodedBytes > maxBytes && order.size > 1) {
            val oldest = order.keys.first()
            decodedBytes -= order.remove(oldest) ?: 0L
            images.remove(oldest)
        }
    }

    companion object {
        const val MAX_DECODED_BYTES = 96L shl 20
        private const val BYTES_PER_PIXEL = 4
    }
}

/**
 * The canvas's view of media on one board: pictures from [AssetImageCache], download states from
 * the session (students), and the clip that is playing.
 */
@Stable
class BoardMedia internal constructor(
    private val cache: AssetImageCache,
    private val fetches: () -> Map<AssetId, AssetFetchState>,
    private val playback: () -> Pair<ItemId, PlaybackUi>?,
) : CanvasMedia {
    override fun image(id: AssetId): ImageBitmap? = cache.image(id)

    override fun status(id: AssetId): AssetStatus = when {
        cache.image(id) != null -> AssetStatus.Ready
        fetches()[id] == AssetFetchState.Failed -> AssetStatus.Failed
        fetches()[id] == AssetFetchState.Fetching -> AssetStatus.Loading
        cache.isMissing(id) -> AssetStatus.Failed
        else -> AssetStatus.Loading
    }

    override fun playback(item: ItemId): PlaybackUi? = playback()?.takeIf { it.first == item }?.second
}

/**
 * Remembers the board's media for the canvas. [fetches] and [playback] are read in the draw phase;
 * when a download finishes ([fetches] drops it), its picture is loaded again.
 */
@Composable
fun rememberBoardMedia(
    load: suspend (AssetId) -> ByteArray?,
    fetches: Map<AssetId, AssetFetchState>,
    playback: () -> Pair<ItemId, PlaybackUi>? = { null },
): CanvasMedia {
    val scope = rememberCoroutineScope()
    val currentLoad by rememberUpdatedState(load)
    val cache = remember(scope) { AssetImageCache(scope, { currentLoad(it) }) }
    val currentFetches by rememberUpdatedState(fetches)
    val currentPlayback by rememberUpdatedState(playback)
    val downloading = remember { HashSet<AssetId>() }
    LaunchedEffect(fetches.keys) {
        // Whatever stopped downloading may now be in the store.
        cache.retry(downloading - fetches.keys)
        downloading.clear()
        downloading += fetches.keys
    }
    return remember(cache) { BoardMedia(cache, { currentFetches }, { currentPlayback() }) }
}
