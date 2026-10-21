package org.abdat.syncboard.assistant.data

import io.modelcontextprotocol.kotlin.sdk.server.RegisteredTool
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import io.modelcontextprotocol.kotlin.sdk.types.Tool
import io.modelcontextprotocol.kotlin.sdk.types.ToolAnnotations
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.abdat.syncboard.assistant.domain.ToolResult
import org.abdat.syncboard.game.application.GameObjectInput
import org.abdat.syncboard.game.application.GameTools

/**
 * The seven game tools as MCP publishes them (design D12, game-tools spec).
 */
internal class McpGameTools(
    private val tools: GameTools,
    private val onCall: (String) -> Unit,
    private val log: (String) -> Unit,
) {

    val all: List<RegisteredTool> = listOf(
        tool(
            "list_game_decks",
            "List all game decks available on this computer, with built-in decks first, their object counts, whether they are built-in, and whether they are currently in use.",
            schema(),
            ToolAnnotations(title = "List game decks", readOnlyHint = true, openWorldHint = false),
        ) { tools.listDecks() },
        tool(
            "get_game_deck",
            "Get the name and objects of a game deck by id. Does not reveal image bytes.",
            schema(required = listOf("deck")) {
                string("deck", "The deck id")
            },
            ToolAnnotations(title = "Get game deck", readOnlyHint = true, openWorldHint = false),
        ) { args -> tools.getDeck(args.string("deck")) },
        tool(
            "create_game_deck",
            "Create a new custom Draw & Guess game deck with 1 to 50 objects. Prefer emoji for pictures. If providing an image, save it to a local file and pass its absolute image_path, or pass image_base64 (must fit in a 256 KiB request). Returns the new deck id.",
            schema(required = listOf("name", "objects")) {
                string("name", "Deck name")
                objectsArray()
            },
            ToolAnnotations(title = "Create game deck", openWorldHint = false),
        ) { args -> tools.createDeck(args.string("name"), args.objectsList()) },
        tool(
            "add_game_objects",
            "Add 1 to 50 objects to an existing custom game deck. Built-in decks cannot be modified. Prefer emoji for pictures, or pass local image_path or image_base64.",
            schema(required = listOf("deck", "objects")) {
                string("deck", "The deck id")
                objectsArray()
            },
            ToolAnnotations(title = "Add game objects", openWorldHint = false),
        ) { args -> tools.addObjects(args.string("deck"), args.objectsList()) },
        tool(
            "remove_game_objects",
            "Remove 1 to 50 objects from a custom game deck by their name. Built-in decks cannot be modified.",
            schema(required = listOf("deck", "names")) {
                string("deck", "The deck id")
                putJsonObject("names") {
                    put("type", "array")
                    put("minItems", 1)
                    put("maxItems", 50)
                    put("description", "Names of objects to remove")
                    putJsonObject("items") { put("type", "string") }
                }
            },
            ToolAnnotations(title = "Remove game objects", destructiveHint = true, openWorldHint = false),
        ) { args ->
            val names = args.array("names").map {
                (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content ?: bad("'names' must be an array of strings")
            }
            tools.removeObjects(args.string("deck"), names)
        },
        tool(
            "delete_game_deck",
            "Delete a custom game deck by id. Built-in decks and decks currently in use in a lobby or running game cannot be deleted.",
            schema(required = listOf("deck")) {
                string("deck", "The deck id")
            },
            ToolAnnotations(title = "Delete game deck", destructiveHint = true, openWorldHint = false),
        ) { args -> tools.deleteDeck(args.string("deck")) },
        tool(
            "get_game",
            "Read the public status of the game currently being hosted on this computer: phase, round, time per round, deck, player scores, and hint during a round. Never reveals the secret word.",
            schema(),
            ToolAnnotations(title = "Get hosted game status", readOnlyHint = true, openWorldHint = false),
        ) { tools.getGame() },
    )

    private fun tool(
        name: String,
        description: String,
        schema: ToolSchema,
        annotations: ToolAnnotations = ToolAnnotations(openWorldHint = false),
        run: suspend (JsonObject) -> ToolResult,
    ) = RegisteredTool(Tool(name, schema, description, annotations = annotations)) { request ->
        onCall(name)
        val result = try {
            run(request.arguments ?: JsonObject(emptyMap()))
        } catch (e: BadArguments) {
            ToolResult.error("Invalid arguments: ${e.message}")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log("McpToolFailed($name, ${e::class.simpleName})")
            ToolResult.error("SyncBoard could not run $name")
        }
        CallToolResult(listOf(TextContent(result.text)), isError = result.isError.takeIf { it })
    }

    private class BadArguments(message: String) : Exception(message)

    private fun bad(message: String): Nothing = throw BadArguments(message)

    private fun JsonObject.string(name: String): String = optionalString(name) ?: bad("'$name' is required and must be a string")

    private fun JsonObject.optionalString(name: String): String? = when (val value = this[name]) {
        null -> null
        is JsonPrimitive -> value.content.takeIf { value.isString } ?: bad("'$name' must be a string")
        else -> bad("'$name' must be a string")
    }

    private fun JsonObject.array(name: String): JsonArray = this[name] as? JsonArray ?: bad("'$name' must be an array")

    private fun JsonObject.objectsList(): List<GameObjectInput> =
        array("objects").map { elem ->
            val obj = elem as? JsonObject ?: bad("each item in 'objects' must be an object")
            val name = obj.string("name")
            val aliases = (obj["aliases"] as? JsonArray)?.map {
                (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content
                    ?: bad("each alias must be a string")
            } ?: emptyList()
            val emoji = obj.optionalString("emoji")
            val imagePath = obj.optionalString("image_path")
            val imageBase64 = obj.optionalString("image_base64")
            GameObjectInput(
                name = name,
                aliases = aliases,
                emoji = emoji,
                imagePath = imagePath,
                imageBase64 = imageBase64,
            )
        }

    private fun schema(required: List<String> = emptyList(), block: SchemaBuilder.() -> Unit = {}): ToolSchema {
        val builder = SchemaBuilder().apply(block)
        return ToolSchema(properties = builder.build(), required = required.takeIf { it.isNotEmpty() })
    }

    private inner class SchemaBuilder {
        private val properties = linkedMapOf<String, JsonElement>()

        fun build() = JsonObject(properties)

        fun putJsonObject(name: String, block: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit) {
            properties[name] = buildJsonObject(block)
        }

        fun string(name: String, description: String) = putJsonObject(name) { put("type", "string"); put("description", description) }

        fun objectsArray() = putJsonObject("objects") {
            put("type", "array")
            put("minItems", 1)
            put("maxItems", 50)
            put("description", "1 to 50 objects to add")
            putJsonObject("items") {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("name") { put("type", "string"); put("description", "Object name") }
                    putJsonObject("aliases") {
                        put("type", "array")
                        put("description", "Alternative names (0 to 5)")
                        putJsonObject("items") { put("type", "string") }
                    }
                    putJsonObject("emoji") { put("type", "string"); put("description", "Emoji picture (preferred)") }
                    putJsonObject("image_path") { put("type", "string"); put("description", "Absolute path to local image file") }
                    putJsonObject("image_base64") { put("type", "string"); put("description", "Base64 encoded image bytes") }
                }
                put("required", strings(listOf("name")))
            }
        }
    }

    private fun strings(values: List<String>) = buildJsonArray { values.forEach { add(it) } }
}
