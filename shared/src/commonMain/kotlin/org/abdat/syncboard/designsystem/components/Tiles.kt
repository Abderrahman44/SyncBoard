package org.abdat.syncboard.designsystem.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.abdat.syncboard.designsystem.adaptive.LayoutMode
import org.abdat.syncboard.designsystem.icons.SbIcon
import org.abdat.syncboard.designsystem.icons.SbIcons
import org.abdat.syncboard.designsystem.preview.PreviewDims
import org.abdat.syncboard.designsystem.preview.SyncBoardPreview
import org.abdat.syncboard.designsystem.theme.BlockShadow
import org.abdat.syncboard.designsystem.theme.SyncBoardTheme
import org.abdat.syncboard.designsystem.theme.block
import org.abdat.syncboard.designsystem.theme.pressableBlock
import org.jetbrains.compose.resources.DrawableResource

private val TileLabelSizes = listOf(12.sp, 11.sp, 10.sp)
private val TileLabelFloor = 10.sp

/**
 * The largest label size where no word breaks mid-word and the label fits in two lines. Sizes are
 * tried largest first; if none fits, the smallest is returned and the caller ellipsizes.
 *
 * A mid-word break is not an overflow, so `TextAutoSize` cannot catch it ("Connecter" splitting
 * as "Connecte/r" is the case this exists for). [measure] is the single-line width of a string
 * and [lines] the line count of the whole label wrapped at [maxWidthPx].
 */
fun tileLabelSize(
    label: String,
    maxWidthPx: Int,
    sizes: List<TextUnit> = TileLabelSizes,
    measure: (String, TextUnit) -> Int,
    lines: (String, TextUnit) -> Int,
): TextUnit {
    val words = label.split(' ').filter { it.isNotEmpty() }
    val fitting = sizes.firstOrNull { size ->
        words.all { measure(it, size) <= maxWidthPx } && lines(label, size) <= 2
    }
    return fitting ?: sizes.lastOrNull() ?: TileLabelFloor
}

/**
 * An accent block with a white icon block in the corner, a label at the bottom and an optional
 * [status] line. The grid that holds it gives it 1–3 columns ([span]); a wider tile has room for a
 * larger label. The label steps down from 12 to 10sp until every word fits (see [tileLabelSize]).
 * Text is [SyncBoardColors.onAccent] on accent fills, `onPrimary` on [SyncBoardColors.primary] and
 * `onSurface` on surface fills, so a white tile stays readable in the dark theme.
 */
@Composable
fun SbTile(
    label: String,
    icon: DrawableResource,
    fill: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    status: String? = null,
    span: Int = 1,
    enabled: Boolean = true,
) {
    val colors = SyncBoardTheme.colors
    val type = SyncBoardTheme.typography
    val interaction = remember { MutableInteractionSource() }
    val content = when (fill) {
        colors.primary -> colors.onPrimary
        colors.surface, colors.surfaceVariant, colors.chrome -> colors.onSurface
        else -> colors.onAccent
    }
    val measurer = rememberTextMeasurer()
    val sizes = if (span >= 2) listOf(14.sp) + TileLabelSizes else TileLabelSizes
    Box(
        modifier
            .height(104.dp + BlockShadow)
            .alpha(if (enabled) 1f else DisabledTileAlpha)
            .pressableBlock(interaction, SyncBoardTheme.shapes.lg, enabled = enabled, fill = fill, pressedFill = colors.primaryContainer)
            .clickable(interaction, indication = null, enabled = enabled, role = Role.Button, onClickLabel = label, onClick = onClick),
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(12.dp)) {
            val maxWidthPx = constraints.maxWidth
            val labelStyle = type.label
            val size = remember(label, maxWidthPx, sizes, labelStyle) {
                tileLabelSize(
                    label, maxWidthPx, sizes,
                    measure = { text, s -> measurer.measure(text, labelStyle.copy(fontSize = s), softWrap = false, maxLines = 1).size.width },
                    lines = { text, s -> measurer.measure(text, labelStyle.copy(fontSize = s), constraints = Constraints(maxWidth = maxWidthPx)).lineCount },
                )
            }
            Column(Modifier.height(80.dp), verticalArrangement = Arrangement.SpaceBetween) {
                Box(
                    Modifier.size(32.dp).block(SyncBoardTheme.shapes.sm, shadow = 0.dp, fill = colors.surface),
                    contentAlignment = Alignment.Center,
                ) { SbIcon(icon, null, tint = colors.onSurface, size = 18.dp) }
                Column {
                    Text(
                        label,
                        style = labelStyle.copy(fontSize = size, lineHeight = size * 1.25f, lineBreak = LineBreak.Heading),
                        color = content,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (status != null) Text(status, style = type.caption, color = content, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** A disabled tile (Insert → Photo on desktop) stays readable: its status line says why. */
private const val DisabledTileAlpha = 0.55f

@Composable
internal fun TilesPreviewContent() {
    val colors = SyncBoardTheme.colors
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(SyncBoardTheme.spacing.blockGap)) {
        Row(horizontalArrangement = Arrangement.spacedBy(SyncBoardTheme.spacing.blockGap)) {
            SbTile("Board", SbIcons.Pen, colors.accentGame, {}, Modifier.weight(1f), status = "3 saved")
            SbTile("Connecter l'IA", SbIcons.Link, colors.accentAi, {}, Modifier.weight(1f))
            SbTile("Quiz", SbIcons.Graph, colors.accentQuiz, {}, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(SyncBoardTheme.spacing.blockGap)) {
            SbTile("Rejoindre une session", SbIcons.Broadcast, colors.accentLive, {}, Modifier.weight(2f), span = 2, status = "2 nearby")
            SbTile("Host", SbIcons.Add, colors.primary, {}, Modifier.weight(1f))
        }
    }
}

@Preview(widthDp = PreviewDims.MOBILE_WIDTH)
@Composable
private fun TilesPreviewMobileLight() = SyncBoardPreview(dark = false, LayoutMode.Compact) { TilesPreviewContent() }

@Preview(widthDp = PreviewDims.MOBILE_WIDTH)
@Composable
private fun TilesPreviewMobileDark() = SyncBoardPreview(dark = true, LayoutMode.Compact) { TilesPreviewContent() }

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH)
@Composable
private fun TilesPreviewDesktopLight() = SyncBoardPreview(dark = false, LayoutMode.Expanded) { TilesPreviewContent() }

@Preview(widthDp = PreviewDims.DESKTOP_WIDTH)
@Composable
private fun TilesPreviewDesktopDark() = SyncBoardPreview(dark = true, LayoutMode.Expanded) { TilesPreviewContent() }
