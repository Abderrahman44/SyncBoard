package org.abdat.syncboard.session.application

import org.abdat.syncboard.board.domain.Asset
import org.abdat.syncboard.board.domain.MediaType
import org.abdat.syncboard.kernel.AssetId
import org.abdat.syncboard.kernel.HostAddress
import org.abdat.syncboard.kernel.PeerId

/** What a live asset token grants (asset-transfer spec). */
data class AssetAccess(val peerId: PeerId, val canDraw: Boolean)

/**
 * The hosting session behind the host's `/asset/{hash}` routes: who a token belongs to, the
 * per-peer upload budget, and the host's asset store.
 */
interface AssetGate {
    /** The peer whose open link holds [token], or null when no open link does. */
    suspend fun access(token: String): AssetAccess?

    /** Takes one of [peer]'s uploads for this minute; false when its budget is spent. */
    suspend fun tryUpload(peer: PeerId): Boolean

    suspend fun read(id: AssetId): Asset?

    /** Stores bytes already checked for their hash, type and size. */
    suspend fun store(bytes: ByteArray, type: MediaType)
}

/** A student's side of `/asset/{hash}`. Implemented over HTTP by the Ktor client. */
interface AssetClient {
    suspend fun upload(address: HostAddress, token: String, asset: Asset): UploadResult
    suspend fun download(address: HostAddress, token: String, id: AssetId): DownloadResult
}

sealed interface UploadResult {
    /** The host holds the asset now (204). */
    data object Stored : UploadResult

    /** The host answered with an error status: the change that needs this asset is refused. */
    data class Refused(val status: Int) : UploadResult

    /** No answer: the link is likely gone too, so the change waits for the reconnect. */
    data object Unreachable : UploadResult
}

sealed interface DownloadResult {
    class Fetched(val bytes: ByteArray) : DownloadResult

    /** An error status, or no answer; worth retrying either way. */
    data object Failed : DownloadResult
}

/** The header that carries the asset token (asset-transfer spec). */
const val ASSET_TOKEN_HEADER = "X-SyncBoard-Token"
