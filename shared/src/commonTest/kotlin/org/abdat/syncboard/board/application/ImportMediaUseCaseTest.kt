package org.abdat.syncboard.board.application

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.abdat.syncboard.board.data.InMemoryAssetStore
import org.abdat.syncboard.board.data.InMemoryBoardRepository
import org.abdat.syncboard.board.domain.AssetLimits
import org.abdat.syncboard.board.domain.BoardError
import org.abdat.syncboard.board.domain.CanvasItem
import org.abdat.syncboard.board.domain.FileLimits
import org.abdat.syncboard.board.domain.ImageItem
import org.abdat.syncboard.board.domain.MediaError
import org.abdat.syncboard.board.domain.MediaType
import org.abdat.syncboard.board.domain.SoundItem
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.Bounds
import org.abdat.syncboard.kernel.InkColor
import org.abdat.syncboard.kernel.Point

class ImportMediaUseCaseTest {

    private val boards = InMemoryBoardRepository(now = { 0L }, seed = false)
    private val assets = InMemoryAssetStore()
    private val board = BoardId("lesson")
    private val editable = EditContext(board, canEdit = true)
    private val visible = Bounds(0f, 0f, 1000f, 800f)

    private val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) + ByteArray(16)
    private val wav = "RIFF".encodeToByteArray() + byteArrayOf(36, 0, 0, 0) + "WAVE".encodeToByteArray() + ByteArray(16)

    /** Pretends every image decodes to [width] × [height] and re-encodes to a small JPEG. */
    private class FakeImages(val width: Int = 2000, val height: Int = 1000, val fails: Boolean = false) : ImageProcessor {
        override suspend fun process(bytes: ByteArray): ProcessedImage? =
            if (fails) null else ProcessedImage(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 1), MediaType.Jpeg, width, height)
    }

    private fun import(images: ImageProcessor = FakeImages(), limits: AssetLimits = AssetLimits(), sounds: SoundProbe = SoundProbe.None) =
        ImportMediaUseCase(assets, images, AddItemUseCase(boards, assets = assets, assetLimits = limits), limits, sounds = sounds)

    private suspend fun items(): List<CanvasItem> = boards.observeBoard(board).first().items

    @Test
    fun `a picture is stored and fits half the visible board`() = runTest {
        val added = import()(editable, InMemoryMediaSource("diagram.png", png), null, visible, InkColor.Black).getOrThrow()
        val item = assertIs<ImageItem>(added.item)
        assertTrue(assets.has(item.asset))
        assertEquals(MediaType.Jpeg, assets.get(item.asset)?.type)
        // 2000 × 1000 shrinks to 500 wide (half of 1000), keeping its 2:1 ratio, centred on the view.
        assertEquals(Bounds(250f, 275f, 750f, 525f), item.bounds)
        assertEquals(listOf<CanvasItem>(item), items())
    }

    @Test
    fun `a dropped picture is centred on the drop point`() = runTest {
        val item = import(FakeImages(100, 50))(editable, InMemoryMediaSource("a.png", png), Point(10f, 10f), visible, InkColor.Black).getOrThrow().item
        assertEquals(Bounds(-40f, -15f, 60f, 35f), item.bounds)
    }

    @Test
    fun `a sound is stored as is and titled after its file`() = runTest {
        val item = assertIs<SoundItem>(import()(editable, InMemoryMediaSource("/home/t/Lecture intro.wav", wav), null, visible, InkColor.Blue).getOrThrow().item)
        assertEquals("Lecture intro", item.title)
        assertEquals(InkColor.Blue, item.ink)
        assertEquals(MediaType.Wav, assets.get(item.asset)?.type)
        assertEquals(SoundItem.DEFAULT_WIDTH, item.bounds.width)
    }

    @Test
    fun `a long or odd file name still gives a clean title`() = runTest {
        val long = assertIs<SoundItem>(import()(editable, InMemoryMediaSource("x".repeat(80) + ".mp3", wav), null, visible, InkColor.Blue).getOrThrow().item)
        assertEquals(60, long.title.length)
        val blank = assertIs<SoundItem>(import()(editable, InMemoryMediaSource(".wav", wav), null, visible, InkColor.Blue).getOrThrow().item)
        assertEquals("Sound", blank.title)
    }

    @Test
    fun `a file that is not media is refused whatever its name`() = runTest {
        val error = import()(editable, InMemoryMediaSource("notes.png", "%PDF-1.7".encodeToByteArray()), null, visible, InkColor.Black).exceptionOrNull()
        assertIs<MediaError.Unsupported>(error)
        assertTrue(items().isEmpty())
    }

    @Test
    fun `an undecodable image is refused`() = runTest {
        assertIs<MediaError.ImageUnreadable>(import(FakeImages(fails = true))(editable, InMemoryMediaSource("x.png", png), null, visible, InkColor.Black).exceptionOrNull())
    }

    @Test
    fun `a sound over its limit is refused`() = runTest {
        val small = AssetLimits(maxSoundBytes = 10)
        assertIs<MediaError.SoundTooLarge>(import(limits = small)(editable, InMemoryMediaSource("long.wav", wav), null, visible, InkColor.Black).exceptionOrNull())
        assertTrue(items().isEmpty())
    }

    @Test
    fun `media past the board budget is refused`() = runTest {
        val tight = AssetLimits(maxBoardAssetBytes = 10)
        val error = import(limits = tight)(editable, InMemoryMediaSource("a.wav", wav), null, visible, InkColor.Black).exceptionOrNull()
        assertEquals(BoardError.TooLarge.Limit.BoardAssets, assertIs<BoardError.TooLarge>(error).limit)
    }

    @Test
    fun `a read-only board refuses media before looking at it`() = runTest {
        val error = import()(EditContext(board, canEdit = false), InMemoryMediaSource("a.wav", wav), null, visible, InkColor.Black).exceptionOrNull()
        assertIs<BoardError.ReadOnly>(error)
    }

    @Test
    fun `an oversized file is refused without being read`() = runTest {
        val huge = object : MediaSource {
            var read = false
            override val name = "huge.wav"
            override val sizeBytes = FileLimits().maxBytes + 1
            override suspend fun readBytes(): ByteArray {
                read = true
                return wav
            }
        }
        assertIs<MediaError.FileTooLarge>(import()(editable, huge, null, visible, InkColor.Black).exceptionOrNull())
        assertFalse(huge.read)
    }

    @Test
    fun `a sound's measured length is stored on its card`() = runTest {
        val probe = SoundProbe { _, type -> if (type == MediaType.Wav) 190_000 else null }
        val item = assertIs<SoundItem>(import(sounds = probe)(editable, InMemoryMediaSource("a.wav", wav), null, visible, InkColor.Blue).getOrThrow().item)
        assertEquals(190_000L, item.durationMillis)
    }

    @Test
    fun `a sound whose length cannot be read is still imported without one`() = runTest {
        val unknown = assertIs<SoundItem>(import()(editable, InMemoryMediaSource("a.wav", wav), null, visible, InkColor.Blue).getOrThrow().item)
        assertEquals(null, unknown.durationMillis)
        val absurd = SoundProbe { _, _ -> Long.MAX_VALUE }
        val clamped = assertIs<SoundItem>(import(sounds = absurd)(editable, InMemoryMediaSource("b.wav", wav + 1), null, visible, InkColor.Blue).getOrThrow().item)
        assertEquals(null, clamped.durationMillis)
    }
}
