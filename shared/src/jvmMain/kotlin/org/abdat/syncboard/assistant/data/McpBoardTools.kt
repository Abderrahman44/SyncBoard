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
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.abdat.syncboard.assistant.application.BoardTools
import org.abdat.syncboard.assistant.domain.ItemSpec
import org.abdat.syncboard.assistant.domain.ToolResult
import org.abdat.syncboard.board.domain.ShapeKind
import org.abdat.syncboard.board.domain.StrokeWidth
import org.abdat.syncboard.kernel.InkColor

/**
 * The eight board tools as MCP publishes them (mcp-server spec "Streamable HTTP transport"). The
 * descriptions are the only manual an agent gets, so they say how coordinates and errors work.
 */
internal class McpBoardTools(private val tools: BoardTools, private val onCall: (String) -> Unit, private val log: (String) -> Unit) {

    val all: List<RegisteredTool> = listOf(
        tool(
            "get_board",
            "Read the board this computer has open: its items back to front with ids and boxes [left, top, right, bottom] in " +
                "world units, all handwriting summarised as one 'ink' box, and 'visibleArea', the part shown on screen. " +
                "Call this first and place new items inside visibleArea without overlapping existing boxes.",
            schema(),
            ToolAnnotations(title = "Read the board", readOnlyHint = true, openWorldHint = false),
        ) { tools.getBoard() },
        tool(
            "add_text",
            "Add plain text with its top-left corner at (x, y) in world units. Use \\n for new lines.",
            schema(required = listOf("text", "x", "y")) {
                string("text", "The text")
                number("x", "Left edge"); number("y", "Top edge")
                number("fontSize", "Font size in world units, default 24")
                color()
            },
        ) { args -> tools.add(args.text()) },
        tool(
            "add_latex",
            "Add a LaTeX formula (math mode, no $ delimiters) with its top-left corner at (x, y). An invalid formula " +
                "is refused with the reason; fix it and call again.",
            schema(required = listOf("source", "x", "y")) {
                string("source", "LaTeX source, for example \\\\frac{a}{b}")
                number("x", "Left edge"); number("y", "Top edge")
                color()
            },
        ) { args -> tools.add(args.latex()) },
        tool(
            "add_graph",
            "Plot 1 to 6 functions y = f(x) in one graph whose top-left corner is (x, y). Write only f(x), using x, numbers, " +
                "pi, e, + - * / ^, parentheses, |x| and sin cos tan sqrt abs ln log exp. The y-range is fitted automatically.",
            schema(required = listOf("curves", "x", "y")) {
                curves()
                number("x", "Left edge"); number("y", "Top edge")
                number("xMin", "Smallest x shown, default -10"); number("xMax", "Largest x shown, default 10")
                number("width", "Width in world units, default 360"); number("height", "Height in world units, default 270")
            },
        ) { args -> tools.add(args.graph()) },
        tool(
            "add_shape",
            "Add a shape drawn from 'from' to 'to'. Rectangles, ellipses, triangles and cubes fill that box; lines and " +
                "arrows go from 'from' to 'to' (an arrow points at 'to').",
            schema(required = listOf("kind", "from", "to")) {
                enum("kind", ShapeKind.entries.map { it.name }, "Shape kind")
                point("from"); point("to")
                color()
                enum("width", StrokeWidth.entries.map { it.name }, "Line width, default Medium")
            },
        ) { args -> tools.add(args.shape()) },
        tool(
            "add_items",
            "Add 1 to 50 items in one call, all or nothing, as one undo step. Prefer this for an answer with several " +
                "parts. Each item has 'type' (text, latex, graph or shape) and the fields of the matching add_ tool.",
            schema(required = listOf("items")) {
                putJsonObject("items") {
                    put("type", "array"); put("minItems", 1); put("maxItems", 50)
                    put("description", "Items to add, in order")
                    putJsonObject("items") {
                        put("type", "object")
                        putJsonObject("properties") {
                            putJsonObject("type") { put("type", "string"); put("enum", strings(listOf("text", "latex", "graph", "shape"))) }
                        }
                        put("required", strings(listOf("type")))
                    }
                }
            },
        ) { args -> tools.addItems(args.array("items").map { (it as? JsonObject ?: bad("each item must be an object")).item() }) },
        tool(
            "move_item",
            "Move an item the AI added, by (dx, dy) world units. Items drawn by people cannot be moved.",
            schema(required = listOf("id", "dx", "dy")) { string("id", "Item id from add_ or get_board"); number("dx", "Right"); number("dy", "Down") },
            ToolAnnotations(title = "Move an AI item", idempotentHint = false, openWorldHint = false),
        ) { args -> tools.moveItem(args.string("id"), args.number("dx"), args.number("dy")) },
        tool(
            "delete_item",
            "Delete an item the AI added. Items drawn by people cannot be deleted.",
            schema(required = listOf("id")) { string("id", "Item id from add_ or get_board") },
            ToolAnnotations(title = "Delete an AI item", destructiveHint = true, openWorldHint = false),
        ) { args -> tools.deleteItem(args.string("id")) },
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

    // Arguments: wrong types are the agent's to fix, so they come back as tool errors.

    private class BadArguments(message: String) : Exception(message)

    private fun bad(message: String): Nothing = throw BadArguments(message)

    private fun JsonObject.number(name: String): Double = optionalNumber(name) ?: bad("'$name' is required and must be a number")

    private fun JsonObject.optionalNumber(name: String): Double? = when (val value = this[name]) {
        null -> null
        is JsonPrimitive -> value.doubleOrNull.takeIf { !value.isString } ?: bad("'$name' must be a number")
        else -> bad("'$name' must be a number")
    }

    private fun JsonObject.string(name: String): String = optionalString(name) ?: bad("'$name' is required and must be a string")

    private fun JsonObject.optionalString(name: String): String? = when (val value = this[name]) {
        null -> null
        is JsonPrimitive -> value.content.takeIf { value.isString } ?: bad("'$name' must be a string")
        else -> bad("'$name' must be a string")
    }

    private fun JsonObject.array(name: String): JsonArray = this[name] as? JsonArray ?: bad("'$name' must be an array")

    private fun JsonObject.point(name: String): Pair<Double, Double> {
        val values = array(name).map { (it as? JsonPrimitive)?.takeIf { p -> !p.isString }?.doubleOrNull ?: bad("'$name' must be [x, y]") }
        if (values.size != 2) bad("'$name' must be [x, y]")
        return values[0] to values[1]
    }

    private fun JsonObject.text() = ItemSpec.Text(string("text"), number("x"), number("y"), optionalNumber("fontSize"), optionalString("color"))

    private fun JsonObject.latex() = ItemSpec.Latex(string("source"), number("x"), number("y"), optionalString("color"))

    private fun JsonObject.graph() = ItemSpec.Graph(
        curves = array("curves").map { curve(it) },
        x = number("x"), y = number("y"),
        xMin = optionalNumber("xMin"), xMax = optionalNumber("xMax"),
        width = optionalNumber("width"), height = optionalNumber("height"),
    )

    /** A curve is `{"source": …, "color": …}`; a bare string is accepted too. */
    private fun curve(element: JsonElement): ItemSpec.Graph.Curve = when {
        element is JsonPrimitive && element.isString -> ItemSpec.Graph.Curve(element.content)
        element is JsonObject -> ItemSpec.Graph.Curve(element.string("source"), element.optionalString("color"))
        else -> bad("each curve must be {\"source\": \"x^2\"}")
    }

    private fun JsonObject.shape(): ItemSpec.Shape {
        val (fromX, fromY) = point("from")
        val (toX, toY) = point("to")
        return ItemSpec.Shape(string("kind"), fromX, fromY, toX, toY, optionalString("color"), optionalString("width"))
    }

    private fun JsonObject.item(): ItemSpec = when (val type = string("type")) {
        "text" -> text()
        "latex" -> latex()
        "graph" -> graph()
        "shape" -> shape()
        else -> bad("unknown item type '$type'; use text, latex, graph or shape")
    }

    // Schemas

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

        fun number(name: String, description: String) = putJsonObject(name) { put("type", "number"); put("description", description) }

        fun enum(name: String, values: List<String>, description: String) =
            putJsonObject(name) { put("type", "string"); put("enum", strings(values)); put("description", description) }

        fun color() = enum("color", InkColor.entries.map { it.name }, "Ink color, default Black")

        fun point(name: String) = putJsonObject(name) {
            put("type", "array"); put("minItems", 2); put("maxItems", 2)
            putJsonObject("items") { put("type", "number") }
            put("description", "[x, y] in world units")
        }

        fun curves() = putJsonObject("curves") {
            put("type", "array"); put("minItems", 1); put("maxItems", 6)
            put("description", "The functions to plot")
            putJsonObject("items") {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("source") { put("type", "string"); put("description", "f(x), for example e^(-0.2x) cos(2x)") }
                    putJsonObject("color") { put("type", "string"); put("enum", strings(InkColor.entries.map { it.name })) }
                }
                put("required", strings(listOf("source")))
            }
        }
    }

    private fun strings(values: List<String>) = buildJsonArray { values.forEach { add(it) } }
}
