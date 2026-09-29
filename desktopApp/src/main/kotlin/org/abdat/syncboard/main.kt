package org.abdat.syncboard

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import java.awt.Dimension

fun main() = application {
    val windowState = rememberWindowState(size = DpSize(1280.dp, 800.dp))
    Window(
        onCloseRequest = ::exitApplication,
        state = windowState,
        title = "SyncBoard",
    ) {
        // Below ~720dp wide the app switches to the Compact layout instead of squeezing the rail.
        LaunchedEffect(Unit) { window.minimumSize = Dimension(720, 520) }
        App()
    }
}
