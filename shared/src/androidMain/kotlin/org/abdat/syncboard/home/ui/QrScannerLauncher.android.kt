package org.abdat.syncboard.home.ui

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

@Composable
actual fun rememberQrScannerLauncher(onScanned: (String) -> Unit): QrScannerLauncher {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val scanResult = result.data?.getStringExtra("SCAN_RESULT")
                ?: result.data?.dataString
            if (!scanResult.isNullOrBlank()) {
                onScanned(scanResult)
            }
        }
    }
    return remember(context, launcher) {
        object : QrScannerLauncher {
            override val isAvailable: Boolean = true

            override fun launch() {
                val zxingIntent = Intent("com.google.zxing.client.android.SCAN").apply {
                    putExtra("SCAN_MODE", "QR_CODE_MODE")
                }
                if (zxingIntent.resolveActivity(context.packageManager) != null) {
                    launcher.launch(zxingIntent)
                }
            }
        }
    }
}
