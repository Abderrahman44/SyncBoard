package org.abdat.syncboard.game.domain

import kotlin.test.Test
import kotlin.test.assertEquals

class GuessMatcherTest {

    @Test
    fun `case accents and article are normalized`() {
        val target = GameObject(name = "Éléphant")
        assertEquals(GuessResult.Correct, GuessMatcher.check("  l'elephant ", target))
        assertEquals(GuessResult.Correct, GuessMatcher.check("l'éléphant", target))
        assertEquals(GuessResult.Correct, GuessMatcher.check("an elephant", target))
        assertEquals(GuessResult.Correct, GuessMatcher.check("the elephant", target))
    }

    @Test
    fun `arabic forms are normalized`() {
        val target = GameObject(name = "تفاحة")
        assertEquals(GuessResult.Correct, GuessMatcher.check("التفاحه", target))
        assertEquals(GuessResult.Correct, GuessMatcher.check("تفاحه", target))
        assertEquals(GuessResult.Correct, GuessMatcher.check("تُفَّاحَة", target))
    }

    @Test
    fun `alias matches as correct`() {
        val target = GameObject(name = "car", aliases = listOf("automobile", "motor"))
        assertEquals(GuessResult.Correct, GuessMatcher.check("Automobile", target))
        assertEquals(GuessResult.Correct, GuessMatcher.check("the car", target))
        assertEquals(GuessResult.Correct, GuessMatcher.check("motor", target))
    }

    @Test
    fun `typo is close`() {
        val target = GameObject(name = "giraffe")
        assertEquals(GuessResult.Close, GuessMatcher.check("girafe", target))
        assertEquals(GuessResult.Close, GuessMatcher.check("girafffe", target))
        assertEquals(GuessResult.Close, GuessMatcher.check("girafef", target)) // swap
    }

    @Test
    fun `hidden inside a longer guess`() {
        val target = GameObject(name = "car")
        assertEquals(GuessResult.Close, GuessMatcher.check("cat dog car sun", target))
    }

    @Test
    fun `car vs cat is wrong`() {
        val target = GameObject(name = "car")
        assertEquals(GuessResult.Wrong, GuessMatcher.check("cat", target))
    }

    @Test
    fun `hint for ice cream and for an Arabic name with tashkeel`() {
        assertEquals("___ _____", Hint.of("ice cream"))
        assertEquals("___-_____", Hint.of("ice-cream"))
        assertEquals("_____", Hint.of("تفاحة"))
        assertEquals("_____", Hint.of("تُفَّاحَة"))
    }
}
