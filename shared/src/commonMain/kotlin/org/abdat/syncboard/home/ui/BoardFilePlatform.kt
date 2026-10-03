package org.abdat.syncboard.home.ui

import androidx.compose.runtime.Composable
import io.github.vinceglb.filekit.dialogs.FileKitType
import org.abdat.syncboard.board.application.ExportedBoard

/**
 * Which files the import picker offers. Desktop filters to `.syncboard`; Android and iOS can't
 * map an unregistered extension to a MIME type or UTType, so they show every file and the import
 * validation rejects anything else.
 */
internal expect fun boardFilePickerType(): FileKitType

/** Hands an exported board to the user: a save dialog on desktop, the share sheet on phones and tablets. */
@Composable
internal expect fun rememberBoardExporter(): suspend (ExportedBoard) -> Unit
