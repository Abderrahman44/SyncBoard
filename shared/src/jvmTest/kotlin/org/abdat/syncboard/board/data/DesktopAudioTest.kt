package org.abdat.syncboard.board.data

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import javax.sound.sampled.AudioFileFormat
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioInputStream
import javax.sound.sampled.AudioSystem
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import org.abdat.syncboard.board.domain.MediaType

/** The desktop probe and the decoded clip behind seeking, with no sound device involved. */
class DesktopAudioTest {

    /** [millis] of 16-bit stereo silence at 44.1 kHz, as a WAV file. */
    private fun wav(millis: Long, rate: Float = 44_100f, channels: Int = 2): ByteArray {
        val format = AudioFormat(rate, 16, channels, true, false)
        val frames = (millis * rate / 1_000).toLong()
        val pcm = ByteArray((frames * format.frameSize).toInt())
        val out = ByteArrayOutputStream()
        AudioSystem.write(AudioInputStream(ByteArrayInputStream(pcm), format, frames), AudioFileFormat.Type.WAVE, out)
        return out.toByteArray()
    }

    @Test
    fun `the probe reads a wav's length`() = runTest {
        val millis = PlatformSoundProbe().durationMillis(wav(1_500), MediaType.Wav)
        assertTrue(millis != null && abs(millis - 1_500) <= 20, "measured $millis")
    }

    @Test
    fun `the probe gives null for bytes that are not audio`() = runTest {
        assertNull(PlatformSoundProbe().durationMillis("RIFF....WAVEnope".encodeToByteArray(), MediaType.Wav))
    }

    @Test
    fun `a decoded clip has every frame and its length`() {
        val clip = PcmClip.decode(wav(2_000, rate = 8_000f, channels = 1))
        assertEquals(16_000, clip.frames)
        assertEquals(2_000, clip.durationMillis)
        assertEquals(2, clip.frameSize)
    }

    @Test
    fun `seeking moves the cursor and is clamped to the clip`() {
        val clip = PcmClip.decode(wav(2_000, rate = 8_000f, channels = 1))
        clip.seekTo(500)
        assertEquals(4_000, clip.cursor)
        assertEquals(500, clip.positionMillis)
        clip.seekTo(-10)
        assertEquals(0, clip.cursor)
        clip.seekTo(60_000)
        assertEquals(clip.frames, clip.cursor)
    }

    @Test
    fun `reading advances the cursor by whole frames until the end`() {
        val clip = PcmClip.decode(wav(1_000, rate = 8_000f, channels = 2))
        val buffer = ByteArray(1_000)
        assertEquals(1_000, clip.read(buffer, 1_001)) // never half a frame
        assertEquals(250, clip.cursor)
        clip.seekTo(1_000)
        assertEquals(0, clip.read(buffer, buffer.size))
    }
}
