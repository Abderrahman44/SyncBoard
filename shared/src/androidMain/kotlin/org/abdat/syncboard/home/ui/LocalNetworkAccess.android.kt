package org.abdat.syncboard.home.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat

/** `ACCESS_LOCAL_NETWORK` exists from API 37; older devices grant local networking with INTERNET. */
private const val LOCAL_NETWORK_API = 37

@Composable
actual fun rememberLocalNetworkAccess(): LocalNetworkAccess {
    val context = LocalContext.current
    // Remembered, so the launcher's callback and the request see the same pending answer across recompositions.
    val pending = remember { PendingResult() }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
        val granted = Build.VERSION.SDK_INT < LOCAL_NETWORK_API || results[Manifest.permission.ACCESS_LOCAL_NETWORK] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_LOCAL_NETWORK) == PackageManager.PERMISSION_GRANTED
        pending.take()?.invoke(granted)
    }
    return remember(context, launcher, pending) {
        object : LocalNetworkAccess {
            override fun request(forHosting: Boolean, onResult: (Boolean) -> Unit) {
                val wanted = buildList {
                    if (Build.VERSION.SDK_INT >= LOCAL_NETWORK_API) add(Manifest.permission.ACCESS_LOCAL_NETWORK)
                    if (forHosting && Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
                }.filter { ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED }
                if (wanted.isEmpty()) {
                    onResult(true)
                    return
                }
                pending.callback = onResult
                launcher.launch(wanted.toTypedArray())
            }

            override val canOpenSettings: Boolean = true

            override fun openSettings() {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
        }
    }
}

private class PendingResult {
    var callback: ((Boolean) -> Unit)? = null

    fun take(): ((Boolean) -> Unit)? = callback.also { callback = null }
}
