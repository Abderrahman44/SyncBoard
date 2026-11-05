package org.abdat.syncboard.board.data

import android.media.MediaPlayer
import org.abdat.syncboard.board.application.SoundPlayer

/** MediaPlayer, reading the clip straight from memory. */
actual class PlatformSoundPlayer actual constructor() : SoundPlayer {
    private var player: MediaPlayer? = null

    actual override fun start(bytes: ByteArray, onEnded: () -> Unit): Boolean {
        stop()
        val created = MediaPlayer()
        return try {
            created.setDataSource(BytesDataSource(bytes))
            created.setOnCompletionListener { onEnded() }
            created.prepare()
            created.start()
            player = created
            true
        } catch (_: Exception) {
            created.release()
            false
        }
    }

    actual override fun pause() {
        player?.takeIf { it.isPlaying }?.pause()
    }

    actual override fun resume() {
        player?.start()
    }

    actual override fun stop() {
        player?.release()
        player = null
    }

    actual override fun seekTo(millis: Long) {
        val current = player ?: return
        current.seekTo(millis.coerceIn(0, current.duration.toLong().coerceAtLeast(0)).toInt())
    }

    actual override val positionMillis: Long get() = player?.currentPosition?.toLong() ?: 0L

    actual override val durationMillis: Long? get() = player?.duration?.takeIf { it > 0 }?.toLong()
}
