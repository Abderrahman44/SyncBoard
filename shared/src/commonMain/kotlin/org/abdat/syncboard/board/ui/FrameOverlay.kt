package org.abdat.syncboard.board.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme
import org.abdat.syncboard.kernel.Bounds

val GAME_FRAME_BOUNDS = Bounds(0f, 0f, 1000f, 1000f)

/**
 * Overlay for the Draw & Guess canvas (design D10).
 * Fits [frame] on every size change, draws a border around it, and mutes everything outside.
 */
@Composable
fun FrameOverlay(
    viewport: ViewportState,
    modifier: Modifier = Modifier,
    frame: Bounds = GAME_FRAME_BOUNDS,
    borderWidth: Dp = 2.dp,
    borderColor: Color = SyncBoardTheme.colors.outlineVariant,
    mutedColor: Color = Color.Black.copy(alpha = 0.25f),
) {
    Canvas(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { size ->
                if (size.width > 0 && size.height > 0) {
                    viewport.fit(frame, Size(size.width.toFloat(), size.height.toFloat()))
                }
            }
    ) {
        val screenRect = viewport.toScreen(frame)

        // Draw muted regions outside the frame
        if (screenRect.top > 0f) {
            drawRect(
                color = mutedColor,
                topLeft = Offset.Zero,
                size = Size(size.width, screenRect.top),
            )
        }
        if (screenRect.bottom < size.height) {
            drawRect(
                color = mutedColor,
                topLeft = Offset(0f, screenRect.bottom),
                size = Size(size.width, size.height - screenRect.bottom),
            )
        }
        if (screenRect.left > 0f) {
            drawRect(
                color = mutedColor,
                topLeft = Offset(0f, screenRect.top),
                size = Size(screenRect.left, screenRect.height),
            )
        }
        if (screenRect.right < size.width) {
            drawRect(
                color = mutedColor,
                topLeft = Offset(screenRect.right, screenRect.top),
                size = Size(size.width - screenRect.right, screenRect.height),
            )
        }

        // Draw frame border
        drawRect(
            color = borderColor,
            topLeft = Offset(screenRect.left, screenRect.top),
            size = Size(screenRect.width, screenRect.height),
            style = Stroke(width = borderWidth.toPx()),
        )
    }
}
