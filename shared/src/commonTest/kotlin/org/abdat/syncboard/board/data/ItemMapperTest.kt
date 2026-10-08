package org.abdat.syncboard.board.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import org.abdat.syncboard.board.domain.BoardError
import org.abdat.syncboard.board.domain.BoardLimits
import org.abdat.syncboard.board.domain.CanvasItem
import org.abdat.syncboard.board.domain.FreehandStroke
import org.abdat.syncboard.board.domain.FunctionGraph
import org.abdat.syncboard.board.domain.GraphCurve
import org.abdat.syncboard.board.domain.GraphViewport
import org.abdat.syncboard.board.domain.LatexFormula
import org.abdat.syncboard.board.domain.PenKind
import org.abdat.syncboard.board.domain.ShapeItem
import org.abdat.syncboard.board.domain.ShapeKind
import org.abdat.syncboard.board.domain.StrokeWidth
import org.abdat.syncboard.board.domain.TextItem
import org.abdat.syncboard.kernel.AssetId
import org.abdat.syncboard.board.domain.SoundItem
import org.abdat.syncboard.board.domain.ImageItem
import org.abdat.syncboard.board.data.StorageError.Corrupt.Reason
import org.abdat.syncboard.kernel.Bounds
import org.abdat.syncboard.kernel.InkColor
import org.abdat.syncboard.kernel.ItemId
import org.abdat.syncboard.kernel.Point

class ItemMapperTest {

    private val mapper = ItemMapper()

    private val id = ItemId("3f2b8c1e-0d4a-4e7b-9a51-2c6f0e8d1b7a")
    private val box = Bounds(10f, 20f, 110f, 70f)
    private val asset = AssetId.of("picture".encodeToByteArray())

    private val samples: List<CanvasItem> = buildList {
        add(FreehandStroke(id, listOf(Point(0f, 0f), Point(1.5f, -2.25f), Point(1e7f, -1e7f)), InkColor.Red, StrokeWidth.Bold, PenKind.Highlighter))
        ShapeKind.entries.forEach { add(ShapeItem(id, it, Point(-5f, 3f), Point(40f, 80f), InkColor.Blue, StrokeWidth.Thin)) }
        add(TextItem(id, "Line one\nLine two — ünïcödé ∫", box, InkColor.Green))
        add(TextItem(id, "sized", box, InkColor.Black, fontSize = 36f))
        add(ImageItem(id, asset, box))
        add(SoundItem(id, asset, "Lecture intro", box, InkColor.Blue))
        add(SoundItem(id, asset, "Timed", box, InkColor.Red, durationMillis = 190_000))
        add(LatexFormula(id, "\\frac{a^2}{\\sqrt{b}}", box, InkColor.Purple))
        add(FunctionGraph(id, listOf(GraphCurve("sin(x)", InkColor.Amber), GraphCurve("x^2/4", InkColor.Black)), GraphViewport(-3.5, 3.5, -1.0, 2.0), box))
    }

    private fun roundTrip(item: CanvasItem): CanvasItem {
        val encoded = mapper.encode(item)
        return mapper.decode(encoded.type, encoded.json).getOrThrow()
    }

    private fun failure(type: String, json: String): Throwable =
        mapper.decode(type, json).exceptionOrNull() ?: error("expected a failure")

    private fun stroke(points: String = "[0,0,1,1]", id: String = "a-1", ink: String = "Black") =
        """{"type":"stroke","id":"$id","points":$points,"ink":"$ink","width":"Thin","kind":"Pen"}"""

    @Test
    fun `every item type and shape kind survives a round trip`() {
        samples.forEach { assertEquals(it, roundTrip(it)) }
    }

    @Test
    fun `the type column matches the json discriminator`() {
        samples.forEach { item ->
            val encoded = mapper.encode(item)
            assertTrue(encoded.json.contains("\"type\":\"${encoded.type}\""), encoded.type)
        }
    }

    @Test
    fun `demo ids and uuids are valid ids`() {
        assertTrue(mapper.isValidId("calculus-3"))
        assertTrue(mapper.isValidId(id.value))
        assertTrue(mapper.isValidId("a".repeat(64)))
    }

    @Test
    fun `bad ids are refused`() {
        listOf("", "a".repeat(65), "a b", "a/b", "é", "a\u0000").forEach { bad ->
            val error = failure("stroke", stroke(id = bad.replace("\u0000", "\\u0000")))
            assertEquals(Reason.Id, assertIs<StorageError.Corrupt>(error).reason, bad)
        }
    }

    @Test
    fun `an odd or empty point array is refused`() {
        assertEquals(Reason.Geometry, assertIs<StorageError.Corrupt>(failure("stroke", stroke(points = "[0,0,1]"))).reason)
        assertEquals(Reason.Geometry, assertIs<StorageError.Corrupt>(failure("stroke", stroke(points = "[]"))).reason)
    }

    @Test
    fun `an unknown enum name is refused`() {
        assertEquals(Reason.Enum, assertIs<StorageError.Corrupt>(failure("stroke", stroke(ink = "Magenta"))).reason)
    }

    @Test
    fun `an unknown or mismatched type is refused`() {
        assertEquals(Reason.Type, assertIs<StorageError.Corrupt>(failure("blob", stroke())).reason)
        assertEquals(Reason.Type, assertIs<StorageError.Corrupt>(failure("shape", stroke())).reason)
        assertEquals(Reason.Syntax, assertIs<StorageError.Corrupt>(failure("stroke", stroke().replace("\"stroke\"", "\"blob\""))).reason)
    }

    @Test
    fun `truncated json and NaN are refused as syntax`() {
        assertEquals(Reason.Syntax, assertIs<StorageError.Corrupt>(failure("stroke", stroke().dropLast(5))).reason)
        assertEquals(Reason.Syntax, assertIs<StorageError.Corrupt>(failure("stroke", stroke(points = "[NaN,0]"))).reason)
    }

    @Test
    fun `too many points are refused before building the stroke`() {
        val small = ItemMapper(BoardLimits(maxPointsPerStroke = 2))
        val error = small.decode("stroke", stroke(points = "[0,0,1,1,2,2]")).exceptionOrNull()
        assertEquals(BoardError.TooLarge.Limit.StrokePoints, assertIs<StorageError.TooLarge>(error).limit)
    }

    @Test
    fun `over-long text and out-of-range coordinates are refused`() {
        val longText = mapper.encode(TextItem(id, "x".repeat(BoardLimits().maxTextLength + 1), box, InkColor.Black))
        assertEquals(BoardError.TooLarge.Limit.TextLength, assertIs<StorageError.TooLarge>(failure(longText.type, longText.json)).limit)
        val far = assertIs<StorageError.TooLarge>(failure("stroke", stroke(points = "[0,0,2e7,0]")))
        assertEquals(BoardError.TooLarge.Limit.Coordinates, far.limit)
    }

    @Test
    fun `inverted bounds and an empty viewport are refused`() {
        val inverted = """{"type":"text","id":"t","text":"hi","bounds":{"left":5,"top":0,"right":1,"bottom":1},"ink":"Black"}"""
        assertEquals(Reason.Geometry, assertIs<StorageError.Corrupt>(failure("text", inverted)).reason)
        val graph = mapper.encode(FunctionGraph(id, emptyList(), GraphViewport(1.0, 1.0, 0.0, 1.0), box))
        assertEquals(Reason.Geometry, assertIs<StorageError.Corrupt>(failure(graph.type, graph.json)).reason)
    }

    @Test
    fun `a row over the size limit is refused without decoding`() {
        val json = stroke().dropLast(1) + ",\"pad\":\"" + "x".repeat(mapper.maxRowBytes) + "\"}"
        assertEquals(null, assertIs<StorageError.TooLarge>(failure("stroke", json)).limit)
    }

    @Test
    fun `a legacy text item without a font decodes with a null font`() {
        val json = """{"type":"text","id":"t-1","text":"old","bounds":{"left":0,"top":0,"right":72,"bottom":32},"ink":"Black"}"""
        val item = assertIs<TextItem>(mapper.decode("text", json).getOrThrow())
        assertEquals(null, item.fontSize)
        assertEquals(false, mapper.encode(item).json.contains("font"))
    }

    @Test
    fun `media items carry only their asset id`() {
        val json = mapper.encode(ImageItem(id, asset, box)).json
        assertEquals(
            """{"type":"image","id":"${id.value}","asset":"${asset.value}","bounds":{"left":10.0,"top":20.0,"right":110.0,"bottom":70.0}}""",
            json,
        )
    }

    @Test
    fun `a sound card from before durations decodes without one and a negative one is refused`() {
        fun sound(extra: String) = """{"type":"sound","id":"s-1","asset":"${asset.value}","title":"t","bounds":{"left":0,"top":0,"right":10,"bottom":10},"ink":"Blue"$extra}"""
        assertEquals(null, assertIs<SoundItem>(mapper.decode("sound", sound("")).getOrThrow()).durationMillis)
        assertEquals(1_500L, assertIs<SoundItem>(mapper.decode("sound", sound(",\"duration\":1500")).getOrThrow()).durationMillis)
        assertIs<StorageError.TooLarge>(failure("sound", sound(",\"duration\":-5")))
    }

    @Test
    fun `a bad asset id is refused`() {
        val json = """{"type":"image","id":"i-1","asset":"../../etc/passwd","bounds":{"left":0,"top":0,"right":10,"bottom":10}}"""
        assertEquals(StorageError.Corrupt.Reason.Asset, assertIs<StorageError.Corrupt>(failure("image", json)).reason)
    }

    @Test
    fun `a sound title must be one clean line within its limit`() {
        fun sound(title: String) = """{"type":"sound","id":"s-1","asset":"${asset.value}","title":"$title","bounds":{"left":0,"top":0,"right":10,"bottom":10},"ink":"Blue"}"""
        assertIs<SoundItem>(mapper.decode("sound", sound("intro")).getOrThrow())
        assertEquals(StorageError.Corrupt.Reason.Text, assertIs<StorageError.Corrupt>(failure("sound", sound("a\\nb"))).reason)
        assertIs<StorageError.TooLarge>(failure("sound", sound("x".repeat(61))))
    }

    @Test
    fun `a text font out of range is refused`() {
        val json = """{"type":"text","id":"t-1","text":"x","bounds":{"left":0,"top":0,"right":72,"bottom":32},"ink":"Black","font":0}"""
        assertEquals(BoardError.TooLarge.Limit.FontSize, assertIs<StorageError.TooLarge>(failure("text", json)).limit)
    }

    @Test
    fun `unknown fields from a newer build are ignored`() {
        val json = stroke().dropLast(1) + ",\"pressure\":[0.5,0.7],\"future\":{\"a\":1}}"
        assertIs<FreehandStroke>(mapper.decode("stroke", json).getOrThrow())
    }

    @Test
    fun `utf8 size counts multi-byte characters`() {
        assertEquals(1, utf8Size("a"))
        assertEquals(2, utf8Size("é"))
        assertEquals(3, utf8Size("∫"))
        assertEquals(4, utf8Size("😀"))
    }
}
