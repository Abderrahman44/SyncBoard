package org.abdat.syncboard.game.application

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.abdat.syncboard.assistant.application.AiGuard
import org.abdat.syncboard.assistant.domain.AiPolicy
import org.abdat.syncboard.board.application.AssetStore
import org.abdat.syncboard.board.application.ImageProcessor
import org.abdat.syncboard.board.application.ProcessedImage
import org.abdat.syncboard.board.data.SqlDelightAssetStore
import org.abdat.syncboard.board.domain.FileLimits
import org.abdat.syncboard.board.domain.MediaType
import org.abdat.syncboard.game.data.SqlDelightGameDecks
import org.abdat.syncboard.game.domain.GameLimits
import org.abdat.syncboard.storage.SyncBoardDatabase
import org.abdat.syncboard.storage.inMemoryDriver

class GameToolsTest {

    private var now = 0L
    private val driver = inMemoryDriver()
    private val db = SyncBoardDatabase(driver)
    private val assetStore: AssetStore = SqlDelightAssetStore(db, now = { now })
    private val imageProcessor = FakeImageProcessor()
    private val activeGame = ActiveGame()
    private val decks = SqlDelightGameDecks(
        db = db,
        assetStore = assetStore,
        imageProcessor = imageProcessor,
        activeGame = activeGame,
        now = { now },
    )
    private val policy = AiPolicy()
    private val guard = AiGuard(policy, now = { now })
    private val fakeFiles = mutableMapOf<String, ByteArray>()
    private val fileReader = FakeLocalFileReader(fakeFiles)
    private val tools = GameTools(
        decks = decks,
        activeGame = activeGame,
        guard = guard,
        fileReader = fileReader,
        limits = GameLimits(),
        fileLimits = FileLimits(),
    )

    @Test
    fun `Agent looks before editing`() = runTest {
        val result = tools.listDecks()
        assertFalse(result.isError)

        val json = Json.parseToJsonElement(result.text).jsonArray
        val ids = json.map { it.jsonObject["id"]!!.jsonPrimitive.content }
        assertTrue("builtin-en" in ids)
        assertTrue("builtin-fr" in ids)
        assertTrue("builtin-ar" in ids)

        val enDeck = json.first { it.jsonObject["id"]!!.jsonPrimitive.content == "builtin-en" }.jsonObject
        assertTrue(enDeck["builtIn"]!!.jsonPrimitive.content.toBoolean())
        assertFalse(enDeck["inUse"]!!.jsonPrimitive.content.toBoolean())
        assertEquals(50, enDeck["objects"]!!.jsonPrimitive.content.toInt())
    }

    @Test
    fun `Teacher asks for a themed deck`() = runTest {
        val solarObjects = listOf(
            GameObjectInput("Sun", emoji = "☀️"),
            GameObjectInput("Mercury", emoji = "🪨"),
            GameObjectInput("Venus", emoji = "🪐"),
            GameObjectInput("Earth", emoji = "🌍"),
            GameObjectInput("Mars", emoji = "🔴"),
            GameObjectInput("Jupiter", emoji = "🪐"),
            GameObjectInput("Saturn", emoji = "🪐"),
            GameObjectInput("Uranus", emoji = "❄️"),
            GameObjectInput("Neptune", emoji = "🔵"),
            GameObjectInput("Moon", emoji = "🌙"),
            GameObjectInput("Comet", emoji = "☄️"),
            GameObjectInput("Asteroid", emoji = "🪨"),
        )
        val result = tools.createDeck("Solar system", solarObjects)
        assertFalse(result.isError)
        val deckId = result.text
        assertTrue(deckId.startsWith("deck-"))

        val deckResult = tools.getDeck(deckId)
        assertFalse(deckResult.isError)
        val deckJson = Json.parseToJsonElement(deckResult.text).jsonObject
        assertEquals("Solar system", deckJson["name"]!!.jsonPrimitive.content)
        val objects = deckJson["objects"]!!.jsonArray
        assertEquals(12, objects.size)
        assertEquals("Sun", objects[0].jsonObject["name"]!!.jsonPrimitive.content)
        assertEquals("☀️", objects[0].jsonObject["picture"]!!.jsonPrimitive.content)
    }

    @Test
    fun `All or nothing`() = runTest {
        val createResult = tools.createDeck("Test Deck", listOf(GameObjectInput("First", emoji = "⭐")))
        assertFalse(createResult.isError)
        val deckId = createResult.text

        val batch = listOf(
            GameObjectInput("Mercury", emoji = "🪨"),
            GameObjectInput("Venus", emoji = "🪐"),
            GameObjectInput("", emoji = "🌍"), // 3rd entry is invalid
            GameObjectInput("Mars", emoji = "🔴"),
            GameObjectInput("Jupiter", emoji = "🪐"),
        )
        val addResult = tools.addObjects(deckId, batch)
        assertTrue(addResult.isError)
        assertTrue("entry 3" in addResult.text)

        // Verify nothing was added
        val deckResult = tools.getDeck(deckId)
        val deckJson = Json.parseToJsonElement(deckResult.text).jsonObject
        assertEquals(1, deckJson["objects"]!!.jsonArray.size)
    }

    @Test
    fun `Editing a built-in deck`() = runTest {
        val removeResult = tools.removeObjects("builtin-en", listOf("apple"))
        assertTrue(removeResult.isError)
        assertEquals("Built-in decks are read-only; create a custom deck", removeResult.text)

        val addResult = tools.addObjects("builtin-en", listOf(GameObjectInput("pear", emoji = "🍐")))
        assertTrue(addResult.isError)
        assertEquals("Built-in decks are read-only; create a custom deck", addResult.text)

        val deleteResult = tools.deleteDeck("builtin-en")
        assertTrue(deleteResult.isError)
        assertEquals("Built-in decks are read-only; create a custom deck", deleteResult.text)

        // Deck is unchanged
        val deckResult = tools.getDeck("builtin-en")
        assertFalse(deckResult.isError)
        val deckJson = Json.parseToJsonElement(deckResult.text).jsonObject
        assertEquals(50, deckJson["objects"]!!.jsonArray.size)
    }

    @Test
    fun `URL refused`() = runTest {
        var fileReadAttempted = false
        val spyReader = LocalFileReader { path, _ ->
            fileReadAttempted = true
            Result.success(byteArrayOf(1, 2, 3))
        }
        val customTools = GameTools(decks, activeGame, guard, spyReader)
        val result = customTools.createDeck(
            name = "Animals",
            objects = listOf(GameObjectInput("owl", imagePath = "https://example.com/owl.png")),
        )
        assertTrue(result.isError)
        assertEquals("SyncBoard does not download files; save the image on this computer and pass its path", result.text)
        assertFalse(fileReadAttempted)
    }

    @Test
    fun `Picture from a generated file`() = runTest {
        val owlBytes = byteArrayOf(10, 20, 30, 40)
        fakeFiles["/home/t/owl.png"] = owlBytes

        val result = tools.createDeck(
            name = "Forest Animals",
            objects = listOf(GameObjectInput("owl", imagePath = "/home/t/owl.png")),
        )
        assertFalse(result.isError)
        val deckId = result.text

        val deckResult = tools.getDeck(deckId)
        assertFalse(deckResult.isError)
        val deckJson = Json.parseToJsonElement(deckResult.text).jsonObject
        val obj = deckJson["objects"]!!.jsonArray.single().jsonObject
        assertEquals("owl", obj["name"]!!.jsonPrimitive.content)
        assertEquals("image", obj["picture"]!!.jsonPrimitive.content)
    }

    @Test
    fun `Projected agent chat`() = runTest {
        activeGame.setGame(
            ActiveGame.Status(
                deckId = "builtin-en",
                deckName = "Everyday things",
                phase = "round",
                round = 2,
                totalRounds = 5,
                seconds = 60,
                drawer = "peer-drawer",
                drawerName = "Alice",
                hint = "_______",
                scores = listOf(
                    ActiveGame.PlayerScore("peer-drawer", "Alice", 15),
                    ActiveGame.PlayerScore("peer-guesser", "Bob", 10),
                ),
            ),
        )

        val result = tools.getGame()
        assertFalse(result.isError)
        val text = result.text

        assertTrue("_______" in text)
        assertTrue("Alice" in text)
        assertTrue("Bob" in text)
        assertTrue("15" in text)
        assertTrue("10" in text)
        assertFalse("giraffe" in text.lowercase())
    }

    @Test
    fun `Runaway deck edits`() = runTest {
        // Perform 30 edit calls
        for (i in 1..30) {
            val res = tools.createDeck("Deck $i", listOf(GameObjectInput("Obj $i", emoji = "⭐")))
            assertFalse(res.isError, "Expected edit $i to succeed")
        }

        // 31st edit is rejected with rate limit
        val rejected = tools.createDeck("Deck 31", listOf(GameObjectInput("Obj 31", emoji = "⭐")))
        assertTrue(rejected.isError)
        assertTrue("Too many board edits" in rejected.text)
        assertTrue("wait 60 s" in rejected.text)

        // Read-only calls are not blocked
        val listResult = tools.listDecks()
        assertFalse(listResult.isError)
        val getGameResult = tools.getGame()
        assertFalse(getGameResult.isError)

        // Advance time by 60s
        now += 60_000
        val afterWait = tools.createDeck("Deck 31", listOf(GameObjectInput("Obj 31", emoji = "⭐")))
        assertFalse(afterWait.isError)
    }

    @Test
    fun `get_game reports when no game is being hosted`() = runTest {
        activeGame.clearGame()
        val result = tools.getGame()
        assertFalse(result.isError)
        assertEquals("No game is being hosted on this computer", result.text)
    }

    @Test
    fun `deleting a deck in use is refused`() = runTest {
        val createResult = tools.createDeck("In Use Deck", listOf(GameObjectInput("Card", emoji = "🃏")))
        val deckId = createResult.text

        activeGame.setLobbyDeck(deckId)
        val deleteAttempt = tools.deleteDeck(deckId)
        assertTrue(deleteAttempt.isError)
        assertEquals("Deck is currently in use: $deckId", deleteAttempt.text)

        activeGame.setLobbyDeck(null)
        val deleteSuccess = tools.deleteDeck(deckId)
        assertFalse(deleteSuccess.isError)
    }

    @Test
    fun `removing objects checks that names exist in deck`() = runTest {
        val createResult = tools.createDeck("Removal Deck", listOf(
            GameObjectInput("Dog", emoji = "🐶"),
            GameObjectInput("Cat", emoji = "🐱"),
        ))
        val deckId = createResult.text

        val badRemove = tools.removeObjects(deckId, listOf("Elephant"))
        assertTrue(badRemove.isError)
        assertEquals("Name not in deck: Elephant", badRemove.text)

        val goodRemove = tools.removeObjects(deckId, listOf("Dog"))
        assertFalse(goodRemove.isError)
    }
}

private class FakeLocalFileReader(
    private val files: Map<String, ByteArray>,
) : LocalFileReader {
    override suspend fun readBytes(absolutePath: String, maxBytes: Long): Result<ByteArray> {
        val bytes = files[absolutePath]
            ?: return Result.failure(IllegalArgumentException("File not found: $absolutePath"))
        if (bytes.size > maxBytes) {
            return Result.failure(IllegalArgumentException("File size exceeds limit"))
        }
        return Result.success(bytes)
    }
}

private class FakeImageProcessor : ImageProcessor {
    override suspend fun process(bytes: ByteArray): ProcessedImage? {
        if (bytes.isEmpty()) return null
        return ProcessedImage(bytes = bytes, type = MediaType.Png, width = 256, height = 256)
    }
}
