package org.abdat.syncboard.board.data

import kotlinx.cinterop.ExperimentalForeignApi
import org.abdat.syncboard.board.application.SoundProbe
import org.abdat.syncboard.board.domain.MediaType
import platform.AVFAudio.AVAudioPlayer

/** AVAudioPlayer reads the length from the clip's bytes. */
@OptIn(ExperimentalForeignApi::class)
actual class PlatformSoundProbe actual constructor() : SoundProbe {
    actual override suspend fun durationMillis(bytes: ByteArray, type: MediaType): Long? {
        if (bytes.isEmpty()) return null
        val player = AVAudioPlayer(data = bytes.toNSData(), error = null)
        val seconds = player.duration
        return if (seconds > 0) (seconds * 1_000).toLong() else null
    }
}
