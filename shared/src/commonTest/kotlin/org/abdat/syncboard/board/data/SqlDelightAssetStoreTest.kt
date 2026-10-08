package org.abdat.syncboard.board.data

import kotlin.test.Test
import kotlin.test.assertNull
import kotlinx.coroutines.test.runTest
import org.abdat.syncboard.board.application.AssetStore
import org.abdat.syncboard.board.domain.MediaType
import org.abdat.syncboard.storage.createDatabase
import org.abdat.syncboard.storage.inMemoryDriver

class SqlDelightAssetStoreTest : AssetStoreContract() {

    override fun store(): AssetStore = SqlDelightAssetStore(createDatabase(inMemoryDriver()), now = { 0L })

    @Test
    fun `a row whose bytes no longer match its hash reads as missing`() = runTest {
        val db = createDatabase(inMemoryDriver())
        val store = SqlDelightAssetStore(db, now = { 0L })
        val id = store.put(byteArrayOf(1, 2, 3), MediaType.Png)
        db.assetQueries.delete(id.value)
        db.assetQueries.insertIfAbsent(id.value, MediaType.Png.mime, byteArrayOf(6, 6, 6), 3, 0)
        assertNull(store.get(id))
    }
}
