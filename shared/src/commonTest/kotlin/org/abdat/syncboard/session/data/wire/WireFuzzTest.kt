package org.abdat.syncboard.session.data.wire

import kotlin.test.Test
import kotlin.test.assertTrue
import org.abdat.syncboard.session.application.RawFrame

/**
 * Mapper fuzzing (task 2.7): seeded random and mutated frames through the gate on both sides.
 * Nothing may throw, and every frame must end as Pass, Drop or Reply.
 */
class WireFuzzTest {

    private val gate = InboundGate()
    private val codec = ProtocolCodec()
    private val mapper = WireMapper()

    @Test
    fun `random and mutated frames never throw`() {
        val samples = WireSamples(seed = 7)
        val random = samples.random
        val outcomes = HashMap<String, Int>()
        repeat(5_000) { i ->
            val valid = codec.encode(mapper.toWire(if (random.nextBoolean()) samples.fromStudent() else samples.fromHost()))
            val text = when (i % 6) {
                0 -> flipBits(valid, random.nextInt(1, 8), random)
                1 -> valid.take(random.nextInt(0, valid.length + 1))
                2 -> swapType(valid, random)
                3 -> deepNesting(valid, random.nextInt(20, 200), random)
                4 -> CharArray(random.nextInt(0, 200)) { (random.nextInt(0, 128)).toChar() }.concatToString()
                else -> valid
            }
            val frame = if (random.nextInt(50) == 0) RawFrame.Binary(text.length) else RawFrame.Text(text, text.encodeToByteArray().size)
            for (side in LinkSide.entries) {
                val result = try {
                    gate.screen(frame, side)
                } catch (e: Throwable) {
                    throw AssertionError("frame $i on $side threw ${e::class.simpleName}: ${text.take(200)}", e)
                }
                val key = when (result) {
                    is GateResult.Pass -> "pass"
                    GateResult.Drop -> "drop"
                    is GateResult.Reply -> "reply:${result.code}"
                }
                outcomes[key] = (outcomes[key] ?: 0) + 1
            }
        }
        // The fuzzer must reach every outcome, or it proves little.
        assertTrue(outcomes.keys.containsAll(listOf("pass", "drop", "reply:INVALID")), "outcomes: $outcomes")
    }

    private fun flipBits(text: String, flips: Int, random: kotlin.random.Random): String {
        if (text.isEmpty()) return text
        val chars = text.toCharArray()
        repeat(flips) {
            val at = random.nextInt(chars.size)
            chars[at] = (chars[at].code xor (1 shl random.nextInt(7))).toChar()
        }
        return chars.concatToString()
    }

    private fun swapType(text: String, random: kotlin.random.Random): String {
        val types = WireType.all.toList() + listOf("sticker", "", "OP")
        return text.replaceFirst(Regex("\"type\":\"[a-z_]+\""), "\"type\":\"${types[random.nextInt(types.size)]}\"")
    }

    private fun deepNesting(text: String, depth: Int, random: kotlin.random.Random): String {
        val open = if (random.nextBoolean()) "[" else "{\"a\":"
        val close = if (open == "[") "]" else "}"
        val inner = open.repeat(depth) + "1" + close.repeat(depth)
        return text.replaceFirst("{", "{\"deep\":$inner,")
    }
}
