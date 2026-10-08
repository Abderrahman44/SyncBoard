package org.abdat.syncboard.home.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

/** Desktops have no local-network permission; the OS firewall may still prompt on first bind. */
@Composable
actual fun rememberLocalNetworkAccess(): LocalNetworkAccess = remember {
    object : LocalNetworkAccess {
        override fun request(forHosting: Boolean, onResult: (Boolean) -> Unit) = onResult(true)
        override val canOpenSettings: Boolean = false
        override fun openSettings() = Unit
    }
}
