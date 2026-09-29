package org.abdat.syncboard.designsystem.components

import kotlin.test.Test
import kotlin.test.assertEquals

class InitialsTest {

    @Test
    fun `initials from names`() {
        assertEquals("AH", initialsOf("Amina Haddad"))
        assertEquals("YA", initialsOf("Yacine"))
        assertEquals("SP", initialsOf("Sara's Pixel 8"))
        assertEquals("?", initialsOf(""))
    }
}
