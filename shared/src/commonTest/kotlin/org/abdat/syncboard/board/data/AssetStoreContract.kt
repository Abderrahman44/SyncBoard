package org.abdat.syncboard.board.data

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import org.abdat.syncboard.board.application.AssetStore
import org.abdat.syncboard.board.domain.MediaType
import org.abdat.syncboard.kernel.AssetId

/** Behavior every [AssetStore] adapter must share. Run by the in-memory and SQLDelight stores. */
abstract class AssetStoreContract {

    /** A fresh, empty store. */
    abstract fun store(): AssetStore

    private val png = byteArrayOf(1, 2, 3)
    private val wav = byteArrayOf(4, 5, 6, 7)

    @Test
    fun `an asset is stored under the hash of its bytes`() = runTest {
        val store = store()
        val id = store.put(png, MediaType.Png)
        assertEquals(AssetId.of(png), id)
        val asset = store.get(id)!!
        assertContentEquals(png, asset.bytes)
        assertEquals(MediaType.Png, asset.type)
        assertEquals(3L, asset.size)
        assertTrue(store.has(id))
    }

    @Test
    fun `storing the same bytes twice keeps one asset`() = runTest {
        val store = store()
        assertEquals(store.put(png, MediaType.Png), store.put(png.copyOf(), MediaType.Png))
        assertEquals(mapOf(AssetId.of(png) to 3L), store.sizes(setOf(AssetId.of(png))))
    }

    @Test
    fun `absent assets read as null and are left out of sizes`() = runTest {
        val store = store()
        val absent = AssetId.of(byteArrayOf(9))
        assertNull(store.get(absent))
        assertFalse(store.has(absent))
        store.put(wav, MediaType.Wav)
        assertEquals(mapOf(AssetId.of(wav) to 4L), store.sizes(setOf(absent, AssetId.of(wav))))
    }

    @Test
    fun `retainOnly deletes exactly the unreferenced assets`() = runTest {
        val store = store()
        val kept = store.put(png, MediaType.Png)
        val dropped = store.put(wav, MediaType.Wav)
        assertEquals(1, store.retainOnly(setOf(kept)))
        assertTrue(store.has(kept))
        assertFalse(store.has(dropped))
        assertEquals(0, store.retainOnly(setOf(kept)))
    }

    @Test
    fun `only stored media types are accepted`() = runTest {
        assertFailsWith<IllegalArgumentException> { store().put(png, MediaType.Gif) }
    }
}

class InMemoryAssetStoreTest : AssetStoreContract() {
    override fun store(): AssetStore = InMemoryAssetStore()
}
