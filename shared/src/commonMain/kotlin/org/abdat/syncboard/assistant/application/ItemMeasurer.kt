package org.abdat.syncboard.assistant.application

import kotlin.math.max

data class ItemSize(val width: Float, val height: Float)

/**
 * The box a formula or a text item needs on the board, in world units (design D9). The desktop
 * measures with the same text layout the editors use; [Estimating] is a font-free stand-in.
 */
interface ItemMeasurer {
    fun formula(source: String): ItemSize
    fun text(text: String, fontSize: Float): ItemSize

    /** Fixed-width estimate: generous enough that drawn text never needs to shrink much. */
    object Estimating : ItemMeasurer {
        override fun formula(source: String) = ItemSize(max(1, source.length) * FORMULA_SIZE * 0.55f + 8f, FORMULA_SIZE * 1.4f + 4f)

        override fun text(text: String, fontSize: Float): ItemSize {
            val lines = text.lines()
            return ItemSize(max(1, lines.maxOf { it.length }) * fontSize * 0.6f, lines.size * fontSize * 1.3f)
        }

        private const val FORMULA_SIZE = 28f
    }
}
