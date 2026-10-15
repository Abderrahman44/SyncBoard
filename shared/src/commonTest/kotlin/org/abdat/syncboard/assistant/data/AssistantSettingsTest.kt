package org.abdat.syncboard.assistant.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.abdat.syncboard.assistant.domain.McpSettings
import org.abdat.syncboard.assistant.domain.McpToken
import org.abdat.syncboard.storage.createDatabase
import org.abdat.syncboard.storage.inMemoryDriver

class AssistantSettingsTest {

    private val db = createDatabase(inMemoryDriver())

    @Test
    fun `the server is off on port 7777 until set and settings survive a new store`() = runTest {
        val first = SqlDelightAssistantSettings(db, backgroundScope)
        assertEquals(McpSettings(), first.mcp.value)
        first.setMcpEnabled(true)
        first.setMcpPort(7790)
        val again = SqlDelightAssistantSettings(db, backgroundScope)
        assertEquals(McpSettings(enabled = true, port = 7790), again.mcp.first { it.enabled && it.port == 7790 })
    }

    @Test
    fun `only the token's hash is stored`() = runTest {
        val token = "kR3m8f2QpL0xYv9w1Tz6Hn4Jb7Cs5DgEaU-_iOoPqWe"
        val store = SqlDelightAssistantSettings(db, backgroundScope)
        store.setMcpTokenHash(McpToken.hash(token))
        val stored = db.settingQueries.get("mcp.tokenHash").executeAsOne()
        assertEquals(64, stored.length)
        assertFalse(token in stored)
        val everything = listOf("mcp.enabled", "mcp.port", "mcp.tokenHash").mapNotNull { db.settingQueries.get(it).executeAsOneOrNull() }
        assertTrue(everything.none { token in it })
    }

    @Test
    fun `the hash is lowercase hex SHA-256`() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", McpToken.hash("abc"))
    }
}
