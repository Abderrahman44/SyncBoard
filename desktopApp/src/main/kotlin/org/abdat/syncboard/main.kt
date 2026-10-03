package org.abdat.syncboard

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import java.awt.Dimension
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.abdat.syncboard.app.di.AppGraph
import org.abdat.syncboard.storage.DatabaseDriverFactory

fun main() = application {
    val windowState = rememberWindowState(size = DpSize(1280.dp, 800.dp))
    val graph = remember { AppGraph(getPlatform().deviceName, DatabaseDriverFactory()) }
    Window(
        onCloseRequest = {
            // End or leave the session so peers see it at once, then save unsaved edits (REQ-3.9.1).
            // Never hang the close.
            runBlocking {
                withTimeoutOrNull(2.seconds) {
                    graph.shutdownSessions()
                    graph.flushAll()
                }
            }
            exitApplication()
        },
        state = windowState,
        title = "SyncBoard",
    ) {
        // Below ~720dp wide the app switches to the Compact layout instead of squeezing the rail.
        LaunchedEffect(Unit) { window.minimumSize = Dimension(720, 520) }
        App { graph }
    }
}
