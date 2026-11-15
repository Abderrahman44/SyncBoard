package org.abdat.syncboard.home.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable

@Stable
interface QrScannerLauncher {
    val isAvailable: Boolean
    fun launch()
}

@Composable
expect fun rememberQrScannerLauncher(onScanned: (String) -> Unit): QrScannerLauncher
