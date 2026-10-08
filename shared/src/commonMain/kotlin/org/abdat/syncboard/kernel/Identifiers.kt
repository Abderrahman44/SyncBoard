package org.abdat.syncboard.kernel

import kotlin.jvm.JvmInline
import org.kotlincrypto.hash.sha2.SHA256

@JvmInline
value class SessionId(val value: String)

@JvmInline
value class BoardId(val value: String)

@JvmInline
value class PeerId(val value: String)

@JvmInline
value class ItemId(val value: String)

/**
 * The content address of an image or sound: the lowercase hex SHA-256 of its bytes (board-assets
 * spec). Build one with [of] or [parse]; anything else is not an asset id.
 */
@JvmInline
value class AssetId private constructor(val value: String) {
    companion object {
        private const val LENGTH = 64

        fun of(bytes: ByteArray): AssetId = AssetId(SHA256().digest(bytes).toHex())

        /** Null unless [raw] is exactly 64 lowercase hex characters. */
        fun parse(raw: String): AssetId? =
            if (raw.length == LENGTH && raw.all { it in '0'..'9' || it in 'a'..'f' }) AssetId(raw) else null
    }
}

internal fun ByteArray.toHex(): String = buildString(size * 2) {
    for (byte in this@toHex) {
        val v = byte.toInt() and 0xFF
        append(HEX[v shr 4])
        append(HEX[v and 0x0F])
    }
}

private const val HEX = "0123456789abcdef"
