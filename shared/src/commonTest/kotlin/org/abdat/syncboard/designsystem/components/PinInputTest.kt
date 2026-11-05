package org.abdat.syncboard.designsystem.components

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PinInputTest {

    private fun type(vararg inputs: PinInput): String = inputs.fold("") { value, input -> pinStep(value, input) }

    private fun digits(text: String) = text.map { PinInput.Digit(it) }.toTypedArray()

    private fun states(value: String) = pinSlotsOf(value).map { it.state }

    @Test
    fun `digits are appended up to six`() = assertEquals("482137", type(*digits("482137")))

    @Test
    fun `digits past the sixth are ignored`() = assertEquals("482137", type(*digits("4821379")))

    @Test
    fun `backspace removes the last digit`() =
        assertEquals("12", type(*digits("123"), PinInput.Backspace))

    @Test
    fun `backspace on an empty value stays empty`() = assertEquals("", type(PinInput.Backspace))

    @Test
    fun `non digits never become input`() {
        assertNull(pinDigitOf('a'.code))
        assertNull(pinDigitOf(' '.code))
        assertNull(pinDigitOf('٣'.code)) // Arabic-indic three is not an ASCII digit
        assertEquals(PinInput.Digit('7'), pinDigitOf('7'.code))
    }

    @Test
    fun `an empty pin shows four slots with the first active`() = assertEquals(
        listOf(PinSlotState.Active, PinSlotState.Empty, PinSlotState.Empty, PinSlotState.Empty),
        states(""),
    )

    @Test
    fun `two digits fill two slots and activate the third`() = assertEquals(
        listOf(PinSlotState.Filled, PinSlotState.Filled, PinSlotState.Active, PinSlotState.Empty),
        states("48"),
    )

    @Test
    fun `four digits add one optional slot`() = assertEquals(
        listOf(PinSlotState.Filled, PinSlotState.Filled, PinSlotState.Filled, PinSlotState.Filled, PinSlotState.Optional),
        states("4821"),
    )

    @Test
    fun `five digits add the sixth optional slot`() = assertEquals(
        List(5) { PinSlotState.Filled } + PinSlotState.Optional,
        states("48213"),
    )

    @Test
    fun `six digits fill six slots and show no more`() = assertEquals(List(6) { PinSlotState.Filled }, states("482137"))

    @Test
    fun `filled slots carry their digit`() = assertEquals(listOf('4', '8', null, null), pinSlotsOf("48").map { it.digit })
}
