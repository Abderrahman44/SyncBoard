package org.abdat.syncboard.session.data

import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.abdat.syncboard.board.application.AssetFetchState
import org.abdat.syncboard.board.application.AssetStore
import org.abdat.syncboard.board.domain.AssetLimits
import org.abdat.syncboard.board.domain.CanvasItem
import org.abdat.syncboard.board.domain.MediaSniffer
import org.abdat.syncboard.board.domain.assetId
import org.abdat.syncboard.kernel.AssetId
import org.abdat.syncboard.kernel.HostAddress
import org.abdat.syncboard.session.application.AssetClient
import org.abdat.syncboard.session.application.DownloadResult

/**
 * A student's downloads of the pictures and sounds its board shows but its store lacks
 * (asset-transfer spec, design D6): at most [AssetLimits.studentConcurrentFetches] at once,
 * each checked against its hash before it is stored, retried after [retryMillis].
 */
class AssetFetcher(
    private val store: AssetStore,
    private val client: AssetClient,
    private val limits: AssetLimits = AssetLimits(),
    private val retryMillis: List<Long> = listOf(1_000, 2_000, 4_000),
) {
    private val _states = MutableStateFlow<Map<AssetId, AssetFetchState>>(emptyMap())

    /** Assets being fetched or given up on; an asset leaves once it is stored. */
    val states: StateFlow<Map<AssetId, AssetFetchState>> = _states.asStateFlow()

    /**
     * Fetches over one link until it is cancelled with that link. Each link starts afresh, so what
     * failed before is tried again after a reconnect.
     */
    suspend fun run(address: HostAddress, token: String, boards: Flow<List<CanvasItem>>) = coroutineScope {
        _states.value = emptyMap()
        val slots = Semaphore(limits.studentConcurrentFetches)
        val seen = HashSet<AssetId>()
        boards.collect { items ->
            for (id in items.mapNotNullTo(LinkedHashSet()) { it.assetId }) {
                if (!seen.add(id) || store.has(id)) continue
                set(id, AssetFetchState.Fetching)
                launch { slots.withPermit { fetch(address, token, id) } }
            }
        }
    }

    private suspend fun fetch(address: HostAddress, token: String, id: AssetId) {
        for (attempt in 0..retryMillis.size) {
            val result = client.download(address, token, id)
            if (result is DownloadResult.Fetched && keep(id, result.bytes)) {
                _states.update { it - id }
                return
            }
            retryMillis.getOrNull(attempt)?.let { delay(it) }
        }
        set(id, AssetFetchState.Failed)
    }

    /** Stores [bytes] only if they are what [id] names, in a stored media type. */
    private suspend fun keep(id: AssetId, bytes: ByteArray): Boolean {
        val type = MediaSniffer.sniff(bytes)?.takeIf { it.isStored } ?: return false
        if (AssetId.of(bytes) != id) return false
        store.put(bytes, type)
        return true
    }

    private fun set(id: AssetId, state: AssetFetchState) = _states.update { it + (id to state) }
}
