package org.abdat.syncboard.designsystem.components

import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import kotlin.test.Test
import kotlin.test.assertEquals

class TileLabelSizeTest {

    /** A fake measurer: every character is `size` wide, and lines wrap on spaces only. */
    private fun fit(label: String, width: Int): TextUnit = tileLabelSize(
        label, width,
        measure = { text, size -> (text.length * size.value).toInt() },
        lines = { text, size ->
            var lines = 1
            var used = 0
            text.split(' ').forEach { word ->
                val w = (word.length * size.value).toInt()
                val needed = if (used == 0) w else used + size.value.toInt() + w
                if (needed > width && used > 0) { lines++; used = w } else used = needed
            }
            lines
        },
    )

    @Test
    fun `fits at 12sp when every word fits`() = assertEquals(12.sp, fit("Board", 100))

    @Test
    fun `steps down to 11sp`() = assertEquals(11.sp, fit("Connecter", 100)) // 9 chars: 108 at 12, 99 at 11

    @Test
    fun `steps down to 10sp`() = assertEquals(10.sp, fit("Connecteurs", 110)) // 11 chars: 132 at 12, 121 at 11, 110 at 10

    @Test
    fun `falls back to 10sp when nothing fits`() = assertEquals(10.sp, fit("Connecteurs", 50))

    @Test
    fun `a single long word never splits so it takes the floor`() = assertEquals(10.sp, fit("Anticonstitutionnellement", 200))

    @Test
    fun `more than two lines steps down`() = assertEquals(10.sp, fit("aa bb cc dd ee", 40)) // 12sp: 3 lines
}
