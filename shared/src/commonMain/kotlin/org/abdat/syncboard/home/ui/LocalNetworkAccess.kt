package org.abdat.syncboard.home.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable

/**
 * The platform's local-network permission, asked just in time (hosting-keep-alive spec, design D9).
 * Android 17+ has a runtime permission; iOS has none that can be queried (its prompt follows the
 * first mDNS operation, and a denial comes back through discovery); desktops need none.
 */
@Stable
interface LocalNetworkAccess {
    /**
     * Asks if needed, then calls [onResult] with whether hosting or browsing can work.
     * [forHosting] also asks to show the hosting notification (Android 13+); its answer does not
     * change the result.
     */
    fun request(forHosting: Boolean, onResult: (granted: Boolean) -> Unit)

    /** Opens SyncBoard's page in the system settings; false where there is none (desktop). */
    val canOpenSettings: Boolean

    fun openSettings()
}

@Composable
expect fun rememberLocalNetworkAccess(): LocalNetworkAccess
