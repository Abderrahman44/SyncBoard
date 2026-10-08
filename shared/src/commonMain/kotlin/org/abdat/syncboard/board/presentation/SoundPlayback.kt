package org.abdat.syncboard.board.presentation

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.abdat.syncboard.board.application.SoundPlayer
import org.abdat.syncboard.kernel.ItemId

/** The sound card whose clip is loaded, how far it has played, and its length when known. */
data class PlaybackState(val itemId: ItemId, val playing: Boolean, val positionMillis: Long, val durationMillis: Long? = null)

/**
 * Local playback of sound cards (media-items spec): one clip at a time, nothing sent to peers.
 * Pressing another card's play button stops the first. Runs in [scope], on the main thread.
 */
class SoundPlaybackController(
    private val player: SoundPlayer,
    private val scope: CoroutineScope,
    private val tickMillis: Long = TICK_MILLIS,
) {
    private val _state = MutableStateFlow<PlaybackState?>(null)
    val state: StateFlow<PlaybackState?> = _state.asStateFlow()
    private var ticker: Job? = null

    /**
     * Play, pause or resume [item]'s clip; [load] reads its bytes when it starts. [knownDuration] is
     * the card's stored length, used when the player cannot tell.
     */
    fun toggle(item: ItemId, knownDuration: Long? = null, load: suspend () -> ByteArray?) {
        val current = _state.value
        when {
            current?.itemId == item && current.playing -> {
                player.pause()
                ticker?.cancel()
                _state.value = current.copy(playing = false, positionMillis = player.positionMillis)
            }
            current?.itemId == item -> {
                player.resume()
                _state.value = current.copy(playing = true)
                tick()
            }
            else -> scope.launch {
                stop()
                val bytes = load() ?: return@launch
                // The end arrives on whatever thread the platform uses; handle it here.
                val started = player.start(bytes) { scope.launch { if (_state.value?.itemId == item) stop() } }
                if (started) {
                    _state.value = PlaybackState(item, playing = true, positionMillis = 0, durationMillis = player.durationMillis ?: knownDuration)
                    tick()
                }
            }
        }
    }

    /**
     * Moves [item]'s clip to [millis] (sound-seeking spec). Ignored unless that card is loaded;
     * clamped to the clip; a playing clip keeps playing and a paused one stays paused.
     */
    fun seekTo(item: ItemId, millis: Long) {
        val current = _state.value?.takeIf { it.itemId == item } ?: return
        val target = millis.coerceIn(0, current.durationMillis ?: Long.MAX_VALUE)
        player.seekTo(target)
        _state.value = current.copy(positionMillis = target)
    }

    fun stop() {
        ticker?.cancel()
        if (_state.value != null) player.stop()
        _state.value = null
    }

    /** Stops the clip if its card is no longer on the board. */
    fun stopUnless(present: (ItemId) -> Boolean) {
        val item = _state.value?.itemId ?: return
        if (!present(item)) stop()
    }

    private fun tick() {
        ticker?.cancel()
        ticker = scope.launch {
            while (isActive) {
                delay(tickMillis)
                _state.value = _state.value?.copy(positionMillis = player.positionMillis)
            }
        }
    }

    private companion object {
        const val TICK_MILLIS = 250L
    }
}
