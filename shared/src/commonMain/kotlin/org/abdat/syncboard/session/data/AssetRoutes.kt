package org.abdat.syncboard.session.data

import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.abdat.syncboard.board.domain.AssetLimits
import org.abdat.syncboard.board.domain.MediaSniffer
import org.abdat.syncboard.kernel.AssetId
import org.abdat.syncboard.session.application.AssetGate

/** An HTTP answer to an `/asset` request, before any transport writes it. */
class AssetReply(val status: Int, val bytes: ByteArray? = null, val contentType: String? = null)

/**
 * The decisions behind `GET` and `PUT /asset/{hash}` (asset-transfer spec), in the spec's order:
 * id → token → permission → size → rate → hash → type. Transport-free, so the Ktor routes only
 * read the request and write the [AssetReply]. At most [AssetLimits.hostConcurrentRequests]
 * requests run at once; the rest wait.
 */
class AssetRoutes(
    private val gate: AssetGate,
    private val limits: AssetLimits = AssetLimits(),
) {
    private val slots = Semaphore(limits.hostConcurrentRequests)

    suspend fun get(hash: String, token: String?): AssetReply = slots.withPermit {
        val id = AssetId.parse(hash) ?: return@withPermit reply(BAD_REQUEST)
        if (token == null || gate.access(token) == null) return@withPermit reply(UNAUTHORIZED)
        val asset = gate.read(id) ?: return@withPermit reply(NOT_FOUND)
        AssetReply(OK, asset.bytes, asset.type.mime)
    }

    /** [readBody] reads at most its argument's bytes, so an endless body is never held in full. */
    suspend fun put(hash: String, token: String?, declaredLength: Long?, readBody: suspend (max: Int) -> ByteArray): AssetReply = slots.withPermit {
        val id = AssetId.parse(hash) ?: return@withPermit reply(BAD_REQUEST)
        val access = token?.let { gate.access(it) } ?: return@withPermit reply(UNAUTHORIZED)
        if (!access.canDraw) return@withPermit reply(FORBIDDEN)
        val max = limits.maxAssetBytes
        if (declaredLength != null && declaredLength > max) return@withPermit reply(TOO_LARGE)
        if (!gate.tryUpload(access.peerId)) return@withPermit reply(TOO_MANY)
        val bytes = readBody(max + 1)
        if (bytes.size > max) return@withPermit reply(TOO_LARGE)
        if (AssetId.of(bytes) != id) return@withPermit reply(BAD_REQUEST)
        val type = MediaSniffer.sniff(bytes)?.takeIf { it.isStored } ?: return@withPermit reply(UNSUPPORTED)
        if (bytes.size > if (type.isImage) limits.maxImageBytes else limits.maxSoundBytes) return@withPermit reply(TOO_LARGE)
        gate.store(bytes, type)
        reply(NO_CONTENT)
    }

    private fun reply(status: Int) = AssetReply(status)

    companion object {
        const val OK = 200
        const val NO_CONTENT = 204
        const val BAD_REQUEST = 400
        const val UNAUTHORIZED = 401
        const val FORBIDDEN = 403
        const val NOT_FOUND = 404
        const val TOO_LARGE = 413
        const val UNSUPPORTED = 415
        const val TOO_MANY = 429
    }
}
