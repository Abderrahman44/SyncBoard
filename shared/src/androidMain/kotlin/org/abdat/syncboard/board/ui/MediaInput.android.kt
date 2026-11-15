package org.abdat.syncboard.board.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import org.abdat.syncboard.board.application.MediaSource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.dialogs.compose.rememberCameraPickerLauncher

/** Phones and tablets insert media through the pickers; drag-and-drop is desktop only. */
internal actual fun Modifier.mediaDropTarget(
    enabled: Boolean,
    onHover: (Boolean) -> Unit,
    onDrop: (files: List<MediaSource>, position: Offset) -> Unit,
): Modifier = this

/** Pasting media is desktop only (media-items spec). */
internal actual suspend fun readClipboardMedia(): List<MediaSource> = emptyList()

internal actual val cameraAvailable: Boolean = true

@Composable
internal actual fun rememberCameraLauncher(onPicked: (PlatformFile) -> Unit): () -> Unit {
    val current by rememberUpdatedState(onPicked)
    val launcher = rememberCameraPickerLauncher { file: PlatformFile? -> file?.let { current(it) } }
    return remember(launcher) { { launcher.launch() } }
}
