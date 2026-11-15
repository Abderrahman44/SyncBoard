package org.abdat.syncboard.board.data

import javax.sound.sampled.AudioSystem
import javax.sound.sampled.SourceDataLine
import kotlin.concurrent.thread
import org.abdat.syncboard.board.application.SoundPlayer

/**
 * javax.sound from a decoded buffer (add-sound-seeking design D3): the clip is decoded to PCM once
 * ([PcmClip]), and a worker thread writes it to a line from a frame cursor. Seeking moves the
 * cursor and flushes what the line had queued, so it is exact and immediate.
 */
actual class PlatformSoundPlayer actual constructor() : SoundPlayer {
    private var playback: Playback? = null

    actual override fun start(bytes: ByteArray, onEnded: () -> Unit): Boolean {
        stop()
        playback = try {
            Playback(PcmClip.decode(bytes), onEnded)
        } catch (_: Exception) {
            return false
        }
        return true
    }

    actual override fun pause() {
        playback?.setPaused(true)
    }

    actual override fun resume() {
        playback?.setPaused(false)
    }

    actual override fun stop() {
        playback?.cancel()
        playback = null
    }

    actual override fun seekTo(millis: Long) {
        playback?.seekTo(millis)
    }

    actual override val positionMillis: Long get() = playback?.positionMillis ?: 0L

    actual override val durationMillis: Long? get() = playback?.clip?.durationMillis

    /** One loaded clip. [lock] guards the cursor, which the worker and the caller both move. */
    private class Playback(val clip: PcmClip, onEnded: () -> Unit) {
        private val lock = Any()
        private val line: SourceDataLine = AudioSystem.getSourceDataLine(clip.format).apply {
            open(clip.format)
            start()
        }

        @Volatile private var cancelled = false
        @Volatile private var paused = false

        /** Frames handed to the line minus those it still holds, so pausing shows the heard position. */
        val positionMillis: Long
            get() = synchronized(lock) {
                val queued = (line.bufferSize - line.available()).coerceAtLeast(0) / clip.frameSize
                val heard = (clip.cursor - queued).coerceAtLeast(0)
                heard * 1_000 / clip.format.frameRate.toLong().coerceAtLeast(1)
            }

        private val worker = thread(name = "SyncBoard sound", isDaemon = true) {
            val buffer = ByteArray(BUFFER - BUFFER % clip.frameSize)
            try {
                while (!cancelled) {
                    if (paused) {
                        Thread.sleep(PAUSE_POLL_MILLIS)
                        continue
                    }
                    val read = synchronized(lock) { clip.read(buffer, buffer.size) }
                    if (read == 0) break
                    line.write(buffer, 0, read)
                }
                if (!cancelled) line.drain()
            } catch (_: Exception) {
                // A device that goes away mid-clip ends the clip.
            } finally {
                line.close()
            }
            if (!cancelled) onEnded()
        }

        fun setPaused(value: Boolean) {
            paused = value
            if (value) line.stop() else line.start()
        }

        fun seekTo(millis: Long) = synchronized(lock) {
            // Drop what is queued at the old position, then continue from the new one.
            line.flush()
            clip.seekTo(millis)
        }

        fun cancel() {
            cancelled = true
            line.stop()
            line.flush()
        }

        private companion object {
            const val BUFFER = 16 * 1024
            const val PAUSE_POLL_MILLIS = 50L
        }
    }
}
