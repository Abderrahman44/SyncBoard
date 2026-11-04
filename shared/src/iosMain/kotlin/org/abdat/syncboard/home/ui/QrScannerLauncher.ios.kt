package org.abdat.syncboard.home.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

@Composable
actual fun rememberQrScannerLauncher(onScanned: (String) -> Unit): QrScannerLauncher = remember {
    object : QrScannerLauncher {
        override val isAvailable: Boolean = false
        override fun launch() = Unit
    }
}
