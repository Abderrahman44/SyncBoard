package org.abdat.syncboard.session.data.wire

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.abdat.syncboard.session.domain.SessionLimits

/** Nesting depth of JSON text, measured without building anything (domain_design §9.3, step 3). */
object JsonDepth {

    /**
     * The deepest `[`/`{` nesting of [text] outside string literals, honoring escapes. Stops as
     * soon as it passes [max] and returns `max + 1`. O(n), allocates nothing. The scan does not
     * check syntax: the parser that runs after it does.
     */
    fun scan(text: String, max: Int): Int {
        var depth = 0
        var deepest = 0
        var inString = false
        var escaped = false
        for (c in text) {
            if (inString) {
                when {
                    escaped -> escaped = false
                    c == '\\' -> escaped = true
                    c == '"' -> inString = false
                }
                continue
            }
            when (c) {
                '"' -> inString = true
                '[', '{' -> {
                    depth++
                    if (depth > deepest) {
                        deepest = depth
                        if (deepest > max) return max + 1
                    }
                }
                ']', '}' -> if (depth > 0) depth--
            }
        }
        return deepest
    }
}

/** What one text frame decodes to (design D3). */
sealed interface Decoded {
    class Message(val msg: WireMsg) : Decoded

    /** A well-formed object with a `type` this build doesn't know: ignored, for additive types. */
    class UnknownType(val type: String) : Decoded

    data object Malformed : Decoded
}

/**
 * Text ↔ [WireMsg] with [WireJson]. Decoding runs the depth scan, then the element parse, then
 * the type dispatch, then the typed decode, and never throws. Open so tests can count calls.
 */
open class ProtocolCodec(private val maxDepth: Int = SessionLimits().maxJsonDepth) {

    open fun encode(msg: WireMsg): String = WireJson.encodeToString(WireMsg.serializer(), msg)

    open fun decode(text: String): Decoded = try {
        decodeChecked(text)
    } catch (_: Exception) {
        // A catch-all: whatever a hostile frame provokes, it is only ever malformed.
        Decoded.Malformed
    }

    private fun decodeChecked(text: String): Decoded {
        if (JsonDepth.scan(text, maxDepth) > maxDepth) return Decoded.Malformed
        val element = try {
            WireJson.parseToJsonElement(text)
        } catch (_: SerializationException) {
            return Decoded.Malformed
        }
        if (element !is JsonObject) return Decoded.Malformed
        val type = (element["type"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return Decoded.Malformed
        if (type !in WireType.all) return Decoded.UnknownType(type)
        return try {
            Decoded.Message(WireJson.decodeFromJsonElement(WireMsg.serializer(), element))
        } catch (_: SerializationException) {
            Decoded.Malformed
        } catch (_: IllegalArgumentException) {
            Decoded.Malformed
        }
    }
}
