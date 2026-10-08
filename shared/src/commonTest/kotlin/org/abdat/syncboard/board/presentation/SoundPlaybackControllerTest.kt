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
    fun `the length comes from the player`() = runTest {
        val player = FakeSoundPlayer().apply { durationMillis = 90_000 }
        val sounds = controller(player)
        sounds.toggle(a) { clip }
        runCurrent()
        assertEquals(90_000, sounds.state.value?.durationMillis)
    }
}
