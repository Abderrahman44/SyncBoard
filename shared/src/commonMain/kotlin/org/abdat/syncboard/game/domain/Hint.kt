package org.abdat.syncboard.game.domain

/**
 * Creates letter-blank hints for public game state (draw-guess-game spec).
 */
object Hint {

    fun of(name: String): String = buildString(name.length) {
        for (c in name) {
            when (c) {
                ' ', '-', '\'' -> append(c)
                in '\u064B'..'\u065F', '\u0670', '\u0640' -> Unit
                else -> if (c.isLetter() || c.isDigit()) append('_')
            }
        }
    }
}
