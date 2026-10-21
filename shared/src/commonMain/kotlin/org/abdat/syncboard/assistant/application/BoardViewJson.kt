package org.abdat.syncboard.assistant.application

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.abdat.syncboard.assistant.domain.Box
import org.abdat.syncboard.assistant.domain.BoardView
import org.abdat.syncboard.assistant.domain.Spot
import org.abdat.syncboard.assistant.domain.ViewItem

/** The compact JSON text of `get_board` (design D10): boxes as `[l, t, r, b]`, colors by name. */
internal object BoardViewJson {

    fun encode(view: BoardView): String = buildJsonObject {
        put("title", view.title)
        put("live", view.live)
        put("participants", view.participants?.let(::JsonPrimitive) ?: JsonNull)
        put("visibleArea", view.visibleArea?.json() ?: JsonNull)
        put("items", JsonArray(view.items.map { it.json() }))
        put("ink", view.ink?.let { buildJsonObject { put("strokes", it.strokes); put("box", it.box.json()) } } ?: JsonNull)
        put("omitted", view.omitted)
    }.toString()

    private fun ViewItem.json(): JsonObject = buildJsonObject {
        put("id", id)
        when (val item = this@json) {
            is ViewItem.Text -> { put("type", "text"); put("text", item.text); put("color", item.color.name) }
            is ViewItem.Latex -> { put("type", "latex"); put("source", item.source); put("color", item.color.name) }
            is ViewItem.Graph -> { put("type", "graph"); put("curves", JsonArray(item.curves.map(::JsonPrimitive))) }
            is ViewItem.Shape -> {
                put("type", "shape"); put("kind", item.kind.name)
                put("from", item.from.json()); put("to", item.to.json()); put("color", item.color.name)
            }
            is ViewItem.Image -> put("type", "image")
            is ViewItem.Sound -> { put("type", "sound"); put("title", item.title) }
        }
        put("box", box.json())
    }

    private fun Box.json() = JsonArray(listOf(left, top, right, bottom).map(::JsonPrimitive))

    private fun Spot.json() = JsonArray(listOf(x, y).map(::JsonPrimitive))
}
