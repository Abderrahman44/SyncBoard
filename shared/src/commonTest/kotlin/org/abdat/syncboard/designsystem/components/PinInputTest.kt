package org.abdat.syncboard.designsystem.components

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PinInputTest {

    private fun type(vararg inputs: PinInput): Pair<String, Int> {
        var value = ""
        var completions = 0
        inputs.forEach {
            val step = pinStep(value, it)
            value = step.value
            if (step.complete) completions++
        }
        return value to completions
    }

    private fun digits(text: String) = text.map { PinInput.Digit(it) }.toTypedArray()

    @Test
    fun `four digits complete exactly once`() = assertEquals("1234" to 1, type(*digits("1234")))

    @Test
    fun `digits past the fourth are ignored and do not complete again`() =
        assertEquals("1234" to 1, type(*digits("123456")))

    @Test
    fun `backspace removes the last digit`() =
        assertEquals("12" to 0, type(*digits("123"), PinInput.Backspace))

    @Test
    fun `backspace on an empty value stays empty`() = assertEquals("" to 0, type(PinInput.Backspace))

    @Test
    fun `refilling after backspace completes again`() =
        assertEquals("1239" to 2, type(*digits("1234"), PinInput.Backspace, PinInput.Digit('9')))

    @Test
    fun `non digits never become input`() {
        assertNull(pinDigitOf('a'.code))
        assertNull(pinDigitOf(' '.code))
        assertNull(pinDigitOf('٣'.code)) // Arabic-indic three is not an ASCII digit
        assertEquals(PinInput.Digit('7'), pinDigitOf('7'.code))
    }
}
