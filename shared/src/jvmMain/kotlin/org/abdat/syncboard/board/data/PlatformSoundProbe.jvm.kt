package org.abdat.syncboard.board.data

import java.io.ByteArrayInputStream
import javax.sound.sampled.AudioSystem
import org.abdat.syncboard.board.application.SoundProbe
import org.abdat.syncboard.board.domain.MediaType

/**
 * WAV: its header's frame count. MP3: the `duration` mp3spi reports, or, for files that leave it
 * out (some VBR), decoding the clip and counting frames.
 */
actual class PlatformSoundProbe actual constructor() : SoundProbe {
    actual override suspend fun durationMillis(bytes: ByteArray, type: MediaType): Long? = try {
        fromHeader(bytes) ?: PcmClip.decode(bytes).durationMillis
    } catch (_: Exception) {
        null
    }

    private fun fromHeader(bytes: ByteArray): Long? {
        val file = AudioSystem.getAudioFileFormat(ByteArrayInputStream(bytes))
        (file.properties()["duration"] as? Long)?.let { micros -> return micros / 1_000 }
        val frames = file.frameLength.toLong()
        val rate = file.format.frameRate
        return if (frames > 0 && rate > 0) (frames * 1_000 / rate).toLong() else null
    }
}
