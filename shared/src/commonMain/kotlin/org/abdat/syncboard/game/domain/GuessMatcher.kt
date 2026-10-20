package org.abdat.syncboard.game.domain

import kotlin.math.abs

enum class GuessResult { Correct, Close, Wrong }

/**
 * Evaluates guesses against an object and its aliases (design D7, draw-guess-game spec).
 */
object GuessMatcher {

    fun check(guess: String, target: GameObject): GuessResult {
        val guessKey = GuessKey.of(guess)
        if (guessKey.isEmpty()) return GuessResult.Wrong

        val targetKeys = target.allKeys
        if (guessKey in targetKeys) return GuessResult.Correct

        for (targetKey in targetKeys) {
            if (isClose(guessKey, targetKey)) {
                return GuessResult.Close
            }
        }

        return GuessResult.Wrong
    }

    private fun isClose(guessKey: String, targetKey: String): Boolean {
        if (guessKey.contains(targetKey)) return true

        // Optimal-string-alignment distance 1 for keys of 4 or more characters
        if (targetKey.length >= 4 && isEditDistanceOne(guessKey, targetKey)) return true

        return false
    }

    fun isEditDistanceOne(a: String, b: String): Boolean {
        if (abs(a.length - b.length) > 1) return false

        if (a.length == b.length) {
            val diffs = mutableListOf<Int>()
            for (i in a.indices) {
                if (a[i] != b[i]) {
                    diffs.add(i)
                    if (diffs.size > 2) return false
                }
            }
            return when (diffs.size) {
                1 -> true // Substitution
                2 -> diffs[1] == diffs[0] + 1 && a[diffs[0]] == b[diffs[1]] && a[diffs[1]] == b[diffs[0]] // Swap
                else -> false
            }
        }

        val (shorter, longer) = if (a.length < b.length) a to b else b to a
        var i = 0
        while (i < shorter.length && shorter[i] == longer[i]) {
            i++
        }
        return shorter.substring(i) == longer.substring(i + 1)
    }
}
