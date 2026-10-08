package org.abdat.syncboard.board.presentation

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.abdat.syncboard.kernel.ItemId

@OptIn(ExperimentalCoroutinesApi::class)
class SoundPlaybackControllerTest {

    private val a = ItemId("a")
    private val b = ItemId("b")
    private val clip = byteArrayOf(1, 2, 3)

    private fun TestScope.controller(player: FakeSoundPlayer) = SoundPlaybackController(player, backgroundScope, tickMillis = 100)

    @Test
    fun `a press plays and a second press pauses then resumes`() = runTest {
        val player = FakeSoundPlayer()
        val sounds = controller(player)
        sounds.toggle(a) { clip }
        runCurrent()
        assertContentEquals(clip, player.started)
        assertEquals(PlaybackState(a, playing = true, positionMillis = 0), sounds.state.value)

        player.positionMillis = 1_200
        sounds.toggle(a) { clip }
        assertEquals(PlaybackState(a, playing = false, positionMillis = 1_200), sounds.state.value)
        sounds.toggle(a) { clip }
        assertEquals(true, sounds.state.value?.playing)
        assertEquals(listOf("start", "pause", "resume"), player.calls)
    }

    @Test
    fun `the elapsed time advances while playing`() = runTest {
        val player = FakeSoundPlayer()
        val sounds = controller(player)
        sounds.toggle(a) { clip }
        runCurrent()
        player.positionMillis = 300
        advanceTimeBy(150)
        assertEquals(300, sounds.state.value?.positionMillis)
    }

    @Test
    fun `playing another card stops the first`() = runTest {
        val player = FakeSoundPlayer()
        val sounds = controller(player)
        sounds.toggle(a) { clip }
        runCurrent()
        sounds.toggle(b) { clip }
        runCurrent()
        assertEquals(b, sounds.state.value?.itemId)
        assertEquals(listOf("start", "stop", "start"), player.calls)
    }

    @Test
    fun `the clip ending clears the state`() = runTest {
        val player = FakeSoundPlayer()
        val sounds = controller(player)
        sounds.toggle(a) { clip }
        runCurrent()
        player.end()
        runCurrent()
        assertNull(sounds.state.value)
    }

    @Test
    fun `a clip that cannot load or play leaves nothing playing`() = runTest {
        val sounds = controller(FakeSoundPlayer())
        sounds.toggle(a) { null }
        runCurrent()
        assertNull(sounds.state.value)
        val silent = controller(FakeSoundPlayer(canPlay = false))
        silent.toggle(a) { clip }
        runCurrent()
        assertNull(silent.state.value)
    }

    @Test
    fun `a card that leaves the board stops playing`() = runTest {
        val player = FakeSoundPlayer()
        val sounds = controller(player)
        sounds.toggle(a) { clip }
        runCurrent()
        sounds.stopUnless { it == b }
        assertNull(sounds.state.value)
        assertEquals("stop", player.calls.last())
    }

    @Test
    fun `the length comes from the player or else from the card`() = runTest {
        val player = FakeSoundPlayer().apply { durationMillis = 90_000 }
        val sounds = controller(player)
        sounds.toggle(a, knownDuration = 80_000) { clip }
        runCurrent()
        assertEquals(90_000, sounds.state.value?.durationMillis)

        val silent = FakeSoundPlayer()
        val fallback = controller(silent)
        fallback.toggle(a, knownDuration = 80_000) { clip }
        runCurrent()
        assertEquals(80_000, fallback.state.value?.durationMillis)
    }

    @Test
    fun `seeking moves a playing clip and it keeps playing`() = runTest {
        val player = FakeSoundPlayer().apply { durationMillis = 180_000 }
        val sounds = controller(player)
        sounds.toggle(a) { clip }
        runCurrent()
        sounds.seekTo(a, 120_000)
        assertEquals(PlaybackState(a, playing = true, positionMillis = 120_000, durationMillis = 180_000), sounds.state.value)
        assertEquals("seek 120000", player.calls.last())
    }

    @Test
    fun `seeking a paused clip keeps it paused`() = runTest {
        val player = FakeSoundPlayer().apply { durationMillis = 180_000 }
        val sounds = controller(player)
        sounds.toggle(a) { clip }
        runCurrent()
        sounds.toggle(a) { clip }
        sounds.seekTo(a, 45_000)
        assertEquals(false, sounds.state.value?.playing)
        assertEquals(45_000, sounds.state.value?.positionMillis)
        assertEquals(listOf("start", "pause", "seek 45000"), player.calls)
    }

    @Test
    fun `a seek is clamped and ignored for a card that is not loaded`() = runTest {
        val player = FakeSoundPlayer().apply { durationMillis = 10_000 }
        val sounds = controller(player)
        sounds.seekTo(a, 5_000)
        assertNull(sounds.state.value)
        sounds.toggle(a) { clip }
        runCurrent()
        sounds.seekTo(b, 5_000)
        sounds.seekTo(a, 99_000)
        assertEquals(10_000, sounds.state.value?.positionMillis)
        sounds.seekTo(a, -3)
        assertEquals(0, sounds.state.value?.positionMillis)
        assertEquals(listOf("start", "seek 10000", "seek 0"), player.calls)
    }
}
