package org.abdat.syncboard.home.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.dialogs.FileKitType
import io.github.vinceglb.filekit.dialogs.openFileSaver
import io.github.vinceglb.filekit.write
import kotlin.coroutines.cancellation.CancellationException
import org.abdat.syncboard.board.application.ExportBoardUseCase
import org.abdat.syncboard.board.application.ExportedBoard

internal actual fun boardFilePickerType(): FileKitType = FileKitType.File(setOf(ExportBoardUseCase.EXTENSION))

/** Desktop has no share sheet: a save dialog, pre-filled with the board's file name. */
@Composable
internal actual fun rememberBoardExporter(): suspend (ExportedBoard) -> Unit = remember {
    { board ->
        try {
            FileKit.openFileSaver(
                suggestedName = board.fileName.removeSuffix(".${ExportBoardUseCase.EXTENSION}"),
                extension = ExportBoardUseCase.EXTENSION,
            )?.write(board.bytes)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // The user sees no file; the board itself is unaffected.
        }
    }
}
