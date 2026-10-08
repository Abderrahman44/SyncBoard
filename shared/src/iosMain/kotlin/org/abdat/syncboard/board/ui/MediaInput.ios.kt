package org.abdat.syncboard.board.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import org.abdat.syncboard.board.application.MediaSource

/** Phones and tablets insert media through the pickers; drag-and-drop is desktop only. */
internal actual fun Modifier.mediaDropTarget(
    enabled: Boolean,
    onHover: (Boolean) -> Unit,
    onDrop: (files: List<MediaSource>, position: Offset) -> Unit,
): Modifier = this

/** Pasting media is desktop only (media-items spec). */
internal actual suspend fun readClipboardMedia(): List<MediaSource> = emptyList()
