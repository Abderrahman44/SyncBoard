package org.abdat.syncboard.board.presentation

import org.abdat.syncboard.board.application.SoundPlayer

/** Records what the controller asks of the platform player; [end] plays the clip to its end. */
class FakeSoundPlayer(private val canPlay: Boolean = true) : SoundPlayer {
    val calls = mutableListOf<String>()
    var started: ByteArray? = null
    override var positionMillis: Long = 0
    override var durationMillis: Long? = null
    private var onEnded: (() -> Unit)? = null

    override fun start(bytes: ByteArray, onEnded: () -> Unit): Boolean {
        calls += "start"
        if (!canPlay) return false
        started = bytes
        this.onEnded = onEnded
        return true
    }

    override fun pause() { calls += "pause" }
    override fun resume() { calls += "resume" }
    override fun stop() { calls += "stop" }
    override fun seekTo(millis: Long) {
        calls += "seek $millis"
        positionMillis = millis
    }

    fun end() = onEnded?.invoke()
}
