package org.abdat.syncboard.kernel

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AssetIdTest {

    @Test
    fun `the id is the sha-256 of the bytes in lowercase hex`() {
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", AssetId.of(ByteArray(0)).value)
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", AssetId.of("abc".encodeToByteArray()).value)
    }

    @Test
    fun `the same bytes give the same id`() {
        assertEquals(AssetId.of(byteArrayOf(1, 2, 3)), AssetId.of(byteArrayOf(1, 2, 3)))
    }

    @Test
    fun `parse accepts only 64 lowercase hex characters`() {
        val good = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
        assertEquals(good, AssetId.parse(good)?.value)
        assertNull(AssetId.parse(good.uppercase()))
        assertNull(AssetId.parse(good.dropLast(1)))
        assertNull(AssetId.parse(good + "0"))
        assertNull(AssetId.parse("../../etc/passwd"))
        assertNull(AssetId.parse(""))
    }
}
