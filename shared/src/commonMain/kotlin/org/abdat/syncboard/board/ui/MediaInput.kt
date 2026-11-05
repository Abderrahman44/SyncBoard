package org.abdat.syncboard.board.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.dialogs.FileKitType
import io.github.vinceglb.filekit.dialogs.compose.rememberFilePickerLauncher
import io.github.vinceglb.filekit.name
import io.github.vinceglb.filekit.readBytes
import io.github.vinceglb.filekit.size
import org.abdat.syncboard.board.application.MediaSource
import org.abdat.syncboard.board.presentation.MediaKind

/**
 * The platform's own pickers for Insert (media-items spec): the photo picker or photo library for
 * images, the file picker filtered to MP3 and WAV for sounds, and the camera for photos where
 * [cameraAvailable]. Returns the launcher.
 */
@Composable
internal fun rememberMediaPickers(onPicked: (MediaSource) -> Unit): (MediaKind) -> Unit {
    val current by rememberUpdatedState(onPicked)
    val image = rememberFilePickerLauncher(type = FileKitType.Image) { file: PlatformFile? ->
        file?.let { current(PickedMedia(it)) }
    }
    val sound = rememberFilePickerLauncher(type = FileKitType.File(SOUND_EXTENSIONS)) { file: PlatformFile? ->
        file?.let { current(PickedMedia(it)) }
    }
    val camera = rememberCameraLauncher { file -> current(PickedMedia(file)) }
    return remember(image, sound, camera) {
        { kind ->
            when (kind) {
                MediaKind.Image -> image.launch()
                MediaKind.Sound -> sound.launch()
                MediaKind.Photo -> camera()
            }
        }
    }
}

/** True where Insert → Photo can open a camera (Android and iOS); false on desktop. */
internal expect val cameraAvailable: Boolean

/** The system camera through FileKit; [onPicked] gets the saved photo. A no-op where there is no camera. */
@Composable
internal expect fun rememberCameraLauncher(onPicked: (PlatformFile) -> Unit): () -> Unit

/** A picked file; its size comes from file metadata, so it is checked before reading. */
private class PickedMedia(private val file: PlatformFile) : MediaSource {
    override val name: String get() = file.name
    override val sizeBytes: Long get() = file.size()
    override suspend fun readBytes(): ByteArray = file.readBytes()
}

private val SOUND_EXTENSIONS = setOf("mp3", "wav")

/**
 * Accepts files dragged from the operating system onto the board (desktop only; elsewhere this is
 * the modifier unchanged). [onHover] reports a drag over the board; [onDrop] gets the files and the
 * drop point in board pixels.
 */
internal expect fun Modifier.mediaDropTarget(
    enabled: Boolean,
    onHover: (Boolean) -> Unit,
    onDrop: (files: List<MediaSource>, position: Offset) -> Unit,
): Modifier

/** An image on the clipboard (bitmap data or copied files), for Ctrl/Cmd+V; empty when there is none. */
internal expect suspend fun readClipboardMedia(): List<MediaSource>
