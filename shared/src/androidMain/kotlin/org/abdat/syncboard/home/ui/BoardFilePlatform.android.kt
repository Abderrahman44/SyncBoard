package org.abdat.syncboard.home.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.cacheDir
import io.github.vinceglb.filekit.dialogs.FileKitType
import io.github.vinceglb.filekit.dialogs.shareFile
import io.github.vinceglb.filekit.div
import io.github.vinceglb.filekit.write
import kotlin.coroutines.cancellation.CancellationException
import org.abdat.syncboard.board.application.ExportedBoard

internal actual fun boardFilePickerType(): FileKitType = FileKitType.File()

/** Writes the file to the cache directory, then opens the share sheet on it. */
@Composable
internal actual fun rememberBoardExporter(): suspend (ExportedBoard) -> Unit = remember {
    { board ->
        try {
            val file = FileKit.cacheDir / board.fileName
            file.write(board.bytes)
            FileKit.shareFile(file)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Nothing to share; the board itself is unaffected.
        }
    }
}
