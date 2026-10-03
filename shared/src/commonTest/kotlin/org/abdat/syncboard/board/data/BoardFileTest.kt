package org.abdat.syncboard.board.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.abdat.syncboard.board.application.BoardFileSource
import org.abdat.syncboard.board.application.ExportBoardUseCase
import org.abdat.syncboard.board.application.ImportBoardUseCase
import org.abdat.syncboard.board.domain.BoardFile
import org.abdat.syncboard.board.domain.BoardFileError
import org.abdat.syncboard.board.domain.BoardTitle
import org.abdat.syncboard.board.domain.FileLimits
import org.abdat.syncboard.board.domain.FreehandStroke
import org.abdat.syncboard.board.domain.StrokeWidth
import org.abdat.syncboard.kernel.InkColor
import org.abdat.syncboard.kernel.ItemId
import org.abdat.syncboard.kernel.Point

class BoardFileTest {

    private val codec = JsonBoardFileCodec()
    private val library = InMemoryBoardRepository(now = { 0L }, seed = false)
    private val import = ImportBoardUseCase(codec, library)

    private fun title(raw: String) = BoardTitle.parse(raw).getOrThrow()

    private fun stroke(id: String) = FreehandStroke(ItemId(id), listOf(Point(1f, 2f), Point(3f, 4f)), InkColor.Blue, StrokeWidth.Medium)

    /** A picked file; records whether its bytes were ever read. */
    private class Source(private val bytes: ByteArray, override val sizeBytes: Long = bytes.size.toLong()) : BoardFileSource {
        var wasRead = false
        override suspend fun readBytes(): ByteArray {
            wasRead = true
            return bytes
        }
    }

    private fun source(json: String) = Source(json.encodeToByteArray())

    private fun file(items: String = "[]", version: Int = 1, format: String = "syncboard", title: String = "T") =
        """{"format":"$format","schemaVersion":$version,"title":"$title","items":$items}"""

    private fun failureOf(json: String) = codec.import(json.encodeToByteArray()).exceptionOrNull()

    @Test
    fun `a board survives export and import`() = runTest {
        val demo = DemoContent.boards(0L).first()
        val bytes = codec.export(BoardFile(demo.title, demo.items))
        assertEquals(BoardFile(demo.title, demo.items), codec.import(bytes).getOrThrow())
    }

    @Test
    fun `an over-size file is refused without being read`() = runTest {
        val huge = Source(ByteArray(0), sizeBytes = FileLimits().maxBytes + 1)
        assertIs<BoardFileError.TooLarge>(import(huge).exceptionOrNull())
        assertFalse(huge.wasRead)
    }

    @Test
    fun `a file that grew past the limit after picking is refused`() = runTest {
        val small = ImportBoardUseCase(codec, library, FileLimits(maxBytes = 10))
        assertIs<BoardFileError.TooLarge>(small(Source(ByteArray(11), sizeBytes = 5)).exceptionOrNull())
    }

    @Test
    fun `bytes that are not utf8 are unreadable`() {
        val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0xFF.toByte())
        assertIs<BoardFileError.Unreadable>(codec.import(png).exceptionOrNull())
    }

    @Test
    fun `nesting deeper than 32 is unreadable`() {
        val deep = file(items = "[" + "[".repeat(32) + "]".repeat(32) + "]")
        assertIs<BoardFileError.Unreadable>(failureOf(deep))
        assertTrue(jsonDepthWithin("[" .repeat(32) + "]".repeat(32), 32))
        assertTrue(jsonDepthWithin("""{"a":"[[[[[[[[[[[[[[[[[[[[[[[[[[[[[[[[[[[["}""", 2), "brackets inside strings don't count")
    }

    @Test
    fun `json of another shape or format is unreadable`() {
        assertIs<BoardFileError.Unreadable>(failureOf("""{"hello":"world"}"""))
        assertIs<BoardFileError.Unreadable>(failureOf(file(format = "excalidraw")))
        assertIs<BoardFileError.Unreadable>(failureOf(file().dropLast(3)))
    }

    @Test
    fun `a newer schema version is reported as newer`() {
        assertIs<BoardFileError.NewerVersion>(failureOf(file(version = BOARD_SCHEMA_VERSION.toInt() + 1, items = """[{"type":"hologram"}]""")))
    }

    @Test
    fun `one invalid item fails the whole import`() = runTest {
        val good = """{"type":"stroke","id":"a","points":[0,0],"ink":"Black","width":"Thin","kind":"Pen"}"""
        val bad = good.replace("\"a\"", "\"b\"").replace("Black", "Magenta")
        val before = library.observeBoards().first().size
        assertIs<BoardFileError.InvalidContent>(import(source(file(items = "[$good,$bad]"))).exceptionOrNull())
        assertEquals(before, library.observeBoards().first().size, "nothing is saved")
    }

    @Test
    fun `a file with a five-million-point stroke fails cleanly`() = runTest {
        val points = buildString(20_000_010) {
            append('[')
            repeat(10_000_000) { if (it > 0) append(','); append('0') }
            append(']')
        }
        val stroke = """{"type":"stroke","id":"big","points":$points,"ink":"Black","width":"Thin","kind":"Pen"}"""
        val json = file(items = "[$stroke]")
        assertTrue(json.length < FileLimits().maxBytes)
        assertIs<BoardFileError.InvalidContent>(import(source(json)).exceptionOrNull())
        assertTrue(library.observeBoards().first().isEmpty())
    }

    @Test
    fun `too many items are invalid`() {
        val small = JsonBoardFileCodec(limits = org.abdat.syncboard.board.domain.BoardLimits(maxItems = 1))
        val bytes = codec.export(BoardFile(title("T"), listOf(stroke("a"), stroke("b"))))
        assertIs<BoardFileError.InvalidContent>(small.import(bytes).exceptionOrNull())
    }

    @Test
    fun `an invalid title falls back to untitled`() {
        assertEquals(BoardTitle.UNTITLED, codec.import(file(title = "two\\nlines").encodeToByteArray()).getOrThrow().title)
    }

    @Test
    fun `importing twice makes two boards with fresh ids`() = runTest {
        val bytes = codec.export(BoardFile(title("Shared"), listOf(stroke("dup"), stroke("dup"))))
        val first = import(Source(bytes)).getOrThrow()
        val second = import(Source(bytes)).getOrThrow()
        assertNotEquals(first, second)
        val ids = library.observeBoard(first).first().items.map { it.id }
        assertEquals(2, ids.toSet().size)
        assertTrue(ids.none { it.value == "dup" })
    }

    @Test
    fun `export includes unsaved edits and a safe file name`() = runTest {
        val id = library.createBoard(title("Solids & volumes"))
        library.upsert(id, stroke("latest"))
        val exported = ExportBoardUseCase(codec, library)(id)!!
        assertEquals("Solids _ volumes.syncboard", exported.fileName)
        assertEquals(listOf("latest"), codec.import(exported.bytes).getOrThrow().items.map { it.id.value })
    }

    @Test
    fun `a utf8 byte order mark is accepted`() {
        val bytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + file().encodeToByteArray()
        assertTrue(codec.import(bytes).isSuccess)
    }
}
