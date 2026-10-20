package org.abdat.syncboard.game.application

import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import org.abdat.syncboard.assistant.application.AiGuard
import org.abdat.syncboard.assistant.application.AiWording
import org.abdat.syncboard.assistant.domain.ToolResult
import org.abdat.syncboard.board.domain.FileLimits
import org.abdat.syncboard.game.data.BuiltInDecks
import org.abdat.syncboard.game.domain.Deck
import org.abdat.syncboard.game.domain.GameLimits
import org.abdat.syncboard.game.domain.GameObject
import org.abdat.syncboard.game.domain.GuessKey
import org.abdat.syncboard.kernel.AssetId
import org.abdat.syncboard.kernel.TextRules
import org.abdat.syncboard.session.domain.ObjectPicture

/**
 * An object description from an AI agent for creating or editing game decks (game-tools spec).
 */
data class GameObjectInput(
    val name: String,
    val aliases: List<String> = emptyList(),
    val emoji: String? = null,
    val imagePath: String? = null,
    val imageBase64: String? = null,
)

/**
 * The game tools service for AI agents (design D12, game-tools spec).
 * Independent of MCP: takes plain Kotlin inputs and results.
 */
class GameTools(
    private val decks: GameDecks,
    private val activeGame: ActiveGame,
    private val guard: AiGuard,
    private val fileReader: LocalFileReader = platformLocalFileReader(),
    private val limits: GameLimits = GameLimits(),
    private val fileLimits: FileLimits = FileLimits(),
) {
    private val lock = Mutex()

    suspend fun listDecks(): ToolResult {
        val allDecks = decks.observeDecks().first()
        val json = buildJsonArray {
            for (deck in allDecks) {
                addJsonObject {
                    put("id", deck.id)
                    put("name", deck.name)
                    put("objects", deck.objectCount)
                    put("builtIn", deck.isBuiltIn)
                    put("inUse", activeGame.isDeckInUse(deck.id))
                }
            }
        }
        return ToolResult(json.toString())
    }

    suspend fun getDeck(deckId: String): ToolResult {
        val deck = decks.getDeck(deckId) ?: return ToolResult.error("No deck with id $deckId")
        val json = buildJsonObject {
            put("name", deck.name)
            putJsonArray("objects") {
                for (obj in deck.objects) {
                    addJsonObject {
                        put("name", obj.name)
                        putJsonArray("aliases") {
                            for (alias in obj.aliases) {
                                add(alias)
                            }
                        }
                        val pic = when (val p = obj.picture) {
                            is ObjectPicture.Emoji -> p.text
                            is ObjectPicture.Asset -> "image"
                            null -> "none"
                        }
                        put("picture", pic)
                    }
                }
            }
        }
        return ToolResult(json.toString())
    }

    suspend fun createDeck(name: String, objects: List<GameObjectInput>): ToolResult = edit {
        if (containsUrl(objects)) {
            return@edit ToolResult.error(ERR_URL_REFUSED)
        }
        if (name.isBlank()) {
            return@edit ToolResult.error("Deck name cannot be blank")
        }
        TextRules.singleLine(name, limits.maxNameLength).getOrElse {
            return@edit ToolResult.error("Invalid deck name: ${it.message}")
        }
        if (objects.isEmpty() || objects.size > MAX_BATCH_OBJECTS) {
            return@edit ToolResult.error("create_game_deck takes 1 to $MAX_BATCH_OBJECTS objects; nothing was added")
        }

        val prepared = prepareObjects(objects, existingKeys = emptySet())
        if (prepared is PreparedObjects.Bad) {
            return@edit ToolResult.error(prepared.problems.joinToString("\n") + "\nNothing was added.")
        }
        val validObjects = (prepared as PreparedObjects.Ok).objects
        val created = decks.create(name.trim(), validObjects)
        created.fold(
            onSuccess = { ToolResult(it.id) },
            onFailure = { ToolResult.error(it.message ?: "Failed to create deck") },
        )
    }

    suspend fun addObjects(deckId: String, objects: List<GameObjectInput>): ToolResult = edit {
        if (containsUrl(objects)) {
            return@edit ToolResult.error(ERR_URL_REFUSED)
        }
        if (BuiltInDecks.has(deckId)) {
            return@edit ToolResult.error(ERR_BUILT_IN_READ_ONLY)
        }
        val currentDeck = decks.getDeck(deckId) ?: return@edit ToolResult.error("No deck with id $deckId")
        if (objects.isEmpty() || objects.size > MAX_BATCH_OBJECTS) {
            return@edit ToolResult.error("add_game_objects takes 1 to $MAX_BATCH_OBJECTS objects; nothing was added")
        }
        if (currentDeck.objects.size + objects.size > limits.maxObjectsPerDeck) {
            return@edit ToolResult.error("Deck would exceed ${limits.maxObjectsPerDeck} objects")
        }

        val existingKeys = currentDeck.objects.flatMap { it.allKeys }.toSet()
        val prepared = prepareObjects(objects, existingKeys = existingKeys)
        if (prepared is PreparedObjects.Bad) {
            return@edit ToolResult.error(prepared.problems.joinToString("\n") + "\nNothing was added.")
        }
        val validObjects = (prepared as PreparedObjects.Ok).objects
        val updated = decks.addObjects(deckId, validObjects)
        updated.fold(
            onSuccess = { ToolResult("Added ${validObjects.size} objects to deck $deckId") },
            onFailure = { ToolResult.error(it.message ?: "Failed to add objects") },
        )
    }

    suspend fun removeObjects(deckId: String, names: List<String>): ToolResult = edit {
        if (BuiltInDecks.has(deckId)) {
            return@edit ToolResult.error(ERR_BUILT_IN_READ_ONLY)
        }
        if (names.isEmpty() || names.size > MAX_BATCH_OBJECTS) {
            return@edit ToolResult.error("remove_game_objects takes 1 to $MAX_BATCH_OBJECTS names")
        }
        val currentDeck = decks.getDeck(deckId) ?: return@edit ToolResult.error("No deck with id $deckId")
        for (name in names) {
            val key = GuessKey.of(name)
            val found = currentDeck.objects.any { it.allKeys.contains(key) }
            if (!found) {
                return@edit ToolResult.error("Name not in deck: $name")
            }
        }
        val targetKeys = names.map { GuessKey.of(it) }.toSet()
        val remaining = currentDeck.objects.filterNot { obj -> obj.allKeys.any { it in targetKeys } }
        if (remaining.size < limits.minObjectsPerDeck) {
            return@edit ToolResult.error("A deck must have at least 1 object")
        }
        val result = decks.removeObjects(deckId, names.toSet())
        result.fold(
            onSuccess = { ToolResult("Removed ${names.size} objects from deck $deckId") },
            onFailure = { ToolResult.error(it.message ?: "Failed to remove objects") },
        )
    }

    suspend fun deleteDeck(deckId: String): ToolResult = edit {
        if (BuiltInDecks.has(deckId)) {
            return@edit ToolResult.error(ERR_BUILT_IN_READ_ONLY)
        }
        decks.getDeck(deckId) ?: return@edit ToolResult.error("No deck with id $deckId")
        if (activeGame.isDeckInUse(deckId)) {
            return@edit ToolResult.error("Deck is currently in use: $deckId")
        }
        val result = decks.delete(deckId)
        result.fold(
            onSuccess = { ToolResult("Deleted deck $deckId") },
            onFailure = { ToolResult.error(it.message ?: "Failed to delete deck") },
        )
    }

    suspend fun getGame(): ToolResult {
        val status = activeGame.status.value ?: return ToolResult("No game is being hosted on this computer")
        val deckName = status.deckName ?: decks.getDeck(status.deckId)?.name ?: status.deckId
        val json = buildJsonObject {
            put("phase", status.phase)
            put("round", status.round)
            put("totalRounds", status.totalRounds)
            put("timePerRound", status.seconds)
            put("deckId", status.deckId)
            put("deckName", deckName)
            status.drawer?.let { put("drawer", it) }
            status.drawerName?.let { put("drawerName", it) }
            if (status.phase == "round") {
                status.hint?.let { put("hint", it) }
            }
            putJsonArray("players") {
                for (player in status.scores) {
                    addJsonObject {
                        put("peerId", player.peerId)
                        put("name", player.name)
                        put("score", player.score)
                        put("isDrawing", player.peerId == status.drawer)
                    }
                }
            }
        }
        return ToolResult(json.toString())
    }

    private suspend fun edit(block: suspend () -> ToolResult): ToolResult = lock.withLock {
        guard.tryEdit()?.let { return@withLock ToolResult.error(AiWording.rateLimited(it)) }
        block()
    }

    private fun containsUrl(objects: List<GameObjectInput>): Boolean =
        objects.any {
            it.imagePath?.contains("://") == true || it.imageBase64?.contains("://") == true
        }

    private sealed interface PreparedObjects {
        class Ok(val objects: List<GameObject>) : PreparedObjects
        class Bad(val problems: List<String>) : PreparedObjects
    }

    private suspend fun prepareObjects(
        inputs: List<GameObjectInput>,
        existingKeys: Set<String>,
    ): PreparedObjects {
        val problems = mutableListOf<String>()
        val seenKeys = existingKeys.toMutableSet()
        val imageBytesList = mutableListOf<Pair<Int, ByteArray>?>()

        for ((index, input) in inputs.withIndex()) {
            val entryNum = index + 1
            if (input.name.isBlank()) {
                problems.add("entry $entryNum: name cannot be blank")
            } else {
                TextRules.singleLine(input.name, limits.maxNameLength).onFailure {
                    problems.add("entry $entryNum: invalid name: ${it.message}")
                }
            }

            if (input.aliases.size > limits.maxAliases) {
                problems.add("entry $entryNum: too many aliases (${input.aliases.size}, max ${limits.maxAliases})")
            }
            for (alias in input.aliases) {
                if (alias.isBlank()) {
                    problems.add("entry $entryNum: alias cannot be blank")
                } else {
                    TextRules.singleLine(alias, limits.maxNameLength).onFailure {
                        problems.add("entry $entryNum: invalid alias '$alias'")
                    }
                }
            }

            val pics = listOfNotNull(input.emoji, input.imagePath, input.imageBase64)
            var imageBytes: ByteArray? = null
            if (pics.size > 1) {
                problems.add("entry $entryNum: specify at most one of emoji, image_path or image_base64")
            } else if (input.emoji != null) {
                val emoji = input.emoji
                if (emoji.isEmpty() || emoji.length > limits.maxEmojiLength || emoji.any { it.isLetter() || it.isDigit() || it.isISOControl() }) {
                    problems.add("entry $entryNum: invalid emoji picture: $emoji")
                }
            } else if (input.imagePath != null) {
                val readResult = fileReader.readBytes(input.imagePath, fileLimits.maxBytes)
                readResult.fold(
                    onSuccess = { imageBytes = it },
                    onFailure = { problems.add("entry $entryNum: ${it.message ?: "could not read image file"}") },
                )
            } else if (input.imageBase64 != null) {
                @OptIn(ExperimentalEncodingApi::class)
                val decoded = runCatching { Base64.decode(input.imageBase64) }
                decoded.fold(
                    onSuccess = { bytes ->
                        if (bytes.size > fileLimits.maxBytes) {
                            problems.add("entry $entryNum: image exceeds size limit of ${fileLimits.maxBytes} bytes")
                        } else {
                            imageBytes = bytes
                        }
                    },
                    onFailure = { problems.add("entry $entryNum: invalid base64 image") },
                )
            }
            imageBytesList.add(imageBytes?.let { entryNum to it })

            if (input.name.isNotBlank()) {
                val objKeys = (listOf(input.name) + input.aliases).map { GuessKey.of(it) }
                if (objKeys.toSet().size != objKeys.size) {
                    problems.add("entry $entryNum: duplicate key within object")
                } else {
                    for (key in objKeys) {
                        if (key in seenKeys) {
                            problems.add("entry $entryNum: duplicate key in deck: $key")
                            break
                        }
                        seenKeys.add(key)
                    }
                }
            }
        }

        if (problems.isNotEmpty()) {
            return PreparedObjects.Bad(problems)
        }

        val gameObjects = mutableListOf<GameObject>()
        for ((index, input) in inputs.withIndex()) {
            val entryNum = index + 1
            val picture: ObjectPicture? = when {
                input.emoji != null -> ObjectPicture.Emoji(input.emoji)
                input.imagePath != null || input.imageBase64 != null -> {
                    val bytes = imageBytesList[index]!!.second
                    val assetHash = decks.importImage(bytes).getOrElse {
                        return PreparedObjects.Bad(listOf("entry $entryNum: could not decode image"))
                    }
                    val assetId = AssetId.parse(assetHash)
                        ?: return PreparedObjects.Bad(listOf("entry $entryNum: invalid asset hash"))
                    ObjectPicture.Asset(assetId)
                }
                else -> null
            }
            gameObjects.add(
                GameObject(
                    name = input.name.trim(),
                    aliases = input.aliases.map { it.trim() },
                    picture = picture,
                ),
            )
        }

        return PreparedObjects.Ok(gameObjects)
    }

    companion object {
        const val MAX_BATCH_OBJECTS = 50
        const val ERR_URL_REFUSED = "SyncBoard does not download files; save the image on this computer and pass its path"
        const val ERR_BUILT_IN_READ_ONLY = "Built-in decks are read-only; create a custom deck"
    }
}
