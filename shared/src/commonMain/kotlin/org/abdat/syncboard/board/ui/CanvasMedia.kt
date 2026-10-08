package org.abdat.syncboard.board.ui

import androidx.compose.ui.graphics.ImageBitmap
import org.abdat.syncboard.kernel.AssetId
import org.abdat.syncboard.kernel.ItemId

/** Where a media item's asset is on this device (media-items spec: placeholders). */
enum class AssetStatus { Ready, Loading, Failed }

/**
 * One sound card's playback, as drawn on its card. [dragMillis] is where the seek bar's thumb is
 * being dragged; the card shows it instead of the position until the drag ends.
 */
data class PlaybackUi(val playing: Boolean, val positionMillis: Long, val durationMillis: Long? = null, val dragMillis: Long? = null)

/**
 * What the canvas needs to draw media, read in the draw phase. Implementations back these with
 * snapshot state, so a picture arriving or a clip advancing redraws the canvas without recomposing.
 */
interface CanvasMedia {
    /** The decoded picture, or null while it is not available yet. */
    fun image(id: AssetId): ImageBitmap?

    fun status(id: AssetId): AssetStatus

    /** The playback of the card [item], or null when it is not the clip playing. */
    fun playback(item: ItemId): PlaybackUi?

    /** No media at all: previews and boards without pictures. */
    object None : CanvasMedia {
        override fun image(id: AssetId): ImageBitmap? = null
        override fun status(id: AssetId) = AssetStatus.Loading
        override fun playback(item: ItemId): PlaybackUi? = null
    }
}
