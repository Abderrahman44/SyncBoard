package org.abdat.syncboard.home.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlinx.collections.immutable.toImmutableList
import org.abdat.syncboard.board.domain.BoardSummary
import org.abdat.syncboard.board.ui.BoardThumbnail
import org.abdat.syncboard.designsystem.adaptive.LayoutMode
import org.abdat.syncboard.designsystem.adaptive.LocalLayoutMode
import org.abdat.syncboard.designsystem.components.BoardCard
import org.abdat.syncboard.designsystem.components.ButtonSize
import org.abdat.syncboard.designsystem.components.ButtonStyle
import org.abdat.syncboard.designsystem.components.EmptyState
import org.abdat.syncboard.designsystem.components.SbButton
import org.abdat.syncboard.designsystem.components.SbTopBar
import org.abdat.syncboard.designsystem.icons.SbIcons
import org.abdat.syncboard.designsystem.preview.PreviewDims
import org.abdat.syncboard.designsystem.preview.SyncBoardPreview
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme
import org.abdat.syncboard.home.presentation.HomeAction
import org.abdat.syncboard.home.presentation.HomeUiState
import org.abdat.syncboard.home.presentation.HomeViewModel

/**
 * My boards: every board saved on this device, newest first, with New board and Import board and
 * a Back block (app-screens spec "My boards screen"). It shares Home's view model (design D1).
 */
@Composable
fun BoardsScreen(viewModel: HomeViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val onAction: (HomeAction) -> Unit = viewModel::onAction
    val importBoard = rememberBoardFiles(state.pendingExport, onAction)
    NavigationBackHandler(rememberNavigationEventState(NavigationEventInfo.None), onBackCompleted = onBack)
    BoardsScreenContent(state, onAction, importBoard, onBack)
}

/** [onImport] opens the platform file picker; previews leave it empty. */
@Composable
fun BoardsScreenContent(state: HomeUiState, onAction: (HomeAction) -> Unit = {}, onImport: () -> Unit = {}, onBack: () -> Unit = {}) {
    val layoutMode = LocalLayoutMode.current
    val colors = SyncBoardTheme.colors
    val spacing = SyncBoardTheme.spacing
    val compact = layoutMode == LayoutMode.Compact
    Box(Modifier.fillMaxSize().background(colors.chrome).windowInsetsPadding(WindowInsets.safeDrawing)) {
        Column(Modifier.fillMaxSize()) {
            SbTopBar(
                "My boards",
                Modifier.padding(horizontal = spacing.screenHorizontal, vertical = spacing.sm),
                onBack = onBack,
                subtitle = boardCountLabel(state.boards.size),
            ) {
                if (!compact) LibraryActions(state.isImporting, onAction, onImport)
            }
            BoardGrid(
                state.boards,
                columns = if (compact) GridCells.Fixed(2) else GridCells.Adaptive(200.dp),
                onAction = onAction,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = spacing.screenHorizontal, vertical = spacing.screenVertical),
                onImport = onImport,
            )
            // Compact has no room in the top bar; the empty state already offers both actions.
            if (compact && state.boards.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = spacing.screenHorizontal, vertical = spacing.md),
                    horizontalArrangement = Arrangement.spacedBy(spacing.blockGap),
                ) {
                    LibraryActions(state.isImporting, onAction, onImport, Modifier.weight(1f), size = ButtonSize.Large)
                }
            }
        }
        ImportErrorToast(
            state.importError,
            onDismiss = { onAction(HomeAction.DismissImportError) },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = if (compact) 88.dp else spacing.xl, start = spacing.screenHorizontal, end = spacing.screenHorizontal),
        )
    }
    state.rename?.let { RenameBoardDialog(it, onAction) }
    state.deleteConfirmation?.let { DeleteBoardDialog(it, onAction) }
    // "Host" in a card menu opens the host form on this screen.
    HostSheet(state, layoutMode, onAction)
}

@Composable
private fun LibraryActions(
    isImporting: Boolean,
    onAction: (HomeAction) -> Unit,
    onImport: () -> Unit,
    modifier: Modifier = Modifier,
    size: ButtonSize = ButtonSize.Medium,
) {
    SbButton(
        if (isImporting) "Importing…" else "Import board",
        onImport,
        modifier,
        style = ButtonStyle.Secondary,
        icon = SbIcons.Folder,
        enabled = !isImporting,
        size = size,
    )
    SbButton("New board", { onAction(HomeAction.NewBoard) }, modifier, icon = SbIcons.Add, size = size)
}

private fun boardCountLabel(count: Int) = "$count on this device"

@Composable
internal fun BoardGrid(
    boards: List<BoardSummary>,
    columns: GridCells,
    onAction: (HomeAction) -> Unit,
    modifier: Modifier,
    contentPadding: PaddingValues,
    onImport: () -> Unit = {},
) {
    val spacing = SyncBoardTheme.spacing
    LazyVerticalGrid(
        columns = columns,
        modifier = modifier,
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(spacing.itemGap),
        verticalArrangement = Arrangement.spacedBy(spacing.itemGap),
    ) {
        if (boards.isEmpty()) {
            item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                EmptyState(SbIcons.Grid, "No boards yet", "Boards you create or host are saved here and work offline.") {
                    SbButton("New board", { onAction(HomeAction.NewBoard) }, style = ButtonStyle.Tonal, icon = SbIcons.Add)
                    SbButton("Import board", onImport, style = ButtonStyle.Ghost, icon = SbIcons.Folder)
                }
            }
        }
        items(boards, key = { it.id.value }) { board -> LibraryBoardCard(board, onAction, menu = true) }
    }
}

/** A saved board; [menu] adds the card menu (Host, Rename, Duplicate, Export, Delete). */
@Composable
internal fun LibraryBoardCard(board: BoardSummary, onAction: (HomeAction) -> Unit, menu: Boolean, modifier: Modifier = Modifier) {
    BoardCard(
        title = board.title.value,
        subtitle = relativeLabel(board.editedAtEpochMillis),
        live = board.isLive,
        onClick = { onAction(HomeAction.OpenBoard(board.id)) },
        modifier = modifier,
        menu = if (menu) { { BoardCardMenu(board, onAction) } } else null,
    ) {
        val preview = remember(board.preview) { board.preview.toImmutableList() }
        BoardThumbnail(preview)
    }
}

/** "10 min ago" on cards (screen 03). */
@OptIn(ExperimentalTime::class)
internal fun relativeLabel(editedAtEpochMillis: Long): String =
    org.abdat.syncboard.home.presentation.relativeTime(editedAtEpochMillis, Clock.System.now().toEpochMilliseconds())

@OptIn(ExperimentalTime::class)
internal fun editedLabel(editedAtEpochMillis: Long): String =
    org.abdat.syncboard.home.presentation.editedLabel(editedAtEpochMillis, Clock.System.now().toEpochMilliseconds())

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun BoardsScreenPreviewMobileLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    BoardsScreenContent(sampleHomeStatePopulated())
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun BoardsScreenPreviewMobileDark() = SyncBoardPreview(dark = true, LayoutMode.Compact) {
    BoardsScreenContent(sampleHomeStatePopulated())
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun BoardsScreenPreviewDesktopLight() = SyncBoardPreview(dark = false, LayoutMode.Expanded) {
    BoardsScreenContent(sampleHomeStatePopulated())
}

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH, heightDp = PreviewDims.DESKTOP_HEIGHT)
@Composable
private fun BoardsScreenPreviewDesktopDark() = SyncBoardPreview(dark = true, LayoutMode.Expanded) {
    BoardsScreenContent(sampleHomeStatePopulated())
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun BoardsScreenPreviewMobileEmptyLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    BoardsScreenContent(sampleHomeStateEmpty())
}
