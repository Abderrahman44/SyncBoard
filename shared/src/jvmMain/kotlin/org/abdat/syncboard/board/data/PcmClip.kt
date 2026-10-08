package org.abdat.syncboard.board.data

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem

/**
 * A whole clip decoded to signed 16-bit little-endian PCM (design D3), with a frame cursor that
 * playback reads from and seeking moves. Decoding a 4 MiB MP3 gives at most a few tens of MB.
 */
internal class PcmClip(val format: AudioFormat, val data: ByteArray) {
    val frameSize: Int get() = format.frameSize
    val frames: Long get() = data.size.toLong() / frameSize
    val durationMillis: Long get() = frames * 1_000 / format.frameRate.toLong().coerceAtLeast(1)

    /** The next frame to play; only [read] and [seekTo] move it. */
    var cursor: Long = 0
        private set

    val positionMillis: Long get() = cursor * 1_000 / format.frameRate.toLong().coerceAtLeast(1)

    /** Moves the cursor to [millis], clamped to the clip. */
    fun seekTo(millis: Long) {
        cursor = (millis.coerceAtLeast(0) * format.frameRate.toLong() / 1_000).coerceIn(0, frames)
    }

    /** Copies up to [maxBytes] whole frames from the cursor into [into]; 0 at the end. */
    fun read(into: ByteArray, maxBytes: Int): Int {
        val start = (cursor * frameSize).toInt()
        val count = minOf(maxBytes - maxBytes % frameSize, data.size - start).coerceAtLeast(0)
        data.copyInto(into, 0, start, start + count)
        cursor += count / frameSize
        return count
    }

    companion object {
        /** WAV as is (or converted), MP3 through the mp3spi provider. Throws when the bytes are not audio. */
        fun decode(bytes: ByteArray): PcmClip {
            val source = AudioSystem.getAudioInputStream(ByteArrayInputStream(bytes))
            val base = source.format
            val pcm = AudioFormat(AudioFormat.Encoding.PCM_SIGNED, base.sampleRate, 16, base.channels, base.channels * 2, base.sampleRate, false)
            val stream = if (base.matches(pcm)) source else AudioSystem.getAudioInputStream(pcm, source)
            val out = ByteArrayOutputStream()
            stream.use { it.copyTo(out) }
            return PcmClip(pcm, out.toByteArray())
        }
    }
}
