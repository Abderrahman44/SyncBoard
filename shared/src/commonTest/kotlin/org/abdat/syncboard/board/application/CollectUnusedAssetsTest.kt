package org.abdat.syncboard.board.application

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.abdat.syncboard.board.data.InMemoryAssetStore
import org.abdat.syncboard.board.data.InMemoryBoardRepository
import org.abdat.syncboard.board.domain.BoardTitle
import org.abdat.syncboard.board.domain.ImageItem
import org.abdat.syncboard.board.domain.MediaType
import org.abdat.syncboard.kernel.Bounds
import org.abdat.syncboard.kernel.ItemId

class CollectUnusedAssetsTest {

    private val boards = InMemoryBoardRepository(now = { 0L }, seed = false)
    private val assets = InMemoryAssetStore()
    private val collect = CollectUnusedAssetsUseCase(boards, boards, assets)
    private val box = Bounds(0f, 0f, 50f, 50f)

    private fun title(raw: String) = BoardTitle.parse(raw).getOrThrow()

    @Test
    fun `only assets no board uses are deleted`() = runTest {
        val used = assets.put(byteArrayOf(1), MediaType.Png)
        val unused = assets.put(byteArrayOf(2), MediaType.Png)
        boards.importBoard(title("Uses one"), listOf(ImageItem(ItemId("i"), used, box)))
        assertEquals(1, collect())
        assertTrue(assets.has(used))
        assertFalse(assets.has(unused))
    }

    @Test
    fun `deleting the last board that uses an asset deletes the asset`() = runTest {
        val shared = assets.put(byteArrayOf(1), MediaType.Png)
        val only = assets.put(byteArrayOf(2), MediaType.Png)
        val a = boards.importBoard(title("A"), listOf(ImageItem(ItemId("i"), shared, box), ImageItem(ItemId("j"), only, box)))
        boards.importBoard(title("B"), listOf(ImageItem(ItemId("k"), shared, box)))
        DeleteBoardUseCase(boards, collect)(a)
        assertTrue(assets.has(shared))
        assertFalse(assets.has(only))
    }

    @Test
    fun `undo after deleting a picture still finds its asset`() = runTest {
        val asset = assets.put(byteArrayOf(1), MediaType.Png)
        val board = boards.createBoard(title("Lesson"))
        val context = EditContext(board, canEdit = true)
        val added = AddItemUseCase(boards, assets = assets)(context) { ImageItem(it, asset, box) }.getOrThrow()
        val removed = DeleteItemUseCase(boards)(context, added.item.id).getOrThrow()!!
        // Nothing collects while the board is open; undo restores the picture and its asset is there.
        ApplyEditUseCase(boards).undo(context, removed)
        assertEquals(listOf(added.item), boards.observeBoard(board).first().items)
        assertTrue(assets.has(asset))
    }

    @Test
    fun `deck picture survives`() = runTest {
        val boardAsset = assets.put(byteArrayOf(1), MediaType.Png)
        val deckAsset = assets.put(byteArrayOf(2), MediaType.Png)
        val unused = assets.put(byteArrayOf(3), MediaType.Png)

        boards.importBoard(title("Board"), listOf(ImageItem(ItemId("i"), boardAsset, box)))
        val deckAssets = DeckAssets { setOf(deckAsset) }
        val collectWithDecks = CollectUnusedAssetsUseCase(boards, boards, assets, deckAssets)

        assertEquals(1, collectWithDecks())
        assertTrue(assets.has(boardAsset))
        assertTrue(assets.has(deckAsset))
        assertFalse(assets.has(unused))
    }

    @Test
    fun `picture of a removed object`() = runTest {
        val deckAsset = assets.put(byteArrayOf(10), MediaType.Png)
        var referencedByDecks = setOf(deckAsset)
        val deckAssets = DeckAssets { referencedByDecks }
        val collectWithDecks = CollectUnusedAssetsUseCase(boards, boards, assets, deckAssets)

        // While object is in deck picture survives
        assertEquals(0, collectWithDecks())
        assertTrue(assets.has(deckAsset))

        // Object is removed from deck
        referencedByDecks = emptySet()
        assertEquals(1, collectWithDecks())
        assertFalse(assets.has(deckAsset))
    }
}
