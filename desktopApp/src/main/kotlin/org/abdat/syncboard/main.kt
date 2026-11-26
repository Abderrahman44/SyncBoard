package org.abdat.syncboard

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import org.jetbrains.compose.resources.painterResource
import java.awt.Dimension
import java.awt.SplashScreen
import kotlin.system.exitProcess
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.abdat.syncboard.app.PlatformServices
import org.abdat.syncboard.app.di.AppGraph
import org.abdat.syncboard.assistant.data.McpStdioBridge
import org.abdat.syncboard.assistant.data.desktopAssistant
import org.abdat.syncboard.designsystem.icons.SbIcons
import org.abdat.syncboard.discovery.data.JmdnsMdnsPlatform
import org.abdat.syncboard.session.application.HostingKeepAlive
import org.abdat.syncboard.storage.DatabaseDriverFactory

/** Matches `packageVersion` in build.gradle.kts; MCP clients see it in `initialize`. */
private const val APP_VERSION = "1.0.1"

fun main(args: Array<String>) {
    // `SyncBoard --mcp-stdio`: the AI agent's own stdio bridge to a running SyncBoard (mcp-stdio-bridge
    // spec). It opens no window and touches no database, so it starts before Compose does.
    // The packaged launcher shows the JVM splash (app-branding spec); the bridge never opens a
    // window, so close it here or it would stay on screen while the bridge runs.
    if (McpStdioBridge.FLAG in args) runCatching { SplashScreen.getSplashScreen()?.close() }
    McpStdioBridge.runIfAsked(args, APP_VERSION)?.let { exitProcess(it) }
    desktop()
}

private fun desktop() = application {
    val windowState = rememberWindowState(size = DpSize(1280.dp, 800.dp))
    val graph = remember {
        // A desktop always hosts in the foreground, so it needs no keep-alive (SRS §4.3). Only the
        // desktop serves board tools to local AI agents (mcp-server spec).
        val services = PlatformServices(JmdnsMdnsPlatform(), HostingKeepAlive.None, assistant = desktopAssistant(APP_VERSION))
        AppGraph(getPlatform().deviceName, DatabaseDriverFactory(), services)
    }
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
        icon = painterResource(SbIcons.AppTile),
    ) {
        // Below ~720dp wide the app switches to the Compact layout instead of squeezing the rail.
        LaunchedEffect(Unit) { window.minimumSize = Dimension(720, 520) }
        App { graph }
    }
}
