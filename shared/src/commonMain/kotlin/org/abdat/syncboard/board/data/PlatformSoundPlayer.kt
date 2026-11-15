package org.abdat.syncboard.board.data

import org.abdat.syncboard.board.application.SoundPlayer

/**
 * The platform's own audio player (design D9): javax.sound, MediaPlayer or AVAudioPlayer.
 * The members are restated so the commonMain-only metadata compile sees them implemented.
 */
expect class PlatformSoundPlayer() : SoundPlayer {
    override fun start(bytes: ByteArray, onEnded: () -> Unit): Boolean
    override fun pause()
    override fun resume()
    override fun stop()
    override fun seekTo(millis: Long)
    override val positionMillis: Long
    override val durationMillis: Long?
}
