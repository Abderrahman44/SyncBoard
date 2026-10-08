package org.abdat.syncboard.home.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import platform.Foundation.NSURL
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationOpenSettingsURLString

/**
 * iOS cannot be asked for Local Network access ahead of time, nor queried: the prompt appears on
 * the first Bonjour or local connection, and a denial comes back from discovery as
 * `PermissionDenied` (design D9). So requests always proceed.
 */
@Composable
actual fun rememberLocalNetworkAccess(): LocalNetworkAccess = remember {
    object : LocalNetworkAccess {
        override fun request(forHosting: Boolean, onResult: (Boolean) -> Unit) = onResult(true)

        override val canOpenSettings: Boolean = true

        override fun openSettings() {
            val url = NSURL.URLWithString(UIApplicationOpenSettingsURLString) ?: return
            UIApplication.sharedApplication.openURL(url, options = emptyMap<Any?, Any>(), completionHandler = null)
        }
    }
}
