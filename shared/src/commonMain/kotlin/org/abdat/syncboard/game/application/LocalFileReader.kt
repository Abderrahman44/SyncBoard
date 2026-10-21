package org.abdat.syncboard.game.application

/**
 * Reads bytes from a local file on this computer (game-tools spec).
 */
fun interface LocalFileReader {
    suspend fun readBytes(absolutePath: String, maxBytes: Long): Result<ByteArray>
}

expect fun platformLocalFileReader(): LocalFileReader
