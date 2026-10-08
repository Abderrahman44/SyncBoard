package org.abdat.syncboard.session.data

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import org.abdat.syncboard.board.data.InMemoryAssetStore
import org.abdat.syncboard.board.domain.Asset
import org.abdat.syncboard.board.domain.AssetLimits
import org.abdat.syncboard.board.domain.MediaType
import org.abdat.syncboard.kernel.AssetId
import org.abdat.syncboard.kernel.PeerId
import org.abdat.syncboard.session.application.AssetAccess
import org.abdat.syncboard.session.application.AssetGate

class AssetRoutesTest {

    private val store = InMemoryAssetStore()
    private val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) + ByteArray(32) { it.toByte() }
    private val id = AssetId.of(png)
    private val drawer = "d".repeat(32)
    private val viewer = "v".repeat(32)
    private var uploadsLeft = Int.MAX_VALUE

    private val gate = object : AssetGate {
        override suspend fun access(token: String) = when (token) {
            drawer -> AssetAccess(PeerId("s1"), canDraw = true)
            viewer -> AssetAccess(PeerId("s2"), canDraw = false)
            else -> null
        }
        override suspend fun tryUpload(peer: PeerId) = uploadsLeft-- > 0
        override suspend fun read(id: AssetId): Asset? = store.get(id)
        override suspend fun store(bytes: ByteArray, type: MediaType) {
            store.put(bytes, type)
        }
    }

    private val routes = AssetRoutes(gate)

    /** A body reader that records how much it was allowed to read. */
    private class Body(private val bytes: ByteArray) {
        var max = -1
        val read: suspend (Int) -> ByteArray = { limit -> max = limit; bytes.copyOf(minOf(limit, bytes.size)) }
    }

    private suspend fun put(token: String? = drawer, bytes: ByteArray = png, hash: String = id.value, declared: Long? = bytes.size.toLong()) =
        routes.put(hash, token, declared, Body(bytes).read).status

    @Test
    fun `an upload is stored and then served`() = runTest {
        assertEquals(204, put())
        assertTrue(store.has(id))
        val reply = routes.get(id.value, viewer)
        assertEquals(200, reply.status)
        assertContentEquals(png, reply.bytes)
        assertEquals("image/png", reply.contentType)
        // Idempotent: the same upload again is fine.
        assertEquals(204, put())
    }

    @Test
    fun `a bad hash is 400 before anything else`() = runTest {
        assertEquals(400, routes.get("../../etc/passwd", null).status)
        assertEquals(400, put(token = null, hash = "nope"))
    }

    @Test
    fun `no token or a dead token is 401`() = runTest {
        assertEquals(401, routes.get(id.value, null).status)
        assertEquals(401, routes.get(id.value, "x".repeat(32)).status)
        assertEquals(401, put(token = null))
    }

    @Test
    fun `a view-only student may read but not upload`() = runTest {
        assertEquals(403, put(token = viewer))
        assertFalse(store.has(id))
    }

    @Test
    fun `an unknown asset is 404`() = runTest {
        assertEquals(404, routes.get(id.value, drawer).status)
    }

    @Test
    fun `bytes that do not match the hash are 400 and not stored`() = runTest {
        assertEquals(400, put(bytes = png + 1))
        assertFalse(store.has(id))
    }

    @Test
    fun `an oversized body is cut off and refused whatever its header says`() = runTest {
        val huge = ByteArray(50 shl 20)
        assertEquals(413, put(bytes = huge, declared = huge.size.toLong()))
        val body = Body(huge)
        assertEquals(413, routes.put(AssetId.of(huge).value, drawer, null, body.read).status)
        assertEquals(AssetLimits().maxAssetBytes + 1, body.max)
    }

    @Test
    fun `a picture over the image limit is 413 even under the sound limit`() = runTest {
        val big = png + ByteArray(AssetLimits().maxImageBytes)
        assertEquals(413, put(bytes = big, hash = AssetId.of(big).value))
    }

    @Test
    fun `bytes that are not a stored media type are 415`() = runTest {
        val gif = "GIF89a".encodeToByteArray() + ByteArray(16)
        assertEquals(415, put(bytes = gif, hash = AssetId.of(gif).value))
    }

    @Test
    fun `uploads past the peer's budget are 429`() = runTest {
        uploadsLeft = 1
        assertEquals(204, put())
        assertEquals(429, put())
    }
}
