package org.abdat.syncboard.home.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.dialogs.compose.rememberFilePickerLauncher
import io.github.vinceglb.filekit.readBytes
import io.github.vinceglb.filekit.size
import kotlinx.coroutines.delay
import org.abdat.syncboard.board.application.BoardFileSource
import org.abdat.syncboard.board.application.ExportedBoard
import org.abdat.syncboard.board.domain.BoardSummary
import org.abdat.syncboard.designsystem.adaptive.LayoutMode
import org.abdat.syncboard.designsystem.adaptive.LocalLayoutMode
import org.abdat.syncboard.designsystem.components.ButtonStyle
import org.abdat.syncboard.designsystem.components.FieldError
import org.abdat.syncboard.designsystem.components.FloatingSurface
import org.abdat.syncboard.designsystem.components.SbButton
import org.abdat.syncboard.designsystem.components.SbIconButton
import org.abdat.syncboard.designsystem.components.SbTextField
import org.abdat.syncboard.designsystem.icons.SbIcon
import org.abdat.syncboard.designsystem.icons.SbIcons
import org.abdat.syncboard.designsystem.preview.PreviewDims
import org.abdat.syncboard.designsystem.preview.SyncBoardPreview
import org.abdat.syncboard.designsystem.theme.Elevation
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme
import org.abdat.syncboard.home.presentation.DeleteBoardUi
import org.abdat.syncboard.home.presentation.HomeAction
import org.abdat.syncboard.home.presentation.ImportError
import org.abdat.syncboard.home.presentation.RenameBoardUi
import org.abdat.syncboard.kernel.BoardId
import org.abdat.syncboard.kernel.InvalidText
import org.abdat.syncboard.kernel.TextLimits
import org.jetbrains.compose.resources.DrawableResource

/** The overflow button on a board card: 48dp on touch layouts, 36dp with a mouse (REQ-4.2.6). */
@Composable
internal fun BoardCardMenu(board: BoardSummary, onAction: (HomeAction) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val size = if (LocalLayoutMode.current == LayoutMode.Compact) 48.dp else 36.dp
    Box {
        SbIconButton(SbIcons.More, "More actions for ${board.title.value}", { open = true }, size = size)
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = SyncBoardTheme.colors.surface) {
            fun pick(action: HomeAction): () -> Unit = { open = false; onAction(action) }
            // Host first, as in screen 03; Delete sits apart under a divider.
            LibraryMenuItem("Host from this board", SbIcons.Broadcast, pick(HomeAction.HostFromBoard(board.id)))
            LibraryMenuItem("Rename", SbIcons.Text, pick(HomeAction.RenameBoard(board.id)))
            LibraryMenuItem("Duplicate", SbIcons.Copy, pick(HomeAction.DuplicateBoard(board.id)))
            LibraryMenuItem("Export", SbIcons.Share, pick(HomeAction.ExportBoard(board.id)))
            HorizontalDivider(Modifier.padding(horizontal = SyncBoardTheme.spacing.sm), color = SyncBoardTheme.colors.outlineVariant)
            LibraryMenuItem("Delete", SbIcons.Delete, pick(HomeAction.RequestDeleteBoard(board.id)), destructive = true)
        }
    }
}

@Composable
internal fun LibraryMenuItem(text: String, icon: DrawableResource, onClick: () -> Unit, destructive: Boolean = false) {
    val color = if (destructive) SyncBoardTheme.colors.error else SyncBoardTheme.colors.onSurface
    DropdownMenuItem(
        text = { Text(text, style = SyncBoardTheme.typography.body, color = color) },
        leadingIcon = { SbIcon(icon, null, tint = color, size = 18.dp) },
        onClick = onClick,
    )
}

@Composable
internal fun RenameBoardDialog(rename: RenameBoardUi, onAction: (HomeAction) -> Unit) {
    Dialog(onDismissRequest = { onAction(HomeAction.DismissRename) }) {
        RenameBoardDialogContent(rename, onAction)
    }
}

@Composable
internal fun RenameBoardDialogContent(rename: RenameBoardUi, onAction: (HomeAction) -> Unit = {}) {
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    LibraryDialogFrame("Rename board", onClose = { onAction(HomeAction.DismissRename) }) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            Text("Title", style = SyncBoardTheme.typography.label, color = colors.onSurfaceMuted)
            SbTextField(
                value = rename.title,
                onValueChange = { onAction(HomeAction.RenameTitleChanged(it)) },
                isError = rename.error != null,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onAction(HomeAction.ConfirmRename) }),
            )
            when (rename.error) {
                InvalidText.Reason.Blank -> FieldError("Give the board a title")
                InvalidText.Reason.TooLong -> FieldError("Keep it under ${TextLimits().boardTitle} characters")
                InvalidText.Reason.BadCharacter -> FieldError("Use letters, numbers and punctuation only")
                null -> Unit
            }
        }
        DialogActions {
            SbButton("Cancel", { onAction(HomeAction.DismissRename) }, style = ButtonStyle.Ghost)
            SbButton("Rename", { onAction(HomeAction.ConfirmRename) }, enabled = rename.title.isNotBlank())
        }
    }
}

@Composable
internal fun DeleteBoardDialog(confirm: DeleteBoardUi, onAction: (HomeAction) -> Unit) {
    Dialog(onDismissRequest = { onAction(HomeAction.DismissDeleteBoard) }) {
        DeleteBoardDialogContent(confirm, onAction)
    }
}

@Composable
internal fun DeleteBoardDialogContent(confirm: DeleteBoardUi, onAction: (HomeAction) -> Unit = {}) {
    LibraryDialogFrame("Delete “${confirm.title}”?", onClose = { onAction(HomeAction.DismissDeleteBoard) }) {
        Text(
            "The board and everything on it will be removed from this device. This can't be undone.",
            style = SyncBoardTheme.typography.body,
            color = SyncBoardTheme.colors.onSurfaceMuted,
        )
        DialogActions {
            SbButton("Cancel", { onAction(HomeAction.DismissDeleteBoard) }, style = ButtonStyle.Ghost)
            SbButton("Delete", { onAction(HomeAction.ConfirmDeleteBoard) }, style = ButtonStyle.Danger, icon = SbIcons.Delete)
        }
    }
}

@Composable
internal fun LibraryDialogFrame(title: String, onClose: () -> Unit, content: @Composable () -> Unit) {
    val spacing = SyncBoardTheme.spacing
    FloatingSurface(Modifier.widthIn(max = 440.dp).fillMaxWidth(), shape = SyncBoardTheme.shapes.xl, level = Elevation.Modal) {
        Column(Modifier.padding(spacing.dialogPadding), verticalArrangement = Arrangement.spacedBy(spacing.lg)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = SyncBoardTheme.typography.title, modifier = Modifier.weight(1f), maxLines = 2)
                SbIconButton(SbIcons.Close, "Close", onClose, size = 36.dp)
            }
            content()
        }
    }
}

@Composable
internal fun DialogActions(content: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(SyncBoardTheme.spacing.inlineGap, Alignment.End)) { content() }
}

/** A short message for a failed import; it dismisses itself, like the board's notices. */
@Composable
internal fun ImportErrorToast(error: ImportError?, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    if (error == null) return
    val dismiss by rememberUpdatedState(onDismiss)
    LaunchedEffect(error) {
        delay(4_000)
        dismiss()
    }
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    val text = when (error) {
        ImportError.TooLarge -> "This file is too large to open"
        ImportError.Unreadable -> "This file can't be read"
        ImportError.NewerVersion -> "This file was made with a newer version of SyncBoard"
        ImportError.InvalidContent -> "This file can't be opened"
    }
    FloatingSurface(modifier, shape = SyncBoardTheme.shapes.md, color = colors.onSurface) {
        Row(Modifier.padding(start = spacing.md, end = spacing.xs), verticalAlignment = Alignment.CenterVertically) {
            Text(text, style = SyncBoardTheme.typography.bodySmall, color = colors.surface, modifier = Modifier.padding(vertical = spacing.sm))
            SbIconButton(SbIcons.Close, "Dismiss", onDismiss, size = 36.dp, tint = colors.surface)
        }
    }
}

/**
 * Connects Home to the platform file dialogs: returns the "Import board" trigger, and hands any
 * [pendingExport] to the save dialog (desktop) or share sheet (phones and tablets).
 */
@Composable
internal fun rememberBoardFiles(pendingExport: ExportedBoard?, onAction: (HomeAction) -> Unit): () -> Unit {
    val picker = rememberFilePickerLauncher(type = boardFilePickerType()) { file: PlatformFile? ->
        file?.let { onAction(HomeAction.ImportBoard(PlatformFileSource(it))) }
    }
    val export = rememberBoardExporter()
    LaunchedEffect(pendingExport) {
        val file = pendingExport ?: return@LaunchedEffect
        export(file)
        onAction(HomeAction.ExportHandled)
    }
    return picker::launch
}

/** A picked file; its size comes from file metadata, so it is checked before reading. */
private class PlatformFileSource(private val file: PlatformFile) : BoardFileSource {
    override val sizeBytes: Long get() = file.size()
    override suspend fun readBytes(): ByteArray = file.readBytes()
}

private val previewBoardId = BoardId("b1")

@Preview(widthDp = PreviewDims.DESKTOP_DIALOG_WIDTH)
@Composable
private fun RenameBoardDialogPreviewError() = SyncBoardPreview(dark = false, LayoutMode.Expanded) {
    Box(Modifier.padding(24.dp)) {
        RenameBoardDialogContent(RenameBoardUi(previewBoardId, "Kinematics\u000Blab", InvalidText.Reason.BadCharacter))
    }
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH)
@Composable
private fun DeleteBoardDialogPreviewDark() = SyncBoardPreview(dark = true, LayoutMode.Compact) {
    Box(Modifier.padding(16.dp)) {
        DeleteBoardDialogContent(DeleteBoardUi(previewBoardId, "Trigonometry"))
    }
}
