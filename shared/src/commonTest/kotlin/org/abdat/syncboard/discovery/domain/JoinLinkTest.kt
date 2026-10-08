package org.abdat.syncboard.discovery.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.abdat.syncboard.kernel.HostAddress
import org.abdat.syncboard.session.domain.SessionName

class JoinLinkTest {

    @Test
    fun `a valid link is parsed`() {
        val link = JoinLink.parse("syncboard://join?h=192.168.1.20&p=8080&n=Physics%202B")
        assertEquals(HostAddress("192.168.1.20", 8080), link?.address)
        assertEquals("Physics 2B", link?.sessionName?.value)
    }

    @Test
    fun `the name is optional`() {
        val link = JoinLink.parse("syncboard://join?h=10.0.0.5&p=8080")
        assertEquals(HostAddress("10.0.0.5", 8080), link?.address)
        assertNull(link?.sessionName)
    }

    @Test
    fun `names with spaces and non-ascii letters survive a round trip`() {
        listOf("Physique 2B · ondes", "الفيزياء", "Math & Info = 100%", "a+b").forEach { raw ->
            val link = JoinLink(HostAddress("192.168.1.20", 49152), SessionName.parse(raw).getOrThrow())
            val uri = link.toUri()
            assertEquals(link, JoinLink.parse(uri), uri)
            assertTrue(uri.all { it in ' '..'~' }, "the uri stays printable ascii: $uri")
        }
    }

    @Test
    fun `port boundaries`() {
        assertNotNull(JoinLink.parse("syncboard://join?h=10.0.0.5&p=1"))
        assertNotNull(JoinLink.parse("syncboard://join?h=10.0.0.5&p=65535"))
        assertNull(JoinLink.parse("syncboard://join?h=10.0.0.5&p=0"))
        assertNull(JoinLink.parse("syncboard://join?h=10.0.0.5&p=65536"))
    }

    @Test
    fun `length boundary is 512 characters`() {
        val base = "syncboard://join?h=10.0.0.5&p=8080&x="
        assertNotNull(JoinLink.parse(base + "a".repeat(512 - base.length)))
        assertNull(JoinLink.parse(base + "a".repeat(513 - base.length)))
    }

    @Test
    fun `wrong scheme or host is rejected`() {
        assertNull(JoinLink.parse("https://join?h=10.0.0.5&p=8080"))
        assertNull(JoinLink.parse("syncboard://open?h=10.0.0.5&p=8080"))
        assertNull(JoinLink.parse("syncboard:join?h=10.0.0.5&p=8080"))
        assertNull(JoinLink.parse("syncboard://join"))
    }

    @Test
    fun `a bad or missing address is rejected`() {
        assertNull(JoinLink.parse("syncboard://join?h=999.1.1.1&p=8080"))
        assertNull(JoinLink.parse("syncboard://join?h=example.com&p=8080"))
        assertNull(JoinLink.parse("syncboard://join?h=10.0.0.5"))
        assertNull(JoinLink.parse("syncboard://join?p=8080"))
    }

    @Test
    fun `non-printable input is rejected`() {
        assertNull(JoinLink.parse("syncboard://join?h=10.0.0.5&p=8080\n"))
        assertNull(JoinLink.parse("syncboard://join?h=10.0.0.5&p=8080&n=é"))
    }

    @Test
    fun `an invalid name is dropped and the address kept`() {
        val withLineBreak = JoinLink.parse("syncboard://join?h=10.0.0.5&p=8080&n=a%0Ab")
        assertEquals(HostAddress("10.0.0.5", 8080), withLineBreak?.address)
        assertNull(withLineBreak?.sessionName)
        assertNull(JoinLink.parse("syncboard://join?h=10.0.0.5&p=8080&n=%FF%FE")?.sessionName)
        assertNull(JoinLink.parse("syncboard://join?h=10.0.0.5&p=8080&n=%4")?.sessionName)
        assertNull(JoinLink.parse("syncboard://join?h=10.0.0.5&p=8080&n=" + "a".repeat(41))?.sessionName)
    }

    @Test
    fun `unknown parameters and case in scheme are tolerated`() {
        assertEquals(HostAddress("10.0.0.5", 8080), JoinLink.parse("SyncBoard://JOIN?v=2&h=10.0.0.5&p=8080&pin=1234")?.address)
    }

    @Test
    fun `the link carries no pin`() {
        val uri = JoinLink(HostAddress("10.0.0.5", 8080), null).toUri()
        assertEquals("syncboard://join?h=10.0.0.5&p=8080", uri)
    }
}
