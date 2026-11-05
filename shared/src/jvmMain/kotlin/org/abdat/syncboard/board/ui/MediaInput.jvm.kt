package org.abdat.syncboard.board.ui

import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.awtTransferable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import java.awt.Image
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.awt.dnd.DropTargetDropEvent
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.ImageIO
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.abdat.syncboard.board.application.InMemoryMediaSource
import org.abdat.syncboard.board.application.MediaSource
import androidx.compose.runtime.Composable
import io.github.vinceglb.filekit.PlatformFile

@OptIn(ExperimentalComposeUiApi::class)
internal actual fun Modifier.mediaDropTarget(
    enabled: Boolean,
    onHover: (Boolean) -> Unit,
    onDrop: (files: List<MediaSource>, position: Offset) -> Unit,
): Modifier = composed {
    val density = LocalDensity.current.density
    val hover by rememberUpdatedState(onHover)
    val drop by rememberUpdatedState(onDrop)
    val target = remember(density) {
        object : DragAndDropTarget {
            override fun onEntered(event: DragAndDropEvent) = hover(true)
            override fun onExited(event: DragAndDropEvent) = hover(false)
            override fun onEnded(event: DragAndDropEvent) = hover(false)

            override fun onDrop(event: DragAndDropEvent): Boolean {
                hover(false)
                val files = event.awtTransferable.files().map(::DroppedFile)
                if (files.isEmpty()) return false
                // AWT reports the drop in window points; the board fills the window.
                val location = (event.nativeEvent as? DropTargetDropEvent)?.location
                drop(files, location?.let { Offset(it.x * density, it.y * density) } ?: Offset.Zero)
                return true
            }
        }
    }
    if (!enabled) this else dragAndDropTarget(
        shouldStartDragAndDrop = { event -> event.awtTransferable.isDataFlavorSupported(DataFlavor.javaFileListFlavor) },
        target = target,
    )
}

internal actual suspend fun readClipboardMedia(): List<MediaSource> = withContext(Dispatchers.IO) {
    val contents = try {
        Toolkit.getDefaultToolkit().systemClipboard.getContents(null)
    } catch (_: Exception) {
        null
    } ?: return@withContext emptyList()
    when {
        contents.isDataFlavorSupported(DataFlavor.javaFileListFlavor) -> contents.files().map(::DroppedFile)
        contents.isDataFlavorSupported(DataFlavor.imageFlavor) -> {
            val png = try {
                (contents.getTransferData(DataFlavor.imageFlavor) as? Image)?.toPng()
            } catch (_: Exception) {
                null
            }
            listOfNotNull(png?.let { InMemoryMediaSource(PASTED_NAME, it) })
        }
        else -> emptyList()
    }
}

private fun Transferable.files(): List<File> = try {
    (getTransferData(DataFlavor.javaFileListFlavor) as? List<*>).orEmpty().filterIsInstance<File>().filter { it.isFile }
} catch (_: Exception) {
    emptyList()
}

/** A screenshot on the clipboard, as PNG bytes for the import pipeline. */
private fun Image.toPng(): ByteArray? {
    val width = getWidth(null)
    val height = getHeight(null)
    if (width <= 0 || height <= 0) return null
    val buffered = this as? BufferedImage ?: BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB).also { copy ->
        val graphics = copy.createGraphics()
        graphics.drawImage(this, 0, 0, null)
        graphics.dispose()
    }
    return ByteArrayOutputStream().use { out -> if (ImageIO.write(buffered, "png", out)) out.toByteArray() else null }
}

private class DroppedFile(private val file: File) : MediaSource {
    override val name: String get() = file.name
    override val sizeBytes: Long get() = file.length()
    override suspend fun readBytes(): ByteArray = withContext(Dispatchers.IO) { file.readBytes() }
}

private const val PASTED_NAME = "Pasted image.png"

internal actual val cameraAvailable: Boolean = false

@Composable
internal actual fun rememberCameraLauncher(onPicked: (PlatformFile) -> Unit): () -> Unit = remember { {} }
