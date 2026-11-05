package org.abdat.syncboard.board.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import org.abdat.syncboard.board.presentation.InsertKind
import org.abdat.syncboard.designsystem.adaptive.LayoutMode
import org.abdat.syncboard.designsystem.components.AnchoredPopup
import org.abdat.syncboard.designsystem.components.PopupPlacement
import org.abdat.syncboard.designsystem.components.SbBottomSheet
import org.abdat.syncboard.designsystem.components.SbTile
import org.abdat.syncboard.designsystem.components.blockPointerInput
import org.abdat.syncboard.designsystem.icons.SbIcons
import org.abdat.syncboard.designsystem.preview.PreviewDims
import org.abdat.syncboard.designsystem.preview.SyncBoardPreview
import org.abdat.syncboard.designsystem.theme.DialogShadow
import org.abdat.syncboard.designsystem.theme.SyncBoardColors
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme
import org.abdat.syncboard.designsystem.theme.block
import org.jetbrains.compose.resources.DrawableResource

/*
 * Insert (board-chrome spec, screen 12): everything that isn't a drawing tool, so the phone dock
 * stays at seven buttons. A bottom sheet on Compact, a popover beside the dock's "+" on Expanded.
 */

private const val INSERT_NOTE = "Inserted items appear where you are looking on the board."

/** The Compact sheet. Choosing a tile or dismissing closes it. */
@Composable
internal fun InsertSheet(onChoose: (InsertKind) -> Unit, onDismiss: () -> Unit, cameraAvailable: Boolean = org.abdat.syncboard.board.ui.cameraAvailable) {
    val spacing = SyncBoardTheme.spacing
    SbBottomSheet(onDismiss = onDismiss) {
        Column(
            Modifier.padding(horizontal = spacing.sheetHorizontal).padding(bottom = spacing.lg).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            Text("Insert", style = SyncBoardTheme.typography.title)
            InsertTiles(onChoose, cameraAvailable)
            Text(INSERT_NOTE, style = SyncBoardTheme.typography.bodySmall, color = SyncBoardTheme.colors.onSurfaceMuted)
        }
    }
}

/** The Expanded popover, anchored to the "+" button. */
@Composable
internal fun InsertPopover(
    placement: PopupPlacement,
    onChoose: (InsertKind) -> Unit,
    onDismiss: () -> Unit,
    cameraAvailable: Boolean = org.abdat.syncboard.board.ui.cameraAvailable,
) {
    val spacing = SyncBoardTheme.spacing
    AnchoredPopup(placement, onDismissRequest = onDismiss, gap = spacing.md) {
        InsertCard(onChoose, cameraAvailable)
    }
}

@Composable
private fun InsertCard(onChoose: (InsertKind) -> Unit, cameraAvailable: Boolean) {
    val spacing = SyncBoardTheme.spacing
    Column(
        Modifier
            .width(INSERT_POPOVER_WIDTH)
            .block(SyncBoardTheme.shapes.xl, fill = SyncBoardTheme.colors.surface, shadow = DialogShadow)
            .blockPointerInput()
            .padding(spacing.cardPadding),
        verticalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        Text("Insert", style = SyncBoardTheme.typography.titleSmall)
        InsertTiles(onChoose, cameraAvailable)
        Text(INSERT_NOTE, style = SyncBoardTheme.typography.bodySmall, color = SyncBoardTheme.colors.onSurfaceMuted)
    }
}

private val INSERT_POPOVER_WIDTH = 420.dp

private data class InsertTile(val kind: InsertKind, val label: String, val status: String, val icon: DrawableResource, val fill: (SyncBoardColors) -> Color)

private val InsertTileSpecs = listOf(
    InsertTile(InsertKind.Formula, "Formula", "LaTeX", SbIcons.Formula) { it.accentGame },
    InsertTile(InsertKind.Graph, "Graph", "y = f(x)", SbIcons.Graph) { it.accentQuiz },
    InsertTile(InsertKind.Photo, "Photo", "Camera", SbIcons.Camera) { it.accentLive },
    InsertTile(InsertKind.Image, "Image", "From files", SbIcons.Image) { it.accentAi },
    InsertTile(InsertKind.Sound, "Sound", "MP3 or WAV", SbIcons.MusicNote) { it.surface },
    InsertTile(InsertKind.Frame, "Frame", "Slide area", SbIcons.Frame) { it.surfaceVariant },
)

/** The six tiles in a 3×2 grid. Photo is disabled, reading "On phones", where there is no camera. */
@Composable
private fun InsertTiles(onChoose: (InsertKind) -> Unit, cameraAvailable: Boolean) {
    val colors = SyncBoardTheme.colors
    val gap = SyncBoardTheme.spacing.blockGap
    Column(verticalArrangement = Arrangement.spacedBy(gap)) {
        InsertTileSpecs.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                row.forEach { tile ->
                    val enabled = tile.kind != InsertKind.Photo || cameraAvailable
                    SbTile(
                        tile.label,
                        tile.icon,
                        tile.fill(colors),
                        { onChoose(tile.kind) },
                        Modifier.weight(1f),
                        status = if (enabled) tile.status else "On phones",
                        enabled = enabled,
                    )
                }
            }
        }
    }
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun InsertSheetPreviewMobileLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) {
    InsertSheet({}, {}, cameraAvailable = true)
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH, heightDp = PreviewDims.MOBILE_HEIGHT)
@Composable
private fun InsertSheetPreviewMobileDark() = SyncBoardPreview(dark = true, LayoutMode.Compact) {
    InsertSheet({}, {}, cameraAvailable = true)
}

@Preview(widthDp = 480)
@Composable
private fun InsertPopoverPreviewDesktopLight() = SyncBoardPreview(dark = false, LayoutMode.Expanded) {
    InsertCard({}, cameraAvailable = false)
}

@Preview(widthDp = 480)
@Composable
private fun InsertPopoverPreviewDesktopDark() = SyncBoardPreview(dark = true, LayoutMode.Expanded) {
    InsertCard({}, cameraAvailable = false)
}
