package org.abdat.syncboard.board.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MediaSnifferTest {

    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }
    private fun padded(head: ByteArray) = head + ByteArray(32)
    private fun riff(form: String) = padded("RIFF".encodeToByteArray() + bytes(0x24, 0, 0, 0) + form.encodeToByteArray())

    @Test
    fun `images are recognised by their headers`() {
        assertEquals(MediaType.Png, MediaSniffer.sniff(padded(bytes(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))))
        assertEquals(MediaType.Jpeg, MediaSniffer.sniff(padded(bytes(0xFF, 0xD8, 0xFF, 0xE0))))
        assertEquals(MediaType.Gif, MediaSniffer.sniff(padded("GIF89a".encodeToByteArray())))
        assertEquals(MediaType.WebP, MediaSniffer.sniff(riff("WEBP")))
        assertEquals(MediaType.Bmp, MediaSniffer.sniff(padded("BM".encodeToByteArray())))
    }

    @Test
    fun `sounds are recognised by their headers`() {
        assertEquals(MediaType.Wav, MediaSniffer.sniff(riff("WAVE")))
        assertEquals(MediaType.Mpeg, MediaSniffer.sniff(padded("ID3".encodeToByteArray() + bytes(4, 0))))
        // MPEG-1 Layer III frame sync, as in an MP3 without an ID3 tag.
        assertEquals(MediaType.Mpeg, MediaSniffer.sniff(padded(bytes(0xFF, 0xFB, 0x90, 0x64))))
    }

    @Test
    fun `other bytes are not media`() {
        assertNull(MediaSniffer.sniff(ByteArray(0)))
        assertNull(MediaSniffer.sniff("%PDF-1.7".encodeToByteArray()))
        assertNull(MediaSniffer.sniff(riff("AVI ")))
        // A reserved MPEG version is not a frame.
        assertNull(MediaSniffer.sniff(padded(bytes(0xFF, 0xEA))))
        assertNull(MediaSniffer.sniff("BM".encodeToByteArray()))
    }

    @Test
    fun `only png jpeg mp3 and wav are stored as they are`() {
        assertEquals(setOf(MediaType.Png, MediaType.Jpeg, MediaType.Mpeg, MediaType.Wav), MediaType.entries.filter { it.isStored }.toSet())
        assertEquals(MediaType.Wav, MediaType.ofMime("audio/wav"))
    }
}
