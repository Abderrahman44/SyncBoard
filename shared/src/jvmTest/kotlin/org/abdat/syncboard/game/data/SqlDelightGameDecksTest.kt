package org.abdat.syncboard.game.data

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.abdat.syncboard.board.data.SqlDelightAssetStore
import org.abdat.syncboard.game.application.ActiveGame
import org.abdat.syncboard.game.domain.DeckError
import org.abdat.syncboard.game.domain.GameObject
import org.abdat.syncboard.kernel.AssetId
import org.abdat.syncboard.session.domain.ObjectPicture
import org.abdat.syncboard.storage.SyncBoardDatabase
import org.abdat.syncboard.storage.inMemoryDriver
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo

class SqlDelightGameDecksTest {

    private fun testDb(): SyncBoardDatabase = SyncBoardDatabase(inMemoryDriver())

    private fun noise(width: Int, height: Int, format: EncodedImageFormat = EncodedImageFormat.JPEG): ByteArray {
        val random = Random(42)
        val pixels = ByteArray(width * height * 4) { i ->
            if (i % 4 == 3) 0xFF.toByte() else random.nextInt(256).toByte()
        }
        val info = ImageInfo.makeN32(width, height, ColorAlphaType.OPAQUE)
        val bitmap = Bitmap().apply { allocPixels(info); installPixels(pixels) }
        return Image.makeFromBitmap(bitmap).encodeToData(format, 90)!!.bytes
    }

    @Test
    fun `deck survives a restart`() = runTest {
        val driver = inMemoryDriver()
        val db1 = SyncBoardDatabase(driver)
        val assetStore1 = SqlDelightAssetStore(db1, now = { 0L })
        val decks1 = SqlDelightGameDecks(db1, assetStore1)

        val created = decks1.create(
            name = "Lab tools",
            objects = listOf(
                GameObject("microscope", aliases = listOf("scope"), picture = ObjectPicture.Emoji("🔬")),
                GameObject("telescope", picture = ObjectPicture.Emoji("🔭")),
            ),
        ).getOrThrow()

        // Simulate restart by creating a new store instance over the same driver
        val db2 = SyncBoardDatabase(driver)
        val assetStore2 = SqlDelightAssetStore(db2, now = { 0L })
        val decks2 = SqlDelightGameDecks(db2, assetStore2)

        val loaded = decks2.getDeck(created.id)
        assertNotNull(loaded)
        assertEquals("Lab tools", loaded.name)
        assertEquals(2, loaded.objects.size)
        assertEquals("microscope", loaded.objects[0].name)
        assertEquals(listOf("scope"), loaded.objects[0].aliases)
        assertEquals(ObjectPicture.Emoji("🔬"), loaded.objects[0].picture)
        assertEquals("telescope", loaded.objects[1].name)
        assertEquals(ObjectPicture.Emoji("🔭"), loaded.objects[1].picture)

        val summaries = decks2.observeDecks().first()
        val customSummary = summaries.firstOrNull { it.id == created.id }
        assertNotNull(customSummary)
        assertEquals("Lab tools", customSummary.name)
        assertEquals(2, customSummary.objectCount)
        assertFalse(customSummary.isBuiltIn)
    }

    @Test
    fun `large photo is scaled down to 512px`() = runTest {
        val db = testDb()
        val assetStore = SqlDelightAssetStore(db, now = { 0L })
        val decks = SqlDelightGameDecks(db, assetStore)

        val largePhoto = noise(4032, 3024)
        val hash = decks.importImage(largePhoto).getOrThrow()

        val asset = assetStore.get(AssetId.parse(hash)!!)
        assertNotNull(asset)
        val decoded = Image.makeFromEncoded(asset.bytes)
        assertTrue(maxOf(decoded.width, decoded.height) <= 512)
    }

    @Test
    fun `delete during a game is refused`() = runTest {
        val db = testDb()
        val assetStore = SqlDelightAssetStore(db, now = { 0L })
        val activeGame = ActiveGame()
        val decks = SqlDelightGameDecks(db, assetStore, activeGame = activeGame)

        val deck = decks.create(
            name = "Space",
            objects = listOf(
                GameObject("rocket", picture = ObjectPicture.Emoji("🚀")),
                GameObject("planet", picture = ObjectPicture.Emoji("🪐")),
            ),
        ).getOrThrow()

        // Select deck in lobby
        activeGame.setLobbyDeck(deck.id)
        val deleteInLobby = decks.delete(deck.id)
        assertTrue(deleteInLobby.isFailure)
        assertTrue(deleteInLobby.exceptionOrNull() is DeckError.DeckInUse)
        assertNotNull(decks.getDeck(deck.id))

        // In running game
        activeGame.setLobbyDeck(null)
        activeGame.setGame(
            ActiveGame.Status(
                deckId = deck.id,
                phase = "playing",
                round = 1,
                totalRounds = 3,
                drawer = "p1",
                drawerName = "Alice",
                hint = "___",
            ),
        )
        val deleteInGame = decks.delete(deck.id)
        assertTrue(deleteInGame.isFailure)
        assertTrue(deleteInGame.exceptionOrNull() is DeckError.DeckInUse)

        // Clear active game
        activeGame.clearGame()
        val deleteSuccess = decks.delete(deck.id)
        assertTrue(deleteSuccess.isSuccess)
        assertNull(decks.getDeck(deck.id))
    }

    @Test
    fun `all or nothing on invalid batch`() = runTest {
        val db = testDb()
        val assetStore = SqlDelightAssetStore(db, now = { 0L })
        val decks = SqlDelightGameDecks(db, assetStore)

        // Invalid object (invalid emoji text)
        val result = decks.create(
            name = "Animals",
            objects = listOf(
                GameObject("cat", picture = ObjectPicture.Emoji("🐱")),
                GameObject("dog", picture = ObjectPicture.Emoji("word")), // invalid emoji
            ),
        )
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is DeckError.InvalidEmoji)

        val decksList = decks.observeDecks().first().filterNot { it.isBuiltIn }
        assertEquals(0, decksList.size)
    }

    @Test
    fun `modifying or deleting built in decks is refused`() = runTest {
        val db = testDb()
        val assetStore = SqlDelightAssetStore(db, now = { 0L })
        val decks = SqlDelightGameDecks(db, assetStore)

        val deleteRes = decks.delete("builtin-en")
        assertTrue(deleteRes.isFailure)
        assertTrue(deleteRes.exceptionOrNull() is DeckError.BuiltInImmutable)

        val addRes = decks.addObjects("builtin-fr", listOf(GameObject("test")))
        assertTrue(addRes.isFailure)
        assertTrue(addRes.exceptionOrNull() is DeckError.BuiltInImmutable)

        val removeRes = decks.removeObjects("builtin-ar", setOf("apple"))
        assertTrue(removeRes.isFailure)
        assertTrue(removeRes.exceptionOrNull() is DeckError.BuiltInImmutable)
    }

    @Test
    fun `remove objects by key`() = runTest {
        val db = testDb()
        val assetStore = SqlDelightAssetStore(db, now = { 0L })
        val decks = SqlDelightGameDecks(db, assetStore)

        val deck = decks.create(
            name = "Vehicles",
            objects = listOf(
                GameObject("car", aliases = listOf("automobile")),
                GameObject("bike"),
                GameObject("plane"),
            ),
        ).getOrThrow()

        // Remove car via alias "automobile"
        val updated = decks.removeObjects(deck.id, setOf("automobile")).getOrThrow()
        assertEquals(2, updated.objects.size)
        assertEquals(listOf("bike", "plane"), updated.objects.map { it.name })

        // Removing all remaining objects is refused
        val removeAll = decks.removeObjects(deck.id, setOf("bike", "plane"))
        assertTrue(removeAll.isFailure)
        assertTrue(removeAll.exceptionOrNull() is DeckError.InvalidObjectCount)
    }
}
