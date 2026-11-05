package org.abdat.syncboard.board.data

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import org.abdat.syncboard.board.application.SoundPlayer
import platform.AVFAudio.AVAudioPlayer
import platform.AVFAudio.AVAudioPlayerDelegateProtocol
import platform.Foundation.NSData
import platform.Foundation.create
import platform.darwin.NSObject

/** AVAudioPlayer, from the clip's bytes. */
@OptIn(ExperimentalForeignApi::class)
actual class PlatformSoundPlayer actual constructor() : SoundPlayer {
    private var player: AVAudioPlayer? = null

    // AVAudioPlayer keeps its delegate weakly; this holds it.
    private var delegate: Delegate? = null

    actual override fun start(bytes: ByteArray, onEnded: () -> Unit): Boolean {
        stop()
        if (bytes.isEmpty()) return false
        val created = AVAudioPlayer(data = bytes.toNSData(), error = null)
        val ended = Delegate(onEnded)
        created.delegate = ended
        if (!created.prepareToPlay() || !created.play()) return false
        player = created
        delegate = ended
        return true
    }

    actual override fun pause() {
        player?.pause()
    }

    actual override fun resume() {
        player?.play()
    }

    actual override fun stop() {
        player?.stop()
        player = null
        delegate = null
    }

    actual override fun seekTo(millis: Long) {
        val current = player ?: return
        current.currentTime = (millis / 1_000.0).coerceIn(0.0, current.duration)
    }

    actual override val positionMillis: Long get() = player?.currentTime?.let { (it * 1_000).toLong() } ?: 0L

    actual override val durationMillis: Long? get() = player?.duration?.takeIf { it > 0 }?.let { (it * 1_000).toLong() }

    private class Delegate(private val onEnded: () -> Unit) : NSObject(), AVAudioPlayerDelegateProtocol {
        override fun audioPlayerDidFinishPlaying(player: AVAudioPlayer, successfully: Boolean) = onEnded()
    }
}

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
internal fun ByteArray.toNSData(): NSData = usePinned { pinned ->
    NSData.create(bytes = pinned.addressOf(0), length = size.toULong())
}
