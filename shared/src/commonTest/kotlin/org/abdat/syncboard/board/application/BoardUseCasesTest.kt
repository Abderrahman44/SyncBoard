package org.abdat.syncboard.board.application

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.abdat.syncboard.kernel.AssetId
import org.abdat.syncboard.board.domain.SoundItem
import org.abdat.syncboard.board.domain.MediaType
import org.abdat.syncboard.board.domain.ImageItem
import org.abdat.syncboard.board.domain.AssetLimits
import org.abdat.syncboard.board.data.InMemoryAssetStore
import org.abdat.syncboard.board.data.InMemoryBoardRepository
import org.abdat.syncboard.board.domain.BoardEdit
import org.abdat.syncboard.board.domain.BoardError
import org.abdat.syncboard.board.domain.BoardLimits
import org.abdat.syncboard.board.domain.CanvasItem
import org.abdat.syncboard.board.domain.FreehandStroke
import org.abdat.syncboard.board.domain.FunctionGraph
import org.abdat.syncboard.board.domain.GraphCurve
import org.abdat.syncboard.board.domain.GraphViewport
import org.abdat.syncboard.board.domain.StrokeWidth
import org.abdat.syncboard.board.domain.TextItem
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.Bounds
import org.abdat.syncboard.kernel.InkColor
import org.abdat.syncboard.kernel.ItemId
import org.abdat.syncboard.kernel.Point

class BoardUseCasesTest {

    private val boards = InMemoryBoardRepository(now = { 0L }, seed = false)
    private val board = BoardId("test")
    private val editable = EditContext(board, canEdit = true)
    private val readOnly = EditContext(board, canEdit = false)
    private val addItem = AddItemUseCase(boards)

    private fun label(id: ItemId, x: Float) = TextItem(id, "t", Bounds(x, 0f, x + 10f, 10f), InkColor.Black)

    private suspend fun items(): List<CanvasItem> = boards.observeBoard(board).first().items

    private suspend fun add(x: Float): CanvasItem = addItem(editable) { label(it, x) }.getOrThrow().item

    @Test
    fun `read-only students cannot add items`() = runTest {
        val error = addItem(readOnly) { label(it, 0f) }.exceptionOrNull()
        assertIs<BoardError.ReadOnly>(error)
        assertTrue(items().isEmpty())
    }

    @Test
    fun `a stroke with too many points is refused`() = runTest {
        val error = addItem(editable) { id ->
            FreehandStroke(id, List(20_001) { Point(it.toFloat(), 0f) }, InkColor.Black, StrokeWidth.Medium)
        }.exceptionOrNull()
        assertEquals(BoardError.TooLarge.Limit.StrokePoints, assertIs<BoardError.TooLarge>(error).limit)
        assertTrue(items().isEmpty())
    }

    @Test
    fun `a full board refuses new items`() = runTest {
        val small = AddItemUseCase(boards, BoardLimits(maxItems = 3))
        repeat(3) { i -> small(editable) { label(it, i * 20f) }.getOrThrow() }
        val error = small(editable) { label(it, 100f) }.exceptionOrNull()
        assertEquals(BoardError.TooLarge.Limit.Items, assertIs<BoardError.TooLarge>(error).limit)
        assertEquals(3, items().size)
    }

    // region Media (domain-limits spec)

    private val assets = InMemoryAssetStore()
    private val mediaLimits = AssetLimits(maxBoardAssetBytes = 1_000)
    private val addMedia = AddItemUseCase(boards, assets = assets, assetLimits = mediaLimits)
    private val box = Bounds(0f, 0f, 100f, 100f)

    private suspend fun stored(size: Int, seed: Byte) = assets.put(ByteArray(size) { seed }, MediaType.Png)

    @Test
    fun `a picture whose asset is stored is added`() = runTest {
        val asset = stored(400, 1)
        val added = addMedia(editable) { ImageItem(it, asset, box) }.getOrThrow()
        assertEquals(listOf(added.item), items())
    }

    @Test
    fun `a picture whose asset is missing is refused`() = runTest {
        val missing = AssetId.of(byteArrayOf(42))
        assertIs<BoardError.MissingAsset>(addMedia(editable) { ImageItem(it, missing, box) }.exceptionOrNull())
        // Without an asset store, no media item can be added at all.
        assertIs<BoardError.MissingAsset>(addItem(editable) { ImageItem(it, missing, box) }.exceptionOrNull())
        assertTrue(items().isEmpty())
    }

    @Test
    fun `media past the board budget is refused but a duplicate is free`() = runTest {
        val first = stored(600, 1)
        val second = stored(600, 2)
        addMedia(editable) { ImageItem(it, first, box) }.getOrThrow()
        val error = addMedia(editable) { SoundItem(it, second, "clip", box, InkColor.Blue) }.exceptionOrNull()
        assertEquals(BoardError.TooLarge.Limit.BoardAssets, assertIs<BoardError.TooLarge>(error).limit)
        addMedia(editable) { ImageItem(it, first, box.translate(10f, 10f)) }.getOrThrow()
        assertEquals(2, items().size)
    }

    // endregion

    @Test
    fun `updating an item to a non-finite position is refused`() = runTest {
        val item = add(0f) as TextItem
        val moved = item.copy(bounds = Bounds(Float.NaN, 0f, 10f, 10f))
        val error = UpdateItemUseCase(boards)(editable, moved).exceptionOrNull()
        assertEquals(BoardError.TooLarge.Limit.Coordinates, assertIs<BoardError.TooLarge>(error).limit)
        assertEquals(listOf<CanvasItem>(item), items())
    }

    @Test
    fun `updating an item that is gone does not bring it back`() = runTest {
        val item = add(0f)
        boards.remove(board, item.id) // someone else deleted it mid-drag
        UpdateItemUseCase(boards)(editable, item.translate(5f, 0f)).getOrThrow()
        assertTrue(items().isEmpty())
    }

    @Test
    fun `a graph with seven curves is refused`() = runTest {
        val error = addItem(editable) { id ->
            FunctionGraph(id, List(7) { GraphCurve("x", InkColor.Blue) }, GraphViewport(), Bounds(0f, 0f, 100f, 100f))
        }.exceptionOrNull()
        assertEquals(BoardError.TooLarge.Limit.GraphCurves, assertIs<BoardError.TooLarge>(error).limit)
        assertTrue(items().isEmpty())
    }

    @Test
    fun `read-only wins over size limits`() = runTest {
        val error = addItem(readOnly) { id -> TextItem(id, "a".repeat(10_001), Bounds(0f, 0f, 1f, 1f), InkColor.Black) }.exceptionOrNull()
        assertIs<BoardError.ReadOnly>(error)
    }

    @Test
    fun `adding assigns a repository id`() = runTest {
        val item = addItem(editable) { label(it, 0f) }.getOrThrow().item
        assertNotEquals("", item.id.value)
        assertEquals(listOf(item), items())
    }

    @Test
    fun `delete reports the removed item and its index`() = runTest {
        add(0f)
        val second = add(20f)
        add(40f)
        val removed = DeleteItemUseCase(boards)(editable, second.id).getOrThrow()
        assertEquals(BoardEdit.Removed(second, 1), removed)
        assertEquals(2, items().size)
    }

    @Test
    fun `the eraser removes every touched item as one batch`() = runTest {
        val a = add(0f)
        val b = add(20f)
        val c = add(100f)
        val batch = EraseItemsUseCase(boards)(editable, items(), listOf(Point(5f, 5f), Point(25f, 5f)), radius = 1f).getOrThrow()
        assertEquals(BoardEdit.Batch(listOf(BoardEdit.Removed(a, 0), BoardEdit.Removed(b, 0))), batch)
        assertEquals(listOf(c), items())
    }

    @Test
    fun `undo and redo an added item`() = runTest {
        val edit = addItem(editable) { label(it, 0f) }.getOrThrow()
        val apply = ApplyEditUseCase(boards)
        apply.undo(editable, edit)
        assertTrue(items().isEmpty())
        apply.redo(editable, edit)
        assertEquals(listOf(edit.item), items())
    }

    @Test
    fun `undo a removal restores the item at its index`() = runTest {
        val a = add(0f)
        val b = add(20f)
        val c = add(40f)
        val edit = DeleteItemUseCase(boards)(editable, b.id).getOrThrow()!!
        val apply = ApplyEditUseCase(boards)
        apply.undo(editable, edit)
        assertEquals(listOf(a, b, c), items())
        apply.redo(editable, edit)
        assertEquals(listOf(a, c), items())
    }

    @Test
    fun `undo and redo a change`() = runTest {
        val before = add(0f)
        val after = before.translate(50f, 0f)
        UpdateItemUseCase(boards)(editable, after).getOrThrow()
        val edit = BoardEdit.Changed(before, after)
        val apply = ApplyEditUseCase(boards)
        apply.undo(editable, edit)
        assertEquals(listOf(before), items())
        apply.redo(editable, edit)
        assertEquals(listOf(after), items())
    }

    @Test
    fun `undo an eraser batch restores the original order`() = runTest {
        val a = add(0f)
        val b = add(20f)
        val c = add(40f)
        val batch = EraseItemsUseCase(boards)(editable, items(), listOf(Point(5f, 5f), Point(45f, 5f)), 1f).getOrThrow()!!
        assertEquals(listOf(b), items())
        ApplyEditUseCase(boards).undo(editable, batch)
        assertEquals(listOf(a, b, c), items())
    }

    @Test
    fun `duplicate offsets the copy by 24`() = runTest {
        val original = add(0f)
        val copy = DuplicateItemUseCase(addItem)(editable, original).getOrThrow().item
        assertNotEquals(original.id, copy.id)
        assertEquals(original.bounds.translate(24f, 24f), copy.bounds)
    }
}
