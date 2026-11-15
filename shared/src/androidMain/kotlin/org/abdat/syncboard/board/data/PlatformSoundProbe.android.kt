package org.abdat.syncboard.board.data

import android.media.MediaMetadataRetriever
import org.abdat.syncboard.board.application.SoundProbe
import org.abdat.syncboard.board.domain.MediaType

/** MediaMetadataRetriever reads the length from the clip in memory. */
actual class PlatformSoundProbe actual constructor() : SoundProbe {
    actual override suspend fun durationMillis(bytes: ByteArray, type: MediaType): Long? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(BytesDataSource(bytes))
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
        } catch (_: Exception) {
            null
        } finally {
            retriever.release()
        }
    }
}
