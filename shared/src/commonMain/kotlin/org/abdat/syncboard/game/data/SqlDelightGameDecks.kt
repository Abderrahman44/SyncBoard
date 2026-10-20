package org.abdat.syncboard.game.data

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import kotlin.time.Clock
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.abdat.syncboard.board.application.AssetStore
import org.abdat.syncboard.board.application.DeckAssets
import org.abdat.syncboard.board.application.ImageProcessor
import org.abdat.syncboard.board.data.PlatformImageProcessor
import org.abdat.syncboard.board.domain.AssetLimits
import org.abdat.syncboard.game.application.ActiveGame
import org.abdat.syncboard.game.application.GameDecks
import org.abdat.syncboard.game.domain.Deck
import org.abdat.syncboard.game.domain.DeckError
import org.abdat.syncboard.game.domain.DeckRules
import org.abdat.syncboard.game.domain.DeckSummary
import org.abdat.syncboard.game.domain.GameLimits
import org.abdat.syncboard.game.domain.GameObject
import org.abdat.syncboard.game.domain.GuessKey
import org.abdat.syncboard.kernel.AssetId
import org.abdat.syncboard.kernel.TextRules
import org.abdat.syncboard.session.domain.ObjectPicture
import org.abdat.syncboard.storage.SyncBoardDatabase

/**
 * Custom decks and game objects stored in SQLDelight (design D11, game-decks spec).
 */
class SqlDelightGameDecks(
    private val db: SyncBoardDatabase,
    private val assetStore: AssetStore,
    private val imageProcessor: ImageProcessor = PlatformImageProcessor(
        AssetLimits(maxImageDimension = GameLimits.PICTURE_MAX_DIMENSION),
    ),
    private val activeGame: ActiveGame = ActiveGame(),
    private val limits: GameLimits = GameLimits(),
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : GameDecks, DeckAssets {

    private val json = Json { ignoreUnknownKeys = true }

    override fun observeDecks(): Flow<List<DeckSummary>> {
        val builtIns = BuiltInDecks.all.map {
            DeckSummary(
                id = it.id,
                name = it.name,
                objectCount = it.objects.size,
                isBuiltIn = true,
            )
        }
        return db.gameDeckQueries.selectAllDecksWithCount()
            .asFlow()
            .mapToList(io)
            .map { rows ->
                val custom = rows.map { row ->
                    DeckSummary(
                        id = row.id,
                        name = row.name,
                        objectCount = row.objectCount.toInt(),
                        isBuiltIn = false,
                    )
                }
                builtIns + custom
            }
    }

    override suspend fun objects(id: String): List<GameObject>? {
        BuiltInDecks.get(id)?.let { return it.objects }
        return withContext(io) {
            db.gameDeckQueries.selectDeckById(id).executeAsOneOrNull() ?: return@withContext null
            loadObjectsForDeck(id)
        }
    }

    override suspend fun getDeck(id: String): Deck? {
        BuiltInDecks.get(id)?.let { return it }
        return withContext(io) {
            val deckRow = db.gameDeckQueries.selectDeckById(id).executeAsOneOrNull() ?: return@withContext null
            val objs = loadObjectsForDeck(id)
            Deck(
                id = deckRow.id,
                name = deckRow.name,
                objects = objs,
                isBuiltIn = false,
            )
        }
    }

    @OptIn(ExperimentalUuidApi::class)
    override suspend fun create(name: String, objects: List<GameObject>): Result<Deck> {
        if (name.isBlank()) {
            return Result.failure(DeckError.InvalidName("Deck name cannot be blank"))
        }
        TextRules.singleLine(name, limits.maxNameLength).getOrElse {
            return Result.failure(DeckError.InvalidName(it.message ?: "Invalid deck name"))
        }
        if (objects.size !in limits.minObjectsPerDeck..limits.maxObjectsPerDeck) {
            return Result.failure(DeckError.InvalidObjectCount(objects.size))
        }
        val deck = Deck(
            id = "deck-${Uuid.random()}",
            name = name,
            objects = objects,
            isBuiltIn = false,
        )
        DeckRules.validate(deck, limits).getOrElse {
            return Result.failure(it)
        }

        return withContext(io) {
            db.transactionWithResult {
                db.gameDeckQueries.insertDeck(deck.id, deck.name, now())
                for ((pos, obj) in deck.objects.withIndex()) {
                    val aliasesJson = json.encodeToString(obj.aliases)
                    val emoji = (obj.picture as? ObjectPicture.Emoji)?.text
                    val asset = (obj.picture as? ObjectPicture.Asset)?.id?.value
                    db.gameDeckQueries.insertObject(deck.id, pos.toLong(), obj.name, aliasesJson, emoji, asset)
                }
                Result.success(deck)
            }
        }
    }

    override suspend fun addObjects(deckId: String, newObjects: List<GameObject>): Result<Deck> {
        if (BuiltInDecks.has(deckId)) {
            return Result.failure(DeckError.BuiltInImmutable(deckId))
        }
        return withContext(io) {
            val deckRow = db.gameDeckQueries.selectDeckById(deckId).executeAsOneOrNull()
                ?: return@withContext Result.failure(DeckError.DeckNotFound(deckId))
            val currentObjects = loadObjectsForDeck(deckId)
            val combined = currentObjects + newObjects
            if (combined.size > limits.maxObjectsPerDeck) {
                return@withContext Result.failure(DeckError.InvalidObjectCount(combined.size))
            }
            val updatedDeck = Deck(deckId, deckRow.name, combined, isBuiltIn = false)
            DeckRules.validate(updatedDeck, limits).getOrElse {
                return@withContext Result.failure(it)
            }

            db.transactionWithResult {
                var pos = currentObjects.size
                for (obj in newObjects) {
                    val aliasesJson = json.encodeToString(obj.aliases)
                    val emoji = (obj.picture as? ObjectPicture.Emoji)?.text
                    val asset = (obj.picture as? ObjectPicture.Asset)?.id?.value
                    db.gameDeckQueries.insertObject(deckId, pos.toLong(), obj.name, aliasesJson, emoji, asset)
                    pos++
                }
                Result.success(updatedDeck)
            }
        }
    }

    override suspend fun removeObjects(deckId: String, keys: Set<String>): Result<Deck> {
        if (BuiltInDecks.has(deckId)) {
            return Result.failure(DeckError.BuiltInImmutable(deckId))
        }
        val targetKeys = keys.map { GuessKey.of(it) }.toSet()
        return withContext(io) {
            val deckRow = db.gameDeckQueries.selectDeckById(deckId).executeAsOneOrNull()
                ?: return@withContext Result.failure(DeckError.DeckNotFound(deckId))
            val currentObjects = loadObjectsForDeck(deckId)
            val remaining = currentObjects.filterNot { obj ->
                obj.allKeys.any { it in targetKeys }
            }
            if (remaining.size < limits.minObjectsPerDeck) {
                return@withContext Result.failure(DeckError.InvalidObjectCount(remaining.size))
            }
            val updatedDeck = Deck(deckId, deckRow.name, remaining, isBuiltIn = false)
            DeckRules.validate(updatedDeck, limits).getOrElse {
                return@withContext Result.failure(it)
            }

            db.transactionWithResult {
                db.gameDeckQueries.deleteObjectsForDeck(deckId)
                for ((pos, obj) in remaining.withIndex()) {
                    val aliasesJson = json.encodeToString(obj.aliases)
                    val emoji = (obj.picture as? ObjectPicture.Emoji)?.text
                    val asset = (obj.picture as? ObjectPicture.Asset)?.id?.value
                    db.gameDeckQueries.insertObject(deckId, pos.toLong(), obj.name, aliasesJson, emoji, asset)
                }
                Result.success(updatedDeck)
            }
        }
    }

    override suspend fun delete(deckId: String): Result<Unit> {
        if (BuiltInDecks.has(deckId)) {
            return Result.failure(DeckError.BuiltInImmutable(deckId))
        }
        if (activeGame.isDeckInUse(deckId)) {
            return Result.failure(DeckError.DeckInUse(deckId))
        }
        return withContext(io) {
            db.gameDeckQueries.selectDeckById(deckId).executeAsOneOrNull()
                ?: return@withContext Result.failure(DeckError.DeckNotFound(deckId))
            db.transaction {
                db.gameDeckQueries.deleteObjectsForDeck(deckId)
                db.gameDeckQueries.deleteDeck(deckId)
            }
            Result.success(Unit)
        }
    }

    override suspend fun importImage(bytes: ByteArray): Result<String> {
        val processed = imageProcessor.process(bytes)
            ?: return Result.failure(DeckError.InvalidImage("Failed to process image"))
        val assetId = assetStore.put(processed.bytes, processed.type)
        return Result.success(assetId.value)
    }

    override suspend fun referenced(): Set<AssetId> = withContext(io) {
        db.gameDeckQueries.allReferencedAssets().executeAsList().mapNotNull { AssetId.parse(it) }.toSet()
    }

    private fun loadObjectsForDeck(deckId: String): List<GameObject> {
        val rows = db.gameDeckQueries.selectObjectsForDeck(deckId).executeAsList()
        return rows.map { row ->
            val aliases = try {
                json.decodeFromString<List<String>>(row.aliases)
            } catch (_: Exception) {
                emptyList()
            }
            val picture = when {
                row.emoji != null -> ObjectPicture.Emoji(row.emoji)
                row.asset != null -> row.asset.let { AssetId.parse(it) }?.let { ObjectPicture.Asset(it) }
                else -> null
            }
            GameObject(
                name = row.name,
                aliases = aliases,
                picture = picture,
            )
        }
    }
}
