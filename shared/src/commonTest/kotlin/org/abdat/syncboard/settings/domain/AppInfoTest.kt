package org.abdat.syncboard.settings.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.abdat.syncboard.BuildInfo

class AppInfoTest {

    @Test
    fun `the links open mail and https and copy a plain address`() {
        assertEquals("mailto:a.abdat@esi-sba.dz", AppInfo.Email.uri)
        assertEquals("a.abdat@esi-sba.dz", AppInfo.Email.copyText)
        listOf(AppInfo.GitHub, AppInfo.LinkedIn).forEach { link ->
            assertTrue(link.uri.startsWith("https://"), link.label)
            assertEquals(link.uri, link.copyText)
            assertTrue(link.uri.none(Char::isWhitespace), link.label)
        }
        assertEquals(listOf("Email", "GitHub", "LinkedIn"), AppInfo.links.map { it.label })
    }

    @Test
    fun `the version comes from the build`() {
        assertTrue(Regex("""^\d+\.\d+\.\d+.*""").matches(BuildInfo.VERSION), BuildInfo.VERSION)
    }
}
