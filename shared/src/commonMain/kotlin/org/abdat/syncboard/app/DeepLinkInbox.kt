package org.abdat.syncboard.app

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Links the OS hands to the app (`syncboard://join?…`, design D8), waiting until Home takes them.
 * Process-wide, because the OS can deliver a link before the app graph exists (a cold start from
 * the camera app). Holds only the latest link; nothing here trusts or parses it.
 */
object DeepLinkInbox {
    private val pending = MutableStateFlow<String?>(null)
    val links: StateFlow<String?> = pending.asStateFlow()

    fun deliver(uri: String) {
        pending.value = uri
    }

    /** Takes [uri] if it is still the pending link, so it is handled exactly once. */
    fun consume(uri: String) {
        pending.compareAndSet(uri, null)
    }
}
